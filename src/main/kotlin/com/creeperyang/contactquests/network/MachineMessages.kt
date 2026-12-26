package com.creeperyang.contactquests.network

import com.creeperyang.contactquests.machine.DispatcherMenu
import com.creeperyang.contactquests.machine.MachineMenu
import com.creeperyang.contactquests.machine.MachineView
import com.creeperyang.contactquests.machine.MailDispatcherBlockEntity
import net.minecraft.client.Minecraft
import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.fml.loading.FMLEnvironment
import net.minecraftforge.network.NetworkEvent
import java.util.function.Supplier

/** 服务端发来取件台或寄件台此刻的说明。 */
class MachineViewMessage(private val menu: Int, private val view: MachineView) {
    fun encode(buffer: FriendlyByteBuf) {
        buffer.writeVarInt(menu)
        view.write(buffer)
    }

    fun handle(supplier: Supplier<NetworkEvent.Context>) {
        val context = supplier.get()
        context.enqueueWork { if (FMLEnvironment.dist.isClient) ClientHandler.apply(this) }
        context.packetHandled = true
    }

    private object ClientHandler {
        fun apply(message: MachineViewMessage) {
            (Minecraft.getInstance().player?.containerMenu as? MachineMenu)?.takeIf { it.containerId == message.menu }?.view = message.view
        }
    }

    companion object {
        fun decode(buffer: FriendlyByteBuf) = MachineViewMessage(buffer.readVarInt(), MachineView.read(buffer))
    }
}

/** 玩家在寄件台界面里设定收件人。 */
class DispatcherRecipientMessage(private val menu: Int, private val name: String) {
    fun encode(buffer: FriendlyByteBuf) {
        buffer.writeVarInt(menu)
        buffer.writeUtf(name, MailDispatcherBlockEntity.MAX_NAME)
    }

    fun handle(supplier: Supplier<NetworkEvent.Context>) {
        val context = supplier.get()
        context.enqueueWork {
            val player = context.sender ?: return@enqueueWork
            (player.containerMenu as? DispatcherMenu)?.takeIf { it.containerId == menu && it.stillValid(player) }?.setRecipient(name)
        }
        context.packetHandled = true
    }

    companion object {
        fun decode(buffer: FriendlyByteBuf) = DispatcherRecipientMessage(buffer.readVarInt(), buffer.readUtf(MailDispatcherBlockEntity.MAX_NAME))
    }
}
