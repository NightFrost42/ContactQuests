package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.mailbox.TeamMailboxBinding
import com.creeperyang.contactquests.registry.ModMachines
import com.flechazo.contact.common.block.MailboxBlock
import com.flechazo.contact.common.handler.MailboxManager
import com.flechazo.contact.platform.PlatformHelper
import dev.ftb.mods.ftbteams.api.Team
import net.minecraft.core.BlockPos
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.items.IItemHandler

/** 取件台：漏斗之类的机器从它这里取走旁边队伍邮箱里的货物。它自己不存东西，机器来取时才从包裹里拿出来。 */
class MailCollectorBlockEntity(pos: BlockPos, state: BlockState) :
    MailMachineBlockEntity(ModMachines.COLLECTOR_ENTITY.get(), pos, state, 0) {
    /** 旁边的本队邮箱和里面的货物，只在 [checked] 这一 tick 有效。 */
    private var mailbox: BlockPos? = null
    private var goods: MailboxGoods? = null
    private var checked = -1L
    private var signal = 0

    override fun serverTick(level: ServerLevel) {
        // 错开各个取件台，不在同一 tick 一起检查。
        if (Math.floorMod(level.gameTime + blockPos.hashCode(), INTERVAL) == 0L) run(level)
    }

    override fun itemHandler(): IItemHandler = MachineItemHandlers.TakeOnly(this)

    override fun createMenu(id: Int, inventory: Inventory, player: ServerPlayer, team: Component) = CollectorMenu(id, inventory, this, team)

    override fun run(level: ServerLevel): MachineStatus {
        goods = null
        mailbox = null
        checked = level.gameTime
        return super.run(level).also {
            val now = if (it.state == MachineState.GOODS) 1 + 14 * (it.args[0] as Int) / MailboxGoods.MAILS else 0
            if (now != signal) {
                signal = now
                level.updateNeighbourForOutputSignal(blockPos, blockState.block)
            }
        }
    }

    override fun work(level: ServerLevel, team: Team): MachineStatus {
        val mailboxes = neighbors(level).filter { (_, state) -> state.block is MailboxBlock }
            .map { (pos, state) -> TeamMailboxBinding.upperHalf(state, pos) }.toList()
        if (mailboxes.isEmpty()) return MachineStatus(MachineState.NO_MAILBOX)
        // 不是自己队的邮箱一律不动，也不看里面有什么。
        mailbox = mailboxes.firstOrNull { PlatformHelper.getMailboxOwner(level.dimension(), it) == team.id }
            ?: return MachineStatus(MachineState.OTHER_MAILBOX)
        if (PlatformHelper.isMailboxEmpty(team.id)) return MachineStatus(MachineState.READY)
        val found = MailboxGoods(PlatformHelper.getMailboxContents(team.id)).also { goods = it }
        val mails = found.mails()
        return if (mails == 0) MachineStatus(MachineState.READY) else MachineStatus(MachineState.GOODS, mails)
    }

    /** 此刻能取的货物，没有邮箱、没有绑定或者关掉了时为 null。漏斗一次要问很多格，同一 tick 只检查一遍。 */
    private fun goods(): MailboxGoods? {
        val level = level as? ServerLevel ?: return null
        if (checked != level.gameTime) run(level)
        return goods
    }

    private fun <T> reading(fallback: T, action: (MailboxGoods) -> T): T =
        goods()?.let { ContactCompat.call(ContactCompat.Feature.AUTOMATION, fallback) { action(it) } } ?: fallback

    fun getGoods(slot: Int): ItemStack = reading(ItemStack.EMPTY) { it[slot] }

    /** 从邮箱里取出第 [slot] 格的货物。[simulate] 时只看能取多少。 */
    fun takeGoods(slot: Int, amount: Int, simulate: Boolean): ItemStack = reading(ItemStack.EMPTY) { goods ->
        if (simulate) return@reading goods[slot].let { it.copyWithCount(minOf(amount, it.count, it.maxStackSize).coerceAtLeast(0)) }
        val taken = goods.take(slot, amount)
        val level = level
        // 邮箱空了，信件图标跟着消失。
        if (!taken.isEmpty && level is ServerLevel && team?.let(PlatformHelper::isMailboxEmpty) == true) mailbox?.let { MailboxManager.updateState(level, it) }
        taken
    }

    /** 给界面看的前几份货物。 */
    fun preview(): List<ItemStack> = reading(emptyList()) { it.all().take(SHOWN).toList() }

    override fun comparatorSignal() = signal

    companion object {
        /** 界面上显示几份货物。 */
        const val SHOWN = 9
        private const val INTERVAL = 10L
    }
}
