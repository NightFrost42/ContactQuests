package com.creeperyang.contactquests.mixin;

import com.creeperyang.contactquests.compat.contact.ContactCompat;
import com.creeperyang.contactquests.mailbox.PostboxRouting;
import com.flechazo.contact.helper.NetworkHelper;
import com.flechazo.contact.network.AddresseeDataMessage;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.ArrayList;
import java.util.List;

/** 在 Contact 发回收件人候选列表时加入 NPC，不依赖它方法内部的局部变量顺序。 */
@Mixin(NetworkHelper.class)
public abstract class PostboxRecipientsMixin {
    @Redirect(
            method = "handleNormalEnquiry",
            at = @At(value = "NEW", target = "(Ljava/util/List;Ljava/util/List;)Lcom/flechazo/contact/network/AddresseeDataMessage;"),
            remap = false
    )
    private static AddresseeDataMessage contactQuests$addNpcRecipients(List<String> names, List<Integer> ticks, ServerPlayer player, String lowerIn) {
        return ContactCompat.call(ContactCompat.Feature.RECIPIENTS, new AddresseeDataMessage(names, ticks), () -> {
            var allNames = new ArrayList<>(names);
            var allTicks = new ArrayList<>(ticks);
            PostboxRouting.addRecipients(player, lowerIn, allNames, allTicks);
            return new AddresseeDataMessage(allNames, allTicks);
        });
    }
}
