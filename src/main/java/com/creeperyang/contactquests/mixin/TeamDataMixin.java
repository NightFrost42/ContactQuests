package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.network.SyncTeamExtensionMessage;
import com.creeperyang.contactquests.network.SyncTeamTagsMessage;
import com.creeperyang.contactquests.bridge.IQuestExtension;
import com.creeperyang.contactquests.bridge.ITeamDataExtension;
import com.creeperyang.contactquests.quest.QuestStateEvents;
import dev.ftb.mods.ftbquests.quest.task.Task;
import dev.ftb.mods.ftblibrary.snbt.SNBTCompoundTag;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.TeamData;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import com.creeperyang.contactquests.network.NetworkHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.*;

/** 为 FTB TeamData 挂载解锁 Tag、强制开放/屏蔽任务、明信片/红包动态文案缓存及弹性章节校验规则。 */
@Mixin(TeamData.class)
public class TeamDataMixin implements ITeamDataExtension {

    @Unique
    private final Set<String> contactQuests$unlockedTags = new HashSet<>();

    @Unique
    private final Set<Long> contactQuests$forcedQuests = new HashSet<>();

    @Unique
    private final Set<Long> contactQuests$blockedQuests = new HashSet<>();

    @Unique
    private final Map<Long, String> contactQuests$postcardCache = new HashMap<>();

    @Unique
    private final Map<Long, String> contactQuests$redPacketCache = new HashMap<>();

    @Override
    @Unique
    public boolean contactQuests$unlockTag(String tag) {
        if (tag == null || tag.isBlank() || tag.length() > 128) return false;
        TeamData self = (TeamData) (Object) this;
        QuestStateEvents.begin(self, "tag_grant", tag);
        try {
            if (contactQuests$unlockedTags.add(tag)) return contactQuests$operationTag();
            return false;
        } finally { QuestStateEvents.end(self); }
    }

    @Unique
    private boolean contactQuests$operationTag() {
        TeamData self = (TeamData) (Object) this;
        self.markDirty();
        self.clearCachedProgress();

        if (self.getFile().isServerSide()) {
            SyncTeamTagsMessage msg = new SyncTeamTagsMessage(self.getTeamId(), contactQuests$unlockedTags);

            for (ServerPlayer player : self.getOnlineMembers()) {
                NetworkHandler.sendToPlayer(msg, player);
            }
        }

        return true;
    }

    @Override
    @Unique
    public boolean contactQuests$removeTag(String tag) {
        TeamData self = (TeamData) (Object) this;
        QuestStateEvents.begin(self, "tag_remove", tag);
        try {
            if (contactQuests$unlockedTags.remove(tag)) return contactQuests$operationTag();
            return false;
        } finally { QuestStateEvents.end(self); }
    }

    @Override
    @Unique
    public boolean contactQuests$hasTag(String tag) {
        return contactQuests$unlockedTags.contains(tag);
    }

    @Override
    @Unique
    public boolean contactQuests$forceQuest(long questId) {
        TeamData self = (TeamData) (Object) this;
        QuestStateEvents.begin(self, "script_force");
        try {
            if (contactQuests$forcedQuests.add(questId)) {
                contactQuests$blockedQuests.remove(questId);
                return contactQuests$operationSync();
            }
            return false;
        } finally { QuestStateEvents.end(self); }
    }

    @Override
    @Unique
    public boolean contactQuests$unforceQuest(long questId) {
        if (contactQuests$forcedQuests.remove(questId)) {
            return contactQuests$operationSync();
        }
        return false;
    }

    @Override
    @Unique
    public boolean contactQuests$isQuestForced(long questId) {
        return contactQuests$forcedQuests.contains(questId);
    }

    @Override
    @Unique
    public boolean contactQuests$blockQuest(long questId) {
        TeamData self = (TeamData) (Object) this;
        QuestStateEvents.begin(self, "script_block");
        try {
            if (contactQuests$blockedQuests.add(questId)) {
                contactQuests$forcedQuests.remove(questId);
                return contactQuests$operationSync();
            }
            return false;
        } finally { QuestStateEvents.end(self); }
    }

