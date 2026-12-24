package com.creeperyang.contactquests.utils

import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.flechazo.contact.common.registry.ItemRegistry
import net.minecraft.world.SimpleContainer
import net.minecraft.world.item.ItemStack

object RedPacketUtils {
    /** 生成红包。Contact 改掉相关接口、做不出红包时直接返回里面的物品，奖励不会丢。 */
    fun getRedPacket(contents: SimpleContainer, blessings: String, sender: String): ItemStack =
        ContactCompat.call(ContactCompat.Feature.CARDS, null) { wrap(contents, blessings, sender) } ?: contents.getItem(0).copy()

    private fun wrap(contents: SimpleContainer, blessings: String, sender: String): ItemStack {
        val letter = ItemStack(ItemRegistry.RED_PACKET.get())
        ContactMailNbt.writeContents(letter, contents)
        ContactMailNbt.setBlessing(letter, blessings)
        ContactMailNbt.setSender(letter, sender)
        return letter
    }
}
