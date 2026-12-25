package com.creeperyang.contactquests.network

import com.creeperyang.contactquests.client.ClientMailStatus
import com.creeperyang.contactquests.compat.kubejs.KubeJSMailQueueSavedData
import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.data.*
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.neoforged.neoforge.network.PacketDistributor
import net.neoforged.neoforge.network.handling.IPayloadContext
import java.util.UUID
import java.util.WeakHashMap

/** Team totals contain no player names, item components or hidden task descriptions. */
data class TaskTransitMessage(val team: UUID, val reset: Boolean, val rows: List<Row>) : CustomPacketPayload {
    data class Row(val task: Long, val amount: Long, val ticks: Int)
    override fun type() = TYPE
    fun handle(context: IPayloadContext) {
        context.enqueueWork { ClientMailStatus.update(this) }
    }

    companion object {
        val TYPE = CustomPacketPayload.Type<TaskTransitMessage>(ResourceLocation.fromNamespaceAndPath("contactquests", "transit"))
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, TaskTransitMessage> = StreamCodec.of(
            { b, m ->
                b.writeUUID(m.team)
                b.writeBoolean(m.reset)
                b.writeVarInt(m.rows.size)
                m.rows.forEach {
                    b.writeLong(it.task)
                    b.writeVarLong(it.amount)
                    b.writeVarInt(it.ticks)
                }
            },
            { b -> TaskTransitMessage(b.readUUID(), b.readBoolean(),
                List(b.readVarInt().also { require(it in 0..512) }) { Row(b.readLong(), b.readVarLong(), b.readVarInt()) }) }
        )
    }
}

/** Never accept an owner or team from the client. Rate limit per connection, including page changes. */
data class RequestMailPage(val recent: Boolean, val page: Int) : CustomPacketPayload {
    override fun type() = TYPE

    fun handle(context: IPayloadContext) {
        context.enqueueWork {
            val player = context.player() as? ServerPlayer ?: return@enqueueWork
            val now = player.server.overworld().gameTime
            if (now < (nextAllowed[player] ?: 0L)) return@enqueueWork
            nextAllowed[player] = now + 3
            PacketDistributor.sendToPlayer(player, snapshot(player))
        }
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

    companion object {
        const val PAGE_SIZE = 5

        /** 用这个页号索取通讯录需要的来往情况。其他负数和旧版服务器都当成第一页，客户端这时只显示自己知道的部分。 */
        const val CONTACTS = Int.MIN_VALUE

        private val nextAllowed = WeakHashMap<ServerPlayer, Long>()
        val TYPE = CustomPacketPayload.Type<RequestMailPage>(ResourceLocation.fromNamespaceAndPath("contactquests", "request_mail_page"))
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, RequestMailPage> = StreamCodec.of(
            { b, m -> b.writeBoolean(m.recent); b.writeVarInt(m.page) },
            { b -> RequestMailPage(b.readBoolean(), b.readVarInt()) }
        )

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
) : CustomPacketPayload {
    override fun type() = TYPE
    fun handle(context: IPayloadContext) {
        context.enqueueWork { ClientMailStatus.receivePage(this) }
    }

    companion object {
        val TYPE = CustomPacketPayload.Type<MailPageMessage>(ResourceLocation.fromNamespaceAndPath("contactquests", "mail_page"))
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, MailPageMessage> = StreamCodec.of(
            { b, m ->
                b.writeUUID(m.team)
                b.writeBoolean(m.recent)
                b.writeVarInt(m.page)
                b.writeVarInt(m.total)
                b.writeBoolean(m.enabled)
                b.writeLong(m.now)
                b.writeVarInt(m.records.size)
                m.records.forEach {
                    b.writeEnum(it.kind)
                    b.writeEnum(it.state)
                    b.writeUtf(it.peer.take(80), 80)
                    b.writeVarLong(it.amount)
                    b.writeVarInt(it.ticks)
                    b.writeLong(it.time)
                    b.writeUtf(it.item.take(128), 128)
                }
            },
            { b ->
                MailPageMessage(b.readUUID(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readBoolean(), b.readLong(),
                    List(b.readVarInt().also { require(it in 0..ContactBook.MAX_MET) }) {
                        MailRecord(b.readEnum(MailKind::class.java), b.readEnum(MailState::class.java),
                            b.readUtf(80), b.readVarLong(), b.readVarInt(), b.readLong(), b.readUtf(128))
                    })
            }
        )
    }
}
