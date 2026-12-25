package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.compat.kubejs.SavedOverrideBaselines
import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.quest.QuestKeys.Kind
import com.creeperyang.contactquests.quest.task.ItemMatchingTask
import dev.ftb.mods.ftbquests.quest.Chapter
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbquests.quest.reward.Reward
import dev.ftb.mods.ftbquests.quest.task.Task
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel

/**
 * 一次定义一批任务：没有就新建，有就改成定义里的样子，全部成功才生效，否则恢复原状。
 * 没写的设置回到默认值；没写的位置、任务内容和奖励保持原样。玩家进度跟着键名走。
 */
class QuestGraphBatch private constructor(private val level: ServerLevel, private val file: ServerQuestFile) {
    /** 一批定义的结果。有错误时什么都没有改动。 */
    class Result internal constructor(val created: Int, val updated: Int, val removed: Int, val errors: List<String>) {
        val ok get() = errors.isEmpty()

        override fun toString(): String {
            if (ok) return "$created created, $updated updated, $removed removed"
            val shown = errors.take(MAX_SHOWN).joinToString("") { "\n  - $it" }
            return "Nothing was changed because of ${errors.size} problem(s):$shown" +
                if (errors.size > MAX_SHOWN) "\n  ... and ${errors.size - MAX_SHOWN} more" else ""
        }
    }

    internal val journal = QuestGraphJournal(level, file)
    internal val changes = QuestGraphChanges()
    private val errors = linkedSetOf<String>()
    private val defined = hashSetOf<Long>()
    private val created = linkedSetOf<QuestObjectBase>()
    private val updated = linkedSetOf<QuestObjectBase>()
    private val removed = linkedMapOf<Long, QuestObjectBase>()
    /** 同一个键名换了类型的旧任务，提交时清掉它的进度。 */
    private val replaced = mutableListOf<Task>()
    private val unplaced = linkedMapOf<Chapter, MutableList<Quest>>()
    /** 引用别的对象的设置要等全部对象都建好再处理，所以可以引用写在后面的任务。 */
    private val references = linkedMapOf<Quest, Map<String, Any?>>()
    private val focus = linkedMapOf<Chapter, Any?>()
    private var changed = false

    @JvmOverloads
    fun chapter(key: String, definition: Map<String, Any?> = emptyMap()): String {
        val path = "chapter '$key'"
        guard(path) {
            val id = define(Kind.CHAPTER, key)
            val old = file.getBase(id)
            require(old == null || old is Chapter) { "this key already belongs to a ${old!!.objectType.id}" }
            val group = old?.group ?: file.defaultChapterGroup
            fun blank() = Chapter(id, file, group, QuestGraphSettings.filename(id))
            val given = known(path, definition, QuestGraphSettings.chapterFields)
            val build = { fields: Map<String, Any?> -> QuestGraphSettings.chapter(level, blank(), fields, true) }
            val prepared = checked(path, given - "autofocusId", build) ?: build(emptyMap())
            val draft = blank().also { it.readData(prepared.data, level.registryAccess()) }
            val chapter = old ?: draft
            if (old == null) {
                group.addChapter(draft)
                QuestGraphSync.index(file, draft)
                created += draft
            } else apply(chapter, draft, setOf("filename", "autofocus_id"), chapter)
            texts(chapter, prepared, QuestTexts.chapter, chapter)
            focus[chapter] = given["autofocusId"]
        }
        return key
    }

