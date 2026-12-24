package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.bridge.IQuestExtension
import com.creeperyang.contactquests.bridge.ITeamDataExtension
import com.creeperyang.contactquests.compat.ftb.FtbCompat
import com.creeperyang.contactquests.compat.kubejs.QuestOverrideSavedData
import com.creeperyang.contactquests.quest.QuestKeys.Kind
import dev.ftb.mods.ftbquests.quest.*
import dev.ftb.mods.ftbquests.quest.reward.Reward
import dev.ftb.mods.ftbquests.quest.task.Task
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel

/**
 * 脚本与 AI NPC 修改任务的统一入口，只能在服务端主线程调用。
 * 所有 ID 参数都可以写键名，例如 `guild/job_1`，也可以写 FTB 的 16 位 ID。
 */
object QuestGraphService {
    private fun file(level: ServerLevel): ServerQuestFile {
        val file = ServerQuestFile.INSTANCE ?: error("FTB Quests has not loaded yet")
        require(file.server === level.server && level.server.isSameThread) {
            "Quest graph edits must run on the owning server thread"
        }
        return file
    }

    internal fun editable(level: ServerLevel): ServerQuestFile {
        check(FtbCompat.isAvailable(FtbCompat.Feature.SCRIPT_QUESTS)) {
            "Scripts cannot edit quests because FTB Quests has changed; update ContactQuests"
        }
        return file(level)
    }

    /** 批次里先不写盘、不同步，等整批成功后再一起处理。 */
    private fun persist(file: ServerQuestFile) {
        val batch = QuestGraphBatch.active ?: return QuestGraphSync.graphChanged(file)
        batch.markChanged()
        QuestGraphSync.refreshIds(file)
    }

    private fun chapter(file: ServerQuestFile, id: String): Chapter =
        QuestKeys.require(file, id, Kind.CHAPTER) as? Chapter ?: error("'$id' is not a chapter")

    private fun quest(file: ServerQuestFile, id: String): Quest =
        QuestKeys.require(file, id, Kind.QUEST) as? Quest ?: error("'$id' is not a quest")

    @JvmOverloads
    fun createChapter(
        level: ServerLevel,
        key: String,
        title: String,
        options: Map<String, Any?> = emptyMap()
    ): Chapter {
        val file = editable(level)
        val id = QuestKeys.stableId(Kind.CHAPTER, key)
        val existing = file.getBase(id)
        require(existing == null || existing is Chapter) { "ID belongs to another object type" }
        val chapter = existing ?: Chapter(id, file, file.defaultChapterGroup, QuestGraphSettings.filename(id))
        val prepared = QuestGraphSettings.chapter(level, chapter, mapOf("title" to title) + options, true)
        // 已存在的章节/任务 Key 保持幂等创建语义；仍校验传入参数合法性，但不隐式覆写已有内容。
        if (existing != null) return chapter
        QuestGraphSettings.read(chapter, prepared.data, level)
        file.defaultChapterGroup.addChapter(chapter)
        QuestGraphSync.index(file, chapter)
        QuestGraphSettings.applyText(chapter, prepared)
        persist(file)
        return chapter
    }

    @JvmOverloads
    fun createQuest(
        level: ServerLevel,
        chapterId: String,
        key: String,
        title: String,
        options: Map<String, Any?> = emptyMap()
    ): Quest {
        val file = editable(level)
        val chapter = chapter(file, chapterId)
        val id = QuestKeys.stableId(Kind.QUEST, key)
        val existing = file.getBase(id)
        require(existing == null || existing is Quest && existing.chapter === chapter) {
            "Quest key belongs to another object/parent"
        }
        val quest = existing ?: Quest(id, chapter)
        val prepared = QuestGraphSettings.quest(level, quest, mapOf("title" to title) + options, true)
        if (existing != null) return quest
        QuestGraphSettings.read(quest, prepared.data, level)
        chapter.addQuest(quest)
        QuestGraphSync.index(file, quest)
        QuestGraphSettings.applyText(quest, prepared)
        persist(file)
        return quest
    }

