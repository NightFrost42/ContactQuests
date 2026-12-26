package com.creeperyang.contactquests.data

import com.creeperyang.contactquests.compat.OptionalMixinPlugin
import com.creeperyang.contactquests.compat.kubejs.KubeJSNpcSavedData
import com.creeperyang.contactquests.config.NpcConfigManager
import com.creeperyang.contactquests.llm.NpcLlmConfig
import com.creeperyang.contactquests.quest.reward.ParcelRewardBase
import com.creeperyang.contactquests.quest.task.ParcelTask
import com.creeperyang.contactquests.quest.task.PostcardTask
import com.creeperyang.contactquests.quest.task.RedPacketTask
import com.creeperyang.contactquests.utils.ContactMailNbt
import com.creeperyang.contactquests.quest.task.ContactTask
import com.creeperyang.contactquests.quest.reward.ParcelChoiceReward
import com.flechazo.contact.common.item.PostcardItem
import com.flechazo.contact.common.item.RedPacketItem
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbquests.quest.TeamData
import dev.ftb.mods.ftbquests.quest.task.Task
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.server.level.ServerLevel

/** 邮件任务索引注册表与收信分发总路由，对外维护任务映射缓存并将目标解析与分配委托给专门子模块。 */
object DataManager {
    @JvmField val parcelReceiver: MutableMap<String, MutableSet<Long>> = mutableMapOf()
    val parcelTasks: MutableMap<Long, ParcelTask> = mutableMapOf()
    val itemTestFunc: MutableMap<Long, (ItemStack) -> Boolean> = mutableMapOf()

    @JvmField val redPacketReceiver: MutableMap<String, MutableSet<Long>> = mutableMapOf()
    val redPacketTasks: MutableMap<Long, RedPacketTask> = mutableMapOf()
    val redPacketItemTestFunc: MutableMap<Long, (ItemStack) -> Boolean> = mutableMapOf()

    @JvmField val postcardReceiver: MutableMap<String, MutableSet<Long>> = mutableMapOf()
    val postcardTasks: MutableMap<Long, PostcardTask> = mutableMapOf()
    val postcardItemTestFunc: MutableMap<Long, (ItemStack) -> Boolean> = mutableMapOf()

    @JvmField
    val rewardSenders: MutableSet<String> = mutableSetOf()

    @JvmField
    var targetsDirty: Boolean = true

    var questRevision: Long = 0
        private set
    private var nextRebuild = 0

    @JvmStatic
    fun invalidateTargets() {
        targetsDirty = true
        questRevision++
    }

    internal val choiceRewards = mutableListOf<ParcelChoiceReward>()
    internal val contactQuests = mutableListOf<Quest>()

    private val parcelStrategy = TaskMailAllocator.TaskStrategy(parcelReceiver, parcelTasks)
    private val redPacketStrategy = TaskMailAllocator.TaskStrategy(redPacketReceiver, redPacketTasks)
    private val postcardStrategy = TaskMailAllocator.TaskStrategy(postcardReceiver, postcardTasks)

    fun ensureTargetsFresh() {
        val file = ServerQuestFile.INSTANCE ?: return
        // FTB Quests 更新后收不到改动通知时，改为最多每 5 秒重建一次。
        if (!targetsDirty && (OptionalMixinPlugin.isActive("ServerQuestFileMixin") || file.server.tickCount < nextRebuild)) return
        nextRebuild = file.server.tickCount + 100
        rebuild(file)
    }

    /** 只有显式重载才重读 NPC 文件。写入进度和重建寄件索引不覆盖当前内存中的设置。 */
    fun init() {
        val file = ServerQuestFile.INSTANCE ?: return
        NpcConfigManager.reload()
        rebuild(file)
    }

    private fun rebuild(file: ServerQuestFile) {
        clearAllMaps()

        file.allChapters.forEach { chapter ->
            chapter.quests.forEach { quest ->
                if (quest.tasks.any { it is ContactTask } || quest.rewards.any { it is ParcelRewardBase }) {
                    contactQuests.add(quest)
                }
                quest.tasks.forEach { task ->
                    when (task) {
                        is ParcelTask -> registerTask(
                            task,
                            task.targetAddressee,
                            parcelReceiver,
                            parcelTasks,
                            itemTestFunc,
                            task::test
                        )
                        is RedPacketTask -> registerTask(
                            task,
                            task.targetAddressee,
                            redPacketReceiver,
                            redPacketTasks,
                            redPacketItemTestFunc,
                            task::test
                        )
                        is PostcardTask -> registerTask(
                            task,
                            task.targetAddressee,
                            postcardReceiver,
                            postcardTasks,
                            postcardItemTestFunc,
                            task::test
                        )
                    }
                }

                quest.rewards.forEach { reward ->
                    if (reward is ParcelChoiceReward) choiceRewards.add(reward)
                    if (reward is ParcelRewardBase) {
                        rewardSenders.add(reward.targetAddressee)
                    }
                }
            }
        }

        NpcConfigManager.syncWithQuests(
            parcelReceiver.keys,
            redPacketReceiver.keys,
            postcardReceiver.keys,
            rewardSenders
        )
        // 若此前中途返回，保持 targetsDirty 为 true，以便后续查询时继续尝试重建索引。
        questRevision++
        targetsDirty = false
    }

