package com.creeperyang.contactquests.machine

import net.minecraft.world.Container
import net.minecraft.world.item.ItemStack
import net.minecraftforge.items.IItemHandler

/** 给漏斗、传送带和其他机器用的物品接口。规则都在方块实体里，这里只做转接。 */
internal object MachineItemHandlers {
    /** 只能放入，放什么由寄件台决定。 */
    class PutOnly(private val dispatcher: MailDispatcherBlockEntity) : IItemHandler {
        private val inventory get() = dispatcher.inventory
        override fun getSlots() = inventory.containerSize
        override fun getStackInSlot(slot: Int): ItemStack = inventory.getItem(slot)
        override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean): ItemStack {
            val moved = minOf(dispatcher.accepts(slot, stack), stack.count)
            if (moved <= 0) return stack
            if (!simulate) inventory.setItem(slot, stack.copyWithCount(inventory.getItem(slot).count + moved))
            return stack.copyWithCount(stack.count - moved)
        }
        override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack = ItemStack.EMPTY
        override fun getSlotLimit(slot: Int) = if (slot >= MailDispatcherBlockEntity.PARCEL) 1 else inventory.maxStackSize
        override fun isItemValid(slot: Int, stack: ItemStack) = dispatcher.fits(slot, stack)
    }

    /** 只能取出。 */
    class TakeOnly(private val inventory: Container) : IItemHandler {
        override fun getSlots() = inventory.containerSize
        override fun getStackInSlot(slot: Int): ItemStack = inventory.getItem(slot)
        override fun insertItem(slot: Int, stack: ItemStack, simulate: Boolean) = stack
        override fun extractItem(slot: Int, amount: Int, simulate: Boolean): ItemStack {
            val stack = inventory.getItem(slot)
            val taken = minOf(amount, stack.count, stack.maxStackSize)
            if (taken <= 0) return ItemStack.EMPTY
            return if (simulate) stack.copyWithCount(taken) else inventory.removeItem(slot, taken)
        }
        override fun getSlotLimit(slot: Int) = inventory.maxStackSize
        override fun isItemValid(slot: Int, stack: ItemStack) = false
    }
}
