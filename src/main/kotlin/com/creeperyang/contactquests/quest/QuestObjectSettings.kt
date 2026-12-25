package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.quest.QuestKeys.Kind
import com.creeperyang.contactquests.quest.reward.*
import com.creeperyang.contactquests.quest.task.*
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.reward.Reward
import dev.ftb.mods.ftbquests.quest.reward.RewardAutoClaim
import dev.ftb.mods.ftbquests.quest.reward.RewardType
import dev.ftb.mods.ftbquests.quest.reward.RewardTypes
import dev.ftb.mods.ftbquests.quest.task.Task
import dev.ftb.mods.ftbquests.quest.task.TaskType
import dev.ftb.mods.ftbquests.quest.task.TaskTypes
import net.minecraft.nbt.*
import net.minecraft.server.level.ServerLevel
import java.util.Locale
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.ResourceLocation

/** 先依据真实 NBT 结构校验输入键，防止原生 reader 在解析时默默钳位或丢弃非法字段。 */
object QuestObjectSettings {
    /** 简写和它在不同类型里对应的字段。 */
    private val shorthands = mapOf("npc" to listOf("TargetAddressee", "target_addressee"), "text" to listOf("postcard_text", "blessing"),
        "style" to listOf("postcard_style"), "ender" to listOf("is_ender"))
    private val counted = Regex("(\\d+)x\\s+(.+)")

    /** 校验过的输入，以及合并到原数据之后的结果。 */
    internal class Built(val input: CompoundTag, val data: CompoundTag)

    /**
     * 按 [input] 修改 [base]，把结果读进 [draft]，不碰线上的对象。新建时 [base] 就是 [draft]。
     * 任何一项不合格都会抛出异常。
     */
    internal fun build(level: ServerLevel, draft: QuestObjectBase, base: QuestObjectBase, input: CompoundTag, creating: Boolean): Built {
        val prepared = prepare(level, base, input, creating)
        val merged = merge(level, base, prepared)
        NativeObjectSettings.validate(level, draft, merged)
        QuestGraphValidation.validateInput(draft, merged)
        draft.readData(merged)
        requireKept(level, draft, prepared)
        QuestGraphValidation.validate(draft)
        return Built(prepared, merged)
    }

    private fun types(kind: Kind) = if (kind == Kind.TASK) TaskTypes.TYPES.keys else RewardTypes.TYPES.keys

    /** 完整的类型 ID。`parcel`、`postcard`、`red_packet` 等不写命名空间就是本模组的类型，其余按 FTB 自带类型处理。 */
    internal fun fullType(kind: Kind, type: String): String? {
        val name = type.trim().lowercase(Locale.ROOT)
        val options = if (':' in name) listOf(name) else listOf("contactquests:${name}_${kind.id}", "contactquests:$name", "ftbquests:$name")
        return options.firstOrNull { option -> ResourceLocation.tryParse(option)?.let { it in types(kind) } == true }
    }

    private fun shortType(kind: Kind, id: ResourceLocation): String = when (id.namespace) {
        "contactquests" -> id.path.removeSuffix("_${kind.id}")
        "ftbquests" -> id.path
        else -> id.toString()
    }

    internal fun create(kind: Kind, id: Long, quest: Quest, type: String): QuestObjectBase {
        val found = fullType(kind, type)
        requireNotNull(found) { "Unknown ${kind.id} type '$type'" + QuestKeys.suggest(type.trim(), types(kind).map { shortType(kind, it) }) }
        return if (kind == Kind.TASK) TaskType.createTask(id, quest, found)!! else RewardType.createReward(id, quest, found)!!
    }

    /** 脚本和文件里使用的类型名，能省略命名空间就省略。 */
    internal fun typeName(kind: Kind, obj: QuestObjectBase): String {
        val id = if (obj is Task) obj.type.typeId else (obj as Reward).type.typeId
        return shortType(kind, id).takeIf { fullType(kind, it) == id.toString() } ?: id.toString()
    }

    /** 本模组和 FTB 自带的类型，全部字段都有登记。 */
    internal fun isKnown(obj: QuestObjectBase): Boolean = obj is ContactTask || obj is ParcelRewardBase || NativeObjectSettings.knows(obj)

