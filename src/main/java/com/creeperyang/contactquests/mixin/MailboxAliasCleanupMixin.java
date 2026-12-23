package com.creeperyang.contactquests.mixin;

import com.flechazo.contact.common.storage.PlayerMailboxData;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** 读盘时清理旧版本留下的邮箱别名，不影响邮件内容。 */
@Mixin(PlayerMailboxData.class)
public abstract class MailboxAliasCleanupMixin {
    @Shadow(remap = false) @Final
    private Map<UUID, GlobalPos> uuidToLocation;
    @Shadow(remap = false) @Final
    private Map<GlobalPos, UUID> locationToPlayer;

    @Inject(method = "readFromNBT", at = @At("TAIL"), remap = false)
    private void removeLegacyAliases(CompoundTag tag, HolderLookup.Provider provider, CallbackInfo ci) {
        // 旧版本可能留下个人与队伍同时指向同一邮箱的双向别名；读盘时仅保留 Contact 真实反向拥有者（邮件内容不受影响）。
        uuidToLocation.entrySet().removeIf(entry ->
                !Objects.equals(locationToPlayer.get(entry.getValue()), entry.getKey()));
    }
}
