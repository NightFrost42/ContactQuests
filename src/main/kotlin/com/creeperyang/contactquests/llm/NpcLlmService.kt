package com.creeperyang.contactquests.llm

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.data.DefaultReplies
import com.creeperyang.contactquests.data.DisbandedTeams
import com.creeperyang.contactquests.data.RewardDistributionManager
import com.creeperyang.contactquests.quest.QuestGraphService
import com.flechazo.contact.common.item.PostcardItem
import com.flechazo.contact.common.item.ParcelItem
import com.flechazo.contact.common.item.RedPacketItem
import com.google.gson.JsonParser
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import net.minecraft.ChatFormatting

/** 已启用的 LLM NPC 全权接管自身交互反馈；即便模型调用失败也绝不回退到旧版 NPC 错信规则。 */
object NpcLlmService {
    private val executor = ThreadPoolExecutor(
        2,
        2,
        0,
        TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(64),
        { task -> Thread(task, "ContactQuests-NPC-LLM").apply { isDaemon = true } },
        ThreadPoolExecutor.AbortPolicy()
    )
    private val running = ConcurrentHashMap<String, UUID>()
    private const val DISBANDED_CHECK_INTERVAL = 200L
    private const val BUSY_RETRY_TICKS = 20L
    private const val ABSENT_RETRY_TICKS = 100L
    /** 一封信最多用几轮工具，之后只能写回信。每一轮都是一次收费的请求。 */
    private const val MAX_TOOL_ROUNDS = 3
    /** 告诉模型的旧任务最多几个，只取最近的。 */
    private const val MAX_LISTED_QUESTS = 24
    private const val REJECTED = "rejected:"

