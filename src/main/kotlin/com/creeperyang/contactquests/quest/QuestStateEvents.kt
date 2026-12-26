package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.bridge.IQuestExtension
import com.creeperyang.contactquests.bridge.ITeamDataExtension
import com.creeperyang.contactquests.data.DataManager
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbquests.quest.TeamData
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.server.level.ServerPlayer
import net.minecraftforge.fml.ModList
import java.util.UUID
import java.util.function.Consumer

/** 仅在服务端发生真实状态变更时触发事件；只读查询、状态快照、网络同步与读盘加载绝不发射。 */
object QuestStateEvents {
    data class State(
        val tags: List<String>,
        val mutex: Boolean,
        val scriptBlocked: Boolean,
        val startable: Boolean
    )

    data class Change(
        val kind: String,
        val questId: String,
        val tag: String,
        val teamId: UUID,
        val playerId: UUID?,
        val player: ServerPlayer?,
        val members: List<UUID>,
        val before: State,
        val after: State,
        val cause: String,
        val sequence: Long
    )

    private data class Transaction(
        var depth: Int,
        val before: MutableMap<Quest, State>,
        val beforeTags: List<String>,
        val actor: ServerPlayer?,
        val actorId: UUID?,
        val cause: String
    )

    private val transactions = java.util.IdentityHashMap<TeamData, Transaction>()
    private val mutations = ThreadLocal.withInitial { java.util.ArrayDeque<Runnable>() }
    private val actors = ThreadLocal<ServerPlayer?>()
    private val actorIds = ThreadLocal<UUID?>()
    private val causes = ThreadLocal<String?>()
    private val listeners = mutableListOf<Consumer<Change>>()
    private val queue = java.util.ArrayDeque<Change>()
    private var dispatching = false
    private var sequence = 0L
    private val revisions = java.util.WeakHashMap<TeamData, Long>()

    /** 每当队伍的任务进度或标签可能有变化时增加，用来判断缓存是否过期。 */
    fun revision(team: TeamData): Long = revisions[team] ?: 0L

    @JvmStatic
    fun withActor(player: ServerPlayer?, cause: String, action: Runnable) {
        withIdentity(player?.uuid, player, cause, action)
    }

    @JvmStatic
    fun withIdentity(playerId: UUID?, player: ServerPlayer?, cause: String, action: Runnable) {
        val oldActor = actors.get()
        val oldId = actorIds.get()
        val oldCause = causes.get()
        actors.set(player)
        actorIds.set(playerId)
        causes.set(cause)
        try {
            action.run()
        } finally {
            actors.set(oldActor)
            actorIds.set(oldId)
            causes.set(oldCause)
        }
    }