    fun getChapter(level: ServerLevel, id: String): Chapter? = QuestKeys.find(file(level), id, Kind.CHAPTER) as? Chapter

    fun getQuest(level: ServerLevel, id: String): Quest? = QuestKeys.find(file(level), id, Kind.QUEST) as? Quest

    fun getTask(level: ServerLevel, id: String): Task? = QuestKeys.find(file(level), id, Kind.TASK) as? Task

    fun getReward(level: ServerLevel, id: String): Reward? = QuestKeys.find(file(level), id, Kind.REWARD) as? Reward

    fun listChapters(level: ServerLevel): List<Chapter> = present(file(level).allChapters)

    fun listQuests(level: ServerLevel, chapterId: String): List<Quest> = present(getChapter(level, chapterId)?.quests)

    fun listTasks(level: ServerLevel, questId: String): List<Task> = present(getQuest(level, questId)?.tasks)

    fun listRewards(level: ServerLevel, questId: String): List<Reward> = present(getQuest(level, questId)?.rewards)

    private fun <T : QuestObjectBase> present(objects: Collection<T>?): List<T> =
        objects.orEmpty().filter { QuestGraphBatch.active?.removes(it) != true }

    /** 在执行图谱写入、保存与同步前先完整构造校验任务及其全部子任务与奖励。 */
    fun publishQuest(
        level: ServerLevel,
        chapterId: String,
        key: String,
        options: Map<String, Any?>,
        tasks: List<Map<String, Any?>>,
        rewards: List<Map<String, Any?>>
    ): Quest = publishQuest(level, chapterId, key, options, tasks, rewards) {}

    /** [checkRewards] 在修改任务图谱之前执行，抛出异常即放弃发布。 */
    internal fun publishQuest(
        level: ServerLevel,
        chapterId: String,
        key: String,
        options: Map<String, Any?>,
        tasks: List<Map<String, Any?>>,
        rewards: List<Map<String, Any?>>,
        checkRewards: (List<Reward>) -> Unit
    ): Quest {
        val file = editable(level)
        val chapter = chapter(file, chapterId)
        require(tasks.size <= 128 && rewards.size <= 128) { "Too many quest children" }
        val id = QuestKeys.stableId(Kind.QUEST, key)
        val existing = file.getBase(id)
        require(existing == null || existing is Quest && existing.chapter === chapter) {
            "Quest key belongs to another object/parent"
        }
        val quest = Quest(id, chapter)
        val prepared = QuestGraphSettings.quest(level, quest, options, true)
        val ids = mutableSetOf(id)
        fun children(kind: Kind, definitions: List<Map<String, Any?>>) = definitions.mapIndexed { index, fields ->
            QuestKeys.requireKnown("${kind.id} field", fields.keys, setOf("key", "type", "data"))
            val childKey = (fields["key"] as? String)?.takeUnless { it.isBlank() } ?: "$key/${kind.id}/$index"
            val type = fields["type"] as? String ?: error("A ${kind.id} needs a type")
            val childId = QuestKeys.stableId(kind, childKey)
            val present = file.getBase(childId)
            require(ids.add(childId) && (present == null || existing != null && QuestGraphSettings.owners(present).firstOrNull() === existing)) {
                "The ${kind.id} key '$childKey' already belongs to another object"
            }
            val child = QuestObjectSettings.create(kind, childId, quest, type)
            child to QuestObjectSettings.build(level, child, child, QuestGraphSettings.creationData(fields["data"]), true).input
        }
        val children = children(Kind.TASK, tasks) + children(Kind.REWARD, rewards)
        children.forEach { (child, _) -> InlineQuestSettings.entryIds(child).forEach { entryId ->
            require(ids.add(entryId)) { "Inline reward ID collides within the quest bundle" }
        } }
        if (existing != null) return existing
        checkRewards(children.mapNotNull { it.first as? Reward })
        QuestGraphSettings.read(quest, prepared.data, level)
        chapter.addQuest(quest)
        QuestGraphSync.index(file, quest)
        children.forEach { (child, _) ->
            if (child is Task) quest.addTask(child) else quest.addReward(child as Reward)
            QuestGraphSync.index(file, child)
        }
        QuestGraphSettings.applyText(quest, prepared)
        children.forEach { (child, input) -> QuestObjectSettings.text(child, input) }
        persist(file)
        return quest
    }

