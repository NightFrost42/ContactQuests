package com.creeperyang.contactquests.mailbox

import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.data.MailState
import com.creeperyang.contactquests.data.RewardDeliverySavedData
import com.creeperyang.contactquests.quest.TagNames
import com.flechazo.contact.network.ActionMessage
import com.flechazo.contact.platform.PlatformHelper
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import java.util.UUID

/** 用邮局的口吻告诉队伍有新邮件。几乎同时到达的合并成一条，只写寄件人，不透露信里有什么。 */
object MailArrivals {
    const val ARRIVED = "contactquests.message.parcel_received"
    const val ARRIVED_MANY = "contactquests.message.parcels_received"
    const val WAITING = "contactquests.message.mail_waiting"

    /** 先等一小会儿，把同一批邮件凑齐再提示。 */
    private const val GATHER_TICKS = 10

    /** 同一支队伍两次提示至少相隔这么久。玩家清理满箱时，后续邮件会一封接一封地补进来。 */
    private const val INTERVAL_TICKS = 100
    private const val MAX_SENDERS = 3

    private class Batch(val due: Int) {
        val senders = LinkedHashMap<String, Int>()
    }

    private val batches = LinkedHashMap<UUID, Batch>()
    private val announced = HashMap<UUID, Int>()

    fun add(server: MinecraftServer, teamId: UUID, sender: String) {
        val batch = batches.getOrPut(teamId) {
            val soon = server.tickCount + GATHER_TICKS
            Batch(announced[teamId]?.let { maxOf(soon, it + INTERVAL_TICKS) } ?: soon)
        }
        batch.senders.merge(sender.trim(), 1, Int::plus)
    }

    @JvmOverloads
    fun tick(server: MinecraftServer, now: Int = server.tickCount) {
        if (batches.isEmpty()) return
        val ready = batches.filterValues { it.due <= now }
        if (ready.isEmpty()) return
        announced.values.removeIf { now - it >= INTERVAL_TICKS }
        ready.forEach { (teamId, batch) ->
            batches.remove(teamId)
            announced[teamId] = now
            val members = FTBTeamsAPI.api().manager.getTeamByID(teamId).orElse(null)?.members ?: return@forEach
            server.playerList.players.filter { it.uuid in members }.forEach {
                it.sendSystemMessage(arrived(batch.senders))
                toast(it)
            }
        }
    }

    fun clear() {
        batches.clear()
        announced.clear()
    }

    private fun arrived(senders: Map<String, Int>): Component {
        val names = senders.keys.filter { it.isNotEmpty() }
        val shown = TagNames.join(names.take(MAX_SENDERS).map { Component.literal(it) })
        val from = when {
            names.isEmpty() -> Component.translatable("contactquests.message.someone")
            names.size > MAX_SENDERS -> Component.translatable("contactquests.message.and_others", shown)
            else -> shown
        }
        val count = senders.values.sum()
        return if (count == 1) Component.translatable(ARRIVED, from) else Component.translatable(ARRIVED_MANY, from, count)
    }

    /** 上线时提醒一次：邮箱里有几封信，或者有信因为没有绑定邮箱而送不出来。 */
    fun remind(player: ServerPlayer) {
        val teamId = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null)?.id ?: return
        val waiting = count(teamId)
        if (PlatformHelper.getMailboxPos(teamId) == null) {
            if (waiting > 0 || RewardDeliverySavedData.get(player.serverLevel()).has(player.uuid, teamId, MailState.UNBOUND)) {
                player.sendSystemMessage(Component.translatable("contactquests.mail.notice.unbound").withStyle(ChatFormatting.GOLD))
            }
            return
        }
        if (waiting == 0) return
        player.sendSystemMessage(Component.translatable(WAITING, waiting))
        // 个人邮箱里有信时，Contact 自己会弹出提示。
        if (count(player.uuid) == 0) toast(player)
    }

    private fun count(owner: UUID): Int {
        val contents = PlatformHelper.getUuidToContents()[owner] ?: return 0
        return (0 until contents.containerSize).count { !contents.getItem(it).isEmpty }
    }

    private fun toast(player: ServerPlayer) =
        ContactCompat.call(ContactCompat.Feature.DELIVERY, Unit) { ActionMessage(0, "").sendTo(player) }
}
