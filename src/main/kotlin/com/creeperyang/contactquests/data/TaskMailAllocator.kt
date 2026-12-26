package com.creeperyang.contactquests.data

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.compat.kubejs.ContactKubeJSPlugin
import com.creeperyang.contactquests.compat.kubejs.KubeJSMailQueueSavedData
import com.creeperyang.contactquests.compat.kubejs.KubeJSNpcSavedData
import com.creeperyang.contactquests.compat.kubejs.MailReceivedEventJS
import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.config.NpcConfigManager
import com.creeperyang.contactquests.llm.NpcLlmConfig
import com.creeperyang.contactquests.llm.NpcLlmService
import com.creeperyang.contactquests.order.OrderMarks
import com.creeperyang.contactquests.order.OrderReceipts
import com.creeperyang.contactquests.quest.task.ContactTask
import com.creeperyang.contactquests.quest.task.PostcardTask
import com.creeperyang.contactquests.quest.task.RedPacketTask
import com.flechazo.contact.common.item.ParcelItem
import com.flechazo.contact.common.item.PostcardItem
import com.flechazo.contact.common.item.RedPacketItem
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbquests.quest.TeamData
import net.minecraft.core.component.DataComponents
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemContainerContents
import net.neoforged.fml.ModList
import java.math.BigInteger
import java.util.UUID
import java.util.stream.Collectors
import kotlin.math.min
import net.minecraft.world.entity.player.Player

/** 寄件人。[player] 为 null 时不在线，物品照样记给队伍；[quiet] 的邮件送达时不单独提示。 */
internal class MailSender(val level: ServerLevel, val id: UUID, val player: ServerPlayer?, val quiet: Boolean = false) {
    constructor(player: ServerPlayer) : this(player.serverLevel(), player.uuid, player)
}

/** 负责将玩家寄出的邮件物品在多个匹配任务之间按完成度比例分配，并将剩余物转交后续延迟队列或暂存回信管线。 */
internal object TaskMailAllocator {
    data class TaskStrategy<T : ContactTask>(
        val receiverMap: Map<String, MutableSet<Long>>,
        val taskMap: Map<Long, T>
    )

    private data class Candidate<T : ContactTask>(val task: T, val amount: Long, val indices: List<Int>)

    /** 试算的结果。[counts] 是每份物品各有多少用得上，[left] 是分到物品的任务各自还差多少。 */
    class Demand(val counts: List<Int>, val left: Map<Long, Long>) {
        val wanted get() = left.isNotEmpty()
        val completes get() = left.values.any { it == 0L }
    }

    fun <T : ContactTask> allocateTasks(
        player: ServerPlayer,
        teamData: TeamData,
        initialStacks: List<ItemStack>,
        contextStack: ItemStack,
        recipientName: String,
        strategy: TaskStrategy<T>
    ): List<ItemStack> = allocate(MailSender(player), teamData, initialStacks, contextStack, recipientName, strategy)

    fun <T : ContactTask> allocate(
        sender: MailSender,
        teamData: TeamData,
        initialStacks: List<ItemStack>,
        contextStack: ItemStack,
        recipientName: String,
        strategy: TaskStrategy<T>
    ): List<ItemStack> {
        val sendTime = calculateEffectiveSendTime(sender.level, recipientName, contextStack)
        return distribute(sender, teamData, initialStacks, recipientName, strategy) { task, stack ->
            executeDelivery(sender, teamData, task, stack, sendTime, recipientName)
        }.filter { !it.isEmpty }
    }

    /** 按同样的规则试算一遍，不寄出，也不改动 [stacks]。 */
    fun <T : ContactTask> demand(
        sender: MailSender, teamData: TeamData, stacks: List<ItemStack>, recipientName: String, strategy: TaskStrategy<T>
    ): Demand {
        val left = linkedMapOf<Long, Long>()
        val rest = distribute(sender, teamData, stacks, recipientName, strategy) { task, stack ->
            val missing = left[task.id] ?: missing(task, teamData)
            val taken = min(stack.count.toLong(), missing)
            if (taken > 0) left[task.id] = missing - taken
            taken
        }
        return Demand(stacks.indices.map { stacks[it].count - rest[it].count }, left)
    }

    /** 不经过挑选，直接寄给 [task]。[mail] 只用来决定运送时间，返回实际收下的数量。 */
    fun deliver(sender: MailSender, teamData: TeamData, task: ContactTask, stack: ItemStack, mail: ItemStack): Long =
        executeDelivery(sender, teamData, task, stack, calculateEffectiveSendTime(sender.level, task.targetAddressee, mail), task.targetAddressee)

    /** 任务还缺多少，已经在路上的不算。 */
    fun missing(task: ContactTask, teamData: TeamData): Long {
        val queue = TaskDeliverySavedData[(teamData.file as ServerQuestFile).server.overworld()]
        return (task.getAmountNeeded(teamData) - queue.getPendingAmount(teamData.teamId, task.id)).coerceAtLeast(0L)
    }

