package com.creeperyang.contactquests.item

import com.creeperyang.contactquests.registry.ModItems
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import java.util.WeakHashMap

/** 玩家自己领取队伍绑定卡。按钮和命令共用同一套限制，避免无限刷卡。 */
object TeamBinderRequests {
    private const val COOLDOWN_TICKS = 100L
    private val nextAllowed = WeakHashMap<ServerPlayer, Long>()

    /** 返回是否发了一张卡。没有发放时会告诉玩家原因。 */
    @JvmStatic
    fun request(player: ServerPlayer): Boolean {
        val refusal = when {
            player.inventory.hasAnyMatching { it.item === ModItems.TEAM_BINDING_CARD.get() } -> "contactquests.binder.already_owned"
            player.server.overworld().gameTime < (nextAllowed[player] ?: 0L) -> "contactquests.binder.cooldown"
            else -> null
        }
        if (refusal != null) {
            player.sendSystemMessage(Component.translatable(refusal))
            return false
        }
        nextAllowed[player] = player.server.overworld().gameTime + COOLDOWN_TICKS
        give(player)
        return true
    }

    fun give(player: ServerPlayer) {
        val card = ItemStack(ModItems.TEAM_BINDING_CARD.get())
        if (!player.inventory.add(card)) player.drop(card, false)
    }
}