    /** 未提供的字段保持原值；传入空列表表示清空；传入 `DEFAULT` 恢复继承原生章设置。 */
    fun updateQuest(level: ServerLevel, id: String, options: Map<String, Any?>): Boolean {
        val file = editable(level)
        val quest = getQuest(level, id) ?: return false
        if (options.isEmpty()) return false
        val prepared = QuestGraphSettings.quest(level, quest, options)
        QuestGraphSettings.read(quest, prepared.data, level)
        QuestGraphSettings.applyText(quest, prepared)
        persist(file)
        return true
    }

    fun updateChapter(level: ServerLevel, id: String, options: Map<String, Any?>): Boolean {
        val file = editable(level)
        val chapter = getChapter(level, id) ?: return false
        if (options.isEmpty()) return false
        val prepared = QuestGraphSettings.chapter(level, chapter, options)
        QuestGraphSettings.read(chapter, prepared.data, level)
        QuestGraphSettings.applyText(chapter, prepared)
        persist(file)
        return true
    }

    fun addTask(level: ServerLevel, questId: String, key: String, type: String, data: CompoundTag): Task =
        add(level, questId, key, Kind.TASK, type, data) as Task

    fun addReward(level: ServerLevel, questId: String, key: String, type: String, data: CompoundTag): Reward =
        add(level, questId, key, Kind.REWARD, type, data) as Reward

    private fun add(level: ServerLevel, questId: String, key: String, kind: Kind, type: String, data: CompoundTag): QuestObjectBase {
        val file = editable(level)
        val quest = quest(file, questId)
        val id = QuestKeys.stableId(kind, key)
        val existing = file.getBase(id)
        val draft = QuestObjectSettings.create(kind, id, quest, type)
        require(existing == null || QuestGraphSettings.owners(existing).firstOrNull() === quest && existing.objectType == kind.type
            && QuestObjectSettings.type(existing) === QuestObjectSettings.type(draft)) {
            "The ${kind.id} key '$key' already belongs to another object"
        }
        val built = QuestObjectSettings.build(level, draft, existing ?: draft, data, true)
        if (existing != null) change(level, existing, built)
        else {
            if (draft is Task) quest.addTask(draft) else quest.addReward(draft as Reward)
            QuestGraphSync.index(file, draft)
            QuestObjectSettings.text(draft, built.input)
        }
        persist(file)
        return existing ?: draft
    }

    fun updateTask(level: ServerLevel, id: String, data: CompoundTag): Boolean = update(level, getTask(level, id), Kind.TASK, data)

    fun updateReward(level: ServerLevel, id: String, data: CompoundTag): Boolean = update(level, getReward(level, id), Kind.REWARD, data)

    private fun update(level: ServerLevel, obj: QuestObjectBase?, kind: Kind, data: CompoundTag): Boolean {
        val file = editable(level)
        if (obj == null || data.isEmpty) return false
        val quest = QuestGraphSettings.owners(obj).first() as Quest
        val type = if (obj is Task) obj.type.typeId else (obj as Reward).type.typeId
        change(level, obj, QuestObjectSettings.build(level, QuestObjectSettings.create(kind, obj.id, quest, type.toString()), obj, data, false))
        persist(file)
        return true
    }

    private fun change(level: ServerLevel, obj: QuestObjectBase, built: QuestObjectSettings.Built) {
        QuestGraphSettings.read(obj, built.data, level)
        clearFieldOverrides(level, obj, built.input.allKeys)
        QuestObjectSettings.text(obj, built.input)
    }

