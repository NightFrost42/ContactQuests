package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.client.ClientMailStatus;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.util.TextUtils;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 在轮换订单的副标题里写上还剩多久，任务书的图标提示和详情页都会显示。
 * {@link QuestTextMixin} 有覆写或多语言文字时会直接返回，所以优先级要比它低，排在它前面执行。
 */
@Mixin(value = Quest.class, priority = 900)
public abstract class QuestDeadlineMixin {
    @Inject(method = "getSubtitle", at = @At("HEAD"), cancellable = true, remap = false)
    private void appendDeadline(CallbackInfoReturnable<Component> cir) {
        Quest quest = (Quest) (Object) this;
        Component deadline = ClientMailStatus.INSTANCE.deadline(quest);
        if (deadline == null) return;
        Component subtitle = TextUtils.parseRawText(quest.getRawSubtitle());
        cir.setReturnValue(subtitle.getString().isEmpty() ? deadline : subtitle.copy().append(" · ").append(deadline));
    }
}
