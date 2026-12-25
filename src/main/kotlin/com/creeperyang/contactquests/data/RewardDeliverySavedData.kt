package com.creeperyang.contactquests.data

import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.mailbox.MailArrivals
import com.flechazo.contact.common.handler.MailboxManager
import com.flechazo.contact.platform.PlatformHelper
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.saveddata.SavedData
import java.util.*
import net.minecraftforge.server.ServerLifecycleHooks

class RewardDeliverySavedData : SavedData() {

    data class PendingReward(
        val playerUUID: UUID,
        val parcelStack: ItemStack,
        var ticksLeft: Int,
        val sender: String,
        val teamId: UUID?,
        val preserveSender: Boolean = false,
        var state: MailState = MailState.TRANSIT
    )

    private val queue = DeliveryQueue<PendingReward>({ it.teamId }) { it.playerUUID }

    internal fun active(player: UUID, team: UUID?) = queue.records(player, team) {
        MailRecord(MailKind.REWARD, it.mail.state, it.mail.sender, ticks = queue.remaining(it))
    }

    internal fun has(player: UUID, team: UUID?, state: MailState) = queue.forPlayer(player, team).any { it.mail.state == state }

    internal fun pending() = queue.pending()

    private fun enqueue(p: PendingReward) = queue.add(p, p.ticksLeft)
    private val migratedDimensions = HashSet<String>()

    @JvmOverloads
    fun addPendingReward(playerUUID: UUID, parcel: ItemStack, delay: Int, sender: String,
                         teamId: UUID? = FTBTeamsAPI.api().manager.getTeamForPlayerID(playerUUID).orElse(null)?.id,
                         preserveSender: Boolean = false) {
        if (parcel.isEmpty) return
        enqueue(PendingReward(playerUUID, parcel.copy(), delay.coerceAtLeast(0), sender, teamId, preserveSender))
        setDirty()
    }

