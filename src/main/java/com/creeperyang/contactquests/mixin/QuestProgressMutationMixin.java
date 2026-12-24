package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.quest.QuestStateEvents;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.util.ProgressChange;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/** 记录管理员或命令强制改变进度前后的任务状态，供脚本事件使用。 */
@Mixin(QuestObjectBase.class)
public abstract class QuestProgressMutationMixin {
    @Inject(method = "forceProgressRaw", at = @At("HEAD"), remap = false)
    private void progressMutationHead(TeamData team, ProgressChange change, CallbackInfo ci) {
        UUID playerId = change.getPlayerId();
        ServerPlayer actor = team.getFile() instanceof ServerQuestFile file && playerId != null
                ? file.server.getPlayerList().getPlayer(playerId) : null;
        QuestStateEvents.beginMutation(team, playerId, actor, change.shouldReset() ? "native_reset" : "native_complete");
    }

    @Inject(method = "forceProgressRaw", at = @At("RETURN"), remap = false)
    private void progressMutationReturn(TeamData team, ProgressChange change, CallbackInfo ci) { QuestStateEvents.endMutation(); }
}
