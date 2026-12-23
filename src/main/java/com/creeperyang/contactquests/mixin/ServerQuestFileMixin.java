package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.ContactQuests;
import com.creeperyang.contactquests.compat.kubejs.SavedOverrideBaselines;
import com.creeperyang.contactquests.data.DataManager;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.nio.file.Path;
import net.minecraft.core.HolderLookup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerQuestFile.class)
public abstract class ServerQuestFileMixin {
    @Inject(method = "markDirty", at = @At("HEAD"), remap = false)
    private void contactQuests$markTargetsDirty(CallbackInfo ci) {
        DataManager.invalidateTargets();
    }

    /** 按存档覆写的值只属于当前世界；写共用的任务文件时换回原值。 */
    @Redirect(method = "saveNow", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftbquests/quest/ServerQuestFile;writeDataFull(Ljava/nio/file/Path;Lnet/minecraft/core/HolderLookup$Provider;)V"),
            remap = false)
    private void contactQuests$writeWithoutSavedOverrides(ServerQuestFile file, Path folder, HolderLookup.Provider provider) {
        SavedOverrideBaselines.writeGlobal(file, () -> file.writeDataFull(folder, provider));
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
