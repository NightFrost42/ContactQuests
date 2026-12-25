package com.creeperyang.contactquests.client

import com.creeperyang.contactquests.client.gui.CollectorScreen
import com.creeperyang.contactquests.client.gui.ContactConfigScreen
import com.creeperyang.contactquests.client.gui.DispatcherScreen
import com.creeperyang.contactquests.client.gui.MailLogScreen
import com.creeperyang.contactquests.client.renderer.MailboxGlobalRenderer
import com.creeperyang.contactquests.client.util.ParcelAutoFiller
import com.creeperyang.contactquests.client.util.PostcardAutoFiller
import com.creeperyang.contactquests.client.util.RecipientFiller
import com.creeperyang.contactquests.client.util.RedPacketAutoFiller
import com.creeperyang.contactquests.config.ContactClientConfig
import com.creeperyang.contactquests.registry.ModMachines
import com.mojang.blaze3d.platform.InputConstants
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import dev.ftb.mods.ftbquests.client.GuiProviders
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.neoforged.api.distmarker.Dist
import net.neoforged.api.distmarker.OnlyIn
import net.neoforged.fml.ModLoadingContext
import net.neoforged.fml.config.ModConfig
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent
import net.neoforged.neoforge.client.gui.IConfigScreenFactory
import net.neoforged.neoforge.client.event.ScreenEvent
import net.neoforged.neoforge.common.NeoForge
import thedarkcolour.kotlinforforge.neoforge.forge.MOD_BUS

@OnlyIn(Dist.CLIENT)
object ContactQuestsClient {
    /** 直接打开邮件记录，默认不占用按键。 */
    val mailLogKey = KeyMapping("key.contactquests.mail_log", InputConstants.UNKNOWN.value, "key.categories.contactquests")

    fun init() {
        ModLoadingContext.get().activeContainer.registerConfig(
            ModConfig.Type.CLIENT,
            ContactClientConfig.SPEC,
            "contactquests/contactquests-client.toml"
        )
        MOD_BUS.addListener(::onClientSetup)
        MOD_BUS.addListener<RegisterKeyMappingsEvent> { it.register(mailLogKey) }
        MOD_BUS.addListener<RegisterMenuScreensEvent> {
            it.register(ModMachines.COLLECTOR_MENU.get(), ::CollectorScreen)
            it.register(ModMachines.DISPATCHER_MENU.get(), ::DispatcherScreen)
        }
        NeoForge.EVENT_BUS.addListener<ClientTickEvent.Post> { openMailLog() }

        ModLoadingContext.get().registerExtensionPoint(
            IConfigScreenFactory::class.java
        ) {
            IConfigScreenFactory { _, parent ->
                ContactConfigScreen(parent)
            }
        }

        NeoForge.EVENT_BUS.addListener<net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut> {
            ClientMailStatus.clear()
            RecipientFiller.clear()
        }
        NeoForge.EVENT_BUS.register(ParcelAutoFiller)
        NeoForge.EVENT_BUS.register(RedPacketAutoFiller)
        NeoForge.EVENT_BUS.register(PostcardAutoFiller)
        NeoForge.EVENT_BUS.register(RecipientFiller)
        NeoForge.EVENT_BUS.register(MailNotices)
        NeoForge.EVENT_BUS.addListener<ScreenEvent.Closing> { event ->
            ParcelAutoFiller.onScreenClosed(event.screen)
            RedPacketAutoFiller.onScreenClosed(event.screen)
            PostcardAutoFiller.onScreenClosed(event.screen)
        }
        NeoForge.EVENT_BUS.register(MailboxGlobalRenderer)
    }

    private fun openMailLog() {
        while (mailLogKey.consumeClick()) {
            if (Minecraft.getInstance().screen == null && ClientQuestFile.exists()) MailLogScreen().openGui()
        }
    }

    private fun onClientSetup(event: FMLClientSetupEvent) {
        GuiProviders.setTaskGuiProviders()
        GuiProviders.setRewardGuiProviders()
    }

}
