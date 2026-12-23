package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.bridge.IMailboxTeamAccessor;
import com.creeperyang.contactquests.mailbox.TeamMailboxBinding;
import com.flechazo.contact.common.block.MailboxBlock;
import com.flechazo.contact.common.block.DoubleHorizontalBlock;
import com.flechazo.contact.platform.PlatformHelper;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.api.Team;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** 拦截邮箱方块的交互，让同队成员共用队伍邮箱，并挡住其他队伍。 */
@Mixin(MailboxBlock.class)
public abstract class MailboxBlockMixin extends DoubleHorizontalBlock {

    protected MailboxBlockMixin(BlockBehaviour.Properties properties) {
        super(properties);
    }


    @Inject(method = "useWithoutItem", at = @At("HEAD"), cancellable = true, remap = false)
    private void checkTeamBinding(BlockState state, Level level, BlockPos pos, Player player,
                                  BlockHitResult hit, CallbackInfoReturnable<InteractionResult> cir) {
        if (!(level instanceof ServerLevel serverLevel)) return;
        BlockPos top = state.getValue(MailboxBlock.HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos;
        UUID teamId = TeamMailboxBinding.refresh(serverLevel, top);
        if (teamId == null) return;
        Team team = FTBTeamsAPI.api().getManager().getTeamByID(teamId).orElse(null);
        Team playerTeam = FTBTeamsAPI.api().getManager().getTeamForPlayerID(player.getUUID()).orElse(null);
        if (team != null && (playerTeam == null || !teamId.equals(playerTeam.getId()))) {
            player.sendSystemMessage(Component.translatable("message.contactquests.binding.team_owner", team.getName()));
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }

    @Redirect(
            method = "useWithoutItem",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Objects;equals(Ljava/lang/Object;Ljava/lang/Object;)Z"
            ),
            remap = false
    )
    private boolean interceptOwnerCheck(Object ownerUuidObj, Object playerUuidObj, BlockState state, Level level, BlockPos pos) {
        if (!(playerUuidObj instanceof UUID playerUUID)) {
            return false;
        }

        BlockPos topPos;
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) &&
                state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) {
            topPos = pos.above();
        } else {
            topPos = pos;
        }

        BlockEntity be = level.getBlockEntity(topPos);

        UUID currentPlayerTeamID = null;
        try {
            Optional<Team> teamOpt = FTBTeamsAPI.api().getManager().getTeamForPlayerID(playerUUID);
            if (teamOpt.isPresent()) {
                currentPlayerTeamID = teamOpt.get().getId();
            }
        } catch (Exception ignored) {
        }

        if (be instanceof IMailboxTeamAccessor accessor) {
            UUID storedTeamId = accessor.contactQuests$getTeamId();
            if (storedTeamId != null) {
                return storedTeamId.equals(currentPlayerTeamID)
                        && storedTeamId.equals(PlatformHelper.getMailboxOwner(level.dimension(), topPos));
            }
        }

        if (Objects.equals(ownerUuidObj, playerUuidObj)) return true;
        if (currentPlayerTeamID == null) return false;

        if (ownerUuidObj instanceof UUID mailboxOwnerUUID) {
            return mailboxOwnerUUID.equals(currentPlayerTeamID);
        }

        return false;
    }
}
