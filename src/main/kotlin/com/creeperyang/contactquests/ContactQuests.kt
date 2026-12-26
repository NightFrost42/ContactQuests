package com.creeperyang.contactquests

import com.creeperyang.contactquests.client.ContactQuestsClient
import com.creeperyang.contactquests.command.ModCommands
import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.compat.ftb.FtbCompat
import com.creeperyang.contactquests.compat.kubejs.ContactKubeJSPlugin
import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.config.NpcConfigManager
import com.creeperyang.contactquests.data.CollectionSavedData
import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.data.RewardDistributionManager
import com.creeperyang.contactquests.data.RewardDeliverySavedData
import com.creeperyang.contactquests.data.TaskDeliverySavedData
import com.creeperyang.contactquests.machine.MachineItemHandlers
import com.creeperyang.contactquests.mailbox.MailArrivals
import com.creeperyang.contactquests.network.NetworkHandler
import com.creeperyang.contactquests.quest.reward.PostcardReward
import com.creeperyang.contactquests.quest.reward.RedPacketReward
import com.creeperyang.contactquests.quest.reward.RewardRegistry
import com.creeperyang.contactquests.quest.task.PostcardTask
import com.creeperyang.contactquests.quest.task.RedPacketTask
import com.creeperyang.contactquests.quest.task.TaskRegistry
import com.creeperyang.contactquests.registry.ModItems
import com.creeperyang.contactquests.mailbox.TeamMailboxBinding
import com.creeperyang.contactquests.order.OrderBoard
import com.creeperyang.contactquests.quest.QuestGraphSync
import com.creeperyang.contactquests.registry.ModMachines
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import java.util.Locale
import net.minecraft.client.Minecraft
import net.minecraft.server.MinecraftServer
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.fml.ModList
import net.neoforged.fml.ModLoadingContext
import net.neoforged.fml.common.Mod
import net.neoforged.fml.config.ModConfig
import net.neoforged.fml.event.config.ModConfigEvent
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent
import net.neoforged.fml.event.lifecycle.FMLDedicatedServerSetupEvent
import net.neoforged.neoforge.common.NeoForge.EVENT_BUS
import net.neoforged.neoforge.event.TagsUpdatedEvent
import net.neoforged.neoforge.event.server.ServerStartedEvent
import net.neoforged.neoforge.event.server.ServerStoppedEvent
import net.neoforged.neoforge.event.server.ServerStoppingEvent
import net.neoforged.neoforge.event.tick.ServerTickEvent
import net.neoforged.neoforge.server.ServerLifecycleHooks
import org.apache.logging.log4j.Level
import org.apache.logging.log4j.LogManager
import org.apache.logging.log4j.Logger
import thedarkcolour.kotlinforforge.neoforge.forge.MOD_BUS
import thedarkcolour.kotlinforforge.neoforge.forge.runForDist

/** 模组主入口，负责注册配置、网络协议、事件监听与服务端数据加载生命周期。 */
@Mod(ContactQuests.ID)
object ContactQuests {
    const val ID = "contactquests"

    val LOGGER: Logger = LogManager.getLogger(ID)

    @JvmStatic
    fun error(format: String, vararg data: Any?) = log(Level.ERROR, format, data)

    @JvmStatic
    fun warn(format: String, vararg data: Any?) = log(Level.WARN, format, data)

    @JvmStatic
    fun info(format: String, vararg data: Any?) = log(Level.INFO, format, data)

    @JvmStatic
    fun debug(format: String, vararg data: Any?) = log(Level.DEBUG, format, data)

    /** 无参数时原样输出，因此玩家文本里的 `%` 不会被当成格式符；末位参数为异常时保留堆栈。日志绝不向业务代码抛出异常。 */
    private fun log(level: Level, format: String, data: Array<out Any?>) {
        if (!LOGGER.isEnabled(level)) return
        val message = if (data.isEmpty()) format else try {
            String.format(Locale.ROOT, format, *data)
        } catch (_: RuntimeException) {
            "$format ${data.joinToString(prefix = "[", postfix = "]") { runCatching { it.toString() }.getOrDefault("?") }}"
        }
        LOGGER.log(level, message as CharSequence, data.lastOrNull() as? Throwable)
    }

    init {
        ModLoadingContext.get().activeContainer.registerConfig(
            ModConfig.Type.COMMON,
            ContactConfig.SPEC,
            "contactquests/contactquests-common.toml"
        )

        TaskRegistry.init()
        RewardRegistry.init()
        TeamMailboxBinding.init()
        ModItems.register(MOD_BUS)
        ModMachines.register(MOD_BUS)
        EVENT_BUS.register(ModCommands)
        EVENT_BUS.register(EventHandler)

        MOD_BUS.addListener(::onConfigLoad)
        MOD_BUS.addListener(::onConfigReload)
        MOD_BUS.addListener(::onCommonSetup)
        MOD_BUS.addListener(NetworkHandler::register)
        MOD_BUS.addListener(MachineItemHandlers::register)

        if (ModList.get().isLoaded("kubejs")) {
            try {
                val clazz = Class.forName("com.creeperyang.contactquests.compat.kubejs.ContactKubeJSPlugin")

                val instanceField = clazz.getField("INSTANCE")
                val instance = instanceField.get(null)

                val initMethod = clazz.getMethod("init")

                initMethod.invoke(instance)

            } catch (e: Exception) {
                LOGGER.error("Failed to load ContactQuests KubeJS integration", e)
            }
        }

        runForDist(
            clientTarget = {
                ContactQuestsClient.init()

                MOD_BUS.addListener(::onClientSetup)
                Minecraft.getInstance()
            },
            serverTarget = {
                MOD_BUS.addListener(::onServerSetup)
                "test"
            })

        EVENT_BUS.register(this)
    }

