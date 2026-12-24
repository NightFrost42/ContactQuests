package com.creeperyang.contactquests.client.util

import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

/** 红包和包裹自动填充共用的格子规则。只看格子和物品，不依赖界面。 */
object FillSlots {
    /** 格子还能放进多少个该物品。上限同时取自物品和格子，不假定是 64。 */
    @JvmStatic
    fun room(target: Slot, stack: ItemStack): Int {
        if (stack.isEmpty || !target.mayPlace(stack)) return 0
        val present = target.item
        if (!present.isEmpty && !ItemStack.isSameItemSameComponents(present, stack)) return 0
        return (target.getMaxStackSize(stack) - present.count).coerceAtLeast(0)
    }

    /** 这一次应放入的数量，不超过任务还需的数量。 */
    @JvmStatic
    fun amount(target: Slot, stack: ItemStack, needed: Long): Int =
        minOf(needed.coerceAtLeast(0L), room(target, stack).toLong()).toInt()
}
