package com.creeperyang.contactquests

import com.creeperyang.contactquests.compat.kubejs.ContactKubeJSPlugin
import com.creeperyang.contactquests.bridge.IQuestExtension
import com.creeperyang.contactquests.bridge.ITeamDataExtension
import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.compat.ftb.FtbCompat
import com.creeperyang.contactquests.mailbox.MailArrivals
import com.creeperyang.contactquests.quest.QuestGraphSync
import com.creeperyang.contactquests.quest.QuestTexts
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.ChatFormatting
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionHand
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.fml.ModList
import net.neoforged.neoforge.event.entity.player.PlayerEvent
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent

object EventHandler {

    @SubscribeEvent
    fun onItemRightClick(event: PlayerInteractEvent.RightClickItem) {
        if (event.level.isClientSide) return

        if (event.hand != InteractionHand.MAIN_HAND) return

        val player = event.entity as? ServerPlayer ?: return
        val stack = event.itemStack

        val customData = stack[DataComponents.CUSTOM_DATA] ?: return
        if (!customData.contains("ContactQuestsUnlockTags")) return

        val tagsNbt = customData.copyTag().getList("ContactQuestsUnlockTags", 8) // 8 = NBT 字符串类型
        if (tagsNbt.isEmpty()) return

        val file = ServerQuestFile.INSTANCE ?: return
        val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null) ?: return
        val teamData = file.getNullableTeamData(team.id) ?: return
        val ext = (teamData as Any) as? ITeamDataExtension ?: return

        // 反复右键同一张卡时标签都已解锁，不必扫描任务。
        val newTags = tagsNbt.map { it.asString }.filterNotTo(linkedSetOf()) { ext.`contactQuests$hasTag`(it) }
        if (newTags.isEmpty()) return

        // 仅在任务状态真实从“锁定”转变为“可开启”时才上报提示；仅解锁单个 Tag 不足以绕过 ALL 标签、原生依赖或互斥规则。
        val lockedQuests = file.allChapters.flatMap { it.quests }.filter { quest ->
            ((quest as Any) as? IQuestExtension)?.`contactQuests$getRequiredTags`()?.any { it in newTags } == true
                && !teamData.canStartTasks(quest)
        }

        val unlocked = mutableListOf<String>()
        com.creeperyang.contactquests.quest.QuestStateEvents.withActor(player, "physical_item") {
            newTags.filterTo(unlocked) { ext.`contactQuests$unlockTag`(it) }
        }
        if (unlocked.isEmpty()) return

        // 标签名由客户端换成给玩家看的文字，见 MailNotices。
        player.sendSystemMessage(
            Component.translatable("contactquests.message.tags_unlocked", unlocked.joinToString(", "), *unlocked.toTypedArray())
                .withStyle(ChatFormatting.GREEN)
        )
        lockedQuests.filter { teamData.canStartTasks(it) && it.isVisible(teamData) }
            .forEach { notifyQuest(player, it, teamData.getCanEdit(player)) }
    }

    @SubscribeEvent
    fun onPlayerLoggedIn(event: PlayerEvent.PlayerLoggedInEvent) {
        val player = event.entity
        if (player is ServerPlayer) {
            QuestGraphSync.joined(player)
            ContactCompat.guard.notifyAdmin(player)
            FtbCompat.guard.notifyAdmin(player)
            ContactCompat.call(ContactCompat.Feature.DELIVERY, Unit) { MailArrivals.remind(player) }
        }
        if (player is ServerPlayer && ServerQuestFile.INSTANCE != null && ModList.get().isLoaded("kubejs")) {
            ContactKubeJSPlugin.updatePlayerTaskCache(player)
            ContactKubeJSPlugin.syncAllOverridesToPlayer(player)
        }
    }

    private fun notifyQuest(player: ServerPlayer, quest: Quest, editing: Boolean) {
        val openComponent = Component.translatable("contactquests.message.click_to_open", QuestTexts.name(quest, player))
            .withStyle { style ->
                style.withColor(ChatFormatting.GOLD)
                    .withUnderlined(true)
                    .withClickEvent(
                        ClickEvent(
                            ClickEvent.Action.RUN_COMMAND,
                            "/contactquests open ${quest.codeString}"
                        )
                    )
                    .withHoverEvent(
                        HoverEvent(
                            HoverEvent.Action.SHOW_TEXT,
                            if (editing) Component.translatable("contactquests.quest.id", quest.codeString)
                            else Component.translatable("contactquests.message.open_quest_hint")
                        )
                    )
            }
        player.sendSystemMessage(Component.translatable("contactquests.message.new_quest_found", openComponent))
    }
}