    internal fun clearWorld() {
        NpcConfigManager.clearPending()
        clearAllMaps()
        invalidateTargets()
        com.creeperyang.contactquests.machine.DispatchPlan.clear()
        com.creeperyang.contactquests.quest.QuestBranches.clear()
        com.creeperyang.contactquests.quest.QuestStateEvents.clear()
    }

    private fun clearAllMaps() {
        parcelReceiver.clear()
        parcelTasks.clear()
        itemTestFunc.clear()
        redPacketReceiver.clear()
        redPacketTasks.clear()
        redPacketItemTestFunc.clear()
        postcardReceiver.clear()
        postcardTasks.clear()
        postcardItemTestFunc.clear()
        rewardSenders.clear()
        contactQuests.clear()
        choiceRewards.clear()
    }

    fun getAvailableTargets(player: ServerPlayer): Map<String, Int> =
        NpcTargetResolver.getAvailableTargets(player)

    data class Targets(val visible: Map<String, Int>, val hidden: Map<String, Int>)

    // Visibility depends on live tags, team, conversation and individual reward claims.
    // Reuse one snapshot within an enquiry only.
    fun resolveTargets(player: ServerPlayer): Targets {
        val visible = getAvailableTargets(player)
        return Targets(visible, NpcTargetResolver.getHiddenTargets(player, visible))
    }

    fun isChoiceAddress(name: String): Boolean = NpcTargetResolver.isChoiceAddress(name)

    fun receiveChoiceCard(player: ServerPlayer, card: ItemStack, address: String): ItemStack =
        NpcTargetResolver.receiveChoiceCard(player, card, address)

    fun getHiddenTargets(player: ServerPlayer): Map<String, Int> =
        NpcTargetResolver.getHiddenTargets(player)

    fun acceptsNpcMail(player: ServerPlayer, name: String): Boolean =
        NpcTargetResolver.acceptsNpcMail(player, name)


    /** 不分大小写找到这个 NPC，返回它真正的名字；没有这个 NPC 时返回 null。 */
    internal fun findNpc(level: ServerLevel, input: String): String? {
        if (input.isBlank()) return null
        for (name in listOf(input, input.trim())) if (NpcTargetResolver.isNpc(level, name)) return name
        return sequenceOf(parcelReceiver.keys, redPacketReceiver.keys, postcardReceiver.keys, rewardSenders,
            KubeJSNpcSavedData.get(level).getAllNpcs().keys, NpcLlmConfig.names()).flatten().firstOrNull { it.equals(input.trim(), true) }
    }

    private fun strategyOf(mail: ItemStack): TaskMailAllocator.TaskStrategy<out ContactTask> = when (mail.item) {
        is PostcardItem -> postcardStrategy
        is RedPacketItem -> redPacketStrategy
        else -> parcelStrategy
    }

    /** 试算 [items] 里哪些是 [recipient] 现在需要的。[mail] 只用来区分包裹、红包和明信片。 */
    internal fun demand(sender: MailSender, data: TeamData, mail: ItemStack, items: List<ItemStack>, recipient: String) =
        TaskMailAllocator.demand(sender, data, items, recipient, strategyOf(mail))

    /** 把一封邮件里的 [items] 记到任务上，返回没有用上的。 */
    internal fun allocate(sender: MailSender, data: TeamData, mail: ItemStack, items: List<ItemStack>, recipient: String): List<ItemStack> =
        TaskMailAllocator.allocate(sender, data, items, mail, recipient, strategyOf(mail))

    /** [recipient] 现在还缺东西的第一个包裹任务。 */
    internal fun openParcelTask(data: TeamData, recipient: String): ParcelTask? = parcelReceiver[recipient].orEmpty()
        .mapNotNull(parcelTasks::get).firstOrNull { TaskMailAllocator.isOpen(it, data) && TaskMailAllocator.missing(it, data) > 0 }

