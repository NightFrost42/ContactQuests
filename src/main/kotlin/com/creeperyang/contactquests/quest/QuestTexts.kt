package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.bridge.IQuestExtension
import com.creeperyang.contactquests.compat.kubejs.QuestOverrideSavedData
import com.creeperyang.contactquests.utils.QuestObjectText
import dev.ftb.mods.ftbquests.quest.BaseQuestFile
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.network.chat.Component

/**
 * 读写 FTB 的标题、副标题与描述。这个版本的 FTB 只存一份文字，不分语言，
 * 而且和其他设置存在一起，所以撤回时跟着对象数据一起恢复。
 */
internal object QuestTexts {
    /** [field] 是脚本与存档覆写里的字段名，[list] 表示按行存放。 */
    enum class Key(val field: String, val list: Boolean) {
        TITLE("title", false),
        SUBTITLE("subtitle", false),
        DESCRIPTION("description", true),
        CHAPTER_SUBTITLE("subtitle", true)
    }

    /** 文字在对象数据里的字段名。 */
    val fields = Key.entries.mapTo(mutableSetOf()) { it.field }

    val quest = listOf(Key.TITLE, Key.SUBTITLE, Key.DESCRIPTION)
    val chapter = listOf(Key.TITLE, Key.CHAPTER_SUBTITLE)
    val child = listOf(Key.TITLE)

    data class Entry(val locale: String, val key: Key)

    /** 唯一的那份文字归在哪种语言名下，和按存档覆写用的语言一致。 */
    fun locale(file: BaseQuestFile): String = QuestObjectText.locale(file)

    /** 直接写在对象存盘数据里的文字字段。 */
    val data = setOf("title", "subtitle", "description")

    /** 服务器上显示的标题。没有写标题时用第一个子任务的说明。 */
    fun name(obj: QuestObjectBase): Component = QuestObjectText.safeTitle(obj)

    fun locales(file: ServerQuestFile): Set<String> = setOf(locale(file))

    /** 按语言写的文字只能留下一种：优先 [wanted]，没有就用写在最前面的。 */
    fun <V> pick(byLocale: Map<String, V>, wanted: String?): V? = byLocale[wanted] ?: byLocale.values.firstOrNull()

    /** 没有写过时返回 null。显示用的 getter 会返回按存档覆写的内容，所以从对象数据里读。 */
    fun get(obj: QuestObjectBase, entry: Entry): Any? {
        val data = CompoundTag().also(obj::writeData)
        return if (entry.key.list) data.getList(entry.key.field, Tag.TAG_STRING.toInt()).map { it.asString }.ifEmpty { null }
            else data.getString(entry.key.field).ifEmpty { null }
    }

    /** 改写所有存档共用的文字，并作废当前存档在这一条上的覆写。文字不分语言，所以各语言的覆写都作废。[value] 为 null 时删除这一条。 */
    fun set(obj: QuestObjectBase, entry: Entry, value: Any?) {
        QuestGraphBatch.active?.journal?.touch(obj)
        write(obj, entry, value)
        QuestGraphSync.changes.edited(obj)
        if (obj is Quest) clearOverrides(obj, entry.key)
    }

    private fun write(obj: QuestObjectBase, entry: Entry, value: Any?) {
        when (entry.key) {
            Key.TITLE -> obj.setRawTitle(value as String? ?: "")
            Key.SUBTITLE -> (obj as Quest).setRawSubtitle(value as String? ?: "")
            else -> obj.readData(CompoundTag().also(obj::writeData).apply {
                put(entry.key.field, QuestGraphSettings.list((value as Collection<*>?).orEmpty().map { it as String }))
            })
        }
        obj.clearCachedData()
    }

    private fun clearOverrides(quest: Quest, key: Key) {
        QuestOverrideSavedData.get((quest.questFile as ServerQuestFile).server.overworld()).clearOverride(quest.id, key.field)
        val extension = (quest as Any) as? IQuestExtension ?: return
        val overrides = when (key) {
            Key.TITLE -> extension.`contactQuests$getTitleOverrides`()
            Key.SUBTITLE -> extension.`contactQuests$getSubtitleOverrides`()
            else -> extension.`contactQuests$getDescriptionOverrides`()
        }
        overrides.keys.forEach { QuestGraphSync.changes.text(quest, Entry(it, key)) }
        overrides.clear()
        quest.clearCachedData()
    }


    /** 任务当前的存档级文字覆写。 */
    class Overrides(private val quest: IQuestExtension) {
        private val titles = quest.`contactQuests$getTitleOverrides`().toMap()
        private val subtitles = quest.`contactQuests$getSubtitleOverrides`().toMap()
        private val descriptions = quest.`contactQuests$getDescriptionOverrides`().toMap()

        fun restore() {
            restore(quest.`contactQuests$getTitleOverrides`(), titles)
            restore(quest.`contactQuests$getSubtitleOverrides`(), subtitles)
            restore(quest.`contactQuests$getDescriptionOverrides`(), descriptions)
        }

        private fun <V> restore(now: MutableMap<String, V>, before: Map<String, V>) {
            now.clear()
            now.putAll(before)
        }
    }
}