    private fun onClientSetup(event: FMLClientSetupEvent) {
    }

    private fun onServerSetup(event: FMLDedicatedServerSetupEvent) {
    }

    fun onCommonSetup(event: FMLCommonSetupEvent) {
        ContactCompat.check()
        FtbCompat.check()
        NpcConfigManager.initFile()
        com.creeperyang.contactquests.config.ChoiceTemplateConfig.reload()
        com.creeperyang.contactquests.llm.NpcLlmConfig.reload()
    }

    @SubscribeEvent
    fun onServerStarted(event: ServerStartedEvent) {
        try {
            DataManager.init()
            // 在主世界 tick 循环开始前先导入早期按维度分开存储的奖励待派发队列，迁移标记会防止重复导入。
            event.server.allLevels.forEach { RewardDeliverySavedData.get(it) }
            loadScriptData(event.server)
            loadOrders(event.server)
        } catch (e: Exception) {
            LOGGER.error("DataManager init failed", e)
        }
    }

    /** 开服时由 [onServerStarted] 处理，这里只管运行中重新读取。 */
    fun onQuestFileLoaded(file: ServerQuestFile) {
        if (file !== ServerQuestFile.INSTANCE || !file.server.isReady) return
        DataManager.clearWorld()
        DataManager.init()
        QuestGraphSync.changes.everything()
        loadScriptData(file.server)
        loadOrders(file.server)
    }

    /** 轮换订单可以引用脚本里定义的任务，所以排在脚本之后。 */
    private fun loadOrders(server: MinecraftServer) {
        try {
            OrderBoard.load(server)
        } catch (e: Exception) {
            LOGGER.error("Failed to load the rotating orders", e)
        }
    }

    /** 执行脚本里的任务定义，并套用当前存档对任务的覆写。 */
    private fun loadScriptData(server: MinecraftServer) {
        if (!ModList.get().isLoaded("kubejs")) return
        try {
            ContactKubeJSPlugin.loadPersistentData(server)
        } catch (e: Exception) {
            LOGGER.error("Failed to load ContactQuests KubeJS persistent data", e)
        }
    }

    @SubscribeEvent
    fun onTagsUpdated(event: TagsUpdatedEvent) {
        if (event.updateCause == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD && ServerQuestFile.INSTANCE != null) {
            try {
                DataManager.init()
            } catch (e: Exception) {
                LOGGER.error("Failed to rebuild the mail task index after a data reload", e)
            }
        }

        if (event.updateCause == TagsUpdatedEvent.UpdateCause.SERVER_DATA_LOAD) {
            com.creeperyang.contactquests.config.ChoiceTemplateConfig.reload()
            com.creeperyang.contactquests.llm.NpcLlmConfig.reload()
            PostcardTask.PostcardPlaceholderSupport.reset()
            RedPacketTask.RedPacketPlaceholderSupport.reset()
            PostcardReward.reset()
            RedPacketReward.reset()
            CollectionSavedData.reset()

            if (ModList.get().isLoaded("kubejs")) {
                try {
                    ContactKubeJSPlugin.reload()
                } catch (e: Exception) {
                    LOGGER.error("Failed to reload ContactQuests KubeJS integration", e)
                }
            }
            ServerLifecycleHooks.getCurrentServer()?.let {
                loadScriptData(it)
                if (it.isReady) loadOrders(it)
            }
        }
    }

    @SubscribeEvent
    fun onServerTick(event: ServerTickEvent.Post) {
        val server = event.server ?: return
        val overworld = server.overworld()

        TaskDeliverySavedData[overworld].tick(overworld)
        ContactCompat.call(ContactCompat.Feature.CHOICE, Unit) {
            com.creeperyang.contactquests.data.ChoiceRewardSavedData.get(overworld).tick(overworld)
        }
        ContactCompat.call(ContactCompat.Feature.REPLIES, Unit) { com.creeperyang.contactquests.llm.NpcLlmService.tick(overworld) }
        RewardDistributionManager.onServerTick(overworld)
        OrderBoard.tick(server)
        com.creeperyang.contactquests.machine.DispatchPlan.expire(overworld.gameTime)
        com.creeperyang.contactquests.config.NpcConfigManager.retrySync()
        MailArrivals.tick(server)
        TaskDeliverySavedData[overworld].sync(overworld)
        com.creeperyang.contactquests.data.MailHistorySavedData.get(overworld).applyLimit()
        QuestGraphSync.flush()
    }

    /** 停服前把尚未入队的奖励写进投递存档；此事件早于世界保存。 */
    @SubscribeEvent
    fun onServerStopping(event: ServerStoppingEvent) {
        RewardDistributionManager.flush(event.server.overworld())
        QuestGraphSync.saveNow()
    }

    @SubscribeEvent
    fun onServerStopped(event: ServerStoppedEvent) {
        RewardDistributionManager.clear()
        MailArrivals.clear()
        QuestGraphSync.clear()
        OrderBoard.clear()
        DataManager.clearWorld()
        com.creeperyang.contactquests.quest.QuestKeys.clear()
        com.creeperyang.contactquests.compat.kubejs.SavedOverrideBaselines.clear()
    }

    private fun onConfigLoad(event: ModConfigEvent.Loading) {
        if (event.config.spec == ContactConfig.SPEC) {
            info("Loaded ContactQuests Common Config")
        }
    }

    private fun onConfigReload(event: ModConfigEvent.Reloading) {
        if (event.config.spec == ContactConfig.SPEC) {
            info("Reloaded ContactQuests Common Config")
        }
    }
}
