package com.creeperyang.contactquests.quest

import dev.ftb.mods.ftblibrary.config.Tristate
import dev.ftb.mods.ftbquests.quest.*
import dev.ftb.mods.ftbquests.quest.reward.Reward
import dev.ftb.mods.ftbquests.quest.task.Task
import net.minecraft.nbt.*
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.ItemStack
import java.util.Locale

/** 基于固定版本（2001.4.22）FTB 编辑器字段构造校验后的图谱属性快照，构造过程绝不直接修改线上图谱。 */

object QuestGraphSettings {
    /** 校验后的目标状态。[texts] 只含写明的文字，[locales] 只有 [QuestTexts.locale] 一种。 */
    internal class Prepared(val data: CompoundTag, val texts: Map<QuestTexts.Entry, Any>, val locales: Set<String>)

    /** 引用其他任务的设置，以及它们存盘时的字段。 */
    internal val references = setOf("dependencies", "dependencyControlPoints", "dependencyLineVisibility", "mutex", "mutexMode", "mutexCount")
    /** 各前置单独的连线样式，要先知道有哪些前置。 */
    internal val lineStyles = mapOf("dependencyControlPoints" to "dep_control_pts", "dependencyLineVisibility" to "dep_line_visibility")
    internal val referenceData = setOf("dependencies", "dep_control_pts", "dep_line_visibility", "cq_mutex_ids", "cq_mutex_mode", "cq_mutex_count")

    internal fun filename(chapterId: Long) = "cq_" + java.lang.Long.toHexString(chapterId)

    internal fun filename(chapter: Chapter, level: ServerLevel): String = write(chapter, level).getString("filename")

    internal fun write(obj: QuestObjectBase, @Suppress("UNUSED_PARAMETER") level: ServerLevel) = CompoundTag().also(obj::writeData)

    /** 改写线上的对象。批次里会先记下原样，出错时才能恢复。 */
    internal fun read(obj: QuestObjectBase, data: CompoundTag, level: ServerLevel) {
        QuestGraphBatch.active?.journal?.touch(obj)
        QuestGraphSync.changes.edited(obj)
        obj.readData(data)
        obj.clearCachedData()
    }

    /** 从旧章节移除并加入新章节。 */
    internal fun move(quest: Quest, chapter: Chapter) {
        if (quest.chapter === chapter) return
        quest.onMoved(quest.x, quest.y, chapter.id)
        QuestGraphSync.changes.everything()
    }

    /** 从直接所属的对象开始，由近及远。 */
    internal fun owners(obj: QuestObjectBase): List<QuestObjectBase> = when (obj) {
        is Quest -> listOf(obj.chapter)
        is Task -> listOf(obj.quest, obj.quest.chapter)
        is Reward -> listOf(obj.quest, obj.quest.chapter)
        else -> emptyList()
    }

    internal fun children(quest: Quest, kind: QuestKeys.Kind): List<QuestObjectBase> =
        if (kind == QuestKeys.Kind.TASK) quest.tasks.toList() else quest.rewards.toList()

    /** 前置与互斥可以指向任务、子任务或整个章节。 */
    internal fun reference(file: BaseQuestFile, reference: String): QuestObject =
        (QuestKeys.require(file, reference, QuestKeys.Kind.QUEST, QuestKeys.Kind.TASK, QuestKeys.Kind.CHAPTER) as? QuestObject)
            ?.takeUnless { it is BaseQuestFile } ?: error("'$reference' is not a quest, task or chapter")

    internal fun focus(chapter: Chapter, value: Any): String {
        val id = string("autofocusId", value)
        if (id.isEmpty()) return ""
        val quest = QuestKeys.require(chapter.questFile, id, QuestKeys.Kind.QUEST)
        require(quest is Quest && quest.chapter === chapter) { "autofocusId must be a quest in this chapter" }
        return quest.codeString
    }

    /** 把互斥设置补成存盘时的写法，方便和现有任务比较。 */
    internal fun canonicalMutex(data: CompoundTag) {
        val rules = CompoundTag().also { out -> QuestRules().apply { load(data) }.save(out) }
        referenceData.filter { it.startsWith("cq_") }.forEach { copyField(rules, data, it) }
    }

    /** 让 [to] 的这个字段和 [from] 一致，包括没有这个字段的情况。 */
    internal fun copyField(from: CompoundTag, to: CompoundTag, field: String) {
        val value = from[field]
        if (value == null) to.remove(field) else to.put(field, value.copy())
    }

    fun creationDefaults(options: Map<String, Any?>): Map<String, Any?> = options.filterValues {
        it != null && !(it is String && it.isBlank())
    }

