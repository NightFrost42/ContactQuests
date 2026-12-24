package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.bridge.IQuestExtension
import com.creeperyang.contactquests.compat.kubejs.QuestOverrideSavedData
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerLevel

/** 记下一批改动之前的样子：开始时记录谁属于谁，每个对象在第一次被改之前再记录内容。 */
internal class QuestGraphJournal(private val level: ServerLevel, private val file: ServerQuestFile) {
    private class Before(val data: CompoundTag, val saved: CompoundTag?, val texts: QuestTexts.Overrides?)

    private val groups = file.chapterGroups.associateWith { it.chapters.toList() }
    private val chapters = file.allChapters.associateWith { it.quests.toList() }
    private val quests = chapters.values.flatten().associateWith { it.tasks.toList() to it.rewards.toList() }
    private val objects = linkedMapOf<QuestObjectBase, Before>()
    private val texts = QuestTexts.History()

    /** 即将修改 [obj]。 */
    fun touch(obj: QuestObjectBase) {
        if (obj in objects) return
        objects[obj] = Before(QuestGraphSettings.write(obj, level), QuestOverrideSavedData.get(level).getOverride(obj.id)?.copy(),
            ((obj as Any) as? IQuestExtension)?.let(QuestTexts::Overrides))
    }

    /** 即将修改 [obj] 的一条文字。 */
    fun text(obj: QuestObjectBase, entry: QuestTexts.Entry) {
        touch(obj)
        texts.remember(obj, entry)
    }

    fun rollback() {
        groups.forEach { (group, before) -> restore(group.chapters, before, group::removeChapter, group::addChapter) }
        chapters.forEach { (chapter, before) ->
            before.forEach { QuestGraphSettings.move(it, chapter) }
            restore(chapter.quests, before, chapter::removeQuest, chapter::addQuest)
        }
        quests.forEach { (quest, before) ->
            restore(quest.tasks, before.first, quest::removeTask, quest::addTask)
            restore(quest.rewards, before.second, quest::removeReward, quest::addReward)
        }
        // 前置关系按 ID 读回，所以要先恢复索引。
        QuestGraphSync.refreshIds(file)
        texts.restore()
        val saved = QuestOverrideSavedData.get(level)
        objects.forEach { (obj, before) ->
            QuestGraphSettings.read(obj, before.data, level)
            saved.restoreOverride(obj.id, before.saved)
            before.texts?.restore()
        }
        file.clearCachedData()
        file.clearCachedProgress()
    }

    private fun <T> restore(now: Collection<T>, before: List<T>, remove: (T) -> Unit, add: (T) -> Unit) {
        if (now.toList() == before) return
        now.toList().forEach(remove)
        before.forEach(add)
    }
}
