package com.creeperyang.contactquests.data

import net.minecraft.world.item.ItemStack

/** Keep physical stacks legal both for inventory slots and the signed Count byte in Forge 1.20.1 NBT. */
internal object MailStacks {
    private fun limit(stack: ItemStack) = stack.maxStackSize.coerceIn(1, Byte.MAX_VALUE.toInt())

    fun merge(target: MutableList<ItemStack>, stack: ItemStack) {
        if (stack.isEmpty) return
        var left = stack.count
        val max = limit(stack)
        for (existing in target) {
            if (existing.count >= max || !ItemStack.isSameItemSameTags(existing, stack)) continue
            val amount = minOf(left, max - existing.count)
            existing.grow(amount)
            left -= amount
            if (left == 0) return
        }
        forEachPart(stack, left) { target.add(if (it === stack) it.copy() else it) }
    }

    /** Parts may alias the input when it already fits. Callers retaining them must copy. */
    inline fun forEachPart(stack: ItemStack, count: Int = stack.count, consume: (ItemStack) -> Unit) {
        if (stack.isEmpty) return
        val max = limit(stack)
        if (count == stack.count && count <= max) {
            consume(stack)
            return
        }
        var left = count
        while (left > 0) {
            val size = minOf(max, left)
            consume(stack.copyWithCount(size))
            left -= size
        }
    }

    /** Placeholder indices historically count distinct item/tag pairs in first-seen order. */
    fun forText(stacks: List<ItemStack>): List<ItemStack> {
        val grouped = mutableListOf<ItemStack>()
        for (stack in stacks) {
            if (stack.isEmpty) continue
            val existing = grouped.firstOrNull { ItemStack.isSameItemSameTags(it, stack) }
            if (existing == null) grouped.add(stack.copy()) else existing.grow(stack.count)
        }
        return grouped
    }
}