    private val questBooleans = mapOf(
        "disableToast" to "disable_toast",
        "hideWithoutTags" to "cq_hide_no_tags", "hideIfLocked" to "cq_hide_locked",
        "invisible" to "invisible", "optional" to "optional", "hideDependentLines" to "hide_dependent_lines",
        "hideLockIcon" to "hide_lock_icon", "ignoreRewardBlocking" to "ignore_reward_blocking")
    private val questTristates = mapOf(
        "hideUntilDepsVisible" to "hide_until_deps_visible", "hideUntilDepsComplete" to "hide_until_deps_complete",
        "hideDetailsUntilStartable" to "hide_details_until_startable", "hideTextUntilComplete" to "hide_text_until_complete",
        "hideDependencyLines" to "hide_dependency_lines", "disableRecipeMod" to "disable_recipe_mod",
        "canRepeat" to "can_repeat", "requireSequentialTasks" to "require_sequential_tasks")
    private val questIntegers = mapOf(
        "minWidth" to ("min_width" to 3000), "invisibleUntilTasks" to ("invisible_until_tasks" to Int.MAX_VALUE),
        "minRequiredDependencies" to ("min_required_dependencies" to Int.MAX_VALUE),
        "maxCompletableDependents" to ("max_completable_dependents" to Int.MAX_VALUE),
        "repeatCooldown" to ("repeat_cooldown" to Int.MAX_VALUE))
    private val chapterBooleans = mapOf(
        "disableToast" to "disable_toast",
        "alwaysInvisible" to "always_invisible", "defaultHideDependencyLines" to "default_hide_dependency_lines",
        "hideQuestDetailsUntilStartable" to "hide_quest_details_until_startable",
        "hideQuestUntilDepsComplete" to "hide_quest_until_deps_complete",
        "hideQuestUntilDepsVisible" to "hide_quest_until_deps_visible", "hideTextUntilComplete" to "hide_text_until_complete",
        "defaultRepeatable" to "default_repeatable_quest", "requireSequentialTasks" to "require_sequential_tasks")

    val questFields = questBooleans.keys + questTristates.keys + questIntegers.keys + setOf(
        "title", "subtitle", "description", "locale", "icon", "tags", "customId", "x", "y", "shape", "size",
        "iconScale", "preset", "guidePage", "progressionMode", "requiredTags", "tagMode", "mutex", "mutexMode",
        "mutexCount", "dependencies", "dependencyRequirement") + lineStyles.keys
    val chapterFields = chapterBooleans.keys + setOf("title", "subtitle", "locale", "icon", "tags", "customId",
        "defaultQuestShape", "defaultQuestSize", "defaultMinWidth", "defaultPreset", "progressionMode", "consumeItems", "autofocusId")

    /** 存盘字段和对应的设置名，按导出时的书写顺序排列。 */
    internal val questNames: Map<String, String> = mapOf("x" to "x", "y" to "y", "icon" to "icon", "shape" to "shape", "size" to "size",
        "icon_scale" to "iconScale", "preset" to "preset", "guide_page" to "guidePage", "tags" to "tags", "custom_id" to "customId",
        "dependencies" to "dependencies", "dependency_requirement" to "dependencyRequirement") + reversed(lineStyles) +
        mapOf("cq_req_tags" to "requiredTags", "cq_tag_mode" to "tagMode", "cq_mutex_ids" to "mutex", "cq_mutex_mode" to "mutexMode",
            "cq_mutex_count" to "mutexCount", "progression_mode" to "progressionMode") +
        reversed(questIntegers.mapValues { it.value.first }) + reversed(questTristates) + reversed(questBooleans)
    internal val chapterNames: Map<String, String> = mapOf("icon" to "icon", "default_quest_shape" to "defaultQuestShape",
        "default_quest_size" to "defaultQuestSize", "default_min_width" to "defaultMinWidth", "preset" to "defaultPreset", "tags" to "tags",
        "custom_id" to "customId", "progression_mode" to "progressionMode", "consume_items" to "consumeItems", "autofocus_id" to "autofocusId") +
        reversed(chapterBooleans)

    private fun reversed(names: Map<String, String>) = names.entries.associate { (name, field) -> field to name }

