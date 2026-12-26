package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.llm.NpcLlmConfig
import com.creeperyang.contactquests.network.MachineViewMessage
import com.creeperyang.contactquests.registry.ModMachines
import com.flechazo.contact.common.item.IPackageItem
import net.minecraft.core.BlockPos
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.Container
import net.minecraft.world.SimpleContainer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.MenuType
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack
import net.neoforged.neoforge.network.PacketDistributor

/** 界面上除了格子以外要显示的内容，由服务端算好后发来。 */
class MachineView(
    val lines: List<Component>,
    /** 正在为哪个任务备货，0 表示没有。标题由客户端按自己的语言显示。 */
    val quest: Long = 0,
    val recipient: String = "",
    val strategy: DispatchStrategy = DispatchStrategy.BOOK,
    val onlyComplete: Boolean = false,
    val needsWrapping: Boolean = true
) {
    fun write(buffer: RegistryFriendlyByteBuf) {
        buffer.writeVarInt(lines.size)
        lines.forEach { net.minecraft.network.chat.ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, it) }
        buffer.writeLong(quest)
        buffer.writeUtf(recipient)
        buffer.writeEnum(strategy)
        buffer.writeBoolean(onlyComplete)
        buffer.writeBoolean(needsWrapping)
    }

    fun sameAs(other: MachineView) = lines == other.lines && quest == other.quest && recipient == other.recipient &&
        strategy == other.strategy && onlyComplete == other.onlyComplete && needsWrapping == other.needsWrapping

    companion object {
        fun read(buffer: RegistryFriendlyByteBuf) = MachineView(
            List(buffer.readVarInt()) { net.minecraft.network.chat.ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer) },
            buffer.readLong(), buffer.readUtf(), buffer.readEnum(DispatchStrategy::class.java), buffer.readBoolean(), buffer.readBoolean()
        )
    }
}

/** 取件台和寄件台的界面。客户端没有 [machine]，格子内容和说明都由服务端同步。 */
abstract class MachineMenu(type: MenuType<*>, id: Int, protected val inventory: Inventory, protected val container: Container,
                           protected val machine: MailMachineBlockEntity?, val team: Component) : AbstractContainerMenu(type, id) {
    var view = MachineView(emptyList())
    private var sent: MachineView? = null

    protected fun addPlayerSlots(x: Int, y: Int) {
        for (row in 0 until 3) for (column in 0 until 9) addSlot(Slot(inventory, 9 + row * 9 + column, x + column * 18, y + row * 18))
        for (column in 0 until 9) addSlot(Slot(inventory, column, x + column * 18, y + 58))
    }

    override fun broadcastChanges() {
        super.broadcastChanges()
        val player = inventory.player as? ServerPlayer ?: return
        val now = machine?.view(player.serverLevel()) ?: return
        view = now
        if (sent?.sameAs(now) == true) return
        sent = now
        PacketDistributor.sendToPlayer(player, MachineViewMessage(containerId, now))
    }

    /** 方块被拆掉、走远了，或者不再是队员时关闭。 */
    override fun stillValid(player: Player): Boolean =
        machine == null || Container.stillValidBlockEntity(machine, player) && player.uuid in machine.findTeam()?.members.orEmpty()

    /** 从背包移进机器时放到哪几格。 */
    protected abstract fun moveIn(stack: ItemStack): Boolean

    override fun quickMoveStack(player: Player, index: Int): ItemStack {
        val slot = slots[index]
        if (!slot.hasItem()) return ItemStack.EMPTY
        val stack = slot.item
        val before = stack.copy()
        val own = container.containerSize
        if (!(if (index < own) moveItemStackTo(stack, own, slots.size, true) else moveIn(stack))) return ItemStack.EMPTY
        if (stack.isEmpty) slot.setByPlayer(ItemStack.EMPTY) else slot.setChanged()
        return before
    }
}

