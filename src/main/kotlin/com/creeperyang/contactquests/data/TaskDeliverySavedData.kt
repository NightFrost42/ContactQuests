package com.creeperyang.contactquests.data

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.quest.task.ParcelTask
import com.creeperyang.contactquests.quest.task.RedPacketTask
import com.creeperyang.contactquests.quest.task.ContactTask
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.util.datafix.DataFixTypes
import net.minecraft.world.level.saveddata.SavedData
import java.util.*
import java.math.BigInteger
import com.creeperyang.contactquests.network.TaskTransitMessage
import net.neoforged.neoforge.network.PacketDistributor

class TaskDeliverySavedData : SavedData() {
    data class PendingParcel(
        val playerUUID: UUID,
        val taskId: Long,
        var ticksLeft: Int,
        val target: String,
        val amount: Long,
        val teamId: UUID?,
        val item: String = "",
        var blocked: Boolean = false,
        /** 自动寄出的邮件，送达时不提示。 */
        val quiet: Boolean = false
    )

    private val queue = DeliveryQueue<PendingParcel>({ it.teamId }) { it.playerUUID }
    private class Bucket {
        var amount = BigInteger.ZERO
        val deadlines = TreeMap<Long, Int>()
    }
    private val index = hashMapOf<UUID, MutableMap<Long, Bucket>>()
    private val changes = hashMapOf<UUID, MutableSet<Long>>()
    private val viewers = WeakHashMap<ServerPlayer, UUID>()

    private fun update(ticket: DeliveryQueue.Ticket<PendingParcel>, add: Boolean) {
        val p = ticket.mail
        val team = p.teamId ?: return
        val tasks = index.getOrPut(team) { mutableMapOf() }
        val bucket = tasks.getOrPut(p.taskId) { Bucket() }
        val sign = if (add) 1 else -1
        // Exact accumulator lets a saturated Long total recover correctly on dequeue.
        bucket.amount += BigInteger.valueOf(if (add) p.amount else -p.amount)
        val count = (bucket.deadlines[ticket.due] ?: 0) + sign
        if (count == 0) bucket.deadlines.remove(ticket.due) else bucket.deadlines[ticket.due] = count
        if (bucket.deadlines.isEmpty()) tasks.remove(p.taskId)
        if (tasks.isEmpty()) index.remove(team)
        changes.getOrPut(team) { mutableSetOf() }.add(p.taskId)
    }

    private fun enqueue(p: PendingParcel) = update(queue.add(p, p.ticksLeft), true)

    @JvmOverloads
    fun addParcel(player: ServerPlayer, taskId: Long, duration: Int, target: String, amount: Long, teamId: UUID,
                  item: String = "") = addParcel(player.uuid, taskId, duration, target, amount, teamId, item, false)

    fun addParcel(sender: UUID, taskId: Long, duration: Int, target: String, amount: Long, teamId: UUID, item: String, quiet: Boolean) {
        require(amount > 0) { "A task delivery must contain a positive submitted amount" }
        enqueue(PendingParcel(sender, taskId, duration, target, amount, teamId, item, quiet = quiet))
        setDirty()
    }

    /** 每份未送达的寄件，以及还要多少 tick。 */
    internal fun pending() = queue.pending()

    fun getPendingAmount(teamId: UUID, taskId: Long): Long =
        index[teamId]?.get(taskId)?.amount?.min(MAX_AMOUNT)?.toLong() ?: 0L

    fun nextDelivery(teamId: UUID, taskId: Long): Int =
        index[teamId]?.get(taskId)?.deadlines?.firstKey()?.let { queue.until(it) } ?: 0

    internal fun active(player: UUID, team: UUID?) = queue.records(player, team) {
        val p = it.mail
        MailRecord(MailKind.TASK, if (p.blocked) MailState.LOCKED else MailState.TRANSIT,
            p.target, p.amount, queue.remaining(it), item = p.item)
    }

