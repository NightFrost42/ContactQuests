package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.quest.reward.ParcelRewardBase
import com.creeperyang.contactquests.quest.task.ContactTask
import dev.ftb.mods.ftblibrary.config.ConfigCallback
import dev.ftb.mods.ftblibrary.config.StringConfig
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import net.minecraft.network.chat.Component

/** 选择收件人或寄件人。列出任务书里已经用过的名字，用得多的排在前面，减少打错字。 */
class RecipientSelectionScreen(config: StringConfig, callback: ConfigCallback) : NamePickerScreen(
    config, callback, "contactquests.gui.select_recipient", "contactquests.gui.create_recipient", Icon.getIcon("contact:item/postcard")
) {
    override fun entries(): List<Entry> = ClientQuestFile.INSTANCE.allChapters.flatMap { it.quests }
        .flatMap { quest ->
            quest.tasks.filterIsInstance<ContactTask>().map { it.targetAddressee } +
                quest.rewards.filterIsInstance<ParcelRewardBase>().map { it.targetAddressee }
        }
        .filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .map { Entry(it.key, Component.translatable("contactquests.gui.used_times", it.value)) }
}
