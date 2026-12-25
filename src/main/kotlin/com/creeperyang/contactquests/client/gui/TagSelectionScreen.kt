package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.config.TagConfig
import com.creeperyang.contactquests.quest.TagNames
import com.creeperyang.contactquests.utils.TagUtils
import dev.ftb.mods.ftblibrary.config.ConfigCallback
import dev.ftb.mods.ftblibrary.config.StringConfig
import dev.ftb.mods.ftblibrary.icon.Icons
import dev.ftb.mods.ftbquests.client.ClientQuestFile

/** 选择或新建标签；右侧显示玩家会看到的名字。 */
class TagSelectionScreen(
    config: StringConfig,
    callback: ConfigCallback,
    private val existingTags: Collection<String>
) : NamePickerScreen(config, callback, "contactquests.gui.select_tag", "contactquests.gui.create_tag", Icons.RIGHT) {

    override fun entries(): List<Entry> =
        (TagUtils.getAllExistingTags(ClientQuestFile.INSTANCE) + TagConfig.sessionTags - existingTags.toSet()).distinct().sorted()
            .map { tag -> Entry(tag, TagNames.of(tag)?.takeIf { it.string != tag }) }

    override fun select(name: String) {
        TagConfig.sessionTags.add(name)
        super.select(name)
    }
}