    @JvmStatic
    fun addListener(listener: Consumer<Change>) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Consumer<Change>) {
        listeners.remove(listener)
    }

    /** 没有任何监听者时不必为每次进度变化对比全部任务。 */
    private fun observed(): Boolean = listeners.isNotEmpty() || ModList.get().isLoaded("kubejs") &&
        com.creeperyang.contactquests.compat.kubejs.QuestStateEventBridge.hasListeners()

    /** 与 [endMutation] 成对使用；结束时要恢复开始时的操作者身份。 */
    @JvmStatic
    fun beginMutation(team: TeamData, playerId: UUID?, player: ServerPlayer?, cause: String) {
        withIdentity(playerId, player, cause) { begin(team, cause) }
        mutations.get().push(Runnable { withIdentity(playerId, player, cause) { end(team) } })
    }

    @JvmStatic
    fun endMutation() {
        mutations.get().poll()?.run()
    }

    /**
     * 每个服务端 tick 末调用。注入点只在原方法正常返回时执行，原方法抛出异常会留下没有结束的记录，
     * 不清理的话该队伍之后不再产生任何状态事件。
     */
    @JvmStatic
    fun finishInterrupted() {
        mutations.remove()
        if (transactions.isEmpty()) return
        ContactQuests.warn("Finishing %d quest state changes interrupted by an error", transactions.size)
        try {
            transactions.keys.toList().forEach { team ->
                transactions[team]?.depth = 1
                end(team)
            }
        } catch (e: Exception) {
            ContactQuests.error("Failed to report interrupted quest state changes", e)
        } finally {
            transactions.clear()
        }
    }

    /** 互斥只跟引用目标的完成状态有关。普通进度变化不需要给整本任务书拍快照。 */
    private class Index(val file: ServerQuestFile, val revision: Long) {
        val mutex = hashMapOf<Long, MutableList<Quest>>()
        val tags = hashMapOf<String, MutableList<Quest>>()

        init {
            for (chapter in file.allChapters) for (quest in chapter.quests) {
                val rule = ((quest as Any) as? IQuestExtension)?.`contactQuests$getRules`() ?: continue
                for (target in rule.mutexTargets(file)) mutex.getOrPut(target.id, ::mutableListOf).add(quest)
                for (tag in rule.requiredTags.distinct()) tags.getOrPut(tag, ::mutableListOf).add(quest)
            }
        }
    }

    private var index: Index? = null
    private fun index(file: ServerQuestFile): Index {
        val current = index
        if (current != null && current.file === file && current.revision == DataManager.questRevision) return current
        return Index(file, DataManager.questRevision).also { index = it }
    }

    internal fun clear() {
        index = null
        revisions.clear()
        transactions.clear()
        queue.clear()
    }

    @JvmStatic
    @JvmOverloads
    fun begin(team: TeamData, cause: String, tag: String = "", changedId: Long? = null) {
        val file = team.file as? ServerQuestFile ?: return
        if (!file.server.isSameThread) return
        val previous = transactions[team]
        if (previous == null && !observed()) return
        // FTB 的一次进度写入可能嵌套多次完成、解锁或脚本操作。只保留每个受影响任务的第一次快照。
        val tx = previous ?: Transaction(
            0, linkedMapOf(), tags(team), actors.get() ?: file.currentPlayer,
            actorIds.get() ?: file.currentPlayer?.uuid, causes.get() ?: cause
        ).also { transactions[team] = it }
        tx.depth++
        fun watch(quest: Quest) {
            tx.before.getOrPut(quest) { state(team, quest, tx.beforeTags) }
        }
        when {
            tag.isNotEmpty() -> index(file).tags[tag]?.forEach(::watch)
            changedId == null -> Unit
            cause.startsWith("script_") -> (file.getBase(changedId) as? Quest)?.let(::watch)
            else -> index(file).mutex[changedId]?.forEach(::watch)
        }
    }

    @JvmStatic
    fun end(team: TeamData) {
        val file = team.file as? ServerQuestFile ?: return
        if (!file.server.isSameThread) return
        revisions.merge(team, 1L, Long::plus)
        val tx = transactions[team] ?: return
        if (--tx.depth != 0) return
        transactions.remove(team)
        val beforeTags = tx.beforeTags
        val afterTags = tags(team)
        if (tx.before.isEmpty() && beforeTags == afterTags) return
        val members by lazy {
            FTBTeamsAPI.api().manager.getTeamByID(team.teamId).orElse(null)
                ?.members.orEmpty().sortedBy { it.toString() }
        }
        fun emit(kind: String, questId: String, tag: String, before: State, now: State) {
            queue.add(Change(kind, questId, tag, team.teamId, tx.actorId, tx.actor, members,
                before, now, tx.cause, ++sequence))
        }
        for (tag in afterTags - beforeTags.toSet()) {
            val matching = index(file).tags[tag].orEmpty()
            if (matching.isEmpty()) emit("tagUnlocked", "", tag,
                State(beforeTags, false, false, false), State(afterTags, false, false, false))
            for (q in matching) emit("tagUnlocked", q.codeString, tag,
                tx.before[q] ?: State(beforeTags, false, false, false), state(team, q, afterTags))
        }
        for ((q, before) in tx.before) {
            if (file.getBase(q.id) !== q) continue
            val now = state(team, q, afterTags)
            if (before.mutex != now.mutex) emit("mutexChanged", q.codeString, "", before, now)
            if (before.scriptBlocked != now.scriptBlocked) emit("scriptBlockChanged", q.codeString, "", before, now)
        }
        drain()
    }

    private fun state(team: TeamData, quest: Quest, tags: List<String>) = State(
        tags,
        ((quest as Any) as? IQuestExtension)?.`contactQuests$isLockedByMutex`(team) == true,
        (team as? ITeamDataExtension)?.`contactQuests$isQuestBlocked`(quest.id) == true,
        team.canStartTasks(quest)
    )

    private fun tags(team: TeamData) = (team as? ITeamDataExtension)?.`contactQuests$getTags`()?.sorted().orEmpty()

    private fun drain() {
        if (dispatching) return
        dispatching = true
        try {
            var count = 0
            while (queue.isNotEmpty()) {
                val change = queue.removeFirst()
                if (++count > 1024) {
                    queue.clear()
                    ContactQuests.warn("Quest state event chain exceeded 1024 changes")
                    break
                }
                listeners.toList().forEach { listener ->
                    runCatching { listener.accept(change) }
                        .onFailure { ContactQuests.warn("Quest state listener failed: %s", it.message, it) }
                }
                if (ModList.get().isLoaded("kubejs")) {
                    // 仅在加载 KubeJS 的运行环境下反射解析可选桥接类发送事件。
                    runCatching { com.creeperyang.contactquests.compat.kubejs.QuestStateEventBridge.post(change) }
                        .onFailure { ContactQuests.warn("Quest script event failed: %s", it.message, it) }
                }
            }
        } finally {
            dispatching = false
        }
    }
}
