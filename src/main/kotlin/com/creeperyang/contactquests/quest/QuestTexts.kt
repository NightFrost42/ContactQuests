package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.bridge.IQuestExtension
import com.creeperyang.contactquests.compat.kubejs.QuestOverrideSavedData
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbquests.quest.translation.TranslationKey
import java.nio.file.Files
import kotlin.io.path.nameWithoutExtension
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer

/** 读写 FTB 按语言存放的标题、副标题与描述，并能在撤回时恢复。 */
internal object QuestTexts {
    /** [field] 是脚本与存档覆写里的字段名，[list] 表示按行存放。 */
    enum class Key(val field: String, val list: Boolean, val native: TranslationKey) {
        TITLE("title", false, TranslationKey.TITLE),
        SUBTITLE("subtitle", false, TranslationKey.QUEST_SUBTITLE),
        DESCRIPTION("description", true, TranslationKey.QUEST_DESC),
        CHAPTER_SUBTITLE("subtitle", true, TranslationKey.CHAPTER_SUBTITLE)
    }

    val quest = listOf(Key.TITLE, Key.SUBTITLE, Key.DESCRIPTION)
    val chapter = listOf(Key.TITLE, Key.CHAPTER_SUBTITLE)
    val child = listOf(Key.TITLE)

    data class Entry(val locale: String, val key: Key)

    /** 直接写在对象存盘数据里的文字字段。这个版本的 FTB 把文字全部存在语言文件里。 */
    val data = emptySet<String>()

    /** 服务器上显示的标题，按 [viewer] 的语言取。没有这种语言时用默认语言；没有写标题时用第一个子任务的说明。 */
    @JvmOverloads
    fun name(obj: QuestObjectBase, viewer: ServerPlayer? = null): Component {
        val language = viewer?.clientInformation()?.language() ?: return obj.title
        val text = ((obj as Any) as? IQuestExtension)?.`contactQuests$getTitleOverrides`()?.get(language) ?: get(obj, Entry(language, Key.TITLE)) as? String
        return if (text.isNullOrBlank()) obj.title else Component.literal(text)
    }

    /** 任务文件里出现过的全部语言，默认语言在最前面。 */
    fun locales(file: ServerQuestFile): Set<String> {
        // 还没写盘的文字也要算上。
        val folder = file.folder.resolve("lang")
        file.translationManager.saveToNBT(folder, false)
        val written = if (!Files.isDirectory(folder)) emptyList() else Files.list(folder).use { files -> files.map { it.nameWithoutExtension }.sorted().toList() }
        return linkedSetOf(file.locale) + written
    }

    /** 没有写过时返回 null。 */
    fun get(obj: QuestObjectBase, entry: Entry): Any? =
        obj.questFile.translationManager.getEntry(obj, entry.locale, entry.key.native)
            .map({ text -> text.takeIf { it.isNotEmpty() } }, { lines -> lines.takeIf { it.isNotEmpty() } })

    /** 改写所有存档共用的文字，并作废当前存档在这一条上的覆写。[value] 为 null 时删除这一条。 */
    fun set(obj: QuestObjectBase, entry: Entry, value: Any?) {
        QuestGraphBatch.active?.journal?.text(obj, entry)
        write(obj, entry, value)
        if (value == null) QuestGraphSync.changes.everything() else QuestGraphSync.changes.text(obj, entry)
        if (obj is Quest) clearOverride(obj, entry)
    }

    private fun write(obj: QuestObjectBase, entry: Entry, value: Any?) {
        val manager = obj.questFile.translationManager
        when (value) {
            null -> manager.removeTranslation(obj, entry.locale, entry.key.native)
            is Collection<*> -> manager.addTranslation(obj, entry.locale, entry.key.native, value.map { it as String })
            else -> manager.addTranslation(obj, entry.locale, entry.key.native, value as String)
        }
    }

    private fun clearOverride(quest: Quest, entry: Entry) {
        val saved = QuestOverrideSavedData.get((quest.questFile as ServerQuestFile).server.overworld())
        saved.getOverride(quest.id)?.getCompound(entry.key.field)?.remove(entry.locale)
        saved.setDirty()
        val extension = (quest as Any) as? IQuestExtension ?: return
        when (entry.key) {
            Key.TITLE -> extension.`contactQuests$setTitleOverride`(entry.locale, null)
            Key.SUBTITLE -> extension.`contactQuests$setSubtitleOverride`(entry.locale, null)
            else -> extension.`contactQuests$setDescriptionOverride`(entry.locale, null)
        }
    }

    /** 改动之前的文字。 */
    class History {
        private val before = linkedMapOf<Pair<QuestObjectBase, Entry>, Any?>()

        fun remember(obj: QuestObjectBase, entry: Entry) {
            if (obj to entry !in before) before[obj to entry] = get(obj, entry)
        }

        fun restore() = before.forEach { (key, value) -> write(key.first, key.second, value) }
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
