package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.compat.contact.ContactCompat;
import com.creeperyang.contactquests.mailbox.TeamMailboxBinding;
import com.flechazo.contact.common.storage.PlayerMailboxData;
import com.flechazo.contact.platform.PlatformHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Objects;
import java.util.Map;
import java.util.UUID;

/** 保护已绑定邮箱不被他人覆写归属，并在归属变更时同步方块上的队伍标记。 */
@Mixin(PlayerMailboxData.class)
public abstract class PlayerMailboxDataMixin {
    @Shadow(remap = false)
    public abstract UUID getMailboxOwner(ResourceKey<Level> dimension, BlockPos pos);

    @Shadow(remap = false) @Final
    private Map<UUID, GlobalPos> uuidToLocation;

    @Unique
    private GlobalPos contactQuests$previousLocation;

    @Inject(method = "setMailboxData", at = @At("HEAD"), cancellable = true, remap = false)
    private void preventChangingOwner(UUID owner, ResourceKey<Level> dimension, BlockPos pos, CallbackInfo ci) {
        UUID existing = getMailboxOwner(dimension, pos);
        contactQuests$previousLocation = null;
        if (owner == null || existing != null && !Objects.equals(existing, owner)) {
            ci.cancel();
        } else {
            // 在 Contact 覆写坐标映射前先记录原邮箱位置，便于随后刷新旧邮箱的团队视觉标记。
            contactQuests$previousLocation = uuidToLocation.get(owner);
        }
    }

    @Inject(method = "setMailboxData", at = @At("TAIL"), remap = false)
    private void syncSetMarker(UUID owner, ResourceKey<Level> dimension, BlockPos pos, CallbackInfo ci) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !contactQuests$isInUse()) return;
        GlobalPos previous = contactQuests$previousLocation;
        contactQuests$previousLocation = null;
        if (previous != null && !previous.equals(GlobalPos.of(dimension, pos))) {
            var previousLevel = server.getLevel(previous.dimension());
            if (previousLevel != null && previousLevel.hasChunkAt(previous.pos())) {
                TeamMailboxBinding.refresh(previousLevel, previous.pos());
            }
        }
        var level = server.getLevel(dimension);
        if (level != null && level.hasChunkAt(pos)) TeamMailboxBinding.refresh(level, pos);
    }

    @Inject(method = "removeMailboxData", at = @At("TAIL"), remap = false)
    private void syncRemovedMarker(GlobalPos pos, CallbackInfo ci) {
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !contactQuests$isInUse()) return;
        var level = server.getLevel(pos.dimension());
        if (level != null && level.hasChunkAt(pos.pos())) TeamMailboxBinding.refresh(level, pos.pos());
    }

    /** 读盘时可能存在临时对象，只处理当前世界正在使用的那一份。 */
    @Unique
    private boolean contactQuests$isInUse() {
        return (Object) this == ContactCompat.attempt(ContactCompat.Feature.MAILBOX, null, PlatformHelper::data);
    }

}