    @JvmOverloads
    fun quest(chapter: String, key: String, definition: Map<String, Any?> = emptyMap()): String {
        val path = "quest '$key'"
        guard(path) {
            val home = QuestKeys.require(file, chapter, Kind.CHAPTER) as? Chapter ?: error("'$chapter' is not a chapter")
            val id = define(Kind.QUEST, key)
            val old = file.getBase(id)
            require(old == null || old is Quest) { "this key already belongs to a ${old!!.objectType.id}" }
            val given = known(path, definition, QuestGraphSettings.questFields + children)
            val settings = given - children - QuestGraphSettings.references
            val build = { fields: Map<String, Any?> -> QuestGraphSettings.quest(level, Quest(id, home), fields, true) }
            val prepared = checked(path, settings, build) ?: build(emptyMap())
            val draft = Quest(id, home).also { it.readData(prepared.data, level.registryAccess()) }
            val quest = old ?: draft
            val placed = position.any { it in settings }
            if (old == null) {
                home.addQuest(draft)
                QuestGraphSync.index(file, draft)
                created += draft
                if (!placed) unplaced.getOrPut(home, ::mutableListOf) += draft
            } else {
                if (quest.chapter !== home) {
                    QuestGraphSettings.move(quest, home)
                    mark(quest)
                }
                apply(quest, draft, QuestGraphSettings.referenceData + if (placed) emptySet() else position, quest)
            }
            texts(quest, prepared, QuestTexts.quest, quest)
            given["tasks"]?.let { children(quest, key, Kind.TASK, it, path) }
            given["rewards"]?.let { children(quest, key, Kind.REWARD, it, path) }
            references[quest] = given.filterKeys { it in QuestGraphSettings.references }
        }
        return key
    }

    /** 套用一个样板，返回建好的任务的键名。[parameters] 里要有 `chapter` 和 `key`。 */
    fun template(name: String, parameters: Map<String, Any?>): List<String> {
        var keys = emptyList<String>()
        guard("template '$name'") {
            val chapter = parameters["chapter"] as? String ?: error("please also write chapter")
            val quests = QuestTemplates.fill(QuestTemplates.load(name), parameters - "chapter")
            keys = quests.map { quest(chapter, it["key"] as? String ?: error("a quest in this template has no key"), it - "key") }
        }
        return keys
    }

    /** 读入一份定义文件。章节只写了 `key` 和 `quests` 时不动它的设置，文件里没写的任务也不动。 */
    internal fun load(document: Map<String, Any?>) {
        guard("file") {
            QuestKeys.requireKnown("part", document.keys, setOf("chapters"))
            QuestFiles.maps(document["chapters"], "chapters").forEachIndexed { index, entry -> guard("chapter ${index + 1}") {
                val key = entry["key"] as? String ?: error("key is missing")
                val settings = entry - setOf("key", "quests")
                if (settings.isNotEmpty() || QuestKeys.find(file, key, Kind.CHAPTER) == null) chapter(key, settings)
                if (entry["quests"] != null) QuestFiles.maps(entry["quests"], "quests").forEachIndexed { number, quest ->
                    guard("chapter '$key' > quest ${number + 1}") {
                        val template = quest["template"]
                        if (template != null) template(template as? String ?: error("template must be a name"), quest - "template" + ("chapter" to key))
                        else quest(key, quest["key"] as? String ?: error("key is missing"), quest - "key")
                    }
                }
            } }
        }
    }

    /** 删除任务、章节、子任务或奖励。已经不存在时返回 false，所以脚本里可以一直留着这一行。 */
    fun remove(key: String): Boolean {
        var found = false
        guard("remove '$key'") {
            val obj = QuestKeys.find(file, key, Kind.QUEST, Kind.CHAPTER, Kind.TASK, Kind.REWARD) ?: return@guard
            require(Kind.entries.any { it.type == obj.objectType }) { "a ${obj.objectType.id} cannot be removed" }
            require(obj.id !in defined) { "it is defined in the same batch" }
            removeLater(obj)
            found = true
        }
        return found
    }

    /** 删除无法撤回，所以留到全部检查都通过之后。 */
    internal fun removeLater(obj: QuestObjectBase) {
        removed[obj.id] = obj
    }

    internal fun removes(obj: QuestObjectBase): Boolean = obj.id in removed || QuestGraphSettings.owners(obj).any { it.id in removed }

    /** 批次里调用的旧接口改了任务。 */
    internal fun markChanged() {
        changed = true
    }

    private fun define(kind: Kind, key: String): Long = QuestKeys.definedId(kind, key).also {
        require(it !in removed) { "it is removed earlier in the same batch" }
        require(defined.add(it)) { "the ${kind.id} key '$key' is used twice in this batch" }
    }

