package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.registry.ModMachines
import net.minecraft.world.Container
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.capabilities.Capabilities
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent
import net.neoforged.neoforge.items.IItemHandler

/** 给漏斗、传送带和其他机器用的物品接口。规则都在方块实体里，这里只做转接。 */
internal object MachineItemHandlers {
    fun register(event: RegisterCapabilitiesEvent) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, ModMachines.COLLECTOR_ENTITY.get()) { collector, _ -> TakeOnly(collector.inventory) }
    }

    /** 只能取出。 */
    private class TakeOnly(private val inventory: Container) : IItemHandler {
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