    /** 将整封来信（含真实明信片正文与剩余附件）加入待处理收件箱。 */
    fun receive(player: ServerPlayer, recipient: String, stacks: List<ItemStack>): List<ItemStack> {
        val npc = NpcLlmConfig.npc(recipient) ?: return stacks
        check(player.server.isSameThread)
        val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null) ?: return stacks
        val valid = stacks.filter { !it.isEmpty }.map { it.copy() }
        if (valid.isEmpty()) return emptyList()
        val store = NpcLlmSavedData.get(player.serverLevel())
        val c = store.conversation(recipient, team.id, player.uuid, npc.scope)
        val input = NpcLlmMailCodec.formatIncomingMail(valid)
        enqueue(player, c, npc, store, input, valid)
        return emptyList()
    }

    private fun enqueue(
        player: ServerPlayer,
        c: NpcLlmSavedData.Conversation,
        npc: NpcLlmConfig.Npc,
        store: NpcLlmSavedData,
        input: String,
        valid: List<ItemStack>
    ) {
        if (!requestsLeft(store, c.npc, npc) || !lettersLeft(store, c.npc, npc, player.uuid)) {
            refuse(player.serverLevel(), c, npc, store, player.uuid, valid)
            return
        }
        if (c.queuedCount >= 64 || store.all().sumOf { it.queuedCount } >= 2048) {
            // 触发背压时原样退回未受理信件，不额外合成 NPC 假回复。
            valid.forEach { RewardDistributionManager.distributeTo(player.uuid, c.teamId, it, c.npc, false, true) }
            RewardDistributionManager.flush(player.serverLevel())
            player.sendSystemMessage(Component.translatable("contactquests.llm.queue_full"))
            return
        }
        // 前面还有信没回时，玩家已经看过这句话，不再重复；连不上时另有说明。
        if (c.inbox.isEmpty() && c.failures == 0) {
            player.sendSystemMessage(Component.translatable("contactquests.llm.received", c.npc).withStyle(ChatFormatting.GRAY))
        }
        c.lastPlayer = player.uuid
        c.inbox.add(NpcLlmSavedData.Mail(UUID.randomUUID(), player.uuid, input, valid))
        // 次数用尽后重试间隔很长；玩家再寄一封信时立即试一次，无需干等。
        if (c.failures > NpcLlmConfig.retry(npc).maxRetries) c.retryAfterTick = player.serverLevel().gameTime
        store.setDirty()
        pump(player.serverLevel(), c, npc, store, player.uuid)
    }

    fun submit(player: ServerPlayer, npcName: String, text: String): Boolean {
        if (NpcLlmConfig.npc(npcName) == null || text.isBlank() || text.length > 2000) return false
        receive(
            player,
            npcName,
            listOf(
                PostcardItem.setText(
                    PostcardItem.getPostcard(ResourceLocation.parse("contact:default"), false),
                    text
                )
            )
        )
        return true
    }

    /** 前序任务物品分配已经完成，向模型暴露真实的消耗与退回明细而不再经由旧版规则路由。 */
    fun receiveAfterTasks(
        player: ServerPlayer,
        recipient: String,
        originals: List<ItemStack>,
        remaining: List<ItemStack>
    ) {
        val consumed = originals.sumOf(::units) - remaining.sumOf(::units)
        if (consumed <= 0) {
            receive(player, recipient, remaining)
            return
        }
        val receipt = NpcLlmMailCodec.formatTaskReceipt(originals, remaining, consumed)
        val npc = NpcLlmConfig.npc(recipient) ?: return
        val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null) ?: return
        val store = NpcLlmSavedData.get(player.serverLevel())
        val c = store.conversation(recipient, team.id, player.uuid, npc.scope)
        enqueue(player, c, npc, store, receipt, remaining.filter { !it.isEmpty }.map { it.copy() })
    }

    fun tick(level: ServerLevel) {
        val store = NpcLlmSavedData.get(level)
        if (level.gameTime % DISBANDED_CHECK_INTERVAL == 0L) releaseDisbandedTeams(level, store)
        store.all().forEach { c -> NpcLlmConfig.npc(c.npc)?.let { pump(level, c, it, store) } }
    }

    /** 队伍解散后，个人对话随玩家转到新队伍；全队共用的对话无人可继承，其中的信件和寄存物退回各自的寄件人。 */
    fun releaseDisbandedTeams(level: ServerLevel, store: NpcLlmSavedData) {
        val manager = FTBTeamsAPI.api().manager
        store.all().forEach { c ->
            if (manager.getTeamByID(c.teamId).isPresent || running.containsKey(runtimeKey(level, c))) return@forEach
            val owner = c.owner
            if (owner != null) {
                DisbandedTeams.replacement(c.teamId, owner)?.let { store.moveToTeam(c, it.id) }
            } else {
                returnToSenders(level, c, store)
            }
        }
    }

    private fun returnToSenders(level: ServerLevel, c: NpcLlmSavedData.Conversation, store: NpcLlmSavedData) {
        val mails = c.inbox + c.heldMail
        val items = mutableListOf<Pair<UUID, ItemStack>>()
        mails.forEach { mail -> mail.items.forEach { items.add(mail.playerId to it) } }
        c.rewardItems.forEach { escrow -> escrow.items.forEach { items.add(escrow.playerId to it) } }
        if (c.keptItems.isNotEmpty()) {
            // 旧存档没有记录最后寄件人时，从仍在处理的信件推断；完全无法确定归属就继续保留，不擅自丢弃。
            val owner = c.lastPlayer ?: c.pendingPlayer ?: mails.firstOrNull()?.playerId
                ?: c.rewardItems.firstOrNull()?.playerId ?: return
            c.keptItems.forEach { items.add(owner to it) }
        }
        val teams = items.map { it.first }.distinct().associateWith {
            DisbandedTeams.replacement(c.teamId, it)?.id ?: return
        }
        items.forEach { (player, stack) ->
            RewardDistributionManager.distributeTo(player, teams.getValue(player), stack, c.npc, false, true)
        }
        store.remove(c)
        RewardDistributionManager.flush(level)
        teams.keys.forEach { id ->
            level.server.playerList.getPlayer(id)?.sendSystemMessage(
                Component.translatable("contactquests.mail.notice.returned", c.npc).withStyle(ChatFormatting.GOLD)
            )
        }
    }

    /** 仅当玩家真实领取了同一 NPC 的随奖附带物品时，才将 AI 标记为随奖返还的寄存物品一并寄出。 */
    fun returnForReward(player: ServerPlayer, npcName: String, isEnder: Boolean) {
        check(player.server.isSameThread)
        val teamId = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null)?.id ?: return
        val store = NpcLlmSavedData.get(player.serverLevel())
        val conversations = store.all().filter { conversation ->
            conversation.npc == npcName && conversation.teamId == teamId &&
                (conversation.owner == null || conversation.owner == player.uuid) &&
                conversation.rewardItems.any { it.playerId == player.uuid && it.items.isNotEmpty() }
        }
        if (conversations.isEmpty()) return

        conversations.forEach { conversation ->
            val escrow = conversation.rewardItems.filter { it.playerId == player.uuid }
            escrow.forEach { entry ->
                entry.items.forEach { stack ->
                    val preserveSender = stack.item is PostcardItem ||
                        stack.item is RedPacketItem || stack.item is ParcelItem
                    RewardDistributionManager.distributeTo(player.uuid, teamId, stack, npcName, isEnder, preserveSender)
                }
            }
            conversation.rewardItems.removeIf { it.playerId == player.uuid }
        }
        store.setDirty()
        // 领奖物品已在进入本钩子前写入发奖缓冲区，此处立即刷盘入队以合并同批邮件。
        RewardDistributionManager.flush(player.serverLevel())
    }

    /** 工具只能由原队伍的寄信人执行。正式离队时只退回这一封，不重放工具或动用队伍的寄存物。 */
    private fun returnIfDeparted(level: ServerLevel, c: NpcLlmSavedData.Conversation): Boolean {
        if (c.pendingTools.isEmpty() || c.resolved) return false
        val sender = c.pendingPlayer ?: return false
        val manager = FTBTeamsAPI.api().manager
        val current = manager.getTeamForPlayerID(sender).orElse(null) ?: return false
        if (!current.isValid || current.id == c.teamId || !manager.getTeamByID(c.teamId).isPresent) return false
        returnPending(level, c, current.id)
        c.lastTick = Long.MIN_VALUE
        NpcLlmSavedData.get(level).setDirty()
        return true
    }

    private fun pump(
        level: ServerLevel,
        c: NpcLlmSavedData.Conversation,
        npc: NpcLlmConfig.Npc,
        store: NpcLlmSavedData,
        sender: UUID? = null
    ) {
        val pauseWhenOffline = NpcLlmConfig.retry(npc).pauseWhenOffline
        fun ready(player: UUID?) = !pauseWhenOffline || player == null || player == sender ||
            level.server.playerList.getPlayer(player) != null
        if (c.pendingId != null) {
            if (c.resolved) {
                if (level.gameTime >= c.retryAfterTick) deliver(level, c, store)
                return
            }
            if (running.containsKey(runtimeKey(level, c))) return
            if (returnIfDeparted(level, c)) return
            if (level.gameTime < c.retryAfterTick) return
            if (ready(c.pendingPlayer)) {
                // 工具结果已随对话保存，次日继续，不重新发布。
                if (!requestsLeft(store, c.npc, npc)) c.retryAfterTick = level.gameTime + ABSENT_RETRY_TICKS
                else start(level, c, npc)
                return
            }
            // 寄信人离线：先让出位置处理队友的信，这封仍留在收件箱。已执行过工具的必须接着完成。
            if (c.pendingTools.isNotEmpty() || c.inbox.none { it.id != c.pendingId && ready(it.playerId) }) return
            clearPending(c)
            c.lastTick = Long.MIN_VALUE
            store.setDirty()
        }
        val mail = c.inbox.firstOrNull { ready(it.playerId) } ?: return
        if (c.lastTick != Long.MIN_VALUE && level.gameTime - c.lastTick in 0 until npc.cooldownTicks.toLong()) return
        if (!requestsLeft(store, c.npc, npc) || !lettersLeft(store, c.npc, npc, mail.playerId)) {
            c.inbox.remove(mail)
            refuse(level, c, npc, store, mail.playerId, mail.items)
            return
        }
        clearPending(c)
        c.mailPolicy = ""
        c.pendingId = mail.id
        c.pendingPlayer = mail.playerId
        c.pendingText = mail.text
        c.lastTick = level.gameTime
        store.setDirty()
        start(level, c, npc)
    }

    /** 今天还能不能向服务商请求。全局的次数限制全部 NPC 的合计，NPC 自己的只限制它自己。 */
    private fun requestsLeft(store: NpcLlmSavedData, name: String, npc: NpcLlmConfig.Npc): Boolean {
        fun left(limit: Int, used: Int) = limit == 0 || used < limit
        return left(NpcLlmConfig.current().dailyLimit.maxRequests, store.usage.total().requests) &&
            (npc.dailyLimit == null || left(npc.dailyLimit.maxRequests, store.usage.requests(name)))
    }

    /** 这位玩家今天还能不能收到回信；正在写的回信也算在内。 */
    private fun lettersLeft(store: NpcLlmSavedData, name: String, npc: NpcLlmConfig.Npc, player: UUID): Boolean {
        val limit = NpcLlmConfig.dailyLimit(npc).maxLettersPerPlayer
        if (limit == 0) return true
        fun counted(other: String) =
            if (npc.dailyLimit != null) other == name else NpcLlmConfig.current().npcs[other]?.dailyLimit == null
        val writing = store.all().count { it.pendingId != null && !it.resolved && it.pendingPlayer == player && counted(it.npc) }
        return store.usage.letters(player, ::counted) + writing < limit
    }

    /** 今天不能再回信的 NPC，供管理员查看。 */
    fun exhausted(store: NpcLlmSavedData): List<String> = NpcLlmConfig.names().filter { name ->
        NpcLlmConfig.npc(name)?.let { !requestsLeft(store, name, it) } == true
    }

    /**
     * 到了今天的上限：不请求服务商，原样退回这封信。物品已经全部用来交任务时没有可退的，不必回信。
     * 附的话每人每个 NPC 每天只写一次，否则自动投递把退信和附的话一起寄回来，会越寄越多。
     */
    private fun refuse(
        level: ServerLevel,
        c: NpcLlmSavedData.Conversation,
        npc: NpcLlmConfig.Npc,
        store: NpcLlmSavedData,
        playerId: UUID,
        items: List<ItemStack>
    ) {
        if (items.isEmpty()) return
        val player = level.server.playerList.getPlayer(playerId)
        if (store.usage.refused(c.npc, playerId)) {
            val text = NpcLlmConfig.dailyLimit(npc).reply.ifBlank { DefaultReplies.tooManyLetters(player?.clientInformation()?.language().orEmpty()) }
            ContactCompat.call(ContactCompat.Feature.REPLIES, null) { NpcPostcardLetters.create(c.npc, text) }
                ?.forEach { RewardDistributionManager.distributeTo(playerId, c.teamId, it, c.npc, false) }
        }
        items.forEach { RewardDistributionManager.distributeTo(playerId, c.teamId, it, c.npc, false, true) }
        RewardDistributionManager.flush(level)
        player?.sendSystemMessage(Component.translatable("contactquests.llm.daily_limit", c.npc))
        store.setDirty()
    }

    /** 在工作线程里请求服务商，并计入今天的次数和用量。线程池满时抛出异常，不计数。 */
    private fun request(
        level: ServerLevel,
        name: String,
        npc: NpcLlmConfig.Npc,
        provider: NpcLlmConfig.Provider,
        call: ((NpcLlmTransport.Usage) -> Unit) -> NpcLlmTransport.Response
    ): CompletableFuture<NpcLlmTransport.Response> {
        val spent = AtomicReference<NpcLlmTransport.Usage>()
        val response = CompletableFuture.supplyAsync({ call(spent::set) }, executor)
        if (!NpcLlmTransport.hasCredential(provider)) return response
        val store = NpcLlmSavedData.get(level)
        store.usage.sent(name)
        store.setDirty()
        warnNearLimit(NpcLlmConfig.current().dailyLimit.maxRequests, store.usage.total().requests, "all NPCs")
        if (npc.dailyLimit != null) warnNearLimit(npc.dailyLimit.maxRequests, store.usage.requests(name), name)
        return response.whenComplete { _, _ ->
            level.server.execute {
                if (!level.server.isRunning) return@execute
                store.usage.received(name, spent.get())
                store.setDirty()
            }
        }
    }

    /** 次数逐一增加，因此每天在八成和用完时各提示一次。 */
    private fun warnNearLimit(limit: Int, used: Int, whom: String) {
        if (limit == 0) return
        if (used == limit) {
            ContactQuests.warn("AI requests for %s are used up for today (%s). Letters are returned until midnight; see dailyLimit in npc_llm.json", whom, limit)
        } else if (used == limit * 4 / 5) {
            ContactQuests.warn("AI requests for %s: %s of %s used today; see dailyLimit in npc_llm.json", whom, used, limit)
        }
    }

    /** 清除正在处理的信件状态；信件本身仍在收件箱里，由调用方决定是否移除。 */
    private fun clearPending(c: NpcLlmSavedData.Conversation) {
        c.pendingId = null
        c.pendingPlayer = null
        c.pendingText = ""
        c.replyText = ""
        c.resolved = false
        c.retryAfterTick = Long.MIN_VALUE
        c.failures = 0
        c.pendingTools.clear()
        c.toolReplyText = ""
        c.toolMailPolicy = ""
    }

    /** 线程数可以在配置里调整，重载后即时生效。扩容先调上限，缩容先调核心数。 */
    private fun resizeExecutor() {
        val threads = NpcLlmConfig.current().workerThreads
        if (executor.maximumPoolSize == threads) return
        if (threads > executor.maximumPoolSize) {
            executor.maximumPoolSize = threads
            executor.corePoolSize = threads
        } else {
            executor.corePoolSize = threads
            executor.maximumPoolSize = threads
        }
    }

    private fun start(level: ServerLevel, c: NpcLlmSavedData.Conversation, npc: NpcLlmConfig.Npc) {
        val provider = NpcLlmConfig.current().providers[npc.provider] ?: return
        val id = c.pendingId ?: return
        val key = runtimeKey(level, c)
        if (running.putIfAbsent(key, id) != null) return
        resizeExecutor()
        val kept = buildString {
            if (c.heldMail.isNotEmpty()) append("Storage full, additional letters held until return")
            val items = c.heldMail.asSequence().flatMap { it.items } + c.keptItems.asSequence()
            for (stack in items) {
                if (length >= 2000) break
                if (isNotEmpty()) append(", ")
                append(describe(stack))
            }
        }.take(2000)
        val quests = c.published.entries.mapNotNull { (key, quest) ->
            QuestGraphService.getQuest(level, quest)?.let { key to it.rawTitle.take(80) }
        }.takeLast(MAX_LISTED_QUESTS).toMap()
        // 还没发过任务时没有什么可查；不给这个工具，免得白花一次请求。
        val tools = npc.tools.intersect(provider.tools.toSet()).let { if (quests.isEmpty()) it - "get_quest" else it }
        val input = NpcLlmTransport.Input(
            c.npc,
            npc.persona,
            npc.model.ifBlank { provider.model },
            npc.reasoning.ifBlank { provider.reasoning },
            c.turns.toList(),
            c.pendingText + (if (kept.isBlank()) "" else "\n[Previously kept mail: $kept]"),
            tools,
            NpcLlmConfig.rewardLimits(npc),
            NpcLlmConfig.allowCheckmarkTasks(npc),
            quests,
            (c.pendingPlayer ?: c.lastPlayer)?.let { level.server.playerList.getPlayer(it) }?.clientInformation()?.language().orEmpty()
        )
        if (c.pendingTools.isNotEmpty()) {
            executeAndFollowUp(level, c, npc, provider, input, key, id)
            return
        }
        submitRequest(level, c, npc, provider, input, key, id) { NpcLlmTransport.call(provider, input, it) }
    }

    /** 所有轮次在服务端线程逐一核对配额。提交后立即登记，线程池拒绝或限额不足时保留原信。 */
    private fun submitRequest(
        level: ServerLevel, c: NpcLlmSavedData.Conversation, npc: NpcLlmConfig.Npc,
        provider: NpcLlmConfig.Provider, input: NpcLlmTransport.Input, key: String, id: UUID,
        call: ((NpcLlmTransport.Usage) -> Unit) -> NpcLlmTransport.Response
    ) {
        val store = NpcLlmSavedData.get(level)
        if (requestsLeft(store, c.npc, npc)) {
            try {
                request(level, c.npc, npc, provider, call).whenComplete { response, error ->
                    level.server.execute { answered(level, c, npc, provider, input, key, id, response, error) }
                }
                return
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                c.retryAfterTick = level.gameTime + BUSY_RETRY_TICKS
            }
        } else {
            c.retryAfterTick = level.gameTime + ABSENT_RETRY_TICKS
        }
        running.remove(key, id)
        store.setDirty()
    }

    /** 服务商答复之后：写好了回信就投递，要用工具就先执行，再把结果交回去。 */
    private fun answered(
        level: ServerLevel,
        c: NpcLlmSavedData.Conversation,
        npc: NpcLlmConfig.Npc,
        provider: NpcLlmConfig.Provider,
        input: NpcLlmTransport.Input,
        key: String,
        id: UUID,
        response: NpcLlmTransport.Response?,
        error: Throwable?
    ) {
        if (!level.server.isRunning || c.pendingId != id) {
            running.remove(key, id)
            return
        }
        if (error != null || response == null) {
            fail(level, c, npc, key, id, error)
            return
        }
        if (response.tools.isEmpty()) {
            complete(level, c, npc, provider, response, key, id)
            return
        }
        if (!authorized(c, npc, provider)) {
            running.remove(key, id)
            return
        }
        val round = (c.pendingTools.lastOrNull()?.round ?: -1) + 1
        c.toolReplyText = response.text
        c.toolMailPolicy = response.mailPolicy.orEmpty()
        response.tools.forEach {
            c.pendingTools.add(NpcLlmSavedData.ToolState(it.id, it.name, it.arguments.toString(), null, round))
        }
        // 存进对话，重启后按原来的工具参数继续。不单独提前写盘：对话要和信件、背包一起保存，
        // 否则服务器被强制结束后，会有一部分退回到上次保存时，另一部分没有。
        NpcLlmSavedData.get(level).setDirty()
        executeAndFollowUp(level, c, npc, provider, input, key, id)
    }

    private fun executeAndFollowUp(
        level: ServerLevel,
        c: NpcLlmSavedData.Conversation,
        npc: NpcLlmConfig.Npc,
        provider: NpcLlmConfig.Provider,
        input: NpcLlmTransport.Input,
        key: String,
        id: UUID
    ) {
        if (!authorized(c, npc, provider)) {
            running.remove(key, id)
            return
        }
        val player = c.pendingPlayer?.let { level.server.playerList.getPlayer(it) }
        val originalTeam = player?.let { FTBTeamsAPI.api().manager.getTeamForPlayer(it).orElse(null)?.id } == c.teamId
        if (player == null || !originalTeam) {
            running.remove(key, id)
            if (!returnIfDeparted(level, c)) c.retryAfterTick = level.gameTime + ABSENT_RETRY_TICKS
            return
        }
        val tools = runCatching {
            c.pendingTools.map {
                NpcLlmTransport.Tool(it.id, it.name, JsonParser.parseString(it.arguments).asJsonObject)
            }
        }.getOrElse {
            fail(level, c, npc, key, id, it)
            return
        }
        c.pendingTools.zip(tools).forEach { (state, tool) ->
            if (state.result == null) {
                state.result = runCatching {
                    NpcLlmTools.execute(level, player, c, npc, provider, tool)
                }.fold({ it }, { "$REJECTED ${it.message.orEmpty().take(240)}" })
                NpcLlmSavedData.get(level).setDirty()
            }
        }
        val turns = c.pendingTools.zip(tools).groupBy { it.first.round }.values
        val rounds = turns.mapIndexed { index, calls ->
            val last = index == turns.size - 1
            NpcLlmTransport.Round(
                NpcLlmTransport.Response(if (last) c.toolReplyText else "", calls.map { it.second }, c.toolMailPolicy.takeUnless { !last || it.isBlank() }),
                calls.map { it.first.result.orEmpty() }
            )
        }
        // 只查了旧任务，或者发布被驳回时，再给它机会发布或改正；发布成功后只剩写回信。
        val published = c.pendingTools.any { it.name == "publish_quest" && it.result?.startsWith(REJECTED) == false }
        val more = if (published || rounds.size >= MAX_TOOL_ROUNDS) emptySet() else input.tools
        submitRequest(level, c, npc, provider, input, key, id) {
            NpcLlmTransport.followUp(provider, input, rounds, more, it)
        }
    }

    private fun authorized(
        c: NpcLlmSavedData.Conversation,
        npc: NpcLlmConfig.Npc,
        provider: NpcLlmConfig.Provider
    ) =
        NpcLlmConfig.npc(c.npc) == npc && NpcLlmConfig.current().providers[npc.provider] == provider

    private fun fail(
        level: ServerLevel,
        c: NpcLlmSavedData.Conversation,
        npc: NpcLlmConfig.Npc,
        key: String,
        id: UUID,
        cause: Throwable? = null
    ) {
        running.remove(key, id)
        val detail = cause?.let { error ->
            val chain = generateSequence(error) { it.cause }.toList()
            val useful = chain.firstOrNull { it is IllegalArgumentException && !it.message.isNullOrBlank() }
                ?: chain.last()
            " (${useful::class.simpleName}: ${useful.message.orEmpty().take(400)})"
        }.orEmpty()
        ContactQuests.warn("NPC provider request failed for %s%s", c.npc, detail)
        // 未得到服务方决策时不生成伪回复也不处置物品，保留原始待处理信封等待重试。
        c.replyText = ""
        c.resolved = false
        c.failures++
        val retry = NpcLlmConfig.retry(npc)
        c.retryAfterTick = level.gameTime + retry.delayAfter(c.failures)
        // 只在第一次失败和次数用尽时提示，中间的重试不打扰玩家。
        if (c.failures > retry.maxRetries && retry.onFailure == "return") {
            returnPending(level, c)
        } else if (c.failures == retry.maxRetries + 1) {
            notifySender(level, c, "contactquests.llm.retry_exhausted")
        } else if (c.failures == 1) {
            notifySender(level, c, "contactquests.llm.connection_failed")
        }
        NpcLlmSavedData.get(level).setDirty()
    }

    private fun notifySender(level: ServerLevel, c: NpcLlmSavedData.Conversation, message: String) {
        c.pendingPlayer?.let { level.server.playerList.getPlayer(it) }
            ?.sendSystemMessage(Component.translatable(message, c.npc))
    }

    /** 按配置放弃这封信：连同附件原样退回，此前由 NPC 保留的物品不受影响。 */
    private fun returnPending(level: ServerLevel, c: NpcLlmSavedData.Conversation, destination: UUID = c.teamId) {
        val playerId = c.pendingPlayer
        val mail = c.inbox.firstOrNull { it.id == c.pendingId }
        if (playerId != null) mail?.items?.forEach {
            RewardDistributionManager.distributeTo(playerId, destination, it, c.npc, false, true)
        }
        RewardDistributionManager.flush(level)
        notifySender(level, c, "contactquests.llm.returned")
        c.inbox.remove(mail)
        clearPending(c)
    }

    private fun complete(
        level: ServerLevel,
        c: NpcLlmSavedData.Conversation,
        npc: NpcLlmConfig.Npc,
        provider: NpcLlmConfig.Provider,
        response: NpcLlmTransport.Response,
        key: String,
        id: UUID
    ) {
        running.remove(key, id)
        if (!authorized(c, npc, provider)) return
        c.replyText = response.text.take(2000)
        c.mailPolicy = response.mailPolicy ?: run {
            fail(level, c, npc, key, id, IllegalArgumentException("NPC response did not decide item disposition"))
            return
        }
        c.resolved = true
        c.retryAfterTick = Long.MIN_VALUE
        c.failures = 0
        c.turns.add(NpcLlmSavedData.Turn("user", c.pendingText))
        if (c.replyText.isNotBlank()) c.turns.add(NpcLlmSavedData.Turn("assistant", c.replyText))
        val store = NpcLlmSavedData.get(level)
        c.pendingPlayer?.let { store.usage.answered(c.npc, it) }
        store.trim(c, npc.historyTurns)
        deliver(level, c, store)
    }

    private fun deliver(level: ServerLevel, c: NpcLlmSavedData.Conversation, store: NpcLlmSavedData) {
        if (c.mailPolicy !in setOf("keep", "return", "withReward", "with_rewards", "with_reward", "discard")) {
            c.resolved = false
            c.retryAfterTick = level.gameTime + 20
            store.setDirty()
            return
        }
        val playerId = c.pendingPlayer ?: return
        val mail = c.inbox.firstOrNull { it.id == c.pendingId }
        if (
            c.mailPolicy in setOf("withReward", "with_rewards", "with_reward") &&
            c.rewardItems.sumOf { it.items.size } + mail?.items.orEmpty().size > 256
        ) {
            // 寄存仓库暂时满载时原封保留已受理信件与模型决策：后续玩家领取对应奖励会释放配额，绝不擅自把 withReward 改判为立即退回。
            return
        }
        // 先写好回信再处置物品；写不出来时保留模型的决定，不重复请求也不提前消耗来信。
        val cards = if (c.replyText.isBlank()) emptyList() else {
            ContactCompat.call(ContactCompat.Feature.REPLIES, null) { NpcPostcardLetters.create(c.npc, c.replyText) } ?: return
        }
        val keptPlan = if (c.mailPolicy == "keep") planKeptItems(c.keptItems, mail?.items.orEmpty()) else null
        if (c.mailPolicy == "keep" && keptPlan == null &&
            (c.retryAfterTick == Long.MIN_VALUE || c.inbox.size <= 1)
        ) {
            // Give the normal storage a retry first. A later letter may itself request a return.
            if (c.retryAfterTick == Long.MIN_VALUE) {
                level.server.playerList.getPlayer(playerId)
                    ?.sendSystemMessage(Component.translatable("contactquests.llm.storage_full"))
            }
            c.retryAfterTick = level.gameTime + 20
            store.setDirty()
            return
        }
        when (c.mailPolicy) {
            "return" -> {
                returnKept(c, playerId)
                mail?.items?.forEach {
                    RewardDistributionManager.distributeTo(playerId, c.teamId, it, c.npc, false, true)
                }
            }
            "discard" -> Unit
            "withReward", "with_rewards", "with_reward" -> mail?.items?.forEach { stack ->
                val escrow = c.rewardItems.firstOrNull { it.playerId == mail.playerId }
                    ?: NpcLlmSavedData.RewardEscrow(mail.playerId).also(c.rewardItems::add)
                escrow.items.add(stack.copy())
            }
            else -> {
                if (keptPlan == null) {
                    // Retain the whole envelope against the same queue quota. Never replay the model or tools.
                    c.heldMail.add(checkNotNull(mail))
                } else {
                    c.keptItems.clear()
                    c.keptItems.addAll(keptPlan)
                }
            }
        }
        cards.forEach { card -> RewardDistributionManager.distributeTo(playerId, c.teamId, card, c.npc, false) }
        RewardDistributionManager.flush(level)
        c.inbox.removeIf { it.id == c.pendingId }
        clearPending(c)
        store.setDirty()
    }

    private fun returnKept(c: NpcLlmSavedData.Conversation, playerId: UUID) {
        (c.keptItems.asSequence() + c.heldMail.asSequence().flatMap { it.items }).forEach {
            RewardDistributionManager.distributeTo(playerId, c.teamId, it, c.npc, false, true)
        }
        c.keptItems.clear()
        c.heldMail.clear()
    }

    /**
     * Manual recovery when even the bounded inbox has filled. Never claim withReward or unresolved mail.
     * NPC 已停用或从配置中删除时不会再有回信和奖励，因此连同未处理的信件和随奖寄存物一并退回。
     */
    fun releaseKept(player: ServerPlayer, npcName: String): Boolean {
        check(player.server.isSameThread)
        val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null) ?: return false
        val retired = NpcLlmConfig.npc(npcName) == null
        val store = NpcLlmSavedData.get(player.serverLevel())
        var released = false
        store.all().filter {
            it.npc == npcName && it.teamId == team.id && (it.owner == null || it.owner == player.uuid)
        }.forEach { c ->
            if (c.keptItems.isNotEmpty() || c.heldMail.isNotEmpty()) {
                returnKept(c, player.uuid)
                released = true
            }
            if (retired) released = returnRetired(c, player.uuid) || released
        }
        if (!released) return false
        store.setDirty()
        RewardDistributionManager.flush(player.serverLevel())
        return true
    }

    private fun returnRetired(c: NpcLlmSavedData.Conversation, playerId: UUID): Boolean {
        val mails = c.inbox.filter { it.playerId == playerId }
        val escrow = c.rewardItems.filter { it.playerId == playerId }
        if (mails.isEmpty() && escrow.isEmpty()) return false
        (mails.flatMap { it.items } + escrow.flatMap { it.items }).forEach {
            RewardDistributionManager.distributeTo(playerId, c.teamId, it, c.npc, false, true)
        }
        if (mails.any { it.id == c.pendingId }) clearPending(c)
        c.inbox.removeAll(mails)
        c.rewardItems.removeAll(escrow)
        return true
    }

    /** 当前仍存有物品或信件的 NPC，用于命令补全；包括已停用的。 */
    fun namesHoldingItems(level: ServerLevel): Set<String> = NpcLlmSavedData.get(level).all()
        .filter { it.queuedCount > 0 || it.keptItems.isNotEmpty() || it.rewardItems.isNotEmpty() }
        .mapTo(sortedSetOf()) { it.npc }

    private fun planKeptItems(kept: List<ItemStack>, incoming: List<ItemStack>): List<ItemStack>? {
        val result = kept.map { it.copy() }.toMutableList()
        incoming.forEach { stack ->
            val remaining = stack.copy()
            result.forEach { stored ->
                if (!remaining.isEmpty && ItemStack.isSameItemSameComponents(stored, remaining)) {
                    val count = minOf(remaining.count, (stored.maxStackSize - stored.count).coerceAtLeast(0))
                    stored.grow(count)
                    remaining.shrink(count)
                }
            }
            if (!remaining.isEmpty) {
                if (result.size >= 256) return null
                result.add(remaining)
            }
        }
        return result
    }

    private fun runtimeKey(level: ServerLevel, c: NpcLlmSavedData.Conversation) =
        "${System.identityHashCode(level.server)}:${c.key}"

    private fun units(stack: ItemStack): Long = NpcLlmMailCodec.units(stack)

    private fun describe(stack: ItemStack): String = NpcLlmMailCodec.describe(stack)
}