    /** [tag] 是修改的起点，默认是 [quest] 现在的样子。 */
    internal fun quest(level: ServerLevel, quest: Quest, supplied: Map<String, Any?>, creating: Boolean = false,
        tag: CompoundTag = write(quest, level)): Prepared {
        val options = usable(supplied, questFields, creating)
        val file = quest.questFile
        // 无论脚本传参属性顺序如何，必须先解析前置依赖任务 ID，再解析各前置的连线样式。
        for ((key, nullable) in options.entries.sortedBy { if (it.key == "dependencies") 0 else if (it.key in lineStyles) 2 else 1 }) {
            val value = nullable!!
            when (key) {
                in questBooleans -> tag.putBoolean(questBooleans.getValue(key), boolean(key, value))
                in questTristates -> tristate(tag, questTristates.getValue(key), value)
                in questIntegers -> questIntegers.getValue(key).let { tag.putInt(it.first, integer(key, value, 0, it.second)) }
                "x", "y" -> tag.putDouble(key, number(key, value))
                "size" -> tag.putDouble("size", number(key, value, 0.0, 8.0))
                "iconScale" -> tag.putDouble("icon_scale", number(key, value, 0.1, 2.0))
                "shape" -> tag.putString("shape", shape(value))
                "preset" -> tag.putString("preset", preset(file, value))
                "guidePage" -> tag.putString("guide_page", string(key, value))
                "progressionMode" -> tag.putString("progression_mode", enum(key, value, ProgressionMode.NAME_MAP.keys))
                "requiredTags" -> tag.put("cq_req_tags", list(strings(key, value).distinct()))
                "tagMode" -> tag.putString("cq_tag_mode", enum(key, value, listOf("ANY", "ALL")).uppercase(Locale.ROOT))
                "mutexMode" -> tag.putString("cq_mutex_mode", enum(key, value, listOf("ANY", "ALL", "NUMBER")).uppercase(Locale.ROOT))
                "mutexCount" -> tag.putInt("cq_mutex_count", integer(key, value, 1))
                "mutex", "dependencies" -> {
                    val ids = strings(key, value).map { reference ->
                        val obj = reference(file, reference)
                        require(obj.id != quest.id && owners(obj).none { it.id == quest.id } && obj !== quest.chapter) {
                            "a quest cannot use itself, its own task or its own chapter ('$reference')"
                        }
                        if (key == "dependencies") QuestGraphValidation.dependencyPath(obj, quest.id)?.let { path ->
                            error("the dependencies form a circle: " + (listOf(quest) + path).joinToString(" -> ") { QuestKeys.name(it) })
                        }
                        obj.codeString
                    }.distinct()
                    tag.put(if (key == "mutex") "cq_mutex_ids" else "dependencies", list(ids))
                }
                "dependencyRequirement" -> tag.putString("dependency_requirement", enum(key, value, DependencyRequirement.NAME_MAP.keys))
                "dependencyControlPoints" -> lineStyle(file, tag, key, value) { pointList ->
                    val coordinates = pointList as? Collection<*> ?: error("Control points must be a list")
                    require(coordinates.size == 2) { "A native dependency curve requires two control points" }
                    ListTag().apply {
                        coordinates.forEach { point ->
                            val pair = point as? Collection<*> ?: error("A control point must be [x,y]")
                            require(pair.size == 2) { "A control point must have two coordinates" }
                            pair.forEach { add(DoubleTag.valueOf(number("coordinate", it!!))) }
                        }
                    }
                }
                "dependencyLineVisibility" -> lineStyle(file, tag, key, value) { ByteTag.valueOf(boolean(key, it ?: "")) }
                else -> common(tag, key, value, level)
            }
        }
        // 绝不要在临时草稿 Quest 对象上调用 readData：原生 addDependency 会产生副作用去修改线上关联任务的 dependants 列表。
        return prepared(tag, options, QuestTexts.quest, file)
    }

    /** [value] 是“前置 -> 样式”的对象，只能写已经设为前置的任务。 */
    private fun lineStyle(file: BaseQuestFile, tag: CompoundTag, key: String, value: Any, write: (Any?) -> Tag) {
        val styles = value as? Map<*, *> ?: error("$key must be an object with one entry for each dependency")
        val dependencies = tag.getList("dependencies", Tag.TAG_STRING.toInt()).map { it.asString }
        tag.put(lineStyles.getValue(key), CompoundTag().apply {
            styles.forEach { (id, style) ->
                val obj = reference(file, string("dependency ID", id ?: error("Null dependency ID")))
                require(obj.codeString in dependencies) { "'$id' is not one of the dependencies" }
                put(obj.codeString, write(style))
            }
        })
    }

