package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.bridge.IInlineQuestTextOwner;
import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.quest.QuestRules;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.TeamData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 为 FTB Quest 保存并同步标签、互斥条件和按存档覆写的文字。这部分关系到存档，不允许单独失效。 */
@Mixin(Quest.class)
public abstract class QuestMixin implements IQuestExtension, IInlineQuestTextOwner {
    @Unique private boolean contactQuests$localInlineText;
    @Unique private final QuestRules contactQuests$rules = new QuestRules();
    @Unique private final Map<String, List<String>> contactQuests$descOverrides = new HashMap<>();
    @Unique private final Map<String, String> contactQuests$titleOverrides = new HashMap<>();
    @Unique private final Map<String, String> contactQuests$subtitleOverrides = new HashMap<>();

    @Override public boolean contactQuests$usesLocalInlineText() { return contactQuests$localInlineText; }
    @Override public void contactQuests$setLocalInlineText(boolean enabled) { contactQuests$localInlineText = enabled; }
    @Override public QuestRules contactQuests$getRules() { return contactQuests$rules; }
    @Override public Map<String, String> contactQuests$getTitleOverrides() { return contactQuests$titleOverrides; }
    @Override public Map<String, String> contactQuests$getSubtitleOverrides() { return contactQuests$subtitleOverrides; }
    @Override public Map<String, List<String>> contactQuests$getDescriptionOverrides() { return contactQuests$descOverrides; }

    @Unique
    private Quest contactQuests$self() { return (Quest) (Object) this; }

    @Override
    public List<String> contactQuests$getMutexTasks() {
        return contactQuests$rules.mutexTargets(contactQuests$self().getQuestFile()).stream().map(it -> it.getTitle().getString()).toList();
    }

    @Override
    public boolean contactQuests$isLockedByMutex(TeamData data) {
        return contactQuests$rules.lockedByMutex(contactQuests$self().getQuestFile(), data);
    }

    @Inject(method = "writeData", at = @At("TAIL"), remap = false)
    private void writeRules(CompoundTag nbt, HolderLookup.Provider provider, CallbackInfo ci) { contactQuests$rules.save(nbt); }

    @Inject(method = "readData", at = @At("TAIL"), remap = false)
    private void readRules(CompoundTag nbt, HolderLookup.Provider provider, CallbackInfo ci) { contactQuests$rules.load(nbt); }

    @Inject(method = "writeNetData", at = @At("TAIL"), remap = false)
    private void writeRulesNet(RegistryFriendlyByteBuf buffer, CallbackInfo ci) { contactQuests$rules.write(buffer); }

    @Inject(method = "readNetData", at = @At("TAIL"), remap = false)
    private void readRulesNet(RegistryFriendlyByteBuf buffer, CallbackInfo ci) { contactQuests$rules.read(buffer); }
}
