package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.bridge.IQuestExtension
import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.data.TaskDeliverySavedData
import dev.ftb.mods.ftbquests.quest.BaseQuestFile
import dev.ftb.mods.ftbquests.quest.Chapter
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbquests.quest.TeamData
import dev.ftb.mods.ftbquests.quest.task.Task

/** 只能选一边的任务：互斥任务，以及 FTB Quests 自带的“最多完成几个后续任务”。 */
internal object QuestBranches {
    private var file: BaseQuestFile? = null
    private var revision = -1L
    private var rivals = emptyMap<Long, Set<Quest>>()

    fun clear() {
        file = null
        rivals = emptyMap()
    }

    /** 完成 [quest] 会让别的任务再也做不了，而队伍还没有在这一边动过手。 */
    fun isUndecided(quest: Quest, data: TeamData): Boolean {
        val others = rivals(data.file as ServerQuestFile)[quest.id] ?: return false
        return others.any { !data.isCompleted(it) && !isClosed(it, data) } && !isStarted(quest, data)
    }

    private fun isStarted(quest: Quest, data: TeamData): Boolean {
        val queue = TaskDeliverySavedData[(data.file as ServerQuestFile).server.overworld()]
        return quest.tasks.any { data.getProgress(it) > 0 || queue.getPendingAmount(data.teamId, it.id) > 0 }
    }

    private fun isClosed(quest: Quest, data: TeamData) =
        ((quest as Any) as? IQuestExtension)?.`contactQuests$isLockedByMutex`(data) == true || data.isExcludedByOtherQuestline(quest)

    /** 互斥可以只写在其中一边，所以两边都要记。 */
    private fun rivals(current: BaseQuestFile): Map<Long, Set<Quest>> {
        if (file === current && revision == DataManager.questRevision) return rivals
        val found = hashMapOf<Long, MutableSet<Quest>>()
        fun link(a: Quest, b: Quest) {
            if (a === b) return
            found.getOrPut(a.id) { linkedSetOf() }.add(b)
            found.getOrPut(b.id) { linkedSetOf() }.add(a)
        }
        current.allChapters.flatMap { it.quests }.forEach { quest ->
            ((quest as Any) as? IQuestExtension)?.`contactQuests$getRules`()?.mutexTargets(current)?.forEach { target ->
                when (target) {
                    is Quest -> link(quest, target)
                    is Task -> link(quest, target.quest)
                    is Chapter -> target.quests.forEach { link(quest, it) }
                }
            }
            if (quest.isExclusiveQuest) quest.streamDependencies().filter { it is Quest }.forEach { shared ->
                (shared as Quest).dependants.forEach { if (it is Quest && it.isExclusiveQuest) link(quest, it) }
            }
        }
        file = current
        revision = DataManager.questRevision
        rivals = found
        return found
    }
}