    internal fun chapter(level: ServerLevel, chapter: Chapter, supplied: Map<String, Any?>, creating: Boolean = false): Prepared {
        val options = usable(supplied, chapterFields, creating)
        val tag = write(chapter, level)
        for ((key, nullable) in options) {
            val value = nullable!!
            when (key) {
                in chapterBooleans -> tag.putBoolean(chapterBooleans.getValue(key), boolean(key, value))
                "defaultQuestShape" -> tag.putString("default_quest_shape", shape(value))
                "defaultQuestSize" -> tag.putDouble("default_quest_size", number(key, value, 0.0625, 8.0))
                "defaultMinWidth" -> tag.putInt("default_min_width", integer(key, value, 0, 3000))
                "defaultPreset" -> tag.putString("preset", preset(chapter.questFile, value))
                "progressionMode" -> tag.putString("progression_mode", enum(key, value, ProgressionMode.NAME_MAP.keys))
                "consumeItems" -> tristate(tag, "consume_items", value)
                "autofocusId" -> tag.putString("autofocus_id", focus(chapter, value))
                else -> common(tag, key, value, level)
            }
        }
        Chapter(chapter.id, chapter.questFile, chapter.group, tag.getString("filename"))
            .readData(tag.copy())
        return prepared(tag, options, QuestTexts.chapter, chapter.questFile)
    }

    internal fun applyText(obj: QuestObjectBase, prepared: Prepared) = prepared.texts.forEach { (entry, value) -> QuestTexts.set(obj, entry, value) }

    private fun common(tag: CompoundTag, key: String, value: Any, level: ServerLevel) {
        when (key) {
            "tags" -> tag.put("tags", list(strings(key, value).distinct()))
            "customId" -> tag.putString("custom_id", string(key, value).also {
                require(it.isEmpty() || it.matches(Regex("[a-zA-Z0-9_./:-]{1,128}"))) { "Invalid customId" }
            })
            "icon" -> tag.put("icon", icon(value, level))
        }
    }

    fun icon(value: Any, level: ServerLevel): Tag {
        if (value is ItemStack) return if (value.isEmpty) CompoundTag() else value.copyWithCount(1).save(CompoundTag())
        val tag = when (value) {
            is String -> if (value.isEmpty()) CompoundTag() else StringTag.valueOf(value)
            is StringTag -> if (value.asString.isEmpty()) CompoundTag() else value.copy()
            is CompoundTag -> value.copy()
            is Map<*, *> -> toTag(value)
            else -> error("icon must be an item ID, ItemStack or item NBT")
        }
        if (tag is CompoundTag && tag.isEmpty) return tag
        val parsed = item(QuestValues.given(tag))
        require(!parsed.isEmpty && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(parsed.item).toString() != "ftbquests:missing_item") {
            "Unknown or invalid icon item"
        }
        return parsed.copyWithCount(1).save(CompoundTag())
    }