    /** 其他模组的类型读进去再写出来就不见了的字段，说明它并不认识。 */
    internal fun requireKept(level: ServerLevel, obj: QuestObjectBase, input: CompoundTag) {
        if (isKnown(obj)) return
        val lost = input.allKeys - QuestGraphSettings.write(obj, level).allKeys - fields(level, obj)
        require(lost.isEmpty()) { "${lost.joinToString()}: this type has no such field, or this is already its default value; leave it out" }
    }

    /** 导出时使用的字段名：有简写用简写，其余改成驼峰。[fields] 是 [obj] 的全部字段。 */
    internal fun shortName(field: String, obj: QuestObjectBase, fields: Set<String>): String {
        if (!isKnown(obj)) return field
        if (field == "inner_item") return "item"
        return shorthands.entries.firstOrNull { (_, names) -> names.firstOrNull { it in fields } == field }?.key
            ?: field.split('_').let { words -> words.first() + words.drop(1).joinToString("") { it.replaceFirstChar(Char::uppercase) } }
    }


    internal fun type(obj: QuestObjectBase): Any = if (obj is Task) obj.type else (obj as Reward).type

    /** [obj] 能填的全部字段。 */
    internal fun fields(level: ServerLevel, obj: QuestObjectBase): Set<String> {
        val common = setOf("icon", "tags", "custom_id", "title", "locale")
        val native = if (obj is Task) {
            setOf("optional_task", "disable_toast")
        } else {
            setOf(
                "team_reward", "auto", "exclude_from_claim_all", "ignore_reward_blocking", "disable_reward_screen_blur"
            )
        }
        val contact = when (obj) {
            is ContactTask -> setOf("TargetAddressee", "count")
            is ParcelRewardBase -> setOf(
                "target_addressee", "is_ender", "is_team_reward", "team_reward_multiplier",
                "unlock_tags", "hide_contents"
            )
            else -> emptySet()
        }
        val type = when (obj) {
            is ParcelTask -> setOf("item", "match_nbt", "weak_nbt_match", "match_components")
            is RedPacketTask -> setOf(
                "item", "inner_item", "match_nbt", "weak_nbt_match", "match_components", "blessing"
            )
            is PostcardTask -> setOf("postcard_style", "postcard_text")
            is ParcelReward -> setOf("item", "count", "random_bonus")
            is RedPacketReward -> setOf("item", "count", "random_bonus", "blessing")
            is PostcardReward -> setOf("postcard_style", "postcard_text")
            is ParcelRandomReward -> setOf("table_id", "table_data")
            else -> NativeObjectSettings.fields(obj, level)
        }
        return common + native + contact + type + choiceFields(obj)
    }

    /** 把简写、驼峰等写法换成 [allowed] 里的字段名。[strict] 时不允许出现别的字段。 */
    private fun rename(tag: CompoundTag, allowed: Set<String>, strict: Boolean) {
        fun plain(name: String) = name.replace("_", "").lowercase(Locale.ROOT)
        tag.allKeys.filter { it !in allowed }.forEach { key ->
            val name = shorthands[key]?.firstOrNull { it in allowed } ?: allowed.firstOrNull { plain(it) == plain(key) } ?: return@forEach
            require(!tag.contains(name)) { "'$key' and '$name' are the same field; write only one of them" }
            tag.put(name, tag[key]!!)
            tag.remove(key)
        }
        if (strict) QuestKeys.requireKnown("field", tag.allKeys, allowed + shorthands.filterValues { names -> names.any { it in allowed } }.keys)
    }

