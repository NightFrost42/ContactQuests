package com.creeperyang.contactquests.compat.kubejs

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.bridge.ITeamDataExtension
import com.creeperyang.contactquests.compat.kubejs.KubeJSQuestSync.LOGGER
import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.data.RewardDistributionManager
import com.creeperyang.contactquests.network.OpenQuestMessage
import com.creeperyang.contactquests.quest.task.ContactTask
import com.creeperyang.contactquests.quest.task.PostcardTask
import com.creeperyang.contactquests.quest.task.RedPacketTask
import com.creeperyang.contactquests.utils.RedPacketUtils
import com.flechazo.contact.common.item.PostcardItem
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.SimpleContainer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import net.neoforged.neoforge.network.PacketDistributor

/** 负责 KubeJS 侧邮递物品构建、直接发信、任务界面跳转以及团队动态文案缓存刷新。 */
internal object KubeJSMailHelper {
    fun sendParcel(player: ServerPlayer, senderName: String, items: List<ItemStack>, isEnder: Boolean) {
        items.forEach { stack ->
            RewardDistributionManager.distribute(player, stack, senderName, isEnder)
        }
    }

    fun sendMail(player: ServerPlayer, senderName: String, item: ItemStack, isEnder: Boolean) {
        RewardDistributionManager.distribute(player, item, senderName, isEnder)
    }

    fun createRedPacket(sender: String, blessing: String, item: ItemStack): ItemStack {
        val container = SimpleContainer(1)
        container.setItem(0, item.copy())
        return RedPacketUtils.getRedPacket(container, blessing, sender)
    }

    fun createPostcard(
        sender: String,
        text: String,
        unlockTags: List<String>,
        style: String?,
        isEnder: Boolean
    ): ItemStack {
        val styleId = style?.takeIf { it.isNotEmpty() }?.let(ResourceLocation::tryParse)
            ?: ResourceLocation.fromNamespaceAndPath("contact", "default")

        var postcardStack = PostcardItem.getPostcard(styleId, isEnder)

        if (text.isNotEmpty()) {
            val processedText = text.replace("\\n", "\n")
            postcardStack = PostcardItem.setText(postcardStack, processedText)
        }

        if (sender.isNotEmpty()) {
            try {
                val componentId = ResourceLocation.fromNamespaceAndPath("contact", "postcard_sender")
                val rawComponentType = BuiltInRegistries.DATA_COMPONENT_TYPE[componentId]

                @Suppress("UNCHECKED_CAST")
                val senderComponentType = rawComponentType as? DataComponentType<String>

                if (senderComponentType != null) {
                    postcardStack[senderComponentType] = sender
                }
            } catch (e: Exception) {
                LOGGER.error("写入明信片寄件人组件失败", e)
            }
        }

        if (unlockTags.isNotEmpty()) {
            val componentType = DataComponents.CUSTOM_DATA
            val customData = postcardStack.getOrDefault(componentType, CustomData.EMPTY).copyTag()

            val tagList = ListTag()
            unlockTags.forEach { tag -> tagList.add(StringTag.valueOf(tag)) }
            customData.put("ContactQuestsUnlockTags", tagList)

            postcardStack[componentType] = CustomData.of(customData)
        }

        return postcardStack
    }

    fun openQuest(player: ServerPlayer, questIdStr: String) {
        try {
            val id = try {
                java.lang.Long.parseUnsignedLong(questIdStr, 16)
            } catch (_: NumberFormatException) {
                questIdStr.toLong()
            }
            // 玩家登录过程中 FTB 可能仍在执行增量同步并持有临时锁，跳过不存在的任务对象以避免触发无关提示弹窗。
            val file = ServerQuestFile.INSTANCE ?: return
            if (file.get(id) == null) return
            PacketDistributor.sendToPlayer(player, OpenQuestMessage(id))
        } catch (e: Exception) {
            LOGGER.error("为玩家 ${player.name.string} 打开任务 $questIdStr 失败", e)
        }
    }

    fun refreshQuests() {
        val server = ServerQuestFile.INSTANCE.server
        if (server != null) {
            val count = updateAllTeamsTaskCache(server)
            LOGGER.info("ContactQuests: 已为 $count 名玩家重算团队动态明信片与红包文案缓存。")
        }

        ServerQuestFile.INSTANCE.refreshGui()
        LOGGER.info("ContactQuests: 已为所有玩家刷新任务界面。")
    }

    fun updatePlayerTaskCache(player: ServerPlayer) {
        try {
            val team = FTBTeamsAPI.api().manager.getTeamForPlayerID(player.uuid).orElse(null) ?: return
            val teamData = ServerQuestFile.INSTANCE.getOrCreateTeamData(team)
            // 全部算完再一起写入，只同步一次。
            (teamData as ITeamDataExtension).`contactQuests$updateTexts`(
                DataManager.postcardTasks.values.associate { task ->
                    task.id to resolve(task, task.postcardText) {
                        PostcardTask.PostcardPlaceholderSupport.replaceForTeamCache(it, player, teamData)
                    }
                },
                DataManager.redPacketTasks.values.associate { task ->
                    task.id to resolve(task, task.blessing) {
                        RedPacketTask.RedPacketPlaceholderSupport.replaceForTeamCache(it, player, teamData)
                    }
                }
            )
        } catch (e: Exception) {
            ContactQuests.LOGGER.error("刷新玩家 ${player.name.string} 任务文案缓存失败", e)
        }
    }

    /** 某个脚本占位符出错时只影响用到它的任务。 */
    private fun resolve(task: ContactTask, text: String, replace: (String) -> String): String = try {
        replace(text)
    } catch (e: Exception) {
        ContactQuests.LOGGER.error("任务 ${task.codeString} 的文案占位符处理失败，使用原文", e)
        text
    }

    private fun updateAllTeamsTaskCache(server: MinecraftServer): Int {
        var count = 0
        server.playerList.players.forEach { player ->
            updatePlayerTaskCache(player)
            count++
        }
        return count
    }
}