    @Override
    @Unique
    public boolean contactQuests$unblockQuest(long questId) {
        TeamData self = (TeamData) (Object) this;
        QuestStateEvents.begin(self, "script_unblock");
        try {
            if (contactQuests$blockedQuests.remove(questId)) return contactQuests$operationSync();
            return false;
        } finally { QuestStateEvents.end(self); }
    }

    @Inject(
            method = "claimReward(Lnet/minecraft/server/level/ServerPlayer;Ldev/ftb/mods/ftbquests/quest/reward/Reward;ZJ)V",
            at = @At("HEAD"),
            cancellable = true,
            remap = false
    )
    private void contactQuests$guardChoiceRewardClaim(
            ServerPlayer player,
            dev.ftb.mods.ftbquests.quest.reward.Reward reward,
            boolean notify,
            long time,
            CallbackInfo ci
    ) {
        if (reward instanceof com.creeperyang.contactquests.quest.reward.ParcelChoiceReward choiceReward
                && com.creeperyang.contactquests.data.ChoiceRewardSavedData.authorized(player, choiceReward) == null) {
            ci.cancel();
        }
    }

    @Inject(method = "setCompleted", at = @At("HEAD"), remap = false)
    private void completionMutationHead(long id, Date date, CallbackInfoReturnable<Boolean> cir) {
        QuestStateEvents.begin((TeamData) (Object) this, date == null ? "native_reset" : "native_complete");
    }

    @Inject(method = "setCompleted", at = @At("RETURN"), remap = false)
    private void completionMutationReturn(long id, Date date, CallbackInfoReturnable<Boolean> cir) {
        QuestStateEvents.end((TeamData) (Object) this);
    }

    @Inject(method = "setProgress", at = @At("HEAD"), remap = false)
    private void taskMutationHead(Task task, long progress, CallbackInfo ci) {
        QuestStateEvents.begin((TeamData) (Object) this, progress == 0 ? "native_reset" : "native_progress");
    }

    @Inject(method = "setProgress", at = @At("RETURN"), remap = false)
    private void taskMutationReturn(Task task, long progress, CallbackInfo ci) {
        QuestStateEvents.end((TeamData) (Object) this);
    }

    @Override
    @Unique
    public boolean contactQuests$isQuestBlocked(long questId) {
        return contactQuests$blockedQuests.contains(questId);
    }

    @Override
    @Unique
    public Collection<Long> contactQuests$getForcedQuests() {
        return Collections.unmodifiableSet(contactQuests$forcedQuests);
    }

    @Override
    @Unique
    public Collection<Long> contactQuests$getBlockedQuests() {
        return Collections.unmodifiableSet(contactQuests$blockedQuests);
    }

    @Override
    @Unique
    public void contactQuests$setForcedQuests(Collection<Long> ids) {
        contactQuests$forcedQuests.clear();
        contactQuests$forcedQuests.addAll(ids);
    }

    @Override
    @Unique
    public void contactQuests$setBlockedQuests(Collection<Long> ids) {
        contactQuests$blockedQuests.clear();
        contactQuests$blockedQuests.addAll(ids);
    }

    @Override
    @Unique
    public String contactQuests$getPostcardText(long taskId) {
        return contactQuests$postcardCache.get(taskId);
    }

    @Override
    @Unique
    public void contactQuests$setPostcardText(long taskId, String text) {
        if (!Objects.equals(contactQuests$postcardCache.get(taskId), text)) {
            contactQuests$postcardCache.put(taskId, Objects.requireNonNullElse(text, ""));
            contactQuests$operationSync();
        }
    }

    @Override
    @Unique
    public Map<Long, String> contactQuests$getAllPostcardTexts() {
        return Collections.unmodifiableMap(contactQuests$postcardCache);
    }

    @Override
    @Unique
    public void contactQuests$setAllPostcardTexts(Map<Long, String> texts) {
        contactQuests$postcardCache.clear();
        contactQuests$postcardCache.putAll(texts);
    }

    @Override
    @Unique
    public String contactQuests$getRedPacketBlessing(long taskId) {
        return contactQuests$redPacketCache.get(taskId);
    }

