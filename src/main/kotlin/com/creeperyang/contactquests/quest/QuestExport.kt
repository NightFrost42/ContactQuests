package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.compat.kubejs.SavedOverrideBaselines
import com.creeperyang.contactquests.quest.QuestKeys.Kind
import dev.ftb.mods.ftbquests.quest.Chapter
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.NumericTag
import net.minecraft.nbt.Tag
import net.minecraft.server.level.ServerLevel

/** 把现有章节写成 [QuestGraphBatch] 能读回的定义，只写和默认值不同的设置。 */
internal class QuestExport(private val level: ServerLevel, private val file: ServerQuestFile, chapters: List<Chapter>) {
    private val exported = chapters.flatMapTo(hashSetOf<Long>()) { chapter ->
        listOf(chapter.id) + chapter.quests.flatMap { quest -> listOf(quest.id) + quest.tasks.map { it.id } }
    }
    private val locales = QuestTexts.locales(file)
    /** 内嵌奖励表里的编号各有几个奖励在用。在 FTB 的编辑器里复制任务时，编号会一起照搬。 */
    private val entryUses by lazy {
        file.allChapters.flatMap { it.quests }.flatMap { it.rewards }.flatMap(InlineQuestSettings::entryIds).groupingBy { it }.eachCount()
    }

    val quests = chapters.sumOf { it.quests.size }
    val images = chapters.sumOf { it.images.size }
    val links = chapters.sumOf { it.questLinks.size }
    /** 被引用、但不在这次导出里的对象。 */
    val outside = linkedSetOf<String>()
    /** 用到的公共奖励表。 */
    val tables = linkedSetOf<String>()
    /** 定义里写不出来的设置。 */
    val skipped = linkedSetOf<String>()

    val definition: Map<String, Any?> = mapOf("chapters" to chapters.map(::chapter))

    private fun chapter(chapter: Chapter): Map<String, Any?> {
        val blank = QuestGraphSettings.write(Chapter(chapter.id, file, chapter.group, QuestGraphSettings.filename(chapter.id)), level)
        // 章节分组没有对应的设置，新建的章节都在默认分组里。
        if (chapter.group !== file.defaultChapterGroup) skipped += "chapter.group"
        return linkedMapOf<String, Any?>("key" to QuestKeys.name(chapter)).apply {
            putAll(texts(chapter, QuestTexts.chapter))
            putAll(settings(chapter, blank, QuestGraphSettings.chapterNames, setOf("filename", "images") + QuestTexts.data))
            put("quests", chapter.quests.map(::quest))
        }
    }

    private fun quest(quest: Quest): Map<String, Any?> {
        val key = QuestKeys.name(quest)
        val blank = QuestGraphSettings.write(Quest(quest.id, quest.chapter), level)
        return linkedMapOf<String, Any?>("key" to key).apply {
            putAll(texts(quest, QuestTexts.quest))
            // 位置总是写明，否则读回时会自动排列。
            put("x", QuestValues.number(quest.x))
            put("y", QuestValues.number(quest.y))
            putAll(settings(quest, blank, QuestGraphSettings.questNames, setOf("x", "y") + QuestTexts.data))
            for (kind in listOf(Kind.TASK, Kind.REWARD)) {
                val children = QuestGraphSettings.children(quest, kind)
                if (children.isNotEmpty()) put("${kind.id}s", children.mapIndexed { index, child -> child(quest, "${key.lowercase()}/${kind.id}/$index", kind, child) })
            }
        }
    }

    private fun texts(obj: QuestObjectBase, keys: List<QuestTexts.Key>): Map<String, Any> = keys.mapNotNull { key ->
        val byLocale = locales.mapNotNull { locale -> QuestTexts.get(obj, QuestTexts.Entry(locale, key))?.let { locale to it } }.toMap(linkedMapOf())
        val value: Any = byLocale.values.singleOrNull()?.takeIf { file.locale in byLocale } ?: byLocale.ifEmpty { return@mapNotNull null }
        key.field to value
    }.toMap(linkedMapOf())

    private fun settings(obj: QuestObjectBase, blank: CompoundTag, names: Map<String, String>, ignored: Set<String>): Map<String, Any?> {
        val now = QuestGraphSettings.write(obj, level)
        val changed = now.allKeys.filterTo(mutableSetOf()) { it !in ignored && now[it] != blank[it] && now[it]!!.asString != implied[it] }
        (changed - names.keys).sorted().mapTo(skipped) { "${obj.objectType.id}.$it" }
        return names.filterKeys { it in changed }.entries.associateTo(linkedMapOf()) { (field, name) -> name to setting(now, field) }.filterValues { it != null }
    }

