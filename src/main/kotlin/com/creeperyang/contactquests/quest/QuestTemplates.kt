package com.creeperyang.contactquests.quest

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.nameWithoutExtension

/**
 * 可以反复套用的任务样板。`{名字}` 是要填的参数，整段只有一个参数时保留它原来的类型，所以数量、列表也能填。
 * 整合包目录里的同名样板优先于自带的。
 */
internal object QuestTemplates {
    /** [parameters] 是参数和默认值，没有默认值的必须填写。 */
    class Template(val parameters: Map<String, Any?>, val quests: List<Map<String, Any?>>)

    val bundled = listOf("send_item", "send_postcard", "red_packet", "choice_reward", "unlock_clue", "either_or")
    val folder: Path get() = QuestFiles.folder.resolve("templates")
    /** 每个样板都能填的参数。 */
    val shared = setOf("chapter", "key", "x", "y", "dependencies", "locale")

    private val placeholder = Regex("\\{([A-Za-z][A-Za-z0-9_]*)}")

    fun resource(name: String) = "/contactquests/quest_templates/$name.json"

    fun names(): List<String> = (bundled + QuestFiles.list(folder).map { it.nameWithoutExtension }).distinct().sorted()

    fun load(name: String): Template {
        val own = QuestFiles.resolve(folder, name)
        val text = if (Files.isRegularFile(own)) Files.readString(own) else if (name in bundled) bundled(name)
            else error("there is no template called '$name'" + QuestKeys.suggest(name, names()))
        return parse(QuestFiles.read(text))
    }

    fun bundled(name: String): String = QuestTemplates::class.java.getResourceAsStream(resource(name))!!.bufferedReader(Charsets.UTF_8).use { it.readText() }

    fun parse(document: Map<String, Any?>): Template {
        QuestKeys.requireKnown("part", document.keys, setOf("about", "parameters", "quests"))
        val parameters = QuestFiles.map(document["parameters"] ?: emptyMap<String, Any?>(), "parameters")
        (parameters.keys intersect shared).let { require(it.isEmpty()) { "$it cannot be used as parameter names" } }
        return Template(parameters, QuestFiles.maps(document["quests"], "quests"))
    }

    /** 填好参数后的任务，键名在 `key` 里。 */
    fun fill(template: Template, supplied: Map<String, Any?>): List<Map<String, Any?>> {
        val given = supplied.filterValues { it != null }
        QuestKeys.requireKnown("parameter", given.keys, template.parameters.keys + shared)
        val missing = (listOf("key") + template.parameters.filterValues { it == null }.keys).filter { it !in given }
        require(missing.isEmpty()) { "please also write " + missing.joinToString() }
        val values = linkedMapOf<String, Any?>("key" to given["key"])
        // 默认值里可以用到已经填好的参数，例如标题里写收件人。
        template.parameters.keys.forEach { if (it in given) values[it] = given[it] }
        template.parameters.forEach { (name, default) -> if (name !in given) values[name] = fill(default, values) }
        val (x, y) = listOf("x", "y").map { name -> given[name]?.let { QuestGraphSettings.number(name, it) } }
        return template.quests.map { quest ->
            val filled = LinkedHashMap(QuestFiles.map(fill(quest, values), "quest"))
            if (x == null && y == null) filled -= setOf("x", "y")
            else {
                filled["x"] = QuestGraphSettings.number("x", filled["x"] ?: 0) + (x ?: 0.0)
                filled["y"] = QuestGraphSettings.number("y", filled["y"] ?: 0) + (y ?: 0.0)
            }
            for (name in listOf("dependencies", "locale")) if (name !in filled) given[name]?.let { filled[name] = it }
            filled
        }
    }

    private fun fill(value: Any?, values: Map<String, Any?>): Any? = when (value) {
        is String -> placeholder.matchEntire(value)?.let { value(it, values) }
            ?: placeholder.replace(value) { match -> text(match.groupValues[1], value(match, values)).replace("\\", "\\\\").replace("$", "\\$") }
        is Map<*, *> -> value.entries.associateTo(linkedMapOf()) { (key, entry) -> key to fill(entry, values) }
        is Collection<*> -> value.map { fill(it, values) }
        else -> value
    }

    private fun value(match: MatchResult, values: Map<String, Any?>): Any = match.groupValues[1].let { name ->
        values[name] ?: error("the template uses {$name}, which is not one of its parameters" + QuestKeys.suggest(name, values.keys))
    }

    /** 夹在句子里的参数。脚本里的数字都是小数，整数去掉末尾的 `.0`。 */
    private fun text(name: String, value: Any): String = when (value) {
        is String -> value
        is Number -> value.toDouble().let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() }
        else -> error("$name must be plain text here")
    }
}
