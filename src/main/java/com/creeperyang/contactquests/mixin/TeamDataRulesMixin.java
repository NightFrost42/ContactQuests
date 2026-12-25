package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.bridge.ITeamDataExtension;
import com.creeperyang.contactquests.order.OrderMarks;
import com.creeperyang.contactquests.quest.DependencyMode;
import com.creeperyang.contactquests.quest.TagNames;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.TeamData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 让标签、互斥和脚本锁定影响队伍能否开始任务，并说明原因。 */
@Mixin(TeamData.class)
public abstract class TeamDataRulesMixin {
    @Inject(method = "areDependenciesComplete", at = @At("RETURN"), cancellable = true, remap = false)
    private void applyRules(Quest quest, CallbackInfoReturnable<Boolean> cir) {
        boolean complete = ((ITeamDataExtension) this).contactQuests$applyRules(quest, Boolean.TRUE.equals(cir.getReturnValue()));
        if (complete != Boolean.TRUE.equals(cir.getReturnValue())) cir.setReturnValue(complete);
    }

    /** FTB 的自由章节会跳过前置检查，但标签与互斥是作者明确设置的，提交时依然必须生效。 */
    @Inject(method = "canStartTasks(Ldev/ftb/mods/ftbquests/quest/Quest;Z)Z", at = @At("RETURN"), cancellable = true, remap = false)
    private void applyRulesInFlexibleChapters(Quest quest, boolean checkProgressionMode, CallbackInfoReturnable<Boolean> cir) {
        if (Boolean.TRUE.equals(cir.getReturnValue()) && !((ITeamDataExtension) this).contactQuests$applyRules(quest, true)) cir.setReturnValue(false);
    }

    @Inject(method = "getCannotStartReason", at = @At("HEAD"), cancellable = true, remap = false)
    private void explainRules(Quest quest, CallbackInfoReturnable<Component> cir) {
        var team = (ITeamDataExtension) this;
        var data = (TeamData) (Object) this;
        if (team.contactQuests$isQuestForced(quest.id)) return;
        Component reason = null;
        if (team.contactQuests$isQuestBlocked(quest.id)) {
            reason = Component.translatable("contactquests.quest.locked.script").withStyle(ChatFormatting.RED);
        } else if (OrderMarks.closed(quest)) {
            reason = Component.translatable("contactquests.order.closed").withStyle(ChatFormatting.RED);
        } else if ((Object) quest instanceof IQuestExtension ext) {
            var rules = ext.contactQuests$getRules();
            var file = quest.getQuestFile();
            boolean editing = file.canEdit();
            if (rules.lockedByMutex(file, data)) {
                reason = TagNames.otherPath(rules.mutexTitles(file, data, editing)).withStyle(ChatFormatting.RED);
            } else if (rules.lacksTags(data)) {
                var missing = rules.requiredTags.stream().filter(tag -> !team.contactQuests$hasTag(tag)).toList();
                reason = TagNames.missing(missing, rules.tagMode == DependencyMode.ANY, editing).withStyle(ChatFormatting.RED);
            }
        }
        if (reason != null) cir.setReturnValue(reason);
    }
}
