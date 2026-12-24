package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.compat.contact.ContactCompat;
import com.creeperyang.contactquests.mailbox.PostboxRouting;
import com.flechazo.contact.helper.NetworkHelper;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 玩家在邮筒点击寄出时，先由本模组处理寄给 NPC 的信。 */
@Mixin(NetworkHelper.class)
public abstract class PostboxEnquiryMixin {
    @Inject(method = "handleNormalEnquiry", at = @At("HEAD"), cancellable = true, remap = false)
    private static void contactQuests$sendToNpc(ServerPlayer player, String lowerIn, String nameIn, boolean shouldSend, CallbackInfo ci) {
        if (shouldSend && ContactCompat.call(ContactCompat.Feature.SENDING, false, () -> PostboxRouting.send(player, nameIn))) ci.cancel();
    }
}
