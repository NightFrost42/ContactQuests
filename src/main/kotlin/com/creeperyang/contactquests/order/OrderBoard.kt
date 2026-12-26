package com.creeperyang.contactquests.order

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.bridge.ITeamDataExtension
import com.creeperyang.contactquests.compat.ftb.FtbCompat
import com.creeperyang.contactquests.config.ConfigFiles
import com.creeperyang.contactquests.data.TaskDeliverySavedData
import com.creeperyang.contactquests.order.OrderSavedData.Group
import com.creeperyang.contactquests.order.OrderSavedData.Live
import com.creeperyang.contactquests.order.OrderSavedData.Owed
import com.creeperyang.contactquests.quest.QuestFiles
import com.creeperyang.contactquests.quest.QuestGraphBatch
import com.creeperyang.contactquests.quest.QuestKeys
import com.creeperyang.contactquests.quest.QuestKeys.Kind
import com.creeperyang.contactquests.quest.QuestValues
import dev.ftb.mods.ftbquests.quest.Chapter
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbquests.quest.TeamData
import net.minecraft.server.MinecraftServer
import net.minecraft.util.RandomSource
import net.minecraftforge.fml.loading.FMLPaths
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.io.path.nameWithoutExtension
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer

/**
 * 按 `config/contactquests/orders` 里的文件定时更换订单。
 * 换下来的订单如果还有在途邮件，或者有人没领奖励，就先停止收件，等处理完再删除，所以截止前寄出的都算数。
 * 没凑够数量的，原物由 [OrderReceipts] 退回；没上线的人没领的奖励记进 [OrderSavedData.Owed]，上线后再补。
 */