/** 格子里只是邮箱里前几份货物的样子，不能拿：东西还在邮箱里，要自己拿就去打开邮箱。 */
class CollectorMenu(id: Int, inventory: Inventory, private val collector: MailCollectorBlockEntity?, team: Component) :
    MachineMenu(ModMachines.COLLECTOR_MENU.get(), id, inventory, Preview(), collector, team) {

    private class Preview : SimpleContainer(MailCollectorBlockEntity.SHOWN) {
        override fun removeItem(slot: Int, amount: Int): ItemStack = ItemStack.EMPTY
        override fun removeItemNoUpdate(slot: Int): ItemStack = ItemStack.EMPTY
    }

    constructor(id: Int, inventory: Inventory, buffer: RegistryFriendlyByteBuf) : this(id, inventory, null, readTeam(buffer))

    init {
        for (slot in 0 until MailCollectorBlockEntity.SHOWN) addSlot(object : Slot(container, slot, 74 + slot % 3 * 18, 24 + slot / 3 * 18) {
            override fun mayPlace(stack: ItemStack) = false
            override fun mayPickup(player: Player) = false
        })
        addPlayerSlots(PLAYER_X, 124)
        refresh()
    }

    private fun refresh() {
        val goods = collector?.preview() ?: return
        for (slot in 0 until container.containerSize) container.setItem(slot, goods.getOrElse(slot) { ItemStack.EMPTY })
    }

    override fun broadcastChanges() {
        refresh()
        super.broadcastChanges()
    }

    override fun moveIn(stack: ItemStack) = false
}

class DispatcherMenu(id: Int, inventory: Inventory, container: Container, machine: MailMachineBlockEntity?, team: Component, val recipients: List<String>) :
    MachineMenu(ModMachines.DISPATCHER_MENU.get(), id, inventory, container, machine, team) {

    constructor(id: Int, inventory: Inventory, buffer: RegistryFriendlyByteBuf) :
        this(id, inventory, SimpleContainer(MailDispatcherBlockEntity.SLOTS), null, readTeam(buffer), List(buffer.readVarInt()) { buffer.readUtf() })

    val upgraded get() = MailDispatcherBlockEntity.isUpgraded(container)

    init {
        for (slot in MailDispatcherBlockEntity.GOODS) addMachineSlot(slot, 12 + slot % 4 * 18, 42 + slot / 4 * 18)
        for (slot in MailDispatcherBlockEntity.WRAPS) addMachineSlot(slot, 98 + (slot - MailDispatcherBlockEntity.WRAPS.first) * 18, 42)
        addMachineSlot(MailDispatcherBlockEntity.PARCEL, 172, 42)
        addMachineSlot(MailDispatcherBlockEntity.UPGRADE, 98, 64)
        addPlayerSlots(PLAYER_X, 146)
    }

    private fun addMachineSlot(slot: Int, x: Int, y: Int) = addSlot(object : Slot(container, slot, x, y) {
        override fun mayPlace(stack: ItemStack) = MailDispatcherBlockEntity.fits(slot, stack, upgraded)
        override fun getMaxStackSize() = if (slot >= MailDispatcherBlockEntity.PARCEL) 1 else super.getMaxStackSize()
    })

    override fun moveIn(stack: ItemStack): Boolean {
        val targets = listOf(MailDispatcherBlockEntity.WRAPS, MailDispatcherBlockEntity.PARCEL..MailDispatcherBlockEntity.UPGRADE, MailDispatcherBlockEntity.GOODS)
        var moved = false
        for (range in targets) if (!stack.isEmpty && moveItemStackTo(stack, range.first, range.last + 1, false)) moved = true
        return moved
    }

    override fun clickMenuButton(player: Player, button: Int): Boolean {
        val dispatcher = machine as? MailDispatcherBlockEntity ?: return false
        when (button) {
            NEXT_STRATEGY -> dispatcher.setStrategy(dispatcher.strategy.next(), dispatcher.onlyComplete)
            PREVIOUS_STRATEGY -> dispatcher.setStrategy(dispatcher.strategy.previous(), dispatcher.onlyComplete)
            TOGGLE_COMPLETE -> dispatcher.setStrategy(dispatcher.strategy, !dispatcher.onlyComplete)
            else -> return false
        }
        return true
    }

    fun setRecipient(name: String) = (machine as? MailDispatcherBlockEntity)?.setRecipient(name)

    companion object {
        const val NEXT_STRATEGY = 0
        const val PREVIOUS_STRATEGY = 1
        const val TOGGLE_COMPLETE = 2

        /** 玩家现在看得到的收件人。隐藏的收件人不列出来，知道名字的可以自己输入。 */
        fun recipients(player: ServerPlayer): List<String> =
            DataManager.getAvailableTargets(player).keys.filter { NpcLlmConfig.npc(it) == null }.sorted().take(512)
    }
}

/** 玩家背包在界面里的横坐标，两个界面一样宽。 */
private const val PLAYER_X = 20

private fun readTeam(buffer: RegistryFriendlyByteBuf) = net.minecraft.network.chat.ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer)
