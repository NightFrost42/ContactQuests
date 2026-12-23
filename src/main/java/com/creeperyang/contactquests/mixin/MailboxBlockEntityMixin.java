package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.bridge.IMailboxTeamAccessor;
import com.flechazo.contact.common.tileentity.MailboxBlockEntity;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

/** 为 Contact 邮箱方块实体附加队伍 UUID 绑定标记，并随存档和区块数据一起写出。 */
@Mixin(MailboxBlockEntity.class)
public abstract class MailboxBlockEntityMixin implements IMailboxTeamAccessor {
    @Unique
    @Nullable
    private UUID contactQuestsTeamId = null;

    @Override
    public void contactQuests$setTeamId(@Nullable UUID id) {
        this.contactQuestsTeamId = id;
    }

    @Override
    @Nullable
    public UUID contactQuests$getTeamId() {
        return this.contactQuestsTeamId;
    }

    @Inject(method = "saveAdditional", at = @At("TAIL"), remap = false)
    private void onSaveAdditional(@NotNull CompoundTag tag, @NotNull HolderLookup.Provider registries, CallbackInfo ci) {
        if (contactQuestsTeamId != null) {
            tag.putUUID(TEAM_ID_NBT_KEY, contactQuestsTeamId);
        }
    }

    @Inject(method = "loadAdditional", at = @At("TAIL"), remap = false)
    private void onLoadAdditional(@NotNull CompoundTag tag, @NotNull HolderLookup.Provider registries, CallbackInfo ci) {
        contactQuestsTeamId = tag.hasUUID(TEAM_ID_NBT_KEY) ? tag.getUUID(TEAM_ID_NBT_KEY) : null;
    }

    @Inject(method = "getUpdateTag", at = @At("RETURN"), remap = false)
    private void onGetUpdateTag(@NotNull HolderLookup.Provider registries, CallbackInfoReturnable<CompoundTag> cir) {
        CompoundTag tag = cir.getReturnValue();
        if (tag != null && contactQuestsTeamId != null) {
            tag.putUUID(TEAM_ID_NBT_KEY, contactQuestsTeamId);
        }
    }
}
