package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.bridge.ITeamDataExtension;
import com.creeperyang.contactquests.order.OrderReceipts;
import dev.ftb.mods.ftbquests.quest.TeamData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 建队或加入队伍时 FTB 只合并自己的进度；标签与脚本状态也要跟着走，否则已解锁的任务会重新锁上。 */
@Mixin(TeamData.class)
public abstract class TeamDataMergeMixin {
    @Inject(method = {"copyData", "mergeData"}, at = @At("TAIL"), remap = false)
    private void carryOverExtension(TeamData from, CallbackInfo ci) {
        if ((Object) from == this) return;
        ((ITeamDataExtension) this).contactQuests$mergeFrom((ITeamDataExtension) from);
        OrderReceipts.merged(from, (TeamData) (Object) this);
    }
}
