package com.creeperyang.contactquests.network

import com.creeperyang.contactquests.item.TeamBinderRequests
import net.minecraft.network.FriendlyByteBuf
import net.minecraftforge.network.NetworkEvent
import java.util.function.Supplier

object RequestBinderMessage {
    fun encode(buf: FriendlyByteBuf) {}
    fun decode(buf: FriendlyByteBuf): RequestBinderMessage = this
    fun handle(supplier: Supplier<NetworkEvent.Context>) {
        val context = supplier.get()
        context.enqueueWork {
            context.sender?.let(TeamBinderRequests::request)
        }
        context.packetHandled = true
    }
}
