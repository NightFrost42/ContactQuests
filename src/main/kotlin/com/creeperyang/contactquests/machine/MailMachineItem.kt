package com.creeperyang.contactquests.machine

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.world.InteractionHand
import net.minecraft.world.InteractionResult
import net.minecraft.world.InteractionResultHolder
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.BlockItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.Block
import net.neoforged.neoforge.common.util.FakePlayer

/** 潜行右键绑定自己的队伍；已经绑好时，潜行右键照常放置，这样才能贴着邮箱放。 */
class MailMachineItem(block: Block, properties: Properties) : BlockItem(block, properties) {
    override fun useOn(context: UseOnContext): InteractionResult {
        val player = context.player ?: return super.useOn(context)
        return if (needsBinding(player, context.itemInHand)) bind(player, context.itemInHand) else super.useOn(context)
    }

    override fun use(level: net.minecraft.world.level.Level, player: Player, hand: InteractionHand): InteractionResultHolder<ItemStack> {
        val stack = player.getItemInHand(hand)
        return if (needsBinding(player, stack)) InteractionResultHolder(bind(player, stack), stack) else super.use(level, player, hand)
    }

    private fun needsBinding(player: Player, stack: ItemStack): Boolean {
        if (!player.isSecondaryUseActive || player is FakePlayer) return false
        val bound = MachineTeams.read(stack) ?: return true
        return bound.team != MachineTeams.of(player)?.id
    }

    private fun bind(player: Player, stack: ItemStack): InteractionResult {
        if (player.level().isClientSide) return InteractionResult.SUCCESS
        val team = MachineTeams.of(player)
        if (team == null) {
            player.displayClientMessage(Component.translatable("message.contactquests.binding.no_team").withStyle(ChatFormatting.RED), true)
            return InteractionResult.FAIL
        }
        MachineTeams.write(stack, team, player)
        player.displayClientMessage(Component.translatable("contactquests.machine.bound", team.name).withStyle(ChatFormatting.GREEN), true)
        return InteractionResult.SUCCESS
    }

    override fun appendHoverText(stack: ItemStack, context: TooltipContext, tooltip: MutableList<Component>, flag: TooltipFlag) {
        super.appendHoverText(stack, context, tooltip, flag)
        tooltip.add(Component.translatable("$descriptionId.tooltip").withStyle(ChatFormatting.GRAY))
        val bound = MachineTeams.read(stack)
        tooltip.add(if (bound == null) Component.translatable("contactquests.machine.tooltip.unbound").withStyle(ChatFormatting.DARK_GRAY)
            else Component.translatable("contactquests.machine.tooltip.bound", bound.name).withStyle(ChatFormatting.GOLD))
    }
}