    fun tick(level: ServerLevel) {
        if (level !== level.server.overworld()) return
        val notified = mutableSetOf<Pair<UUID, MailState>>()
        if (queue.tick { ticket ->
            val entry = ticket.mail
            // 原队伍已解散：改投收件人当前的队伍，否则这份奖励永远送不出去。
            val replacement = DisbandedTeams.replacement(entry.teamId, entry.playerUUID)
            val result = if (replacement == null) {
                ContactCompat.call(ContactCompat.Feature.DELIVERY, entry.state) { tryDeliver(level, entry) }
            } else {
                enqueue(entry.copy(ticksLeft = 0, teamId = replacement.id, state = MailState.TRANSIT))
                null
            }
            if (result == null) {
                null
            } else if (result == MailState.DELIVERED) {
                MailHistorySavedData.get(level).record(entry.playerUUID, entry.teamId,
                    MailRecord(MailKind.REWARD, result, entry.sender, time = level.gameTime))
                null
            } else {
                if (result != entry.state && notified.add(entry.playerUUID to result)) {
                    val player = level.server.playerList.getPlayer(entry.playerUUID)
                    if (player != null && (entry.teamId == null ||
                            FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null)?.id == entry.teamId)) {
                        player.sendSystemMessage(Component.translatable("contactquests.mail.notice." + result.name.lowercase())
                            .withStyle(ChatFormatting.GOLD))
                    }
                }
                entry.state = result
                ContactConfig.retryInterval.get()
            }
        }) setDirty()
    }

    private fun tryDeliver(level: ServerLevel, entry: PendingReward): MailState {
        val teamManager = FTBTeamsAPI.api().manager
        val team = if (entry.teamId != null) teamManager.getTeamByID(entry.teamId).orElse(null)
            else teamManager.getTeamForPlayerID(entry.playerUUID).orElse(null)
        if (team == null || !team.isValid) return MailState.WAITING_TEAM

        val pos = PlatformHelper.getMailboxPos(team.id) ?: return MailState.UNBOUND
        if (PlatformHelper.isMailboxFull(team.id)) return MailState.FULL
        val toSend = entry.parcelStack.copy()
        if (!entry.preserveSender) toSend.orCreateTag.putString("Sender", entry.sender)
        if (!PlatformHelper.addMailboxContents(team.id, toSend)) return MailState.FULL

        val mailboxLevel = level.server.getLevel(pos.dimension())
        if (mailboxLevel != null && mailboxLevel.hasChunkAt(pos.pos())) {
            MailboxManager.updateState(mailboxLevel, pos.pos())
        }
        MailArrivals.add(level.server, team.id, entry.sender)
        return MailState.DELIVERED
    }

    /** 自动保存排在本 tick 打包奖励之前。这时领奖记录已经要写盘，刚领取的奖励必须一起写。 */
    override fun isDirty() = super.isDirty() || RewardDistributionManager.hasUnsent

    override fun save(tag: CompoundTag): CompoundTag {
        if (RewardDistributionManager.hasUnsent) ServerLifecycleHooks.getCurrentServer()?.overworld()
            ?.takeIf { get(it) === this }?.let(RewardDistributionManager::flush)
        val list = ListTag()
        for (ticket in queue.all()) {
            val p = ticket.mail
            val pTag = CompoundTag()
            pTag.putUUID("uuid", p.playerUUID)
            pTag.put("parcel", p.parcelStack.save(CompoundTag()))
            pTag.putInt("ticks", queue.remaining(ticket))
            pTag.putString("state", p.state.name)
            pTag.putString("sender", p.sender)
            if (p.preserveSender) pTag.putBoolean("preserve_sender", true)
            if (p.teamId != null) pTag.putUUID("team", p.teamId)
            list.add(pTag)
        }
        tag.put("PendingRewards", list)
        tag.put("MigratedDimensions", ListTag().apply {
            migratedDimensions.sorted().forEach { add(net.minecraft.nbt.StringTag.valueOf(it)) }
        })
        return tag
    }

    companion object {
        fun get(level: ServerLevel): RewardDeliverySavedData {
            val overworld = level.server.overworld()
            val global = overworld.dataStorage.computeIfAbsent(
                ::load,
                ::RewardDeliverySavedData,
                "contactquests_pending_rewards"
            )
            if (level !== overworld) {
                val dimension = level.dimension().location().toString()
                if (dimension !in global.migratedDimensions) {
                    val legacy = level.dataStorage.get(::load, "contactquests_pending_rewards")
                    if (legacy != null && legacy !== global) {
                        legacy.queue.all().forEach { ticket ->
                            val old = ticket.mail
                            global.enqueue(old.copy(parcelStack = old.parcelStack.copy(), ticksLeft = legacy.queue.remaining(ticket)))
                        }
                    }
                    // 保留旧分维度数据文件以便异常恢复；已迁移维度标记可防止重启后重复导入。
                    global.migratedDimensions.add(dimension)
                    global.setDirty()
                }
            }
            return global
        }

        private fun load(tag: CompoundTag): RewardDeliverySavedData {
            val data = RewardDeliverySavedData()
            tag.getList("MigratedDimensions", Tag.TAG_STRING.toInt()).forEach {
                data.migratedDimensions.add(it.asString)
            }
            tag.getList("PendingRewards", Tag.TAG_COMPOUND.toInt()).forEachRecord("contactquests_pending_rewards") { pTag ->
                val stack = ItemStack.of(pTag.getCompound("parcel"))
                if (!stack.isEmpty) {
                    data.enqueue(
                        PendingReward(
                            pTag.getUUID("uuid"),
                            stack,
                            pTag.getInt("ticks"),
                            pTag.getString("sender"),
                            if (pTag.hasUUID("team")) pTag.getUUID("team") else null,
                            pTag.getBoolean("preserve_sender"),
                            MailState.entries.find { it.name == pTag.getString("state") } ?: MailState.TRANSIT
                        )
                    )
                }
            }
            return data
        }
    }
}
