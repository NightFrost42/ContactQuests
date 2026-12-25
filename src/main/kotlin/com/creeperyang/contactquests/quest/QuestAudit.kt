package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.bridge.IQuestExtension
import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.compat.ftb.FtbCompat
import com.creeperyang.contactquests.config.ChoiceTemplateConfig
import com.creeperyang.contactquests.config.NpcConfigManager
import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.data.NpcTargetResolver
import com.creeperyang.contactquests.llm.NpcLlmConfig
import com.creeperyang.contactquests.order.OrderBoard
import com.creeperyang.contactquests.order.OrderMarks
import com.creeperyang.contactquests.quest.reward.*
import com.creeperyang.contactquests.quest.task.ContactTask
import com.creeperyang.contactquests.quest.task.ItemMatchingTask
import com.creeperyang.contactquests.quest.task.ParcelTask
import com.creeperyang.contactquests.quest.task.PostcardTask
import com.creeperyang.contactquests.utils.PlayerNames
import com.creeperyang.contactquests.utils.PostcardUtils
import dev.ftb.mods.ftbquests.quest.*
import dev.ftb.mods.ftbquests.quest.loot.RewardTable
import dev.ftb.mods.ftbquests.quest.reward.ItemReward
import dev.ftb.mods.ftbquests.quest.reward.Reward
import dev.ftb.mods.ftbquests.quest.task.Task
import net.minecraft.ChatFormatting
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentUtils
import net.minecraft.world.item.ItemStack
import java.util.Locale

/** 找出会让玩家卡住、寄错信或领不到奖励的设置。只读，每条都写明怎么改。 */
internal class QuestAudit private constructor(private val file: ServerQuestFile) {
    enum class Level(val color: ChatFormatting) {
        ERROR(ChatFormatting.RED), WARNING(ChatFormatting.YELLOW), NOTE(ChatFormatting.GRAY)
    }

    /** [quest] 是要去修改的任务；配置文件之类的问题没有对应的任务。 */
    class Finding(val level: Level, val key: String, val quest: Quest?, val message: Component)

    private val findings = mutableListOf<Finding>()
    /** 已截止的轮换订单很快会删掉，不用检查。 */
    private val quests = file.allChapters.flatMap { it.quests }.filterNot(OrderMarks::closed)

    private fun add(level: Level, key: String, quest: Quest?, vararg args: Any) {
        findings.add(Finding(level, key, quest, Component.translatable("contactquests.audit.$key", *args)))
    }

    private fun run(): List<Finding> {
        DataManager.ensureTargetsFresh()
        checkFiles()
        checkNames()
        quests.forEach { quest ->
            quest.tasks.forEach { checkTask(quest, it) }
            quest.rewards.forEach { checkReward(quest, it) }
        }
        checkOrder()
        checkAi()
        return findings.sortedBy { it.level }
    }

    private fun checkFiles() {
        for (guard in listOf(ContactCompat.guard, FtbCompat.guard)) {
            if (guard.disabled.isNotEmpty()) findings.add(Finding(Level.ERROR, "outdated", null, guard.unavailable(guard.disabled.keys)))
        }
        for ((name, problem) in listOf(
            "npc_config.json" to NpcConfigManager.problem,
            "npc_llm.json" to NpcLlmConfig.problem,
            "choice_templates.json" to ChoiceTemplateConfig.problem
        )) {
            if (problem != null) add(Level.ERROR, "config", null, name, problem)
        }
        OrderBoard.current?.inspect().orEmpty().forEach { (name, problems) -> problems.forEach { add(Level.ERROR, "orders", null, name, it) } }
        val unused = NpcConfigManager.getAllNpcNames() - NpcTargetResolver.activeNames(file.server.overworld())
        if (unused.isNotEmpty()) add(Level.NOTE, "unused_npcs", null, unused.size, sample(unused))
    }

