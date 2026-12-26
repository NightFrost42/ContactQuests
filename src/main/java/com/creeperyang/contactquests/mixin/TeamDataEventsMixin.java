package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.order.OrderReceipts;
import com.creeperyang.contactquests.quest.QuestStateEvents;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.Task;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Date;

/** 记录队伍进度变化前后的任务状态，供脚本事件使用；轮换订单也靠它知道哪些任务已经完成。 */
@Mixin(TeamData.class)
public abstract class TeamDataEventsMixin {
    @Inject(method = "setCompleted", at = @At("HEAD"), remap = false)
    private void completionMutationHead(long id, Date date, CallbackInfoReturnable<Boolean> cir) {
        QuestStateEvents.begin((TeamData) (Object) this, date == null ? "native_reset" : "native_complete", "", id);
    }

    @Inject(method = "setCompleted", at = @At("RETURN"), remap = false)
    private void completionMutationReturn(long id, Date date, CallbackInfoReturnable<Boolean> cir) {
        try {
            if (cir.getReturnValueZ() && date != null) OrderReceipts.completed((TeamData) (Object) this, id);
        } finally { QuestStateEvents.end((TeamData) (Object) this); }
    }

    @Inject(method = "setProgress", at = @At("HEAD"), remap = false)
    private void taskMutationHead(Task task, long progress, CallbackInfo ci) {
        // 清零时 FTB 直接删掉这个子任务的完成记录，不经过 setCompleted，所以这里也要写明是哪一个。
        QuestStateEvents.begin((TeamData) (Object) this, progress == 0 ? "native_reset" : "native_progress", "", task.id);
    }

    @Inject(method = "setProgress", at = @At("RETURN"), remap = false)
    private void taskMutationReturn(Task task, long progress, CallbackInfo ci) { QuestStateEvents.end((TeamData) (Object) this); }
}