    fun prepare(level: ServerLevel, obj: QuestObjectBase, input: CompoundTag, creating: Boolean = false): CompoundTag {
        val tag = input.copy()
        val inline = InlineQuestSettings.isInline(obj)
        InlineQuestSettings.normalizeText(tag)
        val allowed = fields(level, obj)
        rename(tag, allowed, isKnown(obj))
        if (creating) tag.allKeys.toList().forEach { key ->
            if (tag[key] is StringTag && tag.getString(key).isBlank()) tag.remove(key)
        }
        val strings = setOf("TargetAddressee", "target_addressee", "blessing", "postcard_style", "postcard_text", "title", "locale", "custom_id", "template_group")
        val titles = (tag["title"] as? CompoundTag)?.takeUnless { inline }
        titles?.allKeys?.forEach { locale ->
            QuestGraphSettings.locale(locale)
            require(titles[locale] is StringTag && titles.getString(locale).length <= 16384) { "title must be a bounded string" }
        }
        strings.forEach { key -> if (tag.contains(key) && !(key == "title" && titles != null)) {
            require(tag[key] is StringTag && tag.getString(key).length <= 16384) { "$key must be a bounded string" }
        } }
        if (tag.contains("locale")) QuestGraphSettings.locale(tag.getString("locale"))
        if (tag.contains("match_components")) {
            require(!tag.contains("match_nbt") && !tag.contains("weak_nbt_match")) {
                "Use either match_components or match_nbt/weak_nbt_match"
            }
            val matching = listOf("none", "fuzzy", "strict")
            val value = (tag["match_components"] as? StringTag)?.asString
            val canonical = matching.firstOrNull { it.equals(value, true) }
            require(canonical != null) {
                "match_components must be none, fuzzy or strict"
            }
            tag.remove("match_components")
            QuestGraphSettings.tristate(tag, "match_nbt", canonical != "none")
            tag.putBoolean("weak_nbt_match", canonical == "fuzzy")
        }
        val booleans = setOf(
            "optional_task", "disable_toast", "is_ender", "is_team_reward", "hide_contents", "exclude_from_claim_all",
            "ignore_reward_blocking", "disable_reward_screen_blur", "weak_nbt_match"
        )
        for (key in booleans) {
            if (tag.contains(key)) {
                val value = tag[key]
                require(value is NumericTag && value.asDouble in listOf(0.0, 1.0)) { "$key must be boolean" }
                tag.putBoolean(key, tag.getBoolean(key))
            }
        }
        for (key in listOf("team_reward", "match_nbt")) {
            if (tag.contains(key)) {
                val value = tag[key]!!
                val state: Any = if (value is StringTag) {
                    value.asString
                } else {
                    require(value is NumericTag && value.asDouble in listOf(0.0, 1.0)) {
                        "$key must be boolean or DEFAULT"
                    }
                    value.asDouble == 1.0
                }
                if (state is String && state.equals("DEFAULT", true)) {
                    tag.putString(key, "DEFAULT")
                } else {
                    QuestGraphSettings.tristate(tag, key, state)
                }
            }
        }
        if (tag.contains("auto")) {
            val value = tag["auto"]!!
            val id = if (value is StringTag) {
                value.asString
            } else if (value is NumericTag && value.asDouble in listOf(0.0, 1.0)) {
                if (value.asDouble == 1.0) "enabled" else "disabled"
            } else {
                error("auto must be a native autoclaim enum")
            }
            require(RewardAutoClaim.NAME_MAP.keys.any { it.equals(id, true) }) { "Invalid auto setting" }
            tag.putString("auto", id.lowercase(Locale.ROOT))
        }
        for (key in listOf("tags", "unlock_tags", "option_labels")) {
            if (tag.contains(key)) {
                val value = tag[key]
                require(value is ListTag && (value.isEmpty() || value.elementType == Tag.TAG_STRING)) {
                    "$key must be a string list"
                }
                require(value.size <= 1024) { "$key is too large" }
            }
        }
        if (tag.contains("icon")) tag.put("icon", QuestGraphSettings.icon(tag["icon"]!!, level))
        if ((obj is ParcelRandomReward || obj is dev.ftb.mods.ftbquests.quest.reward.RandomReward) &&
            tag.contains("table_id")
        ) {
            val value = tag["table_id"]!!
            val id = if (value is StringTag) {
                java.lang.Long.parseUnsignedLong(value.asString.removePrefix("0x"), 16)
            } else {
                require(value is NumericTag && value !is FloatTag && value !is DoubleTag) {
                    "Use a hex string for table_id"
                }
                value.asLong
            }
            require(
                id == 0L || id == -1L && tag.contains("table_data", Tag.TAG_COMPOUND.toInt()) ||
                    obj.questFile.getRewardTable(id) != null
            ) { "Missing reward table" }
            tag.putLong("table_id", id)
        }
        if (obj is RedPacketTask && tag.contains("item")) {
            require(!tag.contains("inner_item")) { "Use either item or inner_item for a red packet task" }
            tag.put("inner_item", tag["item"]!!.copy())
            tag.remove("item")
        }
        for (key in listOf("item", "inner_item")) if (tag.contains(key)) {
            val item = tag[key]!!
            require(item is StringTag || item is CompoundTag) { "$key must be an item ID or item NBT" }
            // 物品自带的数量，例如 `4x minecraft:apple` 或 Item.of('minecraft:apple', 4)；另外写了 count 时以 count 为准。
            val (amount, id) = (item as? StringTag)?.let { counted.matchEntire(it.asString.trim()) }?.destructured ?.let { (n, name) -> n.toInt() to name }
                ?: (0 to ((item as? StringTag)?.asString ?: (item as CompoundTag).getString("id")))
            val data = QuestValues.given(if (amount > 0) StringTag.valueOf(id) else item)
            val name = if (data is CompoundTag) data.getString("id") else id
            require(data is CompoundTag && data.isEmpty || name != "ftbquests:missing_item" &&
                ResourceLocation.tryParse(name)?.let(BuiltInRegistries.ITEM::containsKey) == true) {
                "Unknown item '$name'" + QuestKeys.suggest(name, BuiltInRegistries.ITEM.keySet().map { it.toString() })
            }
            val parsed = QuestGraphSettings.item(data)
            if ("count" in allowed && !parsed.isEmpty) {
                val count = if (amount > 0) amount else parsed.count
                if (count > 1 && !tag.contains("count")) tag.putInt("count", count)
                parsed.count = 1
            }
            tag.put(key, if (parsed.isEmpty) CompoundTag() else parsed.save(CompoundTag()))
        }
        NativeObjectSettings.validate(level, obj, tag)
        if (obj is ContactTask && tag.contains("count")) {
            tag.putLong("count", NativeObjectSettings.numeric(tag["count"]!!, "count", 1, Long.MAX_VALUE))
        }
        if (obj is ParcelReward || obj is RedPacketReward) {
            for (key in listOf("count", "random_bonus")) {
                if (tag.contains(key)) {
                    tag.putInt(
                        key,
                        NativeObjectSettings.numeric(
                            tag[key]!!,
                            key,
                            if (key == "count") 1 else 0,
                            Int.MAX_VALUE.toLong() - if (key == "random_bonus") 1 else 0
                        ).toInt()
                    )
                }
            }
        }
        if (obj is ParcelRewardBase && tag.contains("team_reward_multiplier")) {
            require(
                tag["team_reward_multiplier"] is NumericTag &&
                    tag.getFloat("team_reward_multiplier").let { it.isFinite() && it > 0 }
            ) { "team_reward_multiplier must be finite and positive" }
        }
        if (obj is ParcelChoiceReward && tag.contains("option_labels")) {
            require(tag.getList("option_labels", 8).let {
                it.size <= 128 && it.all { label -> label.asString.length <= 128 }
            }) { "Choice labels must be at most 128 bounded strings" }
        }
        return tag
    }

