package com.creeperyang.contactquests.test.mixin;

import com.creeperyang.contactquests.test.ContactQuestsBoundaryTests;
import com.flechazo.contact.common.storage.PlayerMailboxData;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

@Mixin(PlayerMailboxData.class)
public abstract class TestMailboxWriteMixin {
    @Inject(method = "setMailboxData", at = @At("HEAD"), cancellable = true, remap = false)
    private void cancelTestWrite(UUID owner, ResourceKey<Level> dimension, BlockPos pos, CallbackInfo ci) {
        if (ContactQuestsBoundaryTests.cancelMailboxWrite(owner)) ci.cancel();
    }
}
