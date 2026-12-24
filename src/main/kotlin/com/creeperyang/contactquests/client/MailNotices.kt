package com.creeperyang.contactquests.client

import com.creeperyang.contactquests.config.ContactClientConfig
import com.creeperyang.contactquests.mailbox.MailArrivals
import com.creeperyang.contactquests.quest.TagNames
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import net.minecraft.client.Minecraft
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.TranslatableContents
import net.minecraft.sounds.SoundEvents
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.api.distmarker.OnlyIn
import net.minecraftforge.client.event.ClientChatReceivedEvent
import net.minecraftforge.eventbus.api.SubscribeEvent

/** 处理服务器发来的邮件与线索提示：来信时响一声，线索换成给玩家看的名字。 */
@OnlyIn(Dist.CLIENT)
object MailNotices {
    @SubscribeEvent
    fun onSystemMessage(event: ClientChatReceivedEvent.System) {
        val contents = event.message.contents as? TranslatableContents ?: return
        when (contents.key) {
            MailArrivals.ARRIVED, MailArrivals.ARRIVED_MANY -> ring()
            "contactquests.message.tags_unlocked" -> {
                val tags = contents.args.drop(1).ifEmpty { contents.args.toList() }
                    .map { if (it is Component) it.string else it.toString() }
                event.message = TagNames.discovered(tags, ClientQuestFile.canClientPlayerEdit()).withStyle(event.message.style)
            }
        }
    }

    private fun ring() {
        if (!ContactClientConfig.mailSound.get()) return
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_BELL.value(), 1.4f, 0.35f))
    }
}
