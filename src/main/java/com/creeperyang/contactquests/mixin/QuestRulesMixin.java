package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.bridge.ITeamDataExtension;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.TeamData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 让标签、互斥和脚本锁定影响任务是否可见、前置是否满足。 */
@Mixin(Quest.class)
public abstract class QuestRulesMixin {
    @Inject(method = "isVisible", at = @At("RETURN"), cancellable = true, remap = false)
    private void hideByRules(TeamData data, CallbackInfoReturnable<Boolean> cir) {
        if (Boolean.FALSE.equals(cir.getReturnValue())) return;
        Quest quest = (Quest) (Object) this;
        var rules = ((IQuestExtension) (Object) this).contactQuests$getRules();
        var team = (ITeamDataExtension) data;
        if (team.contactQuests$isQuestForced(quest.id)) return;
        if (rules.hideIfLocked && team.contactQuests$isQuestBlocked(quest.id) || rules.hides(quest.getQuestFile(), data)) cir.setReturnValue(false);
    }

    @Inject(method = "areDependenciesComplete", at = @At("RETURN"), cancellable = true, remap = false)
    private void applyRules(TeamData data, CallbackInfoReturnable<Boolean> cir) {
        Quest quest = (Quest) (Object) this;
        boolean complete = ((ITeamDataExtension) data).contactQuests$applyRules(quest, Boolean.TRUE.equals(cir.getReturnValue()));
        if (complete != Boolean.TRUE.equals(cir.getReturnValue())) cir.setReturnValue(complete);
    }
}