    private fun checkNames() {
        val users = linkedMapOf<String, Quest?>()
        fun use(name: String, quest: Quest, blankLevel: Level, blankKey: String) {
            if (name.isBlank()) add(blankLevel, blankKey, quest) else users.putIfAbsent(name, quest)
        }
        quests.forEach { quest ->
            quest.tasks.forEach { if (it is ContactTask) use(it.targetAddressee, quest, Level.ERROR, "recipient_blank") }
            quest.rewards.forEach { if (it is ParcelRewardBase) use(it.targetAddressee, quest, Level.WARNING, "sender_blank") }
        }
        NpcLlmConfig.names().forEach { users.putIfAbsent(it, null) }

        val players = PlayerNames.all(file.server).mapTo(hashSetOf()) { it.lowercase(Locale.ROOT) }
        users.forEach { (name, quest) ->
            if (name != name.trim()) add(Level.WARNING, "name_spaces", quest, name)
            if (name.lowercase(Locale.ROOT) in players) add(Level.WARNING, "player_name", quest, name)
        }
        users.keys.groupBy { name -> name.filterNot(Char::isWhitespace).lowercase(Locale.ROOT) }.values.filter { it.size > 1 }
            .forEach { same -> add(Level.WARNING, "similar_names", users[same.last()] ?: users[same.first()], same.joinToString { "“$it”" }) }
    }

    private fun checkTask(quest: Quest, task: Task) {
        when (task) {
            // 红包任务可以不限定装什么。
            is ItemMatchingTask -> if (task is ParcelTask && task.itemStack.isEmpty || missing(task.itemStack)) add(Level.ERROR, "task_item", quest)
            is PostcardTask -> if (task.postcardStyle.isNotBlank() && !styleExists(task.postcardStyle)) {
                add(Level.ERROR, "task_style", quest, task.postcardStyle)
            }
        }
    }

    private fun checkReward(quest: Quest, reward: Reward) {
        when (reward) {
            is ParcelRandomReward -> checkTable(quest, reward)
            is ParcelReward, is RedPacketReward, is PostcardReward -> checkMail(quest, reward)
        }
    }

    private fun checkMail(quest: Quest, reward: Reward) {
        val item = when (reward) {
            is ParcelReward -> reward.item
            is RedPacketReward -> reward.item
            is ItemReward -> reward.item
            is PostcardReward -> {
                if (reward.postcardStyle.isNotBlank() && !styleExists(reward.postcardStyle)) {
                    add(Level.WARNING, "reward_style", quest, reward.postcardStyle)
                }
                return
            }
            else -> return
        }
        if (item.isEmpty || missing(item)) add(Level.ERROR, "reward_item", quest)
    }

    private fun checkTable(quest: Quest, reward: ParcelRandomReward) {
        val choice = reward as? ParcelChoiceReward
        if (choice != null && !ChoiceTemplateConfig.hasGroup(choice.templateGroup)) {
            add(Level.ERROR, "choice_letters", quest, choice.templateGroup)
        }
        val table: RewardTable? = reward.table
        val entries = table?.weightedRewards.orEmpty()
        if (table == null || entries.isEmpty()) {
            add(Level.ERROR, if (table == null) "table_missing" else "table_empty", quest)
            return
        }
        entries.forEach { checkMail(quest, it.reward) }
        if (choice != null) {
            if (entries.size > QuestGraphValidation.MAX_CHOICES) add(Level.ERROR, "choice_size", quest, entries.size, QuestGraphValidation.MAX_CHOICES)
            if (entries.any { !QuestGraphValidation.canBeChosen(it.reward) }) add(Level.ERROR, "choice_type", quest)
        } else if (reward !is ParcelAllTableReward) {
            val total = table.getTotalWeight(false)
            if (entries.any { !it.weight.isFinite() || it.weight < 0 } || !total.isFinite() || total <= 0) add(Level.ERROR, "table_weight", quest)
        }
    }

    /** FTB 没有公开前置的完成方式，只能从存盘数据里读。 */
    private class Needs(quest: Quest) {
        private val data = CompoundTag().also { quest.writeData(it, quest.questFile.holderLookup()) }
        private val requirement = DependencyRequirement.NAME_MAP[data.getString("dependency_requirement")]
        val total = quest.streamDependencies().count().toInt()
        val minimum = when {
            quest.minRequiredDependencies > 0 -> quest.minRequiredDependencies
            requirement.needOnlyOne() -> 1
            else -> total
        }
        val allCompleted = minimum == total && requirement.needCompletion()
    }

