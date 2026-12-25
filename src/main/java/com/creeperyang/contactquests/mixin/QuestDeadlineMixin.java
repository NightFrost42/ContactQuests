package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.client.ClientMailStatus;
import dev.ftb.mods.ftbquests.quest.Quest;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 在轮换订单的副标题里写上还剩多久，任务书的图标提示和详情页都会显示。 */
@Mixin(Quest.class)
public abstract class QuestDeadlineMixin {
    @Inject(method = "getSubtitle", at = @At("RETURN"), cancellable = true, remap = false)
    private void appendDeadline(CallbackInfoReturnable<Component> cir) {
        Component deadline = ClientMailStatus.INSTANCE.deadline((Quest) (Object) this);
        if (deadline == null) return;
        Component subtitle = cir.getReturnValue();
        cir.setReturnValue(subtitle.getString().isEmpty() ? deadline : subtitle.copy().append(" · ").append(deadline));
    }
}