    fun item(tag: Tag): ItemStack {
        if (tag is CompoundTag) return ItemStack.of(tag)
        require(tag is StringTag) { "Item must be an ID or compound" }
        val id = net.minecraft.resources.ResourceLocation.tryParse(tag.asString) ?: error("Invalid item ID")
        require(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(id)) { "Unknown item" }
        return ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(id))
    }

    fun toTag(value: Any): Tag = when (value) {
        is Tag -> value.copy()
        is ItemStack -> if (value.isEmpty) CompoundTag() else value.save(CompoundTag())
        is String -> StringTag.valueOf(value)
        is Boolean -> ByteTag.valueOf(value)
        is Byte -> ByteTag.valueOf(value)
        is Short -> ShortTag.valueOf(value)
        is Int -> IntTag.valueOf(value)
        is Long -> LongTag.valueOf(value)
        is Number -> DoubleTag.valueOf(value.toDouble().also { require(it.isFinite()) { "Non-finite NBT value" } })
        is Map<*, *> -> CompoundTag().apply { value.forEach { (k, v) -> put(string("NBT key", k!!), toTag(v ?: error("Null NBT value"))) } }
        is Collection<*> -> ListTag().apply { value.forEach {
            val entry = toTag(it ?: error("Null NBT list value"))
            require(isEmpty() || elementType == entry.id) { "NBT list values must have the same type" }
            add(entry)
        } }
        else -> error("Unsupported NBT value")
    }

    /** 仅在创建对象时忽略空白可选字段；显式传入的空集合代表刻意清空原配置，予以保留。 */
    fun creationData(value: Any?): CompoundTag = when (value) {
        null -> CompoundTag()
        is CompoundTag -> value.copy()
        is Map<*, *> -> toTag(nullableCreationMap(value)) as CompoundTag
        else -> error("Creation data must be an options object or CompoundTag")
    }

    // 先保留全部字段交由目标 schema 逐一校验；null 转为空白创建占位值。
    private fun nullableCreationMap(value: Map<*, *>): Map<*, *> = value.mapValues { (_, v) -> when (v) {
        null -> ""
        // 数组类数据本身也是集合，拆开后就变成另一种类型了。
        is Tag -> v
        is Map<*, *> -> nullableCreationMap(v)
        is Collection<*> -> v.map { if (it is Map<*, *>) nullableCreationMap(it) else it }
        else -> v
    } }

    fun tristate(tag: CompoundTag, key: String, value: Any) {
        val state = when (value) {
            is Boolean -> if (value) Tristate.TRUE else Tristate.FALSE
            else -> Tristate.valueOf(string(key, value).uppercase(Locale.ROOT))
        }
        tag.remove(key)
        state.write(tag, key)
    }
    fun number(key: String, value: Any, min: Double = -Double.MAX_VALUE, max: Double = Double.MAX_VALUE): Double =
        (value as? Number)?.toDouble()?.also { require(it.isFinite() && it in min..max) { "$key must be finite in $min..$max" } }
            ?: error("$key must be numeric")
    fun integer(key: String, value: Any, min: Int = 0, max: Int = Int.MAX_VALUE): Int =
        number(key, value, min.toDouble(), max.toDouble()).also { require(it == kotlin.math.floor(it)) { "$key must be integral" } }.toInt()
    fun string(key: String, value: Any): String = (value as? String ?: error("$key must be a string")).also {
        require(it.length <= 16384) { "$key is too long" }
    }
    fun boolean(key: String, value: Any): Boolean = value as? Boolean ?: error("$key must be boolean")
    fun strings(key: String, value: Any): List<String> = (value as? Collection<*> ?: error("$key must be a list"))
        .also { require(it.size <= 1024) { "$key list is too large" } }.map { string(key, it ?: error("Null list element")) }
    fun list(values: List<String>): ListTag = ListTag().apply { values.forEach { add(StringTag.valueOf(it)) } }
    private fun enum(key: String, value: Any, allowed: Collection<String>): String = string(key, value).let { input ->
        allowed.firstOrNull { it.equals(input, true) } ?: error("$key must be one of $allowed")
    }
    private fun shape(value: Any): String {
        val name = string("shape", value)
        if (name.isEmpty() || name == "default") return ""
        // FTB 1.38/39 的内置任务形状资源仅在客户端加载，服务端脚本创建任务时原生形状表可能尚未包含默认集合；此处固定兜底内置集合并兼容已注册扩展形状。
        val registered = setOf("circle", "diamond", "gear", "heart", "hexagon", "none", "octagon", "pentagon", "rsquare", "square")
        require(name.matches(Regex("[a-z0-9_./:-]{1,128}")) && name in registered) { "Unknown quest shape" }
        return name
    }
    private fun preset(file: BaseQuestFile, value: Any): String = string("preset", value).also {
        require(it.isEmpty() || false) { "Visual presets are unavailable in FTB Quests 2001.4.22" }
    }
    internal fun locale(value: String): String = value.also {
        require(it.matches(Regex("[a-z]{2,3}_[a-z0-9]{2,8}"))) { "'$it' is not a language code such as zh_cn or en_us" }
    }

    /** 文字可以直接写，也可以按语言写成 `{ zh_cn: '…', en_us: '…' }`，这时只用其中一种，见 [QuestTexts.pick]。 */
    private fun prepared(data: CompoundTag, options: Map<String, Any?>, keys: List<QuestTexts.Key>, file: BaseQuestFile): Prepared {
        val wanted = options["locale"]?.let { locale(string("locale", it)) }
        val only = QuestTexts.locale(file)
        val texts = linkedMapOf<QuestTexts.Entry, Any>()
        for (key in keys) {
            val value = options[key.field] ?: continue
            fun checked(text: Any?): Any = if (!key.list) string(key.field, text ?: "")
                else strings(key.field, if (text is String) text.split('\n') else text ?: emptyList<String>())
            val text = if (value is Map<*, *>) QuestTexts.pick(value.entries.associate { locale(it.key.toString()) to checked(it.value) }, wanted)
                else checked(value)
            if (text != null) texts[QuestTexts.Entry(only, key)] = text
        }
        return Prepared(data, texts, setOf(only))
    }

    private fun usable(supplied: Map<String, Any?>, allowed: Set<String>, creating: Boolean): Map<String, Any?> {
        QuestKeys.requireKnown("setting", supplied.keys, allowed)
        val options = if (creating) creationDefaults(supplied) else supplied
        require(options.values.none { it == null }) { "Settings cannot be null" }
        return options
    }
}
