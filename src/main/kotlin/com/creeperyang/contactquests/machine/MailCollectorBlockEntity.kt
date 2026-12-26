package com.creeperyang.contactquests.machine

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
import net.minecraft.world.level.block.state.BlockState
import net.minecraftforge.items.IItemHandler

/** 取件台：把旁边队伍邮箱里的包裹拆开，货物放进自己的格子，再由漏斗或其他机器取走。 */
class MailCollectorBlockEntity(pos: BlockPos, state: BlockState) :
    MailMachineBlockEntity(ModMachines.COLLECTOR_ENTITY.get(), pos, state, SLOTS) {

    override fun serverTick(level: ServerLevel) {
        // 错开各个取件台，不在同一 tick 一起检查。
        if (Math.floorMod(level.gameTime + blockPos.hashCode(), INTERVAL) == 0L) run(level)
    }

    override fun itemHandler(): IItemHandler = MachineItemHandlers.TakeOnly(inventory)

    override fun createMenu(id: Int, inventory: Inventory, player: ServerPlayer, team: Component) = CollectorMenu(id, inventory, this.inventory, this, team)

    override fun work(level: ServerLevel, team: Team): MachineStatus {
        val mailboxes = neighbors(level).filter { (_, state) -> state.block is MailboxBlock }
            .map { (pos, state) -> TeamMailboxBinding.upperHalf(state, pos) }.toList()
        if (mailboxes.isEmpty()) return MachineStatus(MachineState.NO_MAILBOX)
        // 不是自己队的邮箱一律不动，也不看里面有什么。
        val own = mailboxes.firstOrNull { PlatformHelper.getMailboxOwner(level.dimension(), it) == team.id }
            ?: return MachineStatus(MachineState.OTHER_MAILBOX)
        if (PlatformHelper.isMailboxEmpty(team.id)) return MachineStatus(MachineState.READY)
        val result = MailUnpacker.unpack(PlatformHelper.getMailboxContents(team.id), inventory::addItem)
        if (result.taken) MailboxManager.updateState(level, own)
        return MachineStatus(if (result.left) MachineState.FULL else MachineState.READY)
    }

    companion object {
        const val SLOTS = 9
        private const val INTERVAL = 10L
    }
}
