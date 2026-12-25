package com.creeperyang.contactquests.network

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.machine.DispatcherMenu
import com.creeperyang.contactquests.machine.MachineMenu
import com.creeperyang.contactquests.machine.MachineView
import com.creeperyang.contactquests.machine.MailDispatcherBlockEntity
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation
import net.neoforged.neoforge.network.handling.IPayloadContext

/** 服务端发来取件台或寄件台此刻的说明。 */
class MachineViewMessage(private val menu: Int, private val view: MachineView) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<MachineViewMessage>(ResourceLocation.fromNamespaceAndPath(ContactQuests.ID, "machine_view"))
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, MachineViewMessage> = StreamCodec.of(
            { buffer, message -> buffer.writeVarInt(message.menu); message.view.write(buffer) },
            { buffer -> MachineViewMessage(buffer.readVarInt(), MachineView.read(buffer)) }
        )

        fun handle(message: MachineViewMessage, context: IPayloadContext) {
            context.enqueueWork { (context.player().containerMenu as? MachineMenu)?.takeIf { it.containerId == message.menu }?.view = message.view }
        }
    }
}

/** 玩家在寄件台界面里设定收件人。 */
class DispatcherRecipientMessage(private val menu: Int, private val name: String) : CustomPacketPayload {
    override fun type() = TYPE

    companion object {
        val TYPE = CustomPacketPayload.Type<DispatcherRecipientMessage>(ResourceLocation.fromNamespaceAndPath(ContactQuests.ID, "dispatcher_recipient"))
        val STREAM_CODEC: StreamCodec<RegistryFriendlyByteBuf, DispatcherRecipientMessage> = StreamCodec.of(
            { buffer, message -> buffer.writeVarInt(message.menu); buffer.writeUtf(message.name, MailDispatcherBlockEntity.MAX_NAME) },
            { buffer -> DispatcherRecipientMessage(buffer.readVarInt(), buffer.readUtf(MailDispatcherBlockEntity.MAX_NAME)) }
        )

        fun handle(message: DispatcherRecipientMessage, context: IPayloadContext) {
            context.enqueueWork {
                val player = context.player()
                (player.containerMenu as? DispatcherMenu)?.takeIf { it.containerId == message.menu && it.stillValid(player) }?.setRecipient(message.name)
            }
        }
    }
}