    fun merge(
        level: ServerLevel,
        obj: QuestObjectBase,
        input: CompoundTag
    ): CompoundTag = CompoundTag().also { merged ->
        obj.writeData(merged)
        // 编辑指令显式传入的字段整体替换原值（包括传入空图标或内嵌奖励表）。
        input.allKeys.forEach { merged.put(it, input[it]!!.copy()) }
        for (key in listOf("team_reward", "consume_items", "only_from_crafting", "match_nbt")) {
            if (input[key] is StringTag && input.getString(key) == "DEFAULT") merged.remove(key)
        }
    }

    private fun choiceFields(obj: QuestObjectBase): Set<String> =
        if (obj is ParcelChoiceReward) setOf("template_group", "option_labels") else emptySet()

    /** [input] 里写明的标题，可以是一句话，也可以按语言分开写，这时只用其中一种，见 [QuestTexts.pick]。 */
    internal fun texts(obj: QuestObjectBase, input: CompoundTag): Map<QuestTexts.Entry, String> {
        val title = input["title"] ?: return emptyMap()
        val text = (if (title is CompoundTag) QuestTexts.pick(title.allKeys.associateWith(title::getString), input.getString("locale"))
            else title.asString) ?: return emptyMap()
        return mapOf(QuestTexts.Entry(QuestTexts.locale(obj.questFile), QuestTexts.Key.TITLE) to text)
    }

    internal fun text(obj: QuestObjectBase, input: CompoundTag) = texts(obj, input).forEach { (entry, value) -> QuestTexts.set(obj, entry, value) }
}