    private fun children(quest: Quest, key: String, kind: Kind, value: Any, path: String) = guard("$path > ${kind.id}s") {
        val definitions = value as? Collection<*> ?: error("must be a list, for example [{ type: 'parcel', item: 'minecraft:apple' }]")
        require(definitions.size <= 128) { "at most 128 are allowed" }
        val before = QuestGraphSettings.children(quest, kind)
        val after = definitions.withIndex().mapNotNull { (index, definition) ->
            val where = "$path > ${kind.id} ${index + 1}"
            guard(where) { child(quest, key, kind, index, definition, where) }
        }
        val gone = before.filter { old -> after.none { it.id == old.id } }
        gone.forEach(::removeLater)
        val wanted = after + gone
        if (before != wanted) {
            before.forEach { if (it is Task) quest.removeTask(it) else quest.removeReward(it as Reward) }
            wanted.forEach { if (it is Task) quest.addTask(it) else quest.addReward(it as Reward) }
            // 客户端只会把新的加在最后，所以调换了先后，或者同一个键名换了类型时，要整份重发。
            val kept = after.filter { it in before }
            if (after != before.filter { it in after } + (after - kept.toSet()) || after.any { new -> new !in kept && before.any { it.id == new.id } }) changes.everything()
            mark(quest)
        }
    }

    private fun child(quest: Quest, key: String, kind: Kind, index: Int, definition: Any?, path: String): QuestObjectBase? {
        val given = (definition as? Map<*, *> ?: error("must be an object, for example { type: 'parcel', item: 'minecraft:apple' }"))
            .entries.filter { it.value != null }.associate { it.key.toString() to it.value }
        val type = given["type"] as? String ?: error("type is missing, for example 'parcel'")
        val ownKey = (given["key"] as? String)?.ifBlank { null } ?: "${key.lowercase()}/${kind.id}/$index"
        val id = define(kind, ownKey)
        val old = file.getBase(id)
        require(old == null || QuestGraphSettings.owners(old).firstOrNull() === quest && old.objectType == kind.type) {
            "the key '$ownKey' already belongs to another ${old!!.objectType.id}"
        }
        QuestObjectSettings.create(kind, id, quest, type)
        val data = (given["data"] as? Map<*, *>).orEmpty().entries.associate { it.key.toString() to it.value }
        val problems = errors.size
        val (draft, input) = checked(path, data + (given - childFields)) { fields ->
            val draft = QuestObjectSettings.create(kind, id, quest, type)
            draft to QuestObjectSettings.build(level, draft, draft, QuestGraphSettings.creationData(fields), true).input
        } ?: return null
        val current = old?.takeIf { QuestObjectSettings.type(it) === QuestObjectSettings.type(draft) }
        // 编辑器里还没填完的任务可以原样留着。
        if (draft is ItemMatchingTask && errors.size == problems && (current as ItemMatchingTask?)?.itemStack?.isEmpty != true) {
            require(!draft.itemStack.isEmpty) { "item is missing" }
        }
        if (current == null) {
            if (old is Task) replaced += old
            QuestGraphSync.index(file, draft)
        } else apply(current, draft, emptySet(), quest)
        val child = current ?: draft
        val texts = QuestObjectSettings.texts(child, input)
        texts(child, QuestGraphSettings.Prepared(input, texts, texts.keys.mapTo(linkedSetOf(QuestObjectSettings.locale(child, input))) { it.locale }),
            QuestTexts.child, quest)
        return child
    }

    /** 把 [obj] 改成 [wanted] 的样子，只动有变化的字段；[keep] 里的字段保持原样。当前存档对其他字段的覆写继续有效。 */
    private fun apply(obj: QuestObjectBase, wanted: QuestObjectBase, keep: Set<String>, owner: QuestObjectBase) {
        val now = SavedOverrideBaselines.withoutOverrides(obj) { QuestGraphSettings.write(obj, level) }
        val then = QuestGraphSettings.write(wanted, level)
        val fields = (now.allKeys + then.allKeys).filterTo(mutableSetOf()) { it !in keep && now[it] != then[it] }
        if (fields.isEmpty()) return
        val data = QuestGraphSettings.write(obj, level)
        fields.forEach { QuestGraphSettings.copyField(then, data, it) }
        QuestGraphSettings.read(obj, data, level)
        QuestGraphService.clearFieldOverrides(level, obj, fields)
        mark(owner)
    }


