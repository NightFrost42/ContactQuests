package com.creeperyang.contactquests.order

import com.creeperyang.contactquests.compat.ftb.FtbCompat
import com.creeperyang.contactquests.data.MailStacks
import com.creeperyang.contactquests.data.RewardDistributionManager
import com.creeperyang.contactquests.data.TaskDeliverySavedData
import com.creeperyang.contactquests.data.forEachRecord
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbquests.quest.TeamData
import dev.ftb.mods.ftbquests.quest.task.Task
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.ChatFormatting
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.LongArrayTag
import net.minecraft.nbt.NbtUtils
import net.minecraft.nbt.Tag
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.util.datafix.DataFixTypes
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.saveddata.SavedData
import java.util.UUID

/** 寄给轮换订单的原物。截止后没有凑够数量的，照着这里退回去；任务一完成就不用再记。 */
internal class OrderReceipts : SavedData() {
    class Receipt(
        /** 任务上的标记，每套订单只退自己的。 */
        val mark: String,
        val quest: Long,
        val sender: UUID,
        val npc: String,
        /** 进度算在哪些队伍上。寄出以后并入别的队伍时，那支队伍加在最后。 */
        val teams: MutableSet<UUID>,
        val tasks: MutableSet<Long> = linkedSetOf(),
        val items: MutableList<ItemStack> = mutableListOf()
    )

    val receipts = mutableListOf<Receipt>()

    private fun add(mark: String, task: Task, team: UUID, sender: UUID, npc: String, stack: ItemStack): Receipt {
        val receipt = receipts.firstOrNull { it.quest == task.quest.id && it.mark == mark && it.sender == sender && it.npc == npc && it.teams.singleOrNull() == team }
            ?: Receipt(mark, task.quest.id, sender, npc, linkedSetOf(team)).also(receipts::add)
        receipt.tasks += task.id
        MailStacks.merge(receipt.items, stack)
        setDirty()
        return receipt
    }

    /** 寄出后没有被收下的 [count] 个会当场还给玩家，这里不能再退一次。 */
    fun remove(receipt: Receipt, stack: ItemStack, count: Int) {
        var left = count
        receipt.items.removeIf {
            if (left > 0 && ItemStack.isSameItemSameComponents(it, stack)) {
                val taken = minOf(left, it.count)
                it.shrink(taken)
                left -= taken
            }
            it.isEmpty
        }
        if (receipt.items.isEmpty()) receipts.remove(receipt)
        setDirty()
    }

    /** 退回 [mark] 这套订单里已经不再收件、也没有邮件在路上的那些。[open] 是还在收件的任务。 */
    fun settle(server: MinecraftServer, mark: String, open: () -> Set<Long>) {
        val mine = receipts.filter { it.mark == mark }.ifEmpty { return }
        val collecting = open()
        val closed = mine.filter { it.quest !in collecting }.ifEmpty { return }
        val waiting = TaskDeliverySavedData[server.overworld()].pending().mapTo(hashSetOf()) { (mail) -> mail.teamId to mail.taskId }
        val back = closed.groupBy { it.quest }.values.flatMap { same ->
            // 同一个任务里还有别的寄件在路上时，也许正好凑够，一起等。
            val tasks = same.flatMapTo(hashSetOf()) { it.tasks }
            same.filter { receipt -> receipt.teams.none { team -> tasks.any { (team to it) in waiting } } }
        }.ifEmpty { return }
        receipts.removeAll(back.toSet())
        setDirty()

        val teams = FTBTeamsAPI.api().manager
        val senders = linkedMapOf<UUID, MutableSet<String>>()
        for (receipt in back) {
            // 寄件人换过队伍时，跟着进度走；都不在了的话，投递时会改投他现在的队伍。
            val team = teams.getTeamForPlayerID(receipt.sender).orElse(null)?.id?.takeIf { it in receipt.teams } ?: receipt.teams.last()
            receipt.items.forEach { RewardDistributionManager.distributeTo(receipt.sender, team, it, receipt.npc, false, true) }
            senders.getOrPut(team, ::linkedSetOf) += receipt.npc
        }
        RewardDistributionManager.flush(server.overworld())
        senders.forEach { (team, names) ->
            val message = Component.translatable("contactquests.order.returned", names.joinToString(", ")).withStyle(ChatFormatting.GOLD)
            teams.getTeamByID(team).orElse(null)?.onlineMembers?.forEach { it.sendSystemMessage(message) }
        }
    }

