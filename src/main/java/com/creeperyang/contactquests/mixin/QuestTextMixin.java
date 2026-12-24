package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** 显示任务文字时优先采用按存档覆写的内容。 */
@Mixin(Quest.class)
public abstract class QuestTextMixin extends QuestObject {
    protected QuestTextMixin(long id) { super(id); }

    @Override
    public String getRawTitle() {
        String title = ((IQuestExtension) (Object) this).contactQuests$getTitleOverrides().get(getQuestFile().getLocale());
        return title != null ? title : super.getRawTitle();
    }

    @Inject(method = "getRawSubtitle", at = @At("HEAD"), cancellable = true, remap = false)
    private void overrideSubtitle(CallbackInfoReturnable<String> cir) {
        String subtitle = ((IQuestExtension) (Object) this).contactQuests$getSubtitleOverrides().get(getQuestFile().getLocale());
        if (subtitle != null) cir.setReturnValue(subtitle);
    }

    @Inject(method = "getRawDescription", at = @At("HEAD"), cancellable = true, remap = false)
    private void overrideDescription(CallbackInfoReturnable<List<String>> cir) {
        List<String> description = ((IQuestExtension) (Object) this).contactQuests$getDescriptionOverrides().get(getQuestFile().getLocale());
        if (description != null) cir.setReturnValue(description);
    }
}
