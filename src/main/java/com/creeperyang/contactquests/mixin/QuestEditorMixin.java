package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.compat.ftb.FtbCompat;
import com.creeperyang.contactquests.config.TagConfig;
import com.creeperyang.contactquests.quest.DependencyMode;
import com.creeperyang.contactquests.quest.MutexMode;
import dev.ftb.mods.ftblibrary.config.ConfigGroup;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.QuestObject;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.util.ConfigQuestObject;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Predicate;

/** 在任务编辑界面加入标签与互斥设置。 */
@Mixin(Quest.class)
public abstract class QuestEditorMixin {
    @Inject(method = "fillConfigGroup", at = @At("TAIL"), remap = false)
    private void addRuleSettings(ConfigGroup config, CallbackInfo ci) {
        FtbCompat.run(FtbCompat.Feature.EDITOR, () -> contactQuests$fillRules(config));
    }

    @Unique
    private void contactQuests$fillRules(ConfigGroup config) {
        Quest quest = (Quest) (Object) this;
        var rules = ((IQuestExtension) (Object) this).contactQuests$getRules();
        ConfigGroup tags = config.getOrCreateSubgroup("contact_quests_tags");
        tags.setNameKey("contactquests.config.group");
        tags.addList("required_tags", rules.requiredTags, new TagConfig(quest.getQuestFile(), rules.requiredTags), v -> {
            var chosen = java.util.List.copyOf(v);
            rules.requiredTags.clear();
            rules.requiredTags.addAll(chosen);
        }, "").setNameKey("contactquests.config.required_tags");
        tags.addEnum("mode", rules.tagMode, v -> rules.tagMode = v, DependencyMode.NAME_MAP).setNameKey("contactquests.config.tag_mode");
        tags.addBool("hide_without_tags", rules.hideWithoutTags, v -> rules.hideWithoutTags = v, false)
                .setNameKey("contactquests.config.hide_without_tags");

        ConfigGroup mutex = config.getOrCreateSubgroup("contact_quests_mutex");
        mutex.setNameKey("contactquests.config.mutex_group");
        Predicate<QuestObjectBase> selectable = object -> object instanceof QuestObject && object != quest
                && !quest.getTasks().contains(object) && object != quest.getQuestFile() && object != quest.getChapter();
        mutex.addList("mutex_refs", rules.mutexTargets(quest.getQuestFile()), new ConfigQuestObject<>(selectable), v -> {
            rules.mutexIds.clear();
            for (QuestObject object : v) {
                if (object != null) rules.mutexIds.add(object.getCodeString());
            }
        }, null).setNameKey("contactquests.config.mutex_refs");
        mutex.addEnum("mutex_mode", rules.mutexMode, v -> rules.mutexMode = v, MutexMode.NAME_MAP).setNameKey("contactquests.config.mutex_mode");
        mutex.addInt("mutex_count", rules.mutexCount, v -> rules.mutexCount = v, 1, 1, Integer.MAX_VALUE)
                .setNameKey("contactquests.config.mutex_count");
        mutex.addBool("hide_if_locked", rules.hideIfLocked, v -> rules.hideIfLocked = v, false).setNameKey("contactquests.config.hide_if_locked");
    }
}