    /** 只处理定义里用到的语言，其他语言的翻译保持原样。 */
    private fun texts(obj: QuestObjectBase, prepared: QuestGraphSettings.Prepared, keys: List<QuestTexts.Key>, owner: QuestObjectBase) {
        for (locale in prepared.locales) for (key in keys) {
            val entry = QuestTexts.Entry(locale, key)
            val wanted = prepared.texts[entry]?.takeUnless { it == "" || it == emptyList<String>() }
            if (QuestTexts.get(obj, entry) == wanted) continue
            QuestTexts.set(obj, entry, wanted)
            mark(owner)
        }
    }

    private fun mark(obj: QuestObjectBase) {
        if (obj !in created) updated += obj
    }

    private fun finish() {
        place()
        link()
        focus.forEach { (chapter, value) -> guard("chapter '${QuestKeys.name(chapter)}' > autofocusId") {
            val wanted = if (value == null) "" else QuestGraphSettings.focus(chapter, value)
            val data = QuestGraphSettings.write(chapter, level)
            if (data.getString("autofocus_id") != wanted) {
                data.putString("autofocus_id", wanted)
                QuestGraphSettings.read(chapter, data, level)
                mark(chapter)
            }
        } }
    }

    /** 没写位置的新任务排在章节现有任务的下方。 */
    private fun place() = unplaced.forEach { (chapter, quests) ->
        val new = quests.toSet()
        val top = chapter.quests.filter { it !in new && !removes(it) }.maxOfOrNull { it.y }?.plus(SPACING) ?: 0.0
        quests.forEachIndexed { index, quest ->
            quest.setPosition(index % PER_ROW * SPACING, top + index / PER_ROW * SPACING)
        }
    }

    private fun Quest.setPosition(x: Double, y: Double) = QuestGraphSettings.read(this, QuestGraphSettings.write(this, level).apply {
        putDouble("x", x)
        putDouble("y", y)
    }, level)

    private fun link() {
        class Link(val quest: Quest, val fields: Map<String, Any?>) {
            val before = QuestGraphSettings.write(quest, level)
            val old = quest.streamDependencies().toList()
            val same = runCatching {
                val wanted = QuestGraphSettings.strings("dependencies", fields["dependencies"] ?: emptyList<String>())
                wanted.map { QuestGraphSettings.reference(file, it) }.toSet() == old.toSet()
            }.getOrDefault(false)
        }
        val links = references.map { (quest, fields) -> Link(quest, fields) }
        // 先断开有变化的前置，互换先后的两个任务才不会被误报成循环。
        links.filterNot { it.same }.forEach {
            journal.touch(it.quest)
            it.quest.clearDependencies()
        }
        links.forEach { link ->
            val styled = QuestGraphSettings.lineStyles.filterKeys { it in link.fields }.values
            val base = link.before.copy()
            QuestGraphSettings.referenceData.forEach { field -> if (!link.same || field !in dependencyData || field in styled) base.remove(field) }
            val build = { fields: Map<String, Any?> ->
                QuestGraphSettings.quest(level, link.quest, if ("dependencies" in fields || link.same) fields else fields - QuestGraphSettings.lineStyles.keys,
                    true, base.copy())
            }
            val fields = if (link.same) link.fields - "dependencies" else link.fields
            val wanted = (checked("quest '${QuestKeys.name(link.quest)}'", fields, build) ?: build(emptyMap())).data
            QuestGraphSettings.canonicalMutex(wanted)
            // 前置变了时，仍然存在的那些前置保留原来的连线样式。
            if (!link.same) {
                val kept = wanted.getList("dependencies", 8).mapTo(hashSetOf()) { it.asString }
                for (field in dependencyData - "dependencies") if (field in link.before && field !in wanted) {
                    val styles = link.before.getCompound(field).copy()
                    styles.allKeys.toList().filter { it !in kept }.forEach(styles::remove)
                    if (!styles.isEmpty) wanted.put(field, styles)
                }
            }
            if (QuestGraphSettings.referenceData.any { link.before[it] != wanted[it] }) {
                QuestGraphSettings.read(link.quest, wanted, level)
                mark(link.quest)
            }
        }
    }