    fun moveQuest(level: ServerLevel, id: String, chapterId: String): Boolean {
        val file = editable(level)
        val quest = getQuest(level, id) ?: return false
        val chapter = chapter(file, chapterId)
        if (quest.chapter === chapter) return false
        QuestGraphSettings.move(quest, chapter)
        persist(file)
        return true
    }

    fun deleteQuest(level: ServerLevel, id: String): Boolean = delete(level, id, Kind.QUEST)

    fun deleteChapter(level: ServerLevel, id: String): Boolean = delete(level, id, Kind.CHAPTER)

    fun deleteTask(level: ServerLevel, id: String): Boolean = delete(level, id, Kind.TASK)

    fun deleteReward(level: ServerLevel, id: String): Boolean = delete(level, id, Kind.REWARD)

    private fun delete(level: ServerLevel, id: String, kind: Kind): Boolean {
        val file = editable(level)
        val obj = QuestKeys.find(file, id, kind) ?: return false
        require(obj.objectType == kind.type) { "'$id' is a ${obj.objectType.id}, not a ${kind.id}" }
        val batch = QuestGraphBatch.active
        if (batch != null) batch.removeLater(obj)
        else {
            deleteNow(level, file, listOf(obj))
            persist(file)
        }
        return true
    }

    /** 删除对象和它们的全部内容，并清掉玩家数据、覆写与互斥引用。无法撤回。 */
    internal fun deleteNow(level: ServerLevel, file: ServerQuestFile, objects: Collection<QuestObjectBase>) {
        val removed = linkedMapOf<Long, QuestObjectBase>()
        fun collect(value: QuestObjectBase) {
            removed[value.id] = value
            if (value is QuestObject) value.children.toList().forEach(::collect)
        }
        objects.forEach(::collect)
        val roots = objects.filter { obj -> QuestGraphSettings.owners(obj).none { it.id in removed } }.map { it.id }
        val quests = file.allChapters.flatMap { it.quests }.filter { it.id !in removed }
        // 客户端不会自己断开指向已删除对象的前置，重新读取一遍这些任务才会。
        quests.filter { quest -> quest.streamDependencies().anyMatch { it.id in removed } }.forEach(QuestGraphSync.changes::edited)
        check(file.deleteObjects(roots)) { "FTB Quests rejected the deletion" }
        QuestGraphSync.changes.removed(roots, removed.keys)
        val overrides = QuestOverrideSavedData.get(level)
        removed.forEach { (deleted, deletedObject) ->
            overrides.clearOverride(deleted)
            file.translationManager.removeAllTranslations(deletedObject)
            file.allTeamData.forEach { team ->
                val ext = team as? ITeamDataExtension
                ext?.`contactQuests$unforceQuest`(deleted)
                ext?.`contactQuests$unblockQuest`(deleted)
            }
        }
        // FTB 原生只清理标准前置依赖引用；此处额外剔除 Contact 互斥引用，避免 ALL 互斥规则残留已删除的任务 ID。
        quests.forEach { quest ->
            val rules = ((quest as Any) as? IQuestExtension)?.`contactQuests$getRules`() ?: return@forEach
            if (rules.mutexIds.removeIf { QuestKeys.parse(it) in removed }) QuestGraphSync.changes.edited(quest)
        }
    }

    /** 脚本改了共用的任务文件，当前存档对这些字段（[changed] 为存盘字段名）的覆写不再有效。 */
    internal fun clearFieldOverrides(level: ServerLevel, obj: QuestObjectBase, changed: Collection<String>) {
        val saved = QuestOverrideSavedData.get(level)
        changed.forEach { saved.clearOverride(obj.id, overrideNames[it] ?: it) }
    }

    private val overrideNames = mapOf(
        "TargetAddressee" to "target", "target_addressee" to "target", "inner_item" to "item",
        "postcard_style" to "style", "postcard_text" to "text", "random_bonus" to "randomBonus"
    )
}
