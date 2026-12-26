package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.data.TaskMailAllocator
import com.creeperyang.contactquests.llm.NpcLlmConfig
import com.creeperyang.contactquests.quest.QuestBranches
import com.creeperyang.contactquests.quest.QuestStateEvents
import com.creeperyang.contactquests.quest.task.ParcelTask
import dev.ftb.mods.ftbquests.quest.TeamData
import net.minecraft.nbt.Tag
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import java.util.UUID

/** 装了派件升级后先寄哪个任务。 */
enum class DispatchStrategy {
    /** 按任务书里的顺序。 */
    BOOK,
    /** 差得最少的先寄。 */
    FASTEST,
    /** 每寄一次换下一个任务。 */
    ROTATE,
    /** 只寄队员置顶的任务。 */
    PINNED;

    fun next() = entries[(ordinal + 1) % entries.size]
    fun previous() = entries[(ordinal + entries.size - 1) % entries.size]
}

/** 准备寄给一个任务的货物：从哪几份里各拿多少。 */
internal class Shipment(val task: ParcelTask, val parts: List<Part>, val missing: Long) {
    class Part(val index: Int, val count: Int)

    val amount get() = parts.sumOf { it.count.toLong() }
    val isComplete get() = amount == missing
    fun first(size: Int) = Shipment(task, parts.take(size), missing)
}

/** 一支队伍现在可以自动寄件的包裹任务。只在任务进度或任务文件变化后重新整理，另外每五秒核对一次。 */
internal class DispatchPlan private constructor(private val data: TeamData, private val key: Key) {
    private data class Key(val file: Long, val progress: Long, val npcs: Any)
    private class Candidate(val task: ParcelTask, val place: Int)

    private val candidates = mutableListOf<Candidate>()
    private val matching = hashMapOf<Item, MutableList<Pair<ItemStack, List<Candidate>>>>()

    /** 没有自动挑选的任务数：选了就不能改走另一边的，以及收件人是 AI NPC 的。 */
    var undecided = 0
        private set
    var personal = 0
        private set

    private val pinned: Set<Long> by lazy {
        val players = data.serializeNBT().getCompound("player_data")
        players.allKeys.flatMap { id -> players.getCompound(id).getList("pinned_quests", Tag.TAG_STRING.toInt()).map { data.file.getID(it.asString) } }.toSet()
    }

    init {
        DataManager.parcelTasks.values.forEachIndexed { place, task ->
            val quest = task.quest
            if (task.targetAddressee.isBlank() || !TaskMailAllocator.isOpen(task, data) || !quest.isVisible(data)) return@forEachIndexed
            when {
                NpcLlmConfig.npc(task.targetAddressee) != null -> personal++
                QuestBranches.isUndecided(quest, data) -> undecided++
                else -> candidates.add(Candidate(task, place))
            }
        }
    }

    private fun candidates(stack: ItemStack): List<Candidate> {
        val known = matching.getOrPut(stack.item) { mutableListOf() }
        known.firstOrNull { ItemStack.isSameItemSameComponents(it.first, stack) }?.let { return it.second }
        return candidates.filter { TaskMailAllocator.matches(it.task, null, data, stack) }.also { known.add(stack.copyWithCount(1) to it) }
    }

    private fun missing(candidate: Candidate) = TaskMailAllocator.missing(candidate.task, data)

    /** [last] 是上一次寄给的任务，只有轮流时用到。 */
    private fun ordered(tasks: Collection<Candidate>, strategy: DispatchStrategy, last: Long): List<Candidate> = when (strategy) {
        DispatchStrategy.BOOK -> tasks.sortedBy { it.place }
        DispatchStrategy.PINNED -> tasks.filter { it.task.quest.id in pinned }.sortedBy { it.place }
        DispatchStrategy.FASTEST -> tasks.map { it to missing(it) }
            .sortedWith(compareBy({ (task, missing) -> missing.toDouble() / task.task.count }, { it.second }, { it.first.place })).map { it.first }
        DispatchStrategy.ROTATE -> {
            val size = DataManager.parcelTasks.size.coerceAtLeast(1)
            val start = DataManager.parcelTasks.keys.indexOf(last) + 1
            tasks.sortedBy { Math.floorMod(it.place - start, size) }
        }
    }

    /** 按顺序把 [goods] 分给各个任务，排在前面的先拿。只列出分到货物的任务。 */
    fun assign(goods: List<ItemStack>, strategy: DispatchStrategy, last: Long): List<Shipment> {
        val free = IntArray(goods.size) { goods[it].count }
        val lists = goods.map { if (it.isEmpty) emptyList() else candidates(it) }
        return ordered(lists.flatten().distinct(), strategy, last).mapNotNull { candidate ->
            val missing = missing(candidate)
            var left = missing
            val parts = goods.indices.mapNotNull { i ->
                val count = if (candidate in lists[i]) minOf(free[i].toLong(), left).toInt() else 0
                left -= count
                free[i] -= count
                if (count > 0) Shipment.Part(i, count) else null
            }
            if (parts.isEmpty()) null else Shipment(candidate.task, parts, missing)
        }
    }

    /** 接下来该寄的任务，和它还差的数量。 */
    fun next(strategy: DispatchStrategy, last: Long): Pair<ParcelTask, Long>? =
        ordered(candidates, strategy, last).firstNotNullOfOrNull { candidate -> missing(candidate).takeIf { it > 0 }?.let { candidate.task to it } }

    companion object {
        private const val LIFETIME = 100
        private val plans = hashMapOf<UUID, Pair<Long, DispatchPlan>>()

        fun clear() = plans.clear()

        fun expire(time: Long) {
            if (time % LIFETIME == 0L) plans.values.removeIf { time - it.first !in 0 until LIFETIME }
        }

        fun of(data: TeamData, time: Long): DispatchPlan {
            DataManager.ensureTargetsFresh()
            val key = Key(DataManager.questRevision, QuestStateEvents.revision(data), NpcLlmConfig.current())
            plans[data.teamId]?.let { (made, plan) -> if (plan.data === data && plan.key == key && time - made in 0 until LIFETIME) return plan }
            return DispatchPlan(data, key).also { plans[data.teamId] = time to it }
        }
    }
}
