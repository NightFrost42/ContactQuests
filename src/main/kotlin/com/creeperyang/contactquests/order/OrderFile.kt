package com.creeperyang.contactquests.order

import com.creeperyang.contactquests.quest.QuestFiles
import com.creeperyang.contactquests.quest.QuestGraphSettings
import com.creeperyang.contactquests.quest.QuestKeys
import com.creeperyang.contactquests.quest.QuestTemplates
import com.creeperyang.contactquests.quest.QuestValues
import java.util.UUID

/** 文件里的全部问题，一次列出。 */
class OrderProblems(val list: List<String>) : IllegalArgumentException(list.joinToString("; "))

/** 一组轮换订单的写法，对应 `config/contactquests/orders` 里的一个文件。 */
internal class OrderFile private constructor(
    val enabled: Boolean,
    /** 订单放在哪个章节，没有就新建。 */
    val chapter: String,
    /** 新建章节时用的标题和图标。 */
    val look: Map<String, Any?>,
    val period: OrderPeriod,
    /** 一次出几个。 */
    val amount: Int,
    val random: Boolean,
    val x: Double?,
    val y: Double?,
    val orders: List<Order>
) {
    /** 订单池里的一项。 */
    class Order(val weight: Int, private val settings: Map<String, Any?>, private val template: QuestTemplates.Template?) {
        /** 内容相同的订单这里也相同，用来避开上一批出现过的。 */
        val text = QuestValues.write(settings)

        /** 用 [key] 作键名展开成任务。一个样板可能有几个任务。 */
        fun quests(key: String): List<Map<String, Any?>> {
            val filled = settings - "template" + ("key" to key)
            // 给出起点，样板里各个任务之间的相对位置才会保留。
            return (if (template == null) listOf(filled) else QuestTemplates.fill(template, filled + mapOf("x" to 0, "y" to 0))).map(::finished)
        }

        private fun finished(quest: Map<String, Any?>): Map<String, Any?> {
            require(!(quest["tasks"] as? Collection<*>).isNullOrEmpty()) {
                "there is nothing to do in this order; write tasks, or a template such as \"template\": \"send_item\""
            }
            require(quest["tags"].let { it == null || it is Collection<*> }) { "tags must be a list" }
            // 普通任务的子键在整本任务书中唯一。订单按当批任务和位置生成子键，
            // 否则上一批（可能还在等在途信件）会占用下一批的任务或奖励 ID。
            fun local(part: Any?): Any? = if (part is Map<*, *> && "key" in part) part.filterKeys { it != "key" } else part
            val tasks = (quest["tasks"] as Collection<*>).map(::local)
            val result = quest + ("tasks" to tasks)
            val rewards = quest["rewards"] as? Collection<*> ?: return result
            return result + ("rewards" to rewards.map { mailed(local(it)) })
        }

        /** 旧订单会被删掉，所以奖励默认自动寄出。需要玩家挑选的奖励不能自动领取。 */
        private fun mailed(reward: Any?): Any? {
            if (reward !is Map<*, *> || (reward["type"] as? String)?.contains("choice") != false) return reward
            if ("auto" in reward || "auto" in (reward["data"] as? Map<*, *>).orEmpty()) return reward
            return reward + ("auto" to "enabled")
        }
    }

    companion object {
        private val fields = setOf("about", "enabled", "chapter", "title", "icon", "days", "hours", "amount", "pick", "x", "y", "common", "orders")
        private const val MAX_ORDERS = 1000

        /** 订单的键名都以它开头。文件名可以是中文，这时用算出来的编号代替。 */
        fun base(name: String): String = "orders/" + if (name.length <= 64 && name.matches(Regex("[a-z0-9_.-]+"))) name
            else UUID.nameUUIDFromBytes(name.toByteArray()).toString()

        /** 读出 [text]，有问题时抛出 [OrderProblems]。物品、收件人等任务内容由 [OrderBoard] 再检查。 */
        fun parse(name: String, text: String): OrderFile {
            val document = QuestFiles.read(text)
            val problems = mutableListOf<String>()
            fun <T> read(path: String, action: () -> T): T? = try {
                action()
            } catch (e: Exception) {
                val message = e.message ?: e.javaClass.simpleName
                problems += if (path.isEmpty() || message.startsWith("$path ")) message else "$path: $message"
                null
            }
            fun <T> field(key: String, action: (Any) -> T): T? = document[key]?.let { value -> read(key) { action(value) } }

            read("") { QuestKeys.requireKnown("setting", document.keys, fields) }
            val enabled = field("enabled") { QuestGraphSettings.boolean("enabled", it) } ?: true
            val chapter = field("chapter") { value ->
                QuestGraphSettings.string("chapter", value).also { require(QuestKeys.isReference(it)) { "'$it' is not a usable key; use lowercase letters, digits and _ . / : -" } }
            } ?: base(name)
            val days = field("days") { QuestGraphSettings.integer("days", it, 1, 10_000) }
            val hours = field("hours") { QuestGraphSettings.integer("hours", it, 1, 24 * 366) }
            if (document["days"] != null && document["hours"] != null) problems += "write either days or hours, not both"
            else if (document["days"] == null && document["hours"] == null) {
                problems += "write how often the orders change: \"days\": 1 for every in-game day, or \"hours\": 24 for every real day"
            }
            val random = field("pick") { value ->
                require(value == "random" || value == "in_order") { "it must be \"random\" or \"in_order\"" }
                value == "random"
            } ?: true
            val (x, y) = listOf("x", "y").map { key -> field(key) { QuestGraphSettings.number(key, it, -100_000.0, 100_000.0) } }

            val common = field("common") { value -> QuestFiles.map(value, "setting common").also(::checkOrder) }.orEmpty()
            val entries = read("orders") { document["orders"] as? Collection<*> ?: error("write the orders as a list: [ { ... }, { ... } ]") }
            if (entries != null) read("orders") { require(entries.isNotEmpty()) { "write at least one order" }; require(entries.size <= MAX_ORDERS) { "at most $MAX_ORDERS are allowed" } }
            val orders = entries.orEmpty().mapIndexedNotNull { index, entry -> read("order ${index + 1}") { order(QuestFiles.map(entry, "order"), common) } }
            val amount = field("amount") { QuestGraphSettings.integer("amount", it, 1, MAX_ORDERS) } ?: 1
            if (entries != null && entries.isNotEmpty() && amount > entries.size) problems += "amount: there are only ${entries.size} orders to choose from, so amount cannot be $amount"

            if (problems.isNotEmpty()) throw OrderProblems(problems)
            val look = document.filterKeys { it == "title" || it == "icon" }.filterValues { it != null }
            return OrderFile(enabled, chapter, look, if (days != null) OrderPeriod(true, days) else OrderPeriod(false, hours!!), amount, random, x, y, orders)
        }

        private fun checkOrder(order: Map<String, Any?>) {
            require("key" !in order) { "an order needs no key; it gets a new one every time" }
            require("x" !in order && "y" !in order) { "write x and y next to amount; the orders are lined up from there" }
        }

        private fun order(own: Map<String, Any?>, common: Map<String, Any?>): Order {
            checkOrder(own)
            // 写了 tasks 的订单是完整的任务，用不上公共样板的参数。
            val shared = if ("tasks" in own && "template" in common) emptyMap() else common
            val weight = (own["weight"] ?: shared["weight"])?.let { QuestGraphSettings.integer("weight", it, 1, 1_000_000) } ?: 1
            val template = (own["template"] ?: shared["template"])?.let { QuestTemplates.load(it as? String ?: error("template must be a name")) }
            // 订单换了别的样板时，公共参数里只有那个样板认识的才有用。
            val usable = if (template == null || own["template"] == null || own["template"] == shared["template"]) shared
                else shared.filterKeys { it in template.parameters || it in QuestTemplates.shared }
            return Order(weight, usable + own - "weight", template).also { it.quests("check") }
        }
    }
}