    @Override
    @Unique
    public void contactQuests$setRedPacketBlessing(long taskId, String text) {
        if (!Objects.equals(contactQuests$redPacketCache.get(taskId), text)) {
            contactQuests$redPacketCache.put(taskId, Objects.requireNonNullElse(text, ""));
            contactQuests$operationSync();
        }
    }

    @Override
    @Unique
    public Map<Long, String> contactQuests$getAllRedPacketBlessings() {
        return Collections.unmodifiableMap(contactQuests$redPacketCache);
    }

    @Override
    @Unique
    public void contactQuests$setAllRedPacketBlessings(Map<Long, String> texts) {
        contactQuests$redPacketCache.clear();
        contactQuests$redPacketCache.putAll(texts);
    }

    @Override
    @Unique
    public void contactQuests$updateTexts(Map<Long, String> postcards, Map<Long, String> redPackets) {
        if (contactQuests$postcardCache.equals(postcards) && contactQuests$redPacketCache.equals(redPackets)) return;
        contactQuests$setAllPostcardTexts(postcards);
        contactQuests$setAllRedPacketBlessings(redPackets);
        contactQuests$operationSync();
    }

    @Unique
    private boolean contactQuests$operationSync() {
        TeamData self = (TeamData) (Object) this;
        self.markDirty();
        self.clearCachedProgress();

        if (self.getFile().isServerSide()) {
            SyncTeamExtensionMessage msg = new SyncTeamExtensionMessage(
                    self.getTeamId(),
                    contactQuests$unlockedTags,
                    contactQuests$forcedQuests,
                    contactQuests$blockedQuests,
                    contactQuests$postcardCache,
                    contactQuests$redPacketCache
            );

            for (ServerPlayer player : self.getOnlineMembers()) {
                NetworkHandler.sendToPlayer(msg, player);
            }
        }
        return true;
    }

    @Override
    @Unique
    public java.util.Collection<String> contactQuests$getTags() {
        return java.util.Collections.unmodifiableSet(contactQuests$unlockedTags);
    }

    /** 建队或加入队伍时 FTB 只合并自己的进度；标签与脚本状态也要跟着走，否则已解锁的任务会重新锁上。 */
    @Inject(method = {"copyData", "mergeData"}, at = @At("TAIL"), remap = false)
    private void contactQuests$carryOverExtension(TeamData from, CallbackInfo ci) {
        if (!(from instanceof ITeamDataExtension source) || (Object) from == this) return;
        boolean changed = contactQuests$unlockedTags.addAll(source.contactQuests$getTags());
        // 同一任务两边状态相反时，以目标队伍原有的状态为准。
        for (long id : source.contactQuests$getForcedQuests()) {
            if (!contactQuests$blockedQuests.contains(id)) changed |= contactQuests$forcedQuests.add(id);
        }
        for (long id : source.contactQuests$getBlockedQuests()) {
            if (!contactQuests$forcedQuests.contains(id)) changed |= contactQuests$blockedQuests.add(id);
        }
        if (changed) contactQuests$operationSync();
    }

    @Inject(method = "areDependenciesComplete", at = @At("RETURN"), cancellable = true, remap = false)
    private void injectAreDependenciesComplete(Quest quest, CallbackInfoReturnable<Boolean> cir) {
        long id = quest.id;
        if (contactQuests$isQuestForced(id)) {
            cir.setReturnValue(true);
            return;
        }
        if (contactQuests$isQuestBlocked(id)) {
            cir.setReturnValue(false);
            return;
        }

        if (Boolean.TRUE.equals(cir.getReturnValue())) {
            Object questObj = quest;
            if (questObj instanceof IQuestExtension) {
                if (((IQuestExtension) questObj).contactQuests$isLockedByMutex((TeamData) (Object) this)) {
                    cir.setReturnValue(false);
                }

                if (((IQuestExtension) questObj).contactQuests$areTagsMet((TeamData) (Object) this)) {
                    cir.setReturnValue(false);
                }
            }
        }
    }