    private val needs = quests.filter { it.hasDependencies() }.associate { it.id to Needs(it) }

    /**
     * 从开局起逐个打开能做的任务，直到再也打不开新的。剩下的任务玩家永远做不到：
     * 有的前置绕成了一圈，有的需要的标签只由更后面的任务给出。没有任何奖励会给的标签当作由脚本或命令发放。
     */
    private fun checkOrder() {
        val rules = quests.associateWith { ((it as Any) as? IQuestExtension)?.`contactQuests$getRules`() ?: QuestRules() }
        val sources = quests.flatMapTo(hashSetOf(), ::unlocked)
        val open = hashSetOf<Long>()
        val tags = hashSetOf<String>()

        fun blockers(quest: Quest) = quest.streamDependencies().toList().filterNot { dependency -> members(dependency).all { it.id in open } }
        fun dependenciesMet(quest: Quest): Boolean {
            val need = needs[quest.id] ?: return true
            return need.total - blockers(quest).size >= need.minimum
        }
        fun tagsMet(quest: Quest): Boolean {
            val rule = rules.getValue(quest)
            val met = { tag: String -> tag in tags || tag !in sources }
            return rule.requiredTags.isEmpty() || if (rule.tagMode == DependencyMode.ANY) rule.requiredTags.any(met) else rule.requiredTags.all(met)
        }

        var closed = quests
        do {
            val before = closed.size
            closed = closed.filterNot { quest ->
                (dependenciesMet(quest) && tagsMet(quest)).also { if (it) {
                    open.add(quest.id)
                    tags.addAll(unlocked(quest))
                } }
            }
        } while (closed.size < before)

        cycles(closed) { quest -> blockers(quest).flatMap(::members).filter { it.id !in open } }.forEach { loop ->
            add(Level.ERROR, "cycle", loop.first(), ComponentUtils.formatList(loop.map(QuestTexts::name), Component.literal(" → ")))
        }
        closed.filter(::dependenciesMet).forEach { quest ->
            add(Level.ERROR, "tag_order", quest, rules.getValue(quest).requiredTags.filter { it in sources && it !in tags }.joinToString())
        }
        rules.forEach { (quest, rule) ->
            val lost = rule.requiredTags.filter { it !in sources }.distinct()
            if (lost.isNotEmpty()) add(Level.NOTE, "tag_source", quest, lost.joinToString())
            checkMutex(quest, rule)
        }
    }

    /** 找出 [quests] 里的圈，每个圈首尾是同一个任务。任务链可能很长，不用递归。 */
    private fun cycles(quests: List<Quest>, next: (Quest) -> List<Quest>): List<List<Quest>> {
        val found = mutableListOf<List<Quest>>()
        val finished = hashSetOf<Long>()
        val onPath = hashSetOf<Long>()
        quests.filter { it.id !in finished }.forEach { start ->
            val path = ArrayDeque<Pair<Quest, Iterator<Quest>>>()
            fun enter(quest: Quest) {
                if (quest.id !in finished && onPath.add(quest.id)) path.addLast(quest to next(quest).iterator())
            }
            enter(start)
            while (path.isNotEmpty()) {
                val (quest, rest) = path.last()
                if (rest.hasNext()) {
                    val dependency = rest.next()
                    if (dependency.id in onPath) found.add(path.map { it.first }.dropWhile { it !== dependency } + dependency) else enter(dependency)
                } else {
                    path.removeLast()
                    onPath.remove(quest.id)
                    finished.add(quest.id)
                }
            }
        }
        return found
    }

    /** 前置可以是子任务或整个章节，换算成需要完成的任务。 */
    private fun members(dependency: QuestObject): List<Quest> = when (dependency) {
        is Quest -> listOf(dependency)
        is Task -> listOf(dependency.quest)
        is Chapter -> dependency.quests
        else -> emptyList()
    }

