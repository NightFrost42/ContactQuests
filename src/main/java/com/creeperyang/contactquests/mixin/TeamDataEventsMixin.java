package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.quest.QuestStateEvents;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.Task;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Date;

/** 记录队伍进度变化前后的任务状态，供脚本事件使用。 */
@Mixin(TeamData.class)
public abstract class TeamDataEventsMixin {
    @Inject(method = "setCompleted", at = @At("HEAD"), remap = false)
    private void completionMutationHead(long id, Date date, CallbackInfoReturnable<Boolean> cir) {
        QuestStateEvents.begin((TeamData) (Object) this, date == null ? "native_reset" : "native_complete");
    }

    @Inject(method = "setCompleted", at = @At("RETURN"), remap = false)
    private void completionMutationReturn(long id, Date date, CallbackInfoReturnable<Boolean> cir) { QuestStateEvents.end((TeamData) (Object) this); }

    @Inject(method = "setProgress", at = @At("HEAD"), remap = false)
    private void taskMutationHead(Task task, long progress, CallbackInfo ci) {
        QuestStateEvents.begin((TeamData) (Object) this, progress == 0 ? "native_reset" : "native_progress");
    }

    @Inject(method = "setProgress", at = @At("RETURN"), remap = false)
    private void taskMutationReturn(Task task, long progress, CallbackInfo ci) { QuestStateEvents.end((TeamData) (Object) this); }
}