    @Inject(method = "canStartTasks(Ldev/ftb/mods/ftbquests/quest/Quest;)Z", at = @At("RETURN"), cancellable = true, remap = false)
    private void checkContactRulesInFlexibleChapters(Quest quest, CallbackInfoReturnable<Boolean> cir) {
        // FTB 的 FLEXIBLE（自由）章节进度模式会跳过原生前置依赖检查，但显式的 Contact 互斥锁定与 Tag 前置在提交时依然必须生效。
        if (!Boolean.TRUE.equals(cir.getReturnValue()) || contactQuests$isQuestForced(quest.id)) return;
        if (contactQuests$isQuestBlocked(quest.id)
                || (Object) quest instanceof IQuestExtension ext
                && (ext.contactQuests$isLockedByMutex((TeamData) (Object) this)
                || ext.contactQuests$areTagsMet((TeamData) (Object) this))) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "getCannotStartReason", at = @At("HEAD"), cancellable = true, remap = false)
    private void injectGetCannotStartReason(Quest quest, CallbackInfoReturnable<Component> cir) {
        if (contactQuests$isQuestBlocked(quest.id)) {
            cir.setReturnValue(Component.translatable("contactquests.quest.locked.script").withStyle(ChatFormatting.RED));
            return;
        }
        if (contactQuests$isQuestForced(quest.id)) return;
        Object questObj = quest;
        if (questObj instanceof IQuestExtension ext) {
            if (ext.contactQuests$isLockedByMutex((TeamData) (Object) this)) {
                List<String> mutexTasks = ext.contactQuests$getMutexTasks();
                String tagsStr = String.join(", ", mutexTasks);
                cir.setReturnValue(Component.translatable("contactquests.quest.locked.mutex_tasks", tagsStr)
                        .withStyle(ChatFormatting.RED));
                return;
            }

            if (ext.contactQuests$areTagsMet((TeamData) (Object) this)) {
                List<String> missingTags = ext.contactQuests$getRequiredTags().stream()
                        .filter(tag -> !contactQuests$hasTag(tag)).toList();
                String tagsStr = String.join(", ", missingTags);
                cir.setReturnValue(Component.translatable("contactquests.quest.locked.missing_tags", tagsStr)
                        .withStyle(ChatFormatting.RED));
            }
        }
    }

    @Inject(method = "serializeNBT", at = @At("RETURN"), remap = false)
    private void injectSerializeNBT(CallbackInfoReturnable<SNBTCompoundTag> cir) {
        SNBTCompoundTag tag = cir.getReturnValue();
        if (!contactQuests$unlockedTags.isEmpty()) {
            ListTag list = new ListTag();
            contactQuests$unlockedTags.forEach(t -> list.add(StringTag.valueOf(t)));
            tag.put("ContactQuestsUnlockedTags", list);
        }
        if (!contactQuests$forcedQuests.isEmpty()) {
            ListTag list = new ListTag();
            contactQuests$forcedQuests.forEach(id -> list.add(LongTag.valueOf(id)));
            tag.put("ContactQuestsForcedQuests", list);
        }
        if (!contactQuests$blockedQuests.isEmpty()) {
            ListTag list = new ListTag();
            contactQuests$blockedQuests.forEach(id -> list.add(LongTag.valueOf(id)));
            tag.put("ContactQuestsBlockedQuests", list);
        }
        if (!contactQuests$postcardCache.isEmpty()) {
            CompoundTag pcTag = new CompoundTag();
            contactQuests$postcardCache.forEach((k, v) -> pcTag.putString(String.valueOf(k), v));
            tag.put("ContactQuestsPostcardCache", pcTag);
        }
        if (!contactQuests$redPacketCache.isEmpty()) {
            CompoundTag rpTag = new CompoundTag();
            contactQuests$redPacketCache.forEach((k, v) -> rpTag.putString(String.valueOf(k), v));
            tag.put("ContactQuestsRedPacketCache", rpTag);
        }
    }

