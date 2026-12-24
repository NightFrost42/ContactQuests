package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.utils.QuestObjectText;
import com.mojang.datafixers.util.Pair;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.util.TextUtils;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** 显示任务的副标题与描述时优先采用按存档覆写的内容。标题的读取方法在父类里是 final，见 {@link QuestTitleMixin}。 */
@Mixin(Quest.class)
public abstract class QuestTextMixin implements IQuestExtension {
    @Shadow(remap = false) @Final private List<String> rawDescription;

    @Override
    public void contactQuests$setNativeDescription(List<String> description) {
        rawDescription.clear();
        if (description != null) rawDescription.addAll(description);
    }

    @Unique
    private String contactQuests$subtitleOverride() {
        return contactQuests$getSubtitleOverrides().get(QuestObjectText.locale(((Quest) (Object) this).getQuestFile()));
    }

    @Unique
    private List<String> contactQuests$descriptionOverride() {
        return contactQuests$getDescriptionOverrides().get(QuestObjectText.locale(((Quest) (Object) this).getQuestFile()));
    }

    @Inject(method = "getRawSubtitle", at = @At("HEAD"), cancellable = true, remap = false)
    private void overrideRawSubtitle(CallbackInfoReturnable<String> cir) {
        String subtitle = contactQuests$subtitleOverride();
        if (subtitle != null) cir.setReturnValue(subtitle);
    }

    @Inject(method = "getSubtitle", at = @At("HEAD"), cancellable = true, remap = false)
    private void overrideSubtitle(CallbackInfoReturnable<Component> cir) {
        String subtitle = contactQuests$subtitleOverride();
        if (subtitle != null) cir.setReturnValue(TextUtils.parseRawText(subtitle));
    }

    @Inject(method = "getRawDescription", at = @At("HEAD"), cancellable = true, remap = false)
    private void overrideRawDescription(CallbackInfoReturnable<List<String>> cir) {
        List<String> description = contactQuests$descriptionOverride();
        if (description != null) cir.setReturnValue(description);
    }

    @Inject(method = "getDescription", at = @At("HEAD"), cancellable = true, remap = false)
    private void overrideDescription(CallbackInfoReturnable<List<Component>> cir) {
        List<String> description = contactQuests$descriptionOverride();
        if (description != null) cir.setReturnValue(description.stream().map(TextUtils::parseRawText).collect(Collectors.toCollection(ArrayList::new)));
    }

    @Inject(method = "buildDescriptionIndex", at = @At("HEAD"), cancellable = true, remap = false)
    private void overridePages(CallbackInfoReturnable<List<Pair<Integer, Integer>>> cir) {
        List<String> description = contactQuests$descriptionOverride();
        if (description == null) return;
        List<Pair<Integer, Integer>> pages = new ArrayList<>();
        int first = 0;
        for (int line = 0; line < description.size(); line++) {
            if (!description.get(line).equals("{@pagebreak}")) continue;
            pages.add(Pair.of(first, line - 1));
            first = line + 1;
        }
        if (first < description.size()) pages.add(Pair.of(first, description.size() - 1));
        cir.setReturnValue(pages);
    }
}