    private fun setting(data: CompoundTag, field: String): Any? = when (field) {
        "icon" -> QuestValues.item(data[field]!!)
        "dependencies", "cq_mutex_ids" -> (data[field] as ListTag).mapNotNull { refer(it.asString) }.ifEmpty { null }
        "autofocus_id" -> refer(data.getString(field))
        "dep_control_pts" -> styles(data, field) { points -> (points as ListTag).map(QuestValues::setting).chunked(2) }
        "dep_line_visibility" -> styles(data, field) { (it as NumericTag).asByte.toInt() != 0 }
        else -> QuestValues.setting(data[field]!!)
    }

    /** 每个前置各自的连线样式；已经不是前置的不用写。 */
    private fun styles(data: CompoundTag, field: String, write: (Tag) -> Any): Map<String, Any>? {
        val dependencies = data.getList("dependencies", Tag.TAG_STRING.toInt()).map { it.asString }
        val styles = data.getCompound(field)
        return styles.allKeys.filter { it in dependencies }.sorted()
            .mapNotNull { code -> refer(code)?.let { it to write(styles[code]!!) } }.toMap(linkedMapOf()).ifEmpty { null }
    }

    private fun refer(code: String): String? {
        val obj = QuestKeys.parse(code)?.let(file::getBase) ?: return null
        return QuestKeys.name(obj).also { if (obj.id !in exported) outside += it }
    }

    private fun child(quest: Quest, defaultKey: String, kind: Kind, obj: QuestObjectBase): Map<String, Any?> {
        val type = QuestObjectSettings.typeName(kind, obj)
        val now = SavedOverrideBaselines.withoutOverrides(obj) { QuestGraphSettings.write(obj, level) }
        val blank = QuestGraphSettings.write(QuestObjectSettings.create(kind, obj.id, quest, type), level)
        val fields = QuestObjectSettings.fields(level, obj)
        val known = QuestObjectSettings.isKnown(obj)
        val values = linkedMapOf<String, Any?>()
        for (field in now.allKeys.sorted()) {
            val value = now[field]!!
            if (value == blank[field] || field == "title" || field == "observe_type" && "observation_type" in now.allKeys) continue
            if (known && field !in fields) {
                skipped += "$type.$field"
                continue
            }
            values[QuestObjectSettings.shortName(field, obj, fields)] = when (field) {
                "item", "inner_item", "icon" -> QuestValues.item(value)
                "table_id" -> table((value as NumericTag).asLong) ?: continue
                "table_data" -> QuestValues.setting(inline(value as CompoundTag))
                else -> if (known) QuestValues.setting(value) else QuestValues.exact(value)
            }
        }
        // 存盘时省略、但默认并不是空的数字，说明它现在是 0。
        (blank.allKeys - now.allKeys).filter { it in fields }.forEach { field ->
            if (blank[field] is NumericTag) values[QuestObjectSettings.shortName(field, obj, fields)] = 0 else skipped += "$type.$field"
        }
        return linkedMapOf<String, Any?>("type" to type).apply {
            if (QuestKeys.name(obj) != defaultKey) put("key", QuestKeys.name(obj))
            putAll(texts(obj, QuestTexts.child))
            first.forEach { name -> values.remove(name)?.let { put(name, it) } }
            putAll(values)
        }
    }

    /** 直接写在奖励里的奖励表不需要编号。 */
    private fun table(id: Long): String? = file.getRewardTable(id)?.takeIf { id != -1L }?.let {
        tables += it.codeString
        it.codeString
    }

    /** 几个奖励共用的编号不写出来，读回时各自重新编号。 */
    private fun inline(table: CompoundTag): CompoundTag = table.copy().also { copy ->
        copy.getList("rewards", Tag.TAG_COMPOUND.toInt()).forEach { entry ->
            entry as CompoundTag
            if ((entryUses[QuestKeys.parse(entry.getString("id")) ?: return@forEach] ?: 0) > 1) entry.remove("id")
        }
    }

    private companion object {
        val first = listOf("npc", "item", "count", "text", "style")
        /** 没写时就是这个值，不必写出来。 */
        val implied = mapOf("cq_tag_mode" to "ALL", "cq_mutex_mode" to "ANY", "cq_mutex_count" to "1")
    }
}
