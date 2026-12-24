package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.compat.kubejs.SavedOverrideBaselines;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import net.minecraft.core.HolderLookup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.nio.file.Path;

/** 按存档覆写的值只属于当前世界；写共用的任务文件时换回原值。 */
@Mixin(ServerQuestFile.class)
public abstract class SavedOverrideMixin {
    @Redirect(method = "saveNow", at = @At(value = "INVOKE",
            target = "Ldev/ftb/mods/ftbquests/quest/ServerQuestFile;writeDataFull(Ljava/nio/file/Path;Lnet/minecraft/core/HolderLookup$Provider;)V"),
            remap = false)
    private void writeWithoutSavedOverrides(ServerQuestFile file, Path folder, HolderLookup.Provider provider) {
        SavedOverrideBaselines.writeGlobal(file, () -> file.writeDataFull(folder, provider));
    }
}
