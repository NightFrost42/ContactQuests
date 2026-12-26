package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.order.OrderReceipts;
import com.creeperyang.contactquests.quest.QuestStateEvents;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.Task;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Date;

/** 记录队伍进度变化前后的任务状态，供脚本事件使用；轮换订单也靠它知道哪些任务已经完成。 */
@Mixin(TeamData.class)
public abstract class TeamDataEventsMixin {
    @WrapMethod(method = "setCompleted", remap = false)
    private boolean completionMutation(long id, Date date, Operation<Boolean> original) {
        QuestStateEvents.begin((TeamData) (Object) this, date == null ? "native_reset" : "native_complete", "", id);
        try {
            boolean changed = original.call(id, date);
            if (changed && date != null) OrderReceipts.completed((TeamData) (Object) this, id);
            return changed;
        } finally { QuestStateEvents.end((TeamData) (Object) this); }
    }

    @WrapMethod(method = "setProgress", remap = false)
    private void taskMutation(Task task, long progress, Operation<Void> original) {
        // 清零时 FTB 直接删掉这个子任务的完成记录，不经过 setCompleted，所以这里也要写明是哪一个。
        QuestStateEvents.begin((TeamData) (Object) this, progress == 0 ? "native_reset" : "native_progress", "", task.id);
        try { original.call(task, progress); }
        finally { QuestStateEvents.end((TeamData) (Object) this); }
    }
}