    /** 队伍现在能不能给这个任务寄东西。已截止的订单只等在途的邮件，不再收新的。 */
    fun isOpen(task: ContactTask, teamData: TeamData) =
        !teamData.isLocked && teamData.canStartTasks(task.quest) && !teamData.isCompleted(task) && !OrderMarks.closed(task.quest)

    /** [deliver] 返回实际收下的数量。结果与 [initialStacks] 一一对应，用完的变成空。 */
    private fun <T : ContactTask> distribute(
        sender: MailSender,
        teamData: TeamData,
        initialStacks: List<ItemStack>,
        recipientName: String,
        strategy: TaskStrategy<T>,
        deliver: (T, ItemStack) -> Long
    ): List<ItemStack> {
        val remaining = initialStacks.map { it.copy() }.toMutableList()
        val taskIds = strategy.receiverMap[recipientName]?.toMutableSet() ?: return remaining
        while (taskIds.isNotEmpty()) {
            val candidates = taskIds.mapNotNull { id ->
                val task = strategy.taskMap[id] ?: return@mapNotNull null
                if (!isOpen(task, teamData)) return@mapNotNull null
                val indices = remaining.indices.filter { matches(task, sender.player, teamData, remaining[it]) }
                val available = indices.sumOf { index -> progressStack(task, remaining[index]).count.toLong() }
                val amount = min(available, missing(task, teamData))
                if (amount > 0) Candidate(task, amount, indices) else null
            }
            // 使用精确分数交叉相乘进行比较，避免任务需求上限接近 Long.MAX_VALUE 时发生浮点精度丢失或溢出。
            val selected = candidates.maxWithOrNull { a, b ->
                val left = BigInteger.valueOf(a.amount).multiply(BigInteger.valueOf(b.task.count))
                val right = BigInteger.valueOf(b.amount).multiply(BigInteger.valueOf(a.task.count))
                val comparison = left.compareTo(right)
                if (comparison != 0) comparison else java.lang.Long.compareUnsigned(b.task.id, a.task.id)
            } ?: break
            taskIds.remove(selected.task.id)
            for (index in selected.indices) {
                val stack = remaining[index]
                val contents = if (selected.task is RedPacketTask) {
                    stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
                        .stream().map { it.copy() }.collect(Collectors.toList())
                } else null
                val submittedStack = contents?.firstOrNull { !it.isEmpty } ?: if (contents == null) stack else ItemStack.EMPTY
                val submitted = deliver(selected.task, submittedStack)
                submittedStack.shrink(submitted.toInt())
                if (contents != null && submitted > 0) {
                    remaining[index] = if (contents.all { it.isEmpty }) ItemStack.EMPTY else stack.copy().also {
                        it.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(contents))
                    }
                }
            }
        }
        return remaining
    }

    /** 自动寄件多出来的物品，按玩家寄错东西处理。寄件人不在线时先存着，等其上线再处理。 */
    fun receiveSurplus(sender: MailSender, teamId: UUID, recipient: String, items: List<ItemStack>, delay: Int, mail: ItemStack) {
        val player = sender.player
        val isPostcard = mail.item is PostcardItem
        val isRedPacket = mail.item is RedPacketItem
        if (player != null) receiveRemainder(player, recipient, items, delay, isPostcard, isRedPacket)
        else KubeJSMailQueueSavedData.get(sender.level).addMail(sender.id, teamId, recipient, items, delay, isPostcard, isRedPacket)
    }

    fun dispatchToLlmNpc(
        player: ServerPlayer,
        recipientName: String,
        delay: Int,
        originalItems: List<ItemStack>,
        remainder: List<ItemStack>,
        isPostcard: Boolean,
        isRedPacket: Boolean
    ) {
        if (delay > 0) {
            KubeJSMailQueueSavedData.get(player.serverLevel()).addMail(
                player, recipientName, remainder, delay, isPostcard, isRedPacket, originalItems
            )
        } else {
            NpcLlmService.receiveAfterTasks(player, recipientName, originalItems, remainder)
            recordNpc(player, recipientName)
        }
    }

    fun receiveRemainder(
        player: ServerPlayer,
        recipient: String,
        items: List<ItemStack>,
        delay: Int,
        isPostcard: Boolean,
        isRedPacket: Boolean
    ): Boolean {
        if (items.isEmpty()) return false
        val afterChoice = ChoiceRewardSavedData.get(player.serverLevel()).receive(player, recipient, items, delay)
        if (afterChoice.isEmpty()) return true
        if (NpcLlmConfig.npc(recipient) != null) {
            if (delay > 0) {
                KubeJSMailQueueSavedData.get(player.serverLevel()).addMail(
                    player, recipient, afterChoice.map { it.copy() }, delay, isPostcard, isRedPacket
                )
            } else {
                NpcLlmService.receive(player, recipient, afterChoice)
                recordNpc(player, recipient)
            }
            return true
        }
        if (delay > 0 && KubeJSNpcSavedData.get(player.serverLevel()).getNpcData(recipient) != null) {
            KubeJSMailQueueSavedData.get(player.serverLevel()).addMail(
                player, recipient, afterChoice.map { it.copy() }, delay, isPostcard, isRedPacket
            )
        } else {
            dispatchRemainder(player, recipient, afterChoice, isPostcard)
            recordNpc(player, recipient)
        }
        return true
    }

    private fun recordNpc(player: ServerPlayer, name: String) {
        val level = player.server.overworld()
        val team = dev.ftb.mods.ftbteams.api.FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null)?.id
        MailHistorySavedData.get(level).record(player.uuid, team,
            MailRecord(MailKind.NPC, MailState.DELIVERED, name, time = level.gameTime))
    }

    fun dispatchRemainder(player: ServerPlayer, recipient: String, items: List<ItemStack>, isPostcard: Boolean) {
        val remaining = items.filter { !it.isEmpty }
        if (remaining.isEmpty()) return
        if (NpcLlmConfig.npc(recipient) != null) {
            NpcLlmService.receive(player, recipient, remaining)
            return
        }
        if (ModList.get().isLoaded("kubejs")) {
            val event = MailReceivedEventJS(player, recipient, remaining.map { it.copy() }, isPostcard)
            ContactKubeJSPlugin.MAIL_RECEIVED.post(event)
            if (event.isIntercepted()) return
        }
        CollectionSavedData.get(player.server.overworld()).addItems(player, recipient, remaining)
    }

    fun calculateEffectiveSendTime(level: ServerLevel, recipientName: String, contextStack: ItemStack): Int {
        if (!ContactConfig.enableDeliveryTime.get()) return 0

        val configTime = NpcConfigManager.getDeliveryTime(recipientName, level)
        if (configTime <= 0) return 0

        val item = contextStack.item
        if (item is ParcelItem && item.isEnderType) {
            ContactQuests.debug("检测到末影包裹！$recipientName 即时送达。")
            return 0
        } else if (item is PostcardItem && item.isEnderType) {
            ContactQuests.debug("检测到末影明信片！$recipientName 即时送达。")
            return 0
        }

        return configTime
    }

    fun progressStack(task: ContactTask, mail: ItemStack): ItemStack =
        if (task is RedPacketTask) mail.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
            .stream().filter { !it.isEmpty }.findFirst().orElse(ItemStack.EMPTY) else mail

    /** 判断一份物品是否符合任务要求；明信片正文和祝福语里的占位符按 [player] 与 [data] 替换，没有玩家时不匹配要求正文的任务。 */
    fun matches(task: ContactTask, player: Player?, data: TeamData, stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        if (task is PostcardTask && player != null) task.setContext(player, data)
        if (task is RedPacketTask && player != null) task.setContext(player, data)
        return try {
            task.test(stack)
        } finally {
            if (task is PostcardTask) task.clearContext()
            if (task is RedPacketTask) task.clearContext()
        }
    }

    private fun <T : ContactTask> executeDelivery(
        sender: MailSender,
        teamData: TeamData,
        task: T,
        stackToSubmit: ItemStack,
        sendTime: Int,
        recipientName: String
    ): Long {
        if (teamData.isLocked || stackToSubmit.isEmpty) return 0
        val overworld = sender.level.server.overworld()
        val amount = min(stackToSubmit.count.toLong(), missing(task, teamData))
        if (amount <= 0) return 0
        // 先记账再计进度：正好凑够时，完成任务会把这一笔一起勾掉。
        val receipt = OrderReceipts.record(sender.level.server, sender.id, teamData, task, recipientName, stackToSubmit.copyWithCount(amount.toInt()))

        if (sendTime > 0) {
            TaskDeliverySavedData[overworld].addParcel(
                sender.id, task.id, sendTime, recipientName, amount, teamData.teamId, stackToSubmit.descriptionId, sender.quiet
            )
            return amount
        }

        val before = teamData.getProgress(task)
        val submission = stackToSubmit.copy().also { it.count = amount.toInt() }
        // 上游已完成包含动态玩家/团队占位符上下文在内的物品匹配，此处跳过重复测试以避免二次求值。
        val submit = { task.insert(teamData, submission, false, needTest = false); Unit }
        try {
            if (sender.player != null) ServerQuestFile.INSTANCE.withPlayerContext(sender.player, submit) else submit()
        } catch (error: Exception) {
            // 自动寄件没有人在旁边处理错误：按任务实际增加的进度记账，其余物品照常退回。
            if (!sender.quiet) throw error
            ContactQuests.error("Could not finish an automatic mailing to %s", recipientName, error)
        }
        val credited = (teamData.getProgress(task) - before).coerceIn(0L, amount)
        if (receipt != null && credited < amount) OrderReceipts.get(sender.level.server).remove(receipt, stackToSubmit, (amount - credited).toInt())
        if (credited > 0) {
            MailHistorySavedData.get(overworld).record(sender.id, teamData.teamId,
                MailRecord(MailKind.TASK, MailState.DELIVERED, recipientName, credited, time = overworld.gameTime,
                    item = stackToSubmit.descriptionId))
        }
        return credited
    }
}