    @Inject(method = "deserializeNBT", at = @At("TAIL"), remap = false)
    private void injectDeserializeNBT(SNBTCompoundTag nbt, CallbackInfo ci) {
        contactQuests$unlockedTags.clear();
        if (nbt.contains("ContactQuestsUnlockedTags")) {
            ListTag list = nbt.getList("ContactQuestsUnlockedTags", Tag.TAG_STRING);
            list.forEach(t -> contactQuests$unlockedTags.add(t.getAsString()));
        }

        contactQuests$forcedQuests.clear();
        if (nbt.contains("ContactQuestsForcedQuests")) {
            ListTag list = nbt.getList("ContactQuestsForcedQuests", Tag.TAG_LONG);
            list.forEach(t -> contactQuests$forcedQuests.add(((LongTag) t).getAsLong()));
        }

        contactQuests$blockedQuests.clear();
        if (nbt.contains("ContactQuestsBlockedQuests")) {
            ListTag list = nbt.getList("ContactQuestsBlockedQuests", Tag.TAG_LONG);
            list.forEach(t -> contactQuests$blockedQuests.add(((LongTag) t).getAsLong()));
        }

        contactQuests$postcardCache.clear();
        if (nbt.contains("ContactQuestsPostcardCache")) {
            CompoundTag pcTag = nbt.getCompound("ContactQuestsPostcardCache");
            for (String key : pcTag.getAllKeys()) {
                try {
                    long id = Long.parseLong(key);
                    contactQuests$postcardCache.put(id, pcTag.getString(key));
                } catch (NumberFormatException ignored) {
                }
            }
        }

        contactQuests$redPacketCache.clear();
        if (nbt.contains("ContactQuestsRedPacketCache")) {
            CompoundTag rpTag = nbt.getCompound("ContactQuestsRedPacketCache");
            for (String key : rpTag.getAllKeys()) {
                try {
                    long id = Long.parseLong(key);
                    contactQuests$redPacketCache.put(id, rpTag.getString(key));
                } catch (NumberFormatException ignored) {
                }
            }
        }
    }

    @Inject(method = "write", at = @At("TAIL"), remap = false)
    private void injectWrite(FriendlyByteBuf buffer, boolean self, CallbackInfo ci) {
        buffer.writeVarInt(contactQuests$unlockedTags.size());
        contactQuests$unlockedTags.forEach(buffer::writeUtf);

        buffer.writeVarInt(contactQuests$forcedQuests.size());
        contactQuests$forcedQuests.forEach(buffer::writeLong);

        buffer.writeVarInt(contactQuests$blockedQuests.size());
        contactQuests$blockedQuests.forEach(buffer::writeLong);

        buffer.writeVarInt(contactQuests$postcardCache.size());
        contactQuests$postcardCache.forEach((k, v) -> {
            buffer.writeLong(k);
            buffer.writeUtf(v);
        });

        buffer.writeVarInt(contactQuests$redPacketCache.size());
        contactQuests$redPacketCache.forEach((k, v) -> {
            buffer.writeLong(k);
            buffer.writeUtf(v);
        });
    }

    @Inject(method = "read", at = @At("TAIL"), remap = false)
    private void injectReadNetData(FriendlyByteBuf buffer, boolean self, CallbackInfo ci) {
        int size = buffer.readVarInt();
        contactQuests$unlockedTags.clear();
        for (int i = 0; i < size; i++) {
            contactQuests$unlockedTags.add(buffer.readUtf());
        }

        int forcedSize = buffer.readVarInt();
        contactQuests$forcedQuests.clear();
        for (int i = 0; i < forcedSize; i++) {
            contactQuests$forcedQuests.add(buffer.readLong());
        }

        int blockedSize = buffer.readVarInt();
        contactQuests$blockedQuests.clear();
        for (int i = 0; i < blockedSize; i++) {
            contactQuests$blockedQuests.add(buffer.readLong());
        }

        int pcSize = buffer.readVarInt();
        contactQuests$postcardCache.clear();
        for (int i = 0; i < pcSize; i++) {
            contactQuests$postcardCache.put(buffer.readLong(), buffer.readUtf());
        }

        int rpSize = buffer.readVarInt();
        contactQuests$redPacketCache.clear();
        for (int i = 0; i < rpSize; i++) {
            contactQuests$redPacketCache.put(buffer.readLong(), buffer.readUtf());
        }
    }
}
