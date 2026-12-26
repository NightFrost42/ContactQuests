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
import net.minecraft.client.gui.screens.MenuScreens
import net.minecraftforge.client.ConfigScreenHandler
import net.minecraftforge.client.event.RegisterKeyMappingsEvent
import net.minecraftforge.client.event.ScreenEvent
import net.minecraftforge.common.MinecraftForge.EVENT_BUS
import net.minecraftforge.event.TickEvent
import net.minecraftforge.fml.ModLoadingContext
import net.minecraftforge.fml.config.ModConfig
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent
import thedarkcolour.kotlinforforge.forge.MOD_BUS

object ContactQuestsClient {
    /** 直接打开邮件记录，默认不占用按键。 */
    val mailLogKey = KeyMapping("key.contactquests.mail_log", InputConstants.UNKNOWN.value, "key.categories.contactquests")

    fun init() {
        ModLoadingContext.get().registerConfig(
            ModConfig.Type.CLIENT,
            ContactClientConfig.SPEC,
            "contactquests/contactquests-client.toml"
        )
        MOD_BUS.addListener(::onClientSetup)
        MOD_BUS.addListener<RegisterKeyMappingsEvent> { it.register(mailLogKey) }
        EVENT_BUS.addListener<TickEvent.ClientTickEvent> { if (it.phase == TickEvent.Phase.END) openMailLog() }

        ModLoadingContext.get().registerExtensionPoint(
            ConfigScreenHandler.ConfigScreenFactory::class.java
        ) {
            ConfigScreenHandler.ConfigScreenFactory { _, parent ->
                ContactConfigScreen(parent)
            }
        }

        EVENT_BUS.addListener<net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut> {
            ClientMailStatus.clear()
            RecipientFiller.clear()
        }
        EVENT_BUS.register(ParcelAutoFiller)
        EVENT_BUS.register(RedPacketAutoFiller)
        EVENT_BUS.register(PostcardAutoFiller)
        EVENT_BUS.register(RecipientFiller)
        EVENT_BUS.register(MailNotices)
        EVENT_BUS.addListener<ScreenEvent.Closing> { event ->
            ParcelAutoFiller.onScreenClosed(event.screen)
            RedPacketAutoFiller.onScreenClosed(event.screen)
            PostcardAutoFiller.onScreenClosed(event.screen)
        }
        EVENT_BUS.register(MailboxGlobalRenderer)
    }

    private fun openMailLog() {
        while (mailLogKey.consumeClick()) {
            if (Minecraft.getInstance().screen == null && ClientQuestFile.exists()) MailLogScreen().openGui()
        }
    }

    private fun onClientSetup(event: FMLClientSetupEvent) {
        event.enqueueWork {
            MenuScreens.register(ModMachines.COLLECTOR_MENU.get(), ::CollectorScreen)
            MenuScreens.register(ModMachines.DISPATCHER_MENU.get(), ::DispatcherScreen)
        }
        GuiProviders.setTaskGuiProviders()
        GuiProviders.setRewardGuiProviders()
    }

}