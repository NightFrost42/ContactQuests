package com.creeperyang.contactquests.network

import com.creeperyang.contactquests.client.ClientMailStatus
import com.creeperyang.contactquests.compat.kubejs.KubeJSMailQueueSavedData
import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.data.*
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.network.NetworkEvent
import net.minecraftforge.fml.loading.FMLEnvironment
import java.util.function.Supplier
import java.util.UUID
import java.util.WeakHashMap

/** Team totals contain no player names, item components or hidden task descriptions. */
data class TaskTransitMessage(val team: UUID, val reset: Boolean, val rows: List<Row>) {
    data class Row(val task: Long, val amount: Long, val ticks: Int)
    fun handle(supplier: Supplier<NetworkEvent.Context>) {
        val context = supplier.get()
        context.enqueueWork { if (FMLEnvironment.dist.isClient) ClientMailStatus.update(this) }
        context.packetHandled = true
    }

    fun encode(b: FriendlyByteBuf) {
        b.writeUUID(team)
        b.writeBoolean(reset)
        b.writeVarInt(rows.size)
        rows.forEach {
            b.writeLong(it.task)
            b.writeVarLong(it.amount)
            b.writeVarInt(it.ticks)
        }
    }

    companion object {
        fun decode(b: FriendlyByteBuf) = TaskTransitMessage(b.readUUID(), b.readBoolean(),
            List(b.readVarInt().also { require(it in 0..512) }) { Row(b.readLong(), b.readVarLong(), b.readVarInt()) })
    }
}

/** Never accept an owner or team from the client. Rate limit per connection, including page changes. */
data class RequestMailPage(val recent: Boolean, val page: Int) {

    fun handle(supplier: Supplier<NetworkEvent.Context>) {
        val context = supplier.get()
        context.enqueueWork {
            val player = context.sender ?: return@enqueueWork
            val now = player.server.overworld().gameTime
            if (now < (nextAllowed[player] ?: 0L)) return@enqueueWork
            nextAllowed[player] = now + 3
            NetworkHandler.sendToPlayer(snapshot(player), player)
        }
        context.packetHandled = true
    }

    fun snapshot(player: ServerPlayer): MailPageMessage {
        val level = player.server.overworld()
        val owner = player.uuid
        val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null)?.id
        if (page == CONTACTS) {
            val rows = ContactBook.met(player)
            return MailPageMessage(team ?: UUID(0, 0), recent, page, rows.size, ContactConfig.mailHistoryLimit.get() > 0, level.gameTime, rows)
        }
        val sources = if (recent) listOf(MailSource(MailHistorySavedData.get(level).recent(owner, team))) else onTheWay(level, owner, team)
        val total = sources.sumOf { it.size }
        val current = page.coerceIn(0, (total - 1).coerceAtLeast(0) / PAGE_SIZE)
        var offset = current * PAGE_SIZE
        val records = mutableListOf<MailRecord>()
        for (source in sources) {
            if (offset >= source.size) {
                offset -= source.size
                continue
            }
            records.addAll(source.read(offset, minOf(source.size - offset, PAGE_SIZE - records.size)))
            if (records.size == PAGE_SIZE) break
            offset = 0
        }
        return MailPageMessage(team ?: UUID(0, 0), recent, current, total, ContactConfig.mailHistoryLimit.get() > 0,
            level.gameTime, records)
    }

    fun encode(b: FriendlyByteBuf) {
        b.writeBoolean(recent)
        b.writeVarInt(page)
    }

    companion object {
        const val PAGE_SIZE = 5

        /** 用这个页号索取通讯录需要的来往情况。其他负数和旧版服务器都当成第一页，客户端这时只显示自己知道的部分。 */
        const val CONTACTS = Int.MIN_VALUE

        private val nextAllowed = WeakHashMap<ServerPlayer, Long>()
        fun decode(b: FriendlyByteBuf) = RequestMailPage(b.readBoolean(), b.readVarInt())

        /** 还没有送达的全部邮件。 */
        internal fun onTheWay(level: ServerLevel, owner: UUID, team: UUID?): List<MailSource> = listOf(
            RewardDeliverySavedData.get(level).active(owner, team),
            MailSource(ChoiceRewardSavedData.get(level).active(owner, team).toList()),
            TaskDeliverySavedData[level].active(owner, team),
            KubeJSMailQueueSavedData.get(level).active(owner, team)
        )
    }
}

data class MailPageMessage(
    val team: UUID, val recent: Boolean, val page: Int, val total: Int,
    val enabled: Boolean, val now: Long, val records: List<MailRecord>
) {
    fun handle(supplier: Supplier<NetworkEvent.Context>) {
        val context = supplier.get()
        context.enqueueWork { if (FMLEnvironment.dist.isClient) ClientMailStatus.receivePage(this) }
        context.packetHandled = true
    }

    fun encode(b: FriendlyByteBuf) {
        b.writeUUID(team)
        b.writeBoolean(recent)
        b.writeVarInt(page)
        b.writeVarInt(total)
        b.writeBoolean(enabled)
        b.writeLong(now)
        b.writeVarInt(records.size)
        records.forEach {
            b.writeEnum(it.kind)
            b.writeEnum(it.state)
            b.writeUtf(it.peer.take(80), 80)
            b.writeVarLong(it.amount)
            b.writeVarInt(it.ticks)
            b.writeLong(it.time)
            b.writeUtf(it.item.take(128), 128)
        }
    }

    companion object {
        fun decode(b: FriendlyByteBuf) =
            MailPageMessage(b.readUUID(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readLong(),
                List(b.readVarInt().also { require(it in 0..ContactBook.MAX_MET) }) {
                    MailRecord(b.readEnum(MailKind::class.java), b.readEnum(MailState::class.java),
                        b.readUtf(80), b.readVarLong(), b.readVarInt(), b.readLong(), b.readUtf(128))
                })
    }
}
