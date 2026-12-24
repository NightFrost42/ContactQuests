package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.ContactQuests;
import com.creeperyang.contactquests.data.DataManager;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 任务文件改动后刷新收件人索引。没有接入时，{@link DataManager} 会改为定时刷新。 */
@Mixin(ServerQuestFile.class)
public abstract class ServerQuestFileMixin {
    @Inject(method = "markDirty", at = @At("HEAD"), remap = false)
    private void contactQuests$markTargetsDirty(CallbackInfo ci) {
        DataManager.invalidateTargets();
    }

    /** `/ftbquests reload` 会换掉全部任务对象，当前存档的覆写和收件人索引都要重新套用。 */
    @Inject(method = "load(ZZ)V", at = @At("TAIL"), remap = false)
    private void contactQuests$afterLoad(boolean quests, boolean progression, CallbackInfo ci) {
        if (quests) ContactQuests.INSTANCE.onQuestFileLoaded((ServerQuestFile) (Object) this);
    }

    @Inject(method = "saveNow", at = @At("TAIL"), remap = false)
    private void contactQuests$refreshTargets(CallbackInfo ci) {
        if (ServerQuestFile.INSTANCE != null) {
            try {
                DataManager.INSTANCE.ensureTargetsFresh();
            } catch (Exception exception) {
                ContactQuests.error("Failed to refresh ContactQuests addressees after saving", exception);
            }
        }
    }
}
