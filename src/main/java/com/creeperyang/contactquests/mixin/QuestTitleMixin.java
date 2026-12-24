package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.utils.QuestObjectText;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.util.TextUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 显示任务标题时优先采用按存档覆写的内容。这些方法是 final，只能在父类上注入。 */
@Mixin(QuestObjectBase.class)
public abstract class QuestTitleMixin {
    @Unique
    private String contactQuests$titleOverride() {
        return (Object) this instanceof IQuestExtension quest
                ? quest.contactQuests$getTitleOverrides().get(QuestObjectText.locale(((QuestObjectBase) (Object) this).getQuestFile())) : null;
    }

    @Inject(method = "getRawTitle", at = @At("HEAD"), cancellable = true, remap = false)
    private void overrideRawTitle(CallbackInfoReturnable<String> cir) {
        String title = contactQuests$titleOverride();
        if (title != null) cir.setReturnValue(title);
    }

    @Inject(method = "getTitle", at = @At("HEAD"), cancellable = true, remap = false)
    private void overrideTitle(CallbackInfoReturnable<Component> cir) {
        String title = contactQuests$titleOverride();
        if (title != null) cir.setReturnValue(TextUtils.parseRawText(title));
    }

    @Inject(method = "getMutableTitle", at = @At("HEAD"), cancellable = true, remap = false)
    private void overrideMutableTitle(CallbackInfoReturnable<MutableComponent> cir) {
        String title = contactQuests$titleOverride();
        if (title != null) cir.setReturnValue(TextUtils.parseRawText(title).copy());
    }
}