    override fun save(tag: CompoundTag, provider: HolderLookup.Provider): CompoundTag {
        tag.put("receipts", ListTag().apply { receipts.forEach { receipt -> add(CompoundTag().apply {
            putString("mark", receipt.mark)
            putLong("quest", receipt.quest)
            putUUID("sender", receipt.sender)
            putString("npc", receipt.npc)
            put("teams", ListTag().apply { receipt.teams.forEach { add(NbtUtils.createUUID(it)) } })
            put("tasks", LongArrayTag(receipt.tasks.toLongArray()))
            put("items", ListTag().apply { receipt.items.forEach { add(it.save(provider)) } })
        }) } })
        return tag
    }

    companion object {
        fun get(server: MinecraftServer): OrderReceipts =
            server.overworld().dataStorage.computeIfAbsent(Factory(::OrderReceipts, ::load, DataFixTypes.LEVEL), "contactquests_order_receipts")

        fun load(tag: CompoundTag, provider: HolderLookup.Provider): OrderReceipts {
            val data = OrderReceipts()
            tag.getList("receipts", Tag.TAG_COMPOUND.toInt()).forEachRecord("contactquests_order_receipts") { entry ->
                val teams = entry.getList("teams", Tag.TAG_INT_ARRAY.toInt()).mapTo(linkedSetOf()) { NbtUtils.loadUUID(it) }
                val receipt = Receipt(entry.getString("mark"), entry.getLong("quest"), entry.getUUID("sender"), entry.getString("npc"), teams)
                receipt.tasks += entry.getLongArray("tasks").toList()
                entry.getList("items", Tag.TAG_COMPOUND.toInt()).mapNotNullTo(receipt.items) { item ->
                    ItemStack.parseOptional(provider, item as CompoundTag).takeIf { !it.isEmpty }
                }
                if (teams.isNotEmpty() && receipt.items.isNotEmpty()) data.receipts += receipt
            }
            return data
        }

        /** 记下寄给 [task] 的 [stack]。不是轮换订单时返回 null。看不到任务何时完成的话不能记，否则做完了还会退一次。 */
        fun record(server: MinecraftServer, sender: UUID, team: TeamData, task: Task, npc: String, stack: ItemStack): Receipt? {
            val mark = task.quest.tags.firstOrNull(OrderBoard::isMark) ?: return null
            if (!FtbCompat.isAvailable(FtbCompat.Feature.QUEST_EVENTS)) return null
            return get(server).add(mark, task, team.teamId, sender, npc, stack)
        }

        /** 任务完成，寄来的东西都用掉了。 */
        @JvmStatic
        fun completed(team: TeamData, quest: Long) {
            val data = get(serverOf(team) ?: return)
            if (data.receipts.removeIf { it.quest == quest && team.teamId in it.teams }) data.setDirty()
        }

        /** [from] 的进度并进了 [to]，之后由 [to] 完成也算用掉。 */
        @JvmStatic
        fun merged(from: TeamData, to: TeamData) {
            val data = get(serverOf(to) ?: return)
            data.receipts.forEach { if (from.teamId in it.teams && it.teams.add(to.teamId)) data.setDirty() }
        }

        private fun serverOf(team: TeamData) = (team.file as? ServerQuestFile)?.server?.takeIf { it.isSameThread }
    }
}