internal class OrderBoard(
    private val server: MinecraftServer,
    private val folder: Path,
    private val saved: OrderSavedData,
    /** 写在任务上的标记，用来认出自己放的任务。 */
    private val mark: String,
    private val clock: () -> OrderTime
) {
    /** 正在使用的内容。文件写错时是上一次正确的内容。 */
    private val files = sortedMapOf<String, OrderFile>()

    /** 每个文件里的问题，没有问题的不列。 */
    val problems = sortedMapOf<String, List<String>>()

    /** 上一次没能换成的原因。 */
    private val failed = hashMapOf<String, List<String>>()

    /** 放不回任务书的旧订单，下次读取文件之前不再尝试。 */
    private val unusable = hashSetOf<String>()

    /** 正在执行的一批改动，以及要更新标题和图标的章节。几组订单可以共用一个章节，所以要记下哪些已经写过。 */
    private class Page(val batch: QuestGraphBatch, val outdated: Set<String> = emptySet()) {
        val described = hashSetOf<String>()
    }

    private val level get() = server.overworld()
    private val quests: ServerQuestFile? get() = ServerQuestFile.INSTANCE?.takeIf { it.server === server && FtbCompat.isAvailable(FtbCompat.Feature.SCRIPT_QUESTS) }

    // region 读取文件

    /** 读取全部文件，恢复任务书里的订单，到时间的顺便更换。 */
    fun load() {
        val file = quests ?: return
        files.clear()
        failed.clear()
        unusable.clear()
        problems.clear()
        val changed = hashSetOf<String>()
        for (path in QuestFiles.list(folder)) {
            val name = path.nameWithoutExtension
            val group = saved.groups.getOrPut(name, ::Group)
            val now = try {
                val text = Files.readString(path)
                check(name, text).also {
                    if (group.source != text) changed += name
                    group.source = text
                }
            } catch (e: Exception) {
                report(name, list(e))
                group.source.takeIf { it.isNotEmpty() }?.let { runCatching { OrderFile.parse(name, it) }.getOrNull() }
            }
            if (now?.enabled == true) {
                files[name] = now
                group.chapter = now.chapter
            }
        }
        saved.setDirty()
        restore(changed)
        // 文件删掉或停用后不再出新订单，已经贴出来的按截止处理。
        saved.groups.filter { (name, group) -> name !in files && name !in problems && group.live.any { it.open } }.keys.forEach { rotate(it, null) }
        tick()
        val left = strangers(file)
        if (left.isNotEmpty()) apply { batch -> left.forEach { batch.remove(it.codeString) } }
    }

    private fun report(name: String, found: List<String>) {
        problems[name] = found
        ContactQuests.LOGGER.error("config/contactquests/orders/{}.json was not applied; the last working version stays in use:{}", name, found.joinToString("") { "\n  - $it" })
    }

    /** 重新检查现在的文件，不改动任何东西。 */
    fun inspect(): Map<String, List<String>> = if (quests == null) emptyMap() else QuestFiles.list(folder).mapNotNull { path ->
        val name = path.nameWithoutExtension
        try {
            check(name, Files.readString(path))
            null
        } catch (e: Exception) {
            name to list(e)
        }
    }.toMap()

    private fun list(e: Exception) = (e as? OrderProblems)?.list ?: listOf(ConfigFiles.reason(e))

    /** 除了格式，还把池子里的每个订单都试着定义一遍，物品写错之类的问题不用等到抽中才发现。 */
    private fun check(name: String, text: String): OrderFile {
        val file = OrderFile.parse(name, text)
        val key = OrderFile.base(name) + "/check"
        val result = QuestGraphBatch.run(level, true) { batch ->
            batch.chapter(key, file.look)
            file.orders.forEachIndexed { index, order -> order.quests("$key/${index + 1}").forEach { batch.quest(key, it["key"] as String, it - "key") } }
        }
        if (result.ok) return file
        val quest = Regex("quest '" + Regex.escape("$key/") + "(\\d+)[^']*'")
        throw OrderProblems(result.errors.map { it.replace(quest, "order $1").removePrefix("chapter '$key' > ") }.distinct())
    }

    // endregion
    // region 任务书里的订单

    /** 把存档里记着的订单重新写进任务书。任务书由所有存档共用，这样换存档或手动删改后都能恢复。 */
    private fun restore(changed: Set<String>) {
        val chapters = files.filterKeys { it in changed }.values.mapTo(hashSetOf()) { it.chapter }
        fun define(batch: QuestGraphBatch) {
            val page = Page(batch, chapters)
            saved.groups.forEach { (name, group) -> place(page, name, group.live, group.due) }
        }
        if (apply(::define).isEmpty()) return
        // 有订单用到的物品已经不存在时，去掉这几个，其他的照常恢复。
        saved.groups.forEach { (name, group) ->
            group.live.removeIf { live ->
                val errors = QuestGraphBatch.run(level, true) { place(Page(it), name, listOf(live), group.due) }.errors
                if (errors.isNotEmpty()) ContactQuests.LOGGER.error("The order {} can no longer be used and was removed: {}", live.key, errors.joinToString("; "))
                errors.isNotEmpty()
            }
        }
        val errors = apply(::define)
        if (errors.isNotEmpty()) ContactQuests.LOGGER.error("The rotating orders could not be restored: {}", errors.joinToString("; "))
    }

    /** 带着我们的标记、但不属于这个存档的任务，以及已经没有用的章节。 */
    private fun strangers(file: ServerQuestFile): List<QuestObjectBase> {
        val own = saved.groups.values.flatMap { it.live }.flatMapTo(hashSetOf(), ::ids)
        val used = saved.groups.filter { (name, group) -> name in files || group.live.isNotEmpty() }.values.map { it.chapter }
        val usedIds = used.mapNotNullTo(hashSetOf()) { QuestKeys.find(file, it, Kind.CHAPTER)?.id }
        return file.allChapters.flatMap { chapter ->
            val gone = chapter.quests.filter { mark in it.tags && it.id !in own }
            if (mark in chapter.tags && chapter.id !in usedIds && gone.size == chapter.quests.size) gone + chapter else gone
        }
    }

    private fun ids(live: Live) = live.definitions.map { QuestKeys.definedId(Kind.QUEST, it["key"] as String) }
    private fun quests(live: Live): List<Quest> = ids(live).mapNotNull { quests?.getBase(it) as? Quest }

    /** 定义 [orders]。正在收件的排成一行，已截止的排在下面一行。 */
    private fun place(page: Page, name: String, orders: List<Live>, due: Long) {
        if (orders.isEmpty()) return
        val setting = files[name]
        val chapterKey = saved.groups.getValue(name).chapter
        val chapter = chapter(page, chapterKey, name)
        val left = setting?.x ?: 0.0
        val top = if (setting?.x != null || setting?.y != null) setting.y ?: 0.0 else free(chapter) + neighbours(chapterKey).indexOf(name) * GROUP
        for (row in orders.groupBy { it.open }) {
            var x = left
            row.value.forEach { live ->
                val columns = live.definitions.map { number(it["x"]) }
                live.definitions.forEach { quest ->
                    val placed = mapOf("x" to x + number(quest["x"]) - columns.min(), "y" to top + number(quest["y"]) + if (row.key) 0.0 else CLOSED_ROW)
                    page.batch.quest(chapterKey, quest["key"] as String, quest - "key" + placed + marks(quest, live, setting, due))
                }
                x += columns.max() - columns.min() + SPACING
            }
        }
    }

    private fun number(value: Any?) = (value as? Number)?.toDouble() ?: 0.0

    private fun marks(quest: Map<String, Any?>, live: Live, setting: OrderFile?, due: Long): Map<String, Any?> {
        val own = (quest["tags"] as? Collection<*>).orEmpty() + mark
        // 截止后不能再重复做，否则领完奖励进度会清空。
        if (!live.open) return mapOf("tags" to own, "requiredTags" to listOf(OrderMarks.CLOSED), "tagMode" to "ALL", "hideWithoutTags" to true, "canRepeat" to false)
        return mapOf("tags" to if (setting == null) own else own + OrderMarks.deadline(setting.period, due))
    }

    /** 没有这个章节就新建。别人建的章节不动它的设置；自己建的，只在改了文件后更新标题和图标。 */
    private fun chapter(page: Page, key: String, name: String): Chapter {
        val file = quests!!
        val old = QuestKeys.find(file, key, Kind.CHAPTER) as? Chapter
        if (old != null && (mark !in old.tags || key !in page.outdated || key in page.described)) return old
        page.described += key
        val looks = files.filterValues { it.chapter == key }.values.map { it.look }
        val look = listOf("title", "icon").associateWith { field -> looks.firstNotNullOfOrNull { it[field] } }.filterValues { it != null }
        page.batch.chapter(key, mapOf("title" to name) + look + ("tags" to listOf(mark)))
        return QuestKeys.require(file, key, Kind.CHAPTER) as Chapter
    }

    /** 章节里其他任务下方的空位。 */
    private fun free(chapter: Chapter) = chapter.quests.filter { mark !in it.tags }.maxOfOrNull { it.y }?.plus(SPACING) ?: 0.0
    private fun neighbours(chapter: String) = saved.groups.filter { (name, group) -> group.chapter == chapter && (name in files || group.live.isNotEmpty()) }.keys.toList()

    /** 执行一批改动，返回错误。有错误时什么都没有改动。 */
    private fun apply(action: (QuestGraphBatch) -> Unit): List<String> = try {
        QuestGraphBatch.run(level, false, action).errors
    } catch (e: Exception) {
        listOf(e.message ?: e.javaClass.simpleName)
    }

    // endregion
    // region 更换

    /** 到时间的更换，处理完的旧订单删除。 */
    fun tick() {
        if (quests == null) return
        val time = clock()
        for ((name, file) in files.toList()) {
            val group = saved.groups.getValue(name)
            val now = file.period.now(time)
            if (group.period.isEmpty() || group.period == file.period.id && now >= group.due) rotate(name, file)
            else if (group.period != file.period.id || file.period.tooFar(group.due, time)) {
                // 改了周期或者把时间往回调过：订单不变，只重新算截止时间。
                group.period = file.period.id
                group.due = file.period.next(time)
                saved.setDirty()
                apply { place(Page(it), name, group.live, group.due) }
            }
        }
        OrderReceipts.get(server).settle(server, mark) { saved.groups.values.flatMap { it.live }.filter { it.open }.flatMapTo(hashSetOf(), ::ids) }
        repay(time)
        sweep(time)
    }

    /** 立刻更换 [name]，下次更换的时间不变。返回错误。 */
    fun refresh(name: String): List<String> = files[name]?.let { rotate(name, it) } ?: listOf("no such orders: $name")

    private fun rotate(name: String, file: OrderFile?): List<String> {
        val time = clock()
        val group = saved.groups.getValue(name)
        val leaving = group.live.filter { it.open }
        val busy = busy()
        val held = leaving.associateWith { live -> quests(live).associateWith { busy(it, false) }.filterValues { it.isNotEmpty() } }.filterValues { it.isNotEmpty() }
        val drawn = file?.let { draw(it, group.cursor, leaving.mapTo(hashSetOf()) { live -> live.text }, level.random) }.orEmpty()
        val serial = group.serial + 1
        val fresh = drawn.mapIndexed { index, order ->
            val key = "${OrderFile.base(name)}/$serial/${index + 1}"
            Live(key, QuestValues.write(order.quests(key)), order.text)
        }
        val due = when {
            file == null -> 0
            group.period == file.period.id && file.period.now(time) < group.due -> group.due
            else -> file.period.next(time)
        }
        // 已截止的任务对大家都锁着。还有邮件在路上的队伍单独放行，送达后才能完成。
        val forced = held.values.flatMap { it.entries }.flatMap { (quest, teams) -> teams.map { it to quest.id } }
            .filter { (team, quest) ->
                val ext = (team as Any) as ITeamDataExtension
                return@filter !ext.`contactQuests$isQuestBlocked`(quest) && ext.`contactQuests$forceQuest`(quest)
            }
        held.keys.forEach { it.closedAt = time.millis }
        val live = group.live.filter { !it.open } + fresh
        val removed = (leaving - held.keys).flatMap(::quests)
        val progress = OrderRewards.Progress(removed)
        val errors = apply { batch ->
            removed.forEach { batch.remove(it.codeString) }
            place(Page(batch), name, live, due)
        }
        group.period = file?.period?.id.orEmpty()
        group.due = due
        saved.setDirty()
        if (errors.isNotEmpty()) {
            held.keys.forEach { it.closedAt = 0 }
            forced.forEach { (team, quest) -> ((team as Any) as ITeamDataExtension).`contactQuests$unforceQuest`(quest) }
            failed[name] = errors
            ContactQuests.LOGGER.error("The orders of {} were not changed; trying again next time: {}", name, errors.joinToString("; "))
            // 旧订单继续收件，截止时间要跟着推迟。
            if (file != null) apply { place(Page(it), name, group.live, due) }
            return errors
        }
        // 和 sweep 一样，只在删除成功后清理。失败回滚时保留进度。
        if (removed.isNotEmpty()) progress.forget(quests!!, deleted = true)
        failed -= name
        if (file != null) group.cursor = (group.cursor + file.amount) % file.orders.size
        group.serial = serial
        group.live.clear()
        group.live += live
        return emptyList()
    }

    /** 还需要保留某个任务的队伍：有邮件在路上，或者完成后还没有领完奖励。第二个参数为 true 时，不等没上线的人来领。 */
    private fun busy(): (Quest, Boolean) -> Set<TeamData> {
        val file = quests!!
        val waiting = TaskDeliverySavedData[level].pending().mapNotNullTo(hashSetOf()) { (mail) -> mail.teamId?.let { it to mail.taskId } }
        return { quest, online ->
            file.allTeamData.filterTo(linkedSetOf()) { team -> quest.tasks.any { team.teamId to it.id in waiting } ||
                OrderRewards.unclaimed(team, quest).any { !online || OrderRewards.receiver(file, it) != null } }
        }
    }

    /**
     * 删掉已经处理完的旧订单。在途的邮件一直等到送达；奖励过了 [KEEP_DAYS] 天，就只等在线的人来领，
     * 其他人的先记下来，任务书才不会越积越长。
     */
    private fun sweep(time: OrderTime) {
        if (saved.groups.values.all { group -> group.live.all { it.open } }) return
        val file = quests!!
        val busy = busy()
        for (group in saved.groups.values) {
            val done = group.live.filter { !it.open && finished(group, it, time, busy) }
            if (done.isEmpty()) continue
            val old = done.flatMap(::quests)
            val progress = OrderRewards.Progress(old)
            val owed = done.associateWith { live -> quests(live).flatMap { quest -> file.allTeamData.flatMap { OrderRewards.unclaimed(it, quest) } } }
            if (apply { batch -> old.forEach { batch.remove(it.codeString) } }.isNotEmpty()) continue
            progress.forget(file, deleted = true)
            group.live.removeAll(done)
            for ((live, debts) in owed.filterValues { it.isNotEmpty() }) {
                val order = group.owed.find { it.key == live.key } ?: Owed(live.key, live.quests, mutableListOf()).also(group.owed::add)
                order.debts += debts.filter { debt -> order.debts.none { it.quest == debt.quest && it.player == debt.player && it.shared == debt.shared } }
            }
            saved.setDirty()
        }
    }

    /** 顺便收回已经用不到的放行，免得做完的人一直看到旧订单。 */
    private fun finished(group: Group, live: Live, time: OrderTime, busy: (Quest, Boolean) -> Set<TeamData>): Boolean {
        val file = quests!!
        // 刚放回来的，等下一次补给他。
        if (group.owed.any { order -> order.key == live.key && order.debts.any { OrderRewards.receiver(file, it) != null } }) return false
        val online = time.millis - live.closedAt >= KEEP_DAYS * 24 * OrderPeriod.HOUR
        return quests(live).map { quest ->
            val teams = busy(quest, online)
            file.allTeamData.forEach { if (it in teams) OrderRewards.show(it, quest) else OrderRewards.hide(it, quest) }
            teams
        }.all { it.isEmpty() }
    }

    /**
     * 以前没领奖励的人上线了：先把订单放回任务书，下一次再恢复完成状态并补发，这样客户端收到进度时已经有这个任务。
     * 自动寄出的奖励马上寄，要亲手领的等他来领。每人一次最多放回 [MAX_RETURNED] 个，领完再放后面的。
     */
    private fun repay(time: OrderTime) {
        if (saved.groups.values.all { it.owed.isEmpty() }) return
        val file = quests!!
        val back = linkedMapOf<ServerPlayer, Int>()
        val shown = hashMapOf<UUID, Int>()
        for ((name, group) in saved.groups) {
            val returning = mutableListOf<Live>()
            for (order in group.owed.toList()) {
                val live = group.live.find { it.key == order.key }
                for (debt in order.debts.toList()) {
                    val receiver = OrderRewards.receiver(file, debt) ?: continue
                    if (live != null) {
                        // 被人从编辑器里删掉了的，重新读取文件时会补回来，到时再补给他。
                        val quest = file.getBase(debt.quest) as? Quest ?: continue
                        OrderRewards.pay(file, quest, debt, receiver)
                        if (owes(receiver, quest)) back.merge(receiver.player, 1, Int::plus)
                        order.debts.remove(debt)
                        saved.setDirty()
                        continue
                    }
                    if (order.key in unusable || returning.any { it.key == order.key }) continue
                    val amount = shown.getOrPut(receiver.player.uuid) {
                        saved.groups.values.sumOf { all -> all.live.filter { !it.open }.count { old -> quests(old).any { owes(receiver, it) } } }
                    }
                    if (amount >= MAX_RETURNED) continue
                    shown[receiver.player.uuid] = amount + 1
                    returning += Live(order.key, order.quests, "", time.millis)
                }
                if (order.debts.isEmpty()) group.owed.remove(order)
            }
            returning.removeIf { live ->
                val errors = QuestGraphBatch.run(level, true) { place(Page(it), name, listOf(live), group.due) }.errors
                if (errors.isNotEmpty()) {
                    unusable += live.key
                    ContactQuests.LOGGER.error("Rewards of the order {} are still unclaimed, but it can no longer be used; trying again after a reload: {}", live.key, errors.joinToString("; "))
                }
                errors.isNotEmpty()
            }
            if (returning.isEmpty() || apply { place(Page(it), name, group.live + returning, group.due) }.isNotEmpty()) continue
            OrderRewards.Progress(returning.flatMap(::quests)).forget(file, deleted = false)
            group.live += returning
            saved.setDirty()
        }
        back.forEach { (player, count) -> player.sendSystemMessage(Component.translatable("contactquests.order.rewards_back", count).withStyle(ChatFormatting.GREEN)) }
    }

    /** 这个人在 [quest] 里还有能领的奖励。 */
    private fun owes(receiver: OrderRewards.Receiver, quest: Quest) = OrderRewards.unclaimed(receiver.team, quest).any { it.shared || it.player == receiver.player.uuid }

    // endregion

    /** 给命令显示的一组订单。[open] 是正在收件的任务。 */
    class Row(val name: String, val open: List<Quest>, val closed: Int, val period: OrderPeriod, val due: Long, val secondsLeft: Long, val problems: List<String>)

    fun rows(): List<Row> {
        val time = clock()
        return files.map { (name, file) ->
            val group = saved.groups.getValue(name)
            val (open, closed) = group.live.partition { it.open }
            val left = group.due - file.period.now(time)
            Row(name, open.flatMap(::quests), closed.size, file.period, group.due, (if (file.period.inGame) left / 20 else left / 1000).coerceAtLeast(0), failed[name].orEmpty())
        }
    }

    fun names(): Set<String> = files.keys

    companion object {
        private const val SPACING = 1.5
        private const val CLOSED_ROW = 2.0
        /** 共用一个章节的几组订单之间的距离。 */
        private const val GROUP = 4.5
        private const val KEEP_DAYS = 14L
        private const val MAX_RETURNED = 10
        private const val MARK = "cq_orders"

        /** 写在任务上的标记都以它开头。 */
        fun isMark(tag: String) = tag.startsWith(MARK)

        /** 实际收件时也核对截止点，避免低 TPS 下两次定时检查之间继续收件。 */
        fun expired(quest: Quest): Boolean {
            val board = current ?: return false
            if (board.mark !in quest.tags || board.quests !== quest.questFile) return false
            val time = board.clock()
            return OrderMarks.expired(quest, time.dayTime, time.millis)
        }

        val folder: Path get() = FMLPaths.CONFIGDIR.get().resolve("contactquests/orders")

        var current: OrderBoard? = null
            private set

        /** 开服、`/reload` 或重新读取任务书之后调用。 */
        fun load(server: MinecraftServer) {
            val board = current?.takeIf { it.server === server } ?: OrderBoard(server, folder, OrderSavedData.get(server), MARK) { OrderTime.now(server) }
            current = board
            board.load()
        }

        fun tick(server: MinecraftServer) {
            if (server.tickCount % 20 == 0) current?.takeIf { it.server === server }?.tick()
        }

        fun clear() {
            current = null
        }

        /** 抽出一批互不相同的订单，尽量避开刚换下来的 [last]。 */
        fun draw(file: OrderFile, cursor: Int, last: Set<String>, random: RandomSource): List<OrderFile.Order> {
            if (!file.random) return List(file.amount) { file.orders[(cursor + it) % file.orders.size] }
            val (old, fresh) = file.orders.partition { it.text in last }
            val picked = weighted(fresh, file.amount, random)
            return picked + weighted(old, file.amount - picked.size, random)
        }

        private fun weighted(orders: List<OrderFile.Order>, amount: Int, random: RandomSource): List<OrderFile.Order> {
            val left = orders.toMutableList()
            return List(minOf(amount, left.size)) {
                var point = (random.nextDouble() * left.sumOf { it.weight.toLong() }).toLong()
                left.removeAt(left.indexOfFirst { order -> point -= order.weight; point < 0 }.coerceAtLeast(0))
            }
        }
    }
}