    fun matchParcelTaskItem(
        player: ServerPlayer,
        parcelStack: ItemStack,
        recipientName: String
    ): Boolean {
        ensureTargetsFresh()
        val allItems = ContactMailNbt.readContents(parcelStack)
        if (allItems.isEmpty()) return false
        val teamData = NpcTargetResolver.getTeamData(player)
        val remainder = if (teamData != null) {
            TaskMailAllocator.allocateTasks(player, teamData, allItems, parcelStack, recipientName, parcelStrategy)
        } else {
            allItems
        }
        val consumed = remainder.sumOf { it.count.toLong() } < allItems.sumOf { it.count.toLong() }
        val delay = TaskMailAllocator.calculateEffectiveSendTime(player.serverLevel(), recipientName, parcelStack)
        if (NpcLlmConfig.npc(recipientName) != null) {
            TaskMailAllocator.dispatchToLlmNpc(
                player,
                recipientName,
                delay,
                allItems,
                remainder,
                isPostcard = false,
                isRedPacket = false
            )
            return true
        }
        val received = TaskMailAllocator.receiveRemainder(
            player,
            recipientName,
            remainder,
            delay,
            isPostcard = false,
            isRedPacket = false
        )
        return consumed || received
    }

    fun matchRedPacketTaskItem(player: ServerPlayer, redPacket: ItemStack, recipientName: String): Boolean {
        ensureTargetsFresh()
        val teamData = NpcTargetResolver.getTeamData(player)
        val remainder = if (teamData != null) {
            TaskMailAllocator.allocateTasks(
                player,
                teamData,
                listOf(redPacket),
                redPacket,
                recipientName,
                redPacketStrategy
            )
        } else {
            listOf(redPacket.copy())
        }
        val consumed = remainder.isEmpty() || !ItemStack.matches(redPacket, remainder.first())
        val delay = TaskMailAllocator.calculateEffectiveSendTime(player.serverLevel(), recipientName, redPacket)
        if (NpcLlmConfig.npc(recipientName) != null) {
            TaskMailAllocator.dispatchToLlmNpc(
                player,
                recipientName,
                delay,
                listOf(redPacket.copy()),
                remainder,
                isPostcard = false,
                isRedPacket = true
            )
            return true
        }
        val received = TaskMailAllocator.receiveRemainder(
            player,
            recipientName,
            remainder,
            delay,
            isPostcard = false,
            isRedPacket = true
        )
        return consumed || received
    }

    fun matchPostcardTaskItem(player: ServerPlayer, postcard: ItemStack, recipientName: String): Boolean {
        ensureTargetsFresh()
        val teamData = NpcTargetResolver.getTeamData(player)
        val remainder = if (teamData != null) {
            TaskMailAllocator.allocateTasks(
                player,
                teamData,
                listOf(postcard),
                postcard,
                recipientName,
                postcardStrategy
            )
        } else {
            listOf(postcard.copy())
        }
        val consumed = remainder.sumOf { it.count } < postcard.count
        val delay = TaskMailAllocator.calculateEffectiveSendTime(player.serverLevel(), recipientName, postcard)
        if (NpcLlmConfig.npc(recipientName) != null) {
            TaskMailAllocator.dispatchToLlmNpc(
                player,
                recipientName,
                delay,
                listOf(postcard.copy()),
                remainder,
                isPostcard = true,
                isRedPacket = false
            )
            return true
        }
        val received = TaskMailAllocator.receiveRemainder(
            player,
            recipientName,
            remainder,
            delay,
            isPostcard = true,
            isRedPacket = false
        )
        return consumed || received
    }

    fun processParcelDelivery(player: ServerPlayer, items: List<ItemStack>, recipient: String) =
        TaskMailAllocator.dispatchRemainder(player, recipient, items, false)

    fun processRedPacketDelivery(player: ServerPlayer, item: ItemStack, recipient: String) =
        TaskMailAllocator.dispatchRemainder(player, recipient, listOf(item), false)

    fun processPostcardDelivery(player: ServerPlayer, item: ItemStack, recipient: String) =
        TaskMailAllocator.dispatchRemainder(player, recipient, listOf(item), true)

    private fun <T : Task> registerTask(
        task: T,
        target: String,
        receiverMap: MutableMap<String, MutableSet<Long>>,
        taskMap: MutableMap<Long, T>,
        testMap: MutableMap<Long, (ItemStack) -> Boolean>,
        testFunc: (ItemStack) -> Boolean
    ) {
        receiverMap.computeIfAbsent(target) { mutableSetOf() }.add(task.id)
        taskMap[task.id] = task
        testMap[task.id] = testFunc
    }

}