    private operator fun CompoundTag.contains(key: String) = contains(key)

    private fun commit() {
        QuestGraphSync.changes.add(changes)
        replaced.forEach { old -> file.allTeamData.forEach { it.resetProgress(old) } }
        if (removed.isNotEmpty()) QuestGraphService.deleteNow(level, file, removed.values)
        if (changed || created.isNotEmpty() || updated.isNotEmpty() || removed.isNotEmpty()) QuestGraphSync.graphChanged(file)
    }

    private fun known(path: String, fields: Map<String, Any?>, allowed: Set<String>): Map<String, Any?> = fields.filter { (key, value) ->
        if (key !in allowed) errors += "$path > $key: there is no such setting" + QuestKeys.suggest(key, allowed)
        key in allowed && value != null
    }

    /** 整体校验；不通过时逐个字段再试，找出是哪几个字段的问题，并用其余字段继续，免得引用它的地方跟着报错。 */
    private fun <T : Any> checked(path: String, fields: Map<String, Any?>, build: (Map<String, Any?>) -> T): T? {
        val whole = try {
            return build(fields)
        } catch (e: Exception) {
            e
        }
        val wrong = fields.keys.filterTo(hashSetOf()) { key ->
            val problem = runCatching { build(fields.filterKeys { it == key }) }.exceptionOrNull()
            if (problem != null) report("$path > $key", problem)
            problem != null
        }
        if (wrong.isEmpty()) report(path, whole)
        return runCatching { build(if (wrong.isEmpty()) emptyMap() else fields - wrong) }.getOrNull()
    }

    private inline fun <T : Any> guard(path: String, action: () -> T?): T? = try {
        action()
    } catch (e: Exception) {
        report(path, e)
        null
    }

    private fun report(path: String, problem: Throwable) {
        val text = problem.message ?: problem.javaClass.simpleName
        errors += "$path: ${text.removePrefix(path.substringAfterLast(" > ") + " ")}"
    }

    /** 有一段脚本没能执行完，整批都不能生效。 */
    internal fun fail(message: String) {
        errors += message
    }

    companion object {
        private const val MAX_SHOWN = 50
        private const val PER_ROW = 8
        private const val SPACING = 1.5
        private val children = setOf("tasks", "rewards")
        private val childFields = setOf("type", "key", "data")
        private val position = setOf("x", "y")
        private val dependencyData = setOf("dependencies", "dep_control_pts", "dep_line_visibility")

        /** 正在执行的批次。任务只在服务端主线程修改，同一时间最多一个。 */
        internal var active: QuestGraphBatch? = null
            private set

        /** 执行一批定义。[checkOnly] 时只检查，结束后恢复原状。 */
        fun run(level: ServerLevel, checkOnly: Boolean, action: (QuestGraphBatch) -> Unit): Result {
            check(active == null) { "A batch cannot start inside another batch" }
            val batch = QuestGraphBatch(level, QuestGraphService.editable(level))
            active = batch
            var keep = false
            try {
                try {
                    action(batch)
                } catch (e: Exception) {
                    // 脚本自己的错误原样抛出，才能看到出错的行号。
                    if (!checkOnly && batch.errors.isEmpty()) throw e
                    batch.fail("The script stopped early: ${e.message}")
                }
                batch.finish()
                keep = !checkOnly && batch.errors.isEmpty()
                return Result(batch.created.size, batch.updated.size, batch.removed.size, batch.errors.toList())
            } finally {
                try {
                    if (!keep) batch.journal.rollback()
                } finally {
                    active = null
                }
                if (keep) batch.commit()
                // 即使最后什么都没有改，试着加进去再撤回时，FTB 也会认为任务改过，收件人索引就跟着作废了。
                DataManager.ensureTargetsFresh()
            }
        }
    }
}
