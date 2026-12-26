package com.creeperyang.contactquests.quest

import dev.ftb.mods.ftbquests.quest.BaseQuestFile
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.QuestObjectType
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * 脚本用固定的键名称呼对象，例如 `guild/job_1`。同一个键名在任何存档里都算出同一个 ID，
 * 所以改标题、挪位置都不会丢玩家进度。FTB 自己的 16 位 ID 也一直可用。
 */
internal object QuestKeys {
    enum class Kind(val type: QuestObjectType) {
        QUEST(QuestObjectType.QUEST), TASK(QuestObjectType.TASK), REWARD(QuestObjectType.REWARD), CHAPTER(QuestObjectType.CHAPTER);

        val id = name.lowercase()
    }

    private val keyPattern = Regex("[a-z0-9][a-z0-9_./:-]{0,127}")
    private val idPattern = Regex("(0x)?[0-9a-fA-F]{16}")

    /** 本次运行中用过的键名。ID 算不回键名，写错时靠它提示相近的名字，导出时也用它。 */
    private val names = hashMapOf<Long, String>()

    fun clear() = names.clear()

    fun forget(ids: Iterable<Long>) = ids.forEach(names::remove)

    fun stableId(kind: Kind, key: String): Long {
        require(keyPattern.matches(key)) {
            "'$key' is not a usable key; use lowercase letters, digits and _ . / : -, for example guild/job_1"
        }
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("contactquests:${kind.id}:$key".toByteArray(StandardCharsets.UTF_8))
        var id = 0L
        for (i in 0 until 8) id = (id shl 8) or (bytes[i].toLong() and 255)
        // 保留正数且高半字节为 6 的非零稳定区间；JS 调用方始终通过十六进制字符串传递完整 64 位 ID，避免双精度浮点数截断精度。
        return ((id and 0x0fffffffffffffffL) or 0x6000000000000000L).also { names[it] = key }
    }

    /** 定义对象用的 ID。键名处也可以直接写 16 位 ID，用来接管编辑器里做好的任务。 */
    fun definedId(kind: Kind, key: String): Long =
        if (!idPattern.matches(key)) stableId(kind, key)
        else parse(key)!!.also { require(it > 1) { "'$key' is not a usable FTB Quests ID" } }

    /** 写法上是不是键名或 16 位 ID。对象不一定存在。 */
    fun isReference(value: String): Boolean = keyPattern.matches(value) || idPattern.matches(value)

    /** 用过的键名，没有就返回 16 位 ID。 */
    fun name(obj: QuestObjectBase): String = names[obj.id] ?: obj.codeString

    fun parse(value: String): Long? = runCatching { java.lang.Long.parseUnsignedLong(value.removePrefix("0x"), 16) }.getOrNull()

    /** 找到 [reference] 指的对象。先当键名找，再当 ID 找；正在批量删除的对象算作不存在。 */
    fun find(file: BaseQuestFile, reference: String, vararg kinds: Kind): QuestObjectBase? {
        val byKey = if (idPattern.matches(reference) || !keyPattern.matches(reference)) null
            else kinds.firstNotNullOfOrNull { file.getBase(stableId(it, reference)) }
        val found = byKey ?: parse(reference)?.let(file::getBase)
        return found?.takeUnless { QuestGraphBatch.active?.removes(it) == true }
    }

    fun require(file: BaseQuestFile, reference: String, vararg kinds: Kind): QuestObjectBase =
        find(file, reference, *kinds) ?: error("No ${kinds.joinToString(" or ") { it.id }} is called '$reference'" + suggest(reference,
            names.filterKeys { id -> file.getBase(id)?.let { found -> kinds.any { it.type == found.objectType } } == true }.values))

    /** 有相近的写法时返回一句提示，否则返回空串。 */
    fun suggest(input: String, options: Collection<String>): String {
        val limit = minOf((input.length / 4).coerceIn(2, 4), input.length - 1)
        val best = options.minByOrNull { distance(input.lowercase(), it.lowercase(), limit) } ?: return ""
        return if (distance(input.lowercase(), best.lowercase(), limit) <= limit) "; did you mean '$best'?" else ""
    }

    fun requireKnown(what: String, given: Collection<String>, allowed: Collection<String>) {
        val unknown = given.filter { it !in allowed }
        require(unknown.isEmpty()) { unknown.joinToString("; ") { "Unknown $what '$it'" + suggest(it, allowed) } }
    }

    /** 编辑距离，相邻两个字母写反也只算一处。 */
    private fun distance(a: String, b: String, limit: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
        var before = IntArray(0)
        var row = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val next = IntArray(b.length + 1)
            next[0] = i + 1
            for (j in b.indices) {
                next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
                if (i > 0 && j > 0 && a[i] == b[j - 1] && a[i - 1] == b[j]) next[j + 1] = minOf(next[j + 1], before[j - 1] + 1)
            }
            before = row
            row = next
        }
        return row[b.length]
    }
}
