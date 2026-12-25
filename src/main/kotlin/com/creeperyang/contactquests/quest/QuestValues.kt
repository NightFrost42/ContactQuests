package com.creeperyang.contactquests.quest

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import com.mojang.brigadier.StringReader
import com.mojang.brigadier.exceptions.CommandSyntaxException
import net.minecraft.commands.arguments.item.ItemParser
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.nbt.ByteTag
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.DoubleTag
import net.minecraft.nbt.FloatTag
import net.minecraft.nbt.IntArrayTag
import net.minecraft.nbt.IntTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.LongTag
import net.minecraft.nbt.NumericTag
import net.minecraft.nbt.StringTag
import net.minecraft.nbt.Tag
import net.minecraft.nbt.TagParser
import net.minecraft.world.item.ItemStack

/** 存盘数据、定义里的普通值和 JSON 之间的转换。JSON 分不清的数据类型写成 `snbt:` 开头的字符串，读回时一点不差。 */
internal object QuestValues {
    private const val SNBT = "snbt:"
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun write(value: Any?): String = gson.toJson(json(value)) + "\n"

    /** 允许写 `//` 注释。 */
    fun read(text: String): Any? = plain(JsonParser.parseString(text))

    private fun json(value: Any?): JsonElement = when (value) {
        null -> JsonNull.INSTANCE
        is Tag -> JsonPrimitive(SNBT + value)
        is String -> JsonPrimitive(if (value.startsWith(SNBT)) SNBT + StringTag.valueOf(value) else value)
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        is Map<*, *> -> JsonObject().apply { value.forEach { (key, entry) -> add(key as String, json(entry)) } }
        is Collection<*> -> JsonArray().apply { value.forEach { add(json(it)) } }
        else -> error("Cannot write ${value.javaClass.simpleName} as JSON")
    }

    private fun plain(value: JsonElement): Any? = when (value) {
        is JsonObject -> value.entrySet().associateTo(linkedMapOf()) { (key, entry) -> key to plain(entry) }
        is JsonArray -> value.map(::plain)
        is JsonPrimitive -> when {
            value.isBoolean -> value.asBoolean
            value.isNumber -> parse(value.asString)
            value.asString.startsWith(SNBT) -> TagParser(StringReader(value.asString.removePrefix(SNBT))).readValue()
            else -> value.asString
        }
        else -> null
    }

    private fun parse(text: String): Number = text.toIntOrNull() ?: text.toLongOrNull() ?: text.toDouble()

    /** 任务设置里的值。读取时不在意数字的具体类型，所以怎么好读怎么写。 */
    fun setting(value: Tag): Any = when (value) {
        is ByteTag -> value.asByte.toInt() != 0
        is FloatTag -> number(value.asString.removeSuffix("f").toDouble())
        is DoubleTag -> number(value.asDouble)
        is NumericTag -> value.asLong
        is IntArrayTag -> value.asIntArray.toList()
        is CompoundTag -> value.allKeys.sorted().associateWithTo(linkedMapOf()) { key ->
            value[key]!!.let { if (key in itemFields) item(it) else setting(it) }
        }
        is ListTag -> value.map(::setting)
        else -> exact(value)
    }

    private val itemFields = setOf("item", "inner_item", "icon")

    /** 整数不带小数点。 */
    fun number(value: Double): Number = if (value == value.toInt().toDouble()) value.toInt() else value

    /** 和 `/give` 命令一样写成一句话的物品，带附加数据时换成完整的物品数据，其余原样返回。 */
    fun given(value: Tag): Tag {
        val text = (value as? StringTag)?.asString ?: return value
        if ('[' !in text && '{' !in text) return value
        val reader = StringReader(text)
        val item = try { ItemParser.parseForItem(BuiltInRegistries.ITEM.asLookup(), reader) } catch (e: CommandSyntaxException) { error("Cannot read the item '$text': ${e.message}") }
        require(!reader.canRead()) { "Cannot read the item '$text': unexpected '${reader.remaining}'" }
        return ItemStack(item.item()).also { it.tag = item.nbt() }.save(CompoundTag())
    }

    /** 只有物品 ID 的写成 ID，带附加数据的完整保留。 */
    fun item(value: Tag): Any {
        if (value !is CompoundTag) return exact(value)
        val count = value["count"] ?: value["Count"]
        val plain = value.allKeys.all { it == "id" || it.equals("count", true) } && (count == null || (count as? NumericTag)?.asInt == 1)
        return if (plain) value.getString("id") else exact(value)
    }

    /** 读回来和 [value] 完全相同的写法；JSON 表达不了时返回数据本身。 */
    fun exact(value: Tag): Any = lossless(value) ?: value

    private fun lossless(value: Tag): Any? = when (value) {
        is StringTag -> value.asString
        is IntTag -> value.asInt
        is DoubleTag -> value.asDouble.takeIf { it.isFinite() }
        is ByteTag -> when (value.asByte.toInt()) { 0 -> false; 1 -> true; else -> null }
        is LongTag -> value.asLong.takeIf { it !in Int.MIN_VALUE..Int.MAX_VALUE }
        is ListTag -> value.map { lossless(it) ?: return null }
        is CompoundTag -> value.allKeys.sorted().associateWithTo(linkedMapOf()) { lossless(value[it]!!) ?: return null }
        else -> null
    }
}