    private fun checkMutex(quest: Quest, rule: QuestRules) {
        if (rule.mutexIds.isEmpty()) return
        val targets = rule.mutexTargets(file)
        if (targets.size < rule.mutexIds.size) add(Level.WARNING, "mutex_missing", quest, rule.mutexIds.size - targets.size)
        if (targets.any { it === quest || it is Task && it.quest === quest }) add(Level.WARNING, "mutex_self", quest)
        val before = prerequisites(quest)
        val done = targets.filter { it.id in before || it is Task && it.quest.id in before }
        val locked = when (rule.mutexMode) {
            MutexMode.ANY -> done.isNotEmpty()
            MutexMode.ALL -> done.isNotEmpty() && done.size == targets.size
            MutexMode.NUMBER -> done.size >= rule.mutexCount
        }
        if (locked) add(Level.ERROR, "mutex_locked", quest, TagNames.join(done.map { QuestTexts.name((it as? Task)?.quest ?: it) }))
    }

    /** 做 [quest] 之前必定已经完成的任务。只沿“全部完成”的前置往前找。 */
    private fun prerequisites(quest: Quest): Set<Long> {
        val seen = hashSetOf<Long>()
        val pending = ArrayDeque(listOf(quest))
        while (pending.isNotEmpty()) {
            val current = pending.removeLast()
            if (needs[current.id]?.allCompleted != true) continue
            current.streamDependencies().toList().flatMap(::members).forEach { if (seen.add(it.id)) pending.add(it) }
        }
        return seen - quest.id
    }

    private fun checkAi() {
        val config = NpcLlmConfig.current()
        NpcLlmConfig.names().forEach { name ->
            val npc = config.npcs.getValue(name)
            val provider = config.providers.getValue(npc.provider)
            if (provider.transport != "mock" && provider.apiKeyEnv.isNotBlank() && System.getenv(provider.apiKeyEnv).isNullOrBlank()) {
                add(Level.ERROR, "ai_key", null, name, provider.apiKeyEnv)
            }
            if ("publish_quest" in npc.tools && "publish_quest" in provider.tools && QuestKeys.find(file, npc.chapterId, QuestKeys.Kind.CHAPTER) !is Chapter) {
                add(Level.ERROR, "ai_chapter", null, name, npc.chapterId)
            }
            val own = npc.dailyLimit?.maxRequests ?: 0
            if (config.dailyLimit.maxRequests in 1 until own) add(Level.WARNING, "ai_limit", null, name, own, config.dailyLimit.maxRequests)
        }
    }

    /** 完成 [quest] 后能拿到的标签，包括奖励表里的邮件附带的。 */
    private fun unlocked(quest: Quest): List<String> = quest.rewards.flatMap { reward ->
        val nested = (reward as? ParcelRandomReward)?.table?.weightedRewards.orEmpty().map { it.reward }
        (nested + reward).filterIsInstance<ParcelRewardBase>().flatMap { it.unlockTags }
    }

    private val styles by lazy { PostcardUtils.styleIds().toSet() }

    /** Contact 的卡面读不到时不下结论。 */
    private fun styleExists(style: String) = styles.size <= 1 || PostcardUtils.normalizeStyleId(style)?.toString() in styles

    /** 所属模组被移除后，FTB 用占位物品代替。 */
    private fun missing(stack: ItemStack) = BuiltInRegistries.ITEM.getKey(stack.item).toString() == "ftbquests:missing_item"

    private fun sample(names: Collection<String>) = names.take(5).joinToString() + if (names.size > 5) " …" else ""

    companion object {
        fun run(file: ServerQuestFile): List<Finding> = QuestAudit(file).run()

        /** 任务要求的和奖励会给出的全部标签。 */
        fun tags(file: ServerQuestFile): Set<String> = QuestAudit(file).run {
            quests.flatMapTo(sortedSetOf()) { unlocked(it) + ((it as Any) as? IQuestExtension)?.`contactQuests$getRequiredTags`().orEmpty() }
        }
    }
}
