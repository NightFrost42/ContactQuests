package com.creeperyang.contactquests.item

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.bridge.IMailboxTeamAccessor
import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.mailbox.TeamMailboxBinding
import com.flechazo.contact.common.block.MailboxBlock
import com.flechazo.contact.common.handler.MailboxManager
import com.flechazo.contact.platform.PlatformHelper
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.ChatFormatting
import net.minecraft.core.GlobalPos
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.InteractionResult
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.context.UseOnContext
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf
import java.util.UUID

class TeamBindingItem(properties: Properties) : Item(properties) {

    override fun useOn(context: UseOnContext): InteractionResult =
        ContactCompat.call(ContactCompat.Feature.MAILBOX, null) { bindClickedMailbox(context) } ?: run {
            // 队伍邮箱的归属检查没有生效时，绑定后反而谁都打不开，因此直接拒绝。
            val player = context.player
            if (player != null && player.isShiftKeyDown && !context.level.isClientSide) {
                player.sendSystemMessage(ContactCompat.unavailable(listOf(ContactCompat.Feature.MAILBOX)))
            }
            InteractionResult.PASS
        }
    private fun bindClickedMailbox(context: UseOnContext): InteractionResult {
        val level = context.level
        val player = context.player
        val pos = context.clickedPos
        val state = level.getBlockState(pos)

        if (player == null || !player.isShiftKeyDown || state.block !is MailboxBlock) {
            return InteractionResult.PASS
        }

        if (level.isClientSide) {
            return InteractionResult.SUCCESS
        }

        val team = FTBTeamsAPI.api().manager.getTeamForPlayerID(player.uuid).orElse(null)
        if (team == null || !team.isValid) {
            player.sendSystemMessage(
                Component.translatable("message.contactquests.binding.no_team")
                    .withStyle(ChatFormatting.RED)
            )
            return InteractionResult.FAIL
        }

        val teamId = team.id

        val targetPos = if (state.getValue(MailboxBlock.HALF) == DoubleBlockHalf.UPPER) pos else pos.above()
        val location = GlobalPos.of(level.dimension(), targetPos)
        val teamMailbox = PlatformHelper.getMailboxPos(teamId)
        if (teamMailbox != null && teamMailbox != location) {
            sendExistingMailboxError(player, teamMailbox)
            return InteractionResult.FAIL
        }

        val upper = level.getBlockState(targetPos)
        if (level !is ServerLevel || upper.block !is MailboxBlock ||
            upper.getValue(MailboxBlock.HALF) != DoubleBlockHalf.UPPER ||
            level.getBlockEntity(targetPos) !is IMailboxTeamAccessor
        ) return bindingFailed(player)

        val marker = TeamMailboxBinding.refresh(level, targetPos)
        val owner = PlatformHelper.getMailboxOwner(level.dimension(), targetPos)
        // 只有本人刷卡时才能把自己的个人邮箱转给当前队伍。队长也不能替其他成员转绑。
        val converting = owner == player.uuid && owner != teamId && team.isPartyTeam &&
            teamMailbox == null && PlatformHelper.getMailboxPos(player.uuid) == location
        if (owner != null && owner != teamId && !converting) {
            player.sendSystemMessage(
                Component.translatable("message.contactquests.binding.occupied")
                    .withStyle(ChatFormatting.RED)
            )
            return InteractionResult.FAIL
        }

        if (!bindMailbox(level, location, teamId, owner, marker)) return bindingFailed(player)

        val message = if (converting) "message.contactquests.binding.converted" else "message.contactquests.binding.success"
        player.sendSystemMessage(Component.translatable(message, team.name).withStyle(ChatFormatting.GREEN))
        consumeItem(context, player)
        return InteractionResult.SUCCESS
    }

    private fun bindingFailed(player: Player): InteractionResult {
        player.sendSystemMessage(Component.translatable("message.contactquests.binding.failed").withStyle(ChatFormatting.RED))
        return InteractionResult.FAIL
    }