    fun sync(level: ServerLevel) {
        for (player in level.server.playerList.players) {
            val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null)?.id ?: NO_TEAM
            val reset = viewers.put(player, team) != team
            val ids = if (reset) index[team]?.keys.orEmpty() else changes[team] ?: continue
            if (ids.isEmpty()) {
                if (reset) PacketDistributor.sendToPlayer(player, TaskTransitMessage(team, true, emptyList()))
                continue
            }
            ids.asSequence().chunked(512).forEachIndexed { page, keys ->
                val rows = keys.map { TaskTransitMessage.Row(it, getPendingAmount(team, it), nextDelivery(team, it)) }
                PacketDistributor.sendToPlayer(player, TaskTransitMessage(team, reset && page == 0, rows))
            }
        }
        changes.clear()
    }

    fun tick(level: ServerLevel) {
        val notifiedThisTick = mutableSetOf<Pair<UUID, String>>()
        if (queue.tick { ticket ->
            val parcel = ticket.mail
            val result = completeDelivery(level, parcel, notifiedThisTick)
            update(ticket, false)
            if (result != null) {
                val team = DisbandedTeams.replacement(parcel.teamId, parcel.playerUUID)?.id ?: parcel.teamId
                MailHistorySavedData.get(level).record(parcel.playerUUID, team,
                    MailRecord(MailKind.TASK, result, parcel.target, parcel.amount, time = level.gameTime, item = parcel.item))
                null
            } else {
                parcel.blocked = true
                ticket.due = queue.deadline(200)
                update(ticket, true)
                200
            }
        }) setDirty()
    }

    private fun completeDelivery(
        level: ServerLevel,
        parcel: PendingParcel,
        notifiedTargets: MutableSet<Pair<UUID, String>>
    ): MailState? {
        val teamManager = FTBTeamsAPI.api().manager

        val team = if (parcel.teamId != null) {
            teamManager.getTeamByID(parcel.teamId).orElse(null)
        } else {
            teamManager.getTeamForPlayerID(parcel.playerUUID).orElse(null)
        }

        if (team == null) {
            // 队伍连同任务进度一起解散后，这份进度已无处可记；继续保留只会永远重试。
            if (DisbandedTeams.replacement(parcel.teamId, parcel.playerUUID) != null) {
                ContactQuests.warn("Dropping a task delivery for %s: team %s was disbanded", parcel.target, parcel.teamId)
                return MailState.CANCELLED
            }
            if (!parcel.blocked) ContactQuests.warn("未找到玩家UUID的队伍：${parcel.playerUUID}")
            return null
        }
        val questFile = ServerQuestFile.INSTANCE
        if (questFile == null) {
            if (!parcel.blocked) ContactQuests.warn("ServerQuestFile 还没加载。")
            return null
        }
        val teamData = questFile.getNullableTeamData(team.id)
        if (teamData == null) {
            if (!parcel.blocked) ContactQuests.warn("任务 Team未找到团队数据：${team.id}")
            return null
        }

        if (teamData.isLocked) return null

        val task = questFile.getTask(parcel.taskId)

        if (task !is ContactTask) {
            ContactQuests.warn("任务已从文件中删除或 ID 已变更 (Task ID: ${parcel.taskId})")
            return MailState.REMOVED
        }

        val countToSubmit = parcel.amount.coerceAtMost(task.getAmountNeeded(teamData))
        if (countToSubmit > 0) {
            // 整队共享的奖励要有一名在线队员才能自动寄出。都不在线时，下次有人登录再寄。
            val online = teamData.onlineMembers
            val member = online.firstOrNull { it.uuid == parcel.playerUUID } ?: online.firstOrNull()
            if (member == null) teamData.addProgress(task, countToSubmit)
            else questFile.withPlayerContext(member) { teamData.addProgress(task, countToSubmit) }
        }

        val player = level.server.playerList.getPlayer(parcel.playerUUID)

        if (player != null && !parcel.quiet) {
            val notificationKey = Pair(parcel.playerUUID, parcel.target)

            if (!notifiedTargets.contains(notificationKey)) {
                val addresseeName = if (task is ParcelTask) task.targetAddressee else if (task is RedPacketTask) task.targetAddressee else parcel.target

                player.sendSystemMessage(
                    net.minecraft.network.chat.Component.translatable("contactquests.message.mail_delivered", addresseeName)
                        .withStyle(net.minecraft.ChatFormatting.GREEN)
                )

                notifiedTargets.add(notificationKey)
            }
        }

        return MailState.DELIVERED
    }

    override fun save(tag: CompoundTag, provider: HolderLookup.Provider): CompoundTag {
        val list = ListTag()
        for (ticket in queue.all()) {
            val p = ticket.mail
            val pTag = CompoundTag()
            pTag.putUUID("uuid", p.playerUUID)
            pTag.putLong("taskId", p.taskId)
            pTag.putInt("ticks", queue.remaining(ticket))
            if (p.blocked) pTag.putBoolean("blocked", true)
            if (p.quiet) pTag.putBoolean("quiet", true)
            if (p.item.isNotEmpty()) pTag.putString("item", p.item)
            pTag.putString("target", p.target)
            pTag.putLong("amount", p.amount)
            if (p.teamId != null) pTag.putUUID("team", p.teamId)
            list.add(pTag)
        }
        tag.put("PendingParcels", list)
        tag.putInt("DeliveryVersion", 2)
        return tag
    }

    companion object {
        private val MAX_AMOUNT = BigInteger.valueOf(Long.MAX_VALUE)
        private val NO_TEAM = UUID(0, 0)

        operator fun get(level: ServerLevel): TaskDeliverySavedData {
            val storage = level.server.overworld().dataStorage
            return storage.computeIfAbsent(
                Factory(::TaskDeliverySavedData, ::load, DataFixTypes.LEVEL),
                "contactquests_deliveries"
            )
        }

        fun load(tag: CompoundTag, provider: HolderLookup.Provider): TaskDeliverySavedData {
            val data = TaskDeliverySavedData()
            tag.getList("PendingParcels", Tag.TAG_COMPOUND.toInt()).forEachRecord("contactquests_deliveries") { pTag ->
                // 旧存档未记录单包裹实际提交数量；按 1 个保守记账，防止错误放大为 task.count 导致刷进度。
                val amount = if (pTag.contains("amount", Tag.TAG_ANY_NUMERIC.toInt())) pTag.getLong("amount") else 1L
                if (amount <= 0 || !pTag.hasUUID("uuid")) {
                    ContactQuests.warn("Skipping an invalid pending task delivery")
                    return@forEachRecord
                }
                if (!pTag.contains("amount")) {
                    ContactQuests.warn("Legacy task delivery ${pTag.getLong("taskId")} has no quantity; crediting one unit")
                }
                data.enqueue(PendingParcel(
                    pTag.getUUID("uuid"),
                    pTag.getLong("taskId"),
                    pTag.getInt("ticks"),
                    pTag.getString("target"),
                    amount,
                    if (pTag.hasUUID("team")) pTag.getUUID("team") else null,
                    pTag.getString("item"), pTag.getBoolean("blocked"), pTag.getBoolean("quiet")
                ))
            }
            return data
        }
    }
}
