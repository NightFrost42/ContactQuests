package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.compat.contact.ContactCompat;
import com.creeperyang.contactquests.mailbox.PostboxRouting;
import com.flechazo.contact.helper.NetworkHelper;
import com.flechazo.contact.platform.PlatformHelper;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 其他模组或脚本直接调用 Contact 寄信时，同样把寄给 NPC 的信交给本模组。 */
@Mixin(NetworkHelper.class)
public abstract class PostboxSendMixin {
    @Inject(method = "handleSendMail", at = @At("HEAD"), cancellable = true, remap = false)
    private static void contactQuests$routeMail(ServerPlayer player, String recipientName, int deliveryTicks, CallbackInfo ci) {
        boolean handled = ContactCompat.call(ContactCompat.Feature.SENDING, false, () -> PostboxRouting.intercept(player, recipientName));
        // Contact 会给未知收件人写入空 UUID，之后整份邮箱存档都无法保存。
        if (handled || ContactCompat.attempt(ContactCompat.Feature.SENDING, false,
                () -> PlatformHelper.getNameToUUID().get(recipientName) == null)) ci.cancel();
    }
}