    private fun bindMailbox(
        level: ServerLevel, location: GlobalPos, teamId: UUID, owner: UUID?, marker: UUID?
    ): Boolean {
        val pos = location.pos()
        var committed = false
        try {
            if (owner != null && owner != teamId) {
                // Contact 的位置和邮件按 UUID 分开保存。只移除位置，不清空或转交个人邮件。
                PlatformHelper.removeMailboxData(location)
                if (PlatformHelper.getMailboxPos(owner) != null ||
                    PlatformHelper.getMailboxOwner(level.dimension(), pos) != null
                ) return false
            }
            PlatformHelper.setMailboxData(teamId, level.dimension(), pos)
            // Contact 或其他模组可能静默取消写入，必须核对两个方向后才能扣卡。
            if (PlatformHelper.getMailboxOwner(level.dimension(), pos) != teamId ||
                PlatformHelper.getMailboxPos(teamId) != location
            ) return false

            // 即使队伍收件箱为空，也要让 Contact 在保存时写出它的位置。
            PlatformHelper.setMailboxContents(teamId, PlatformHelper.getMailboxContents(teamId))
            MailboxManager.updateState(level, pos)
            TeamMailboxBinding.updateMarker(level, pos, teamId)
            committed = true
            return true
        } catch (e: Exception) {
            ContactQuests.LOGGER.error("Failed to bind mailbox at $location to $teamId", e)
            return false
        } finally {
            if (!committed) restoreBinding(level, location, teamId, owner, marker)
        }
    }

    private fun restoreBinding(
        level: ServerLevel, location: GlobalPos, teamId: UUID, owner: UUID?, marker: UUID?
    ) {
        val pos = location.pos()
        try {
            if (owner != teamId && PlatformHelper.getMailboxOwner(level.dimension(), pos) == teamId) {
                PlatformHelper.removeMailboxData(location)
            }
            if (owner != null && PlatformHelper.getMailboxOwner(level.dimension(), pos) == null &&
                PlatformHelper.getMailboxPos(owner) == null
            ) {
                PlatformHelper.setMailboxData(owner, level.dimension(), pos)
            }
            check(PlatformHelper.getMailboxOwner(level.dimension(), pos) == owner &&
                (owner == null || PlatformHelper.getMailboxPos(owner) == location) &&
                (owner == teamId || PlatformHelper.getMailboxPos(teamId) != location))
            MailboxManager.updateState(level, pos)
            TeamMailboxBinding.updateMarker(level, pos, marker)
        } catch (e: Exception) {
            ContactQuests.LOGGER.error("Failed to restore mailbox at $location for $owner", e)
        }
    }

    private fun sendExistingMailboxError(player: Player, existingPos: GlobalPos) {
        val posStr = "[${existingPos.pos().x}, ${existingPos.pos().y}, ${existingPos.pos().z}]"
        val dimStr = existingPos.dimension().location().toString()

        player.sendSystemMessage(
            Component.translatable("message.contactquests.binding.exists", posStr, dimStr)
                .withStyle(ChatFormatting.RED)
        )

        if (player.hasPermissions(2)) {
            player.sendSystemMessage(
                Component.translatable("message.contactquests.binding.teleport")
                    .withStyle(ChatFormatting.AQUA, ChatFormatting.UNDERLINE)
                    .withStyle { style ->
                        style.withClickEvent(
                            ClickEvent(
                                ClickEvent.Action.RUN_COMMAND,
                                "/execute in $dimStr run tp ${existingPos.pos().x} ${existingPos.pos().y} ${existingPos.pos().z}"
                            )
                        )
                            .withHoverEvent(
                                HoverEvent(
                                    HoverEvent.Action.SHOW_TEXT,
                                    Component.translatable("message.contactquests.binding.teleport_hint")
                                )
                            )
                    }
            )
        }
    }

    private fun consumeItem(context: UseOnContext, player: Player) {
        if (player.abilities.instabuild) return
        val itemStack: ItemStack = context.itemInHand
        itemStack.shrink(1)
        player.setItemInHand(context.hand, if (itemStack.isEmpty) ItemStack.EMPTY else itemStack)
    }
}
