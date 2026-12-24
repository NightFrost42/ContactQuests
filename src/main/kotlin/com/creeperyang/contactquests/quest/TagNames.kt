package com.creeperyang.contactquests.quest

import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.ComponentUtils
import net.minecraft.network.chat.MutableComponent

/**
 * 标签的内部名称只给作者看。作者可以用语言键 `contactquests.tag.<标签>` 起一个给玩家看的名字；
 * 标签本身就是一句话的（例如中文标签）照常显示。
 */
object TagNames {
    private const val PREFIX = "contactquests.tag."
    private val ID = Regex("[0-9a-fA-F]{8,}")

    /** 可以给玩家看的名字；没有起名的内部标签返回 null。 */
    @JvmStatic
    fun of(tag: String): MutableComponent? = when {
        Language.getInstance().has(PREFIX + tag) -> Component.translatable(PREFIX + tag)
        readable(tag) -> Component.literal(tag)
        else -> null
    }

    private fun readable(tag: String): Boolean = !ID.containsMatchIn(tag) &&
        (tag.any { it.code > 127 && it.isLetter() } || tag.trim().any(Char::isWhitespace))

    /** 编辑模式下 [editing] 为 true，此时附上原始标签名，方便作者对照。 */
    private fun describe(tag: String, editing: Boolean): MutableComponent? {
        val name = of(tag)
        if (!editing) return name
        return if (name == null || name.string == tag) Component.literal(tag) else name.append(" [$tag]")
    }

    /** 解锁标签后的提示。没有起名的标签只说发现了新线索。 */
    fun discovered(tags: List<String>, editing: Boolean): MutableComponent {
        val names = tags.mapNotNull { describe(it, editing) }
        return if (names.isEmpty()) Component.translatable("contactquests.message.clue_found")
        else Component.translatable("contactquests.message.clues_found", join(names))
    }

    /** 因为缺少标签而不能开始任务的原因。 */
    @JvmStatic
    fun missing(tags: List<String>, any: Boolean, editing: Boolean): MutableComponent {
        val names = tags.mapNotNull { describe(it, editing) }
        if (names.isEmpty()) return Component.translatable("contactquests.quest.locked.missing_clue")
        return Component.translatable("contactquests.quest.locked." + if (any) "missing_any_tag" else "missing_tags", join(names))
    }

    /** 因为已经完成互斥任务而不能开始的原因。 */
    @JvmStatic
    fun otherPath(titles: List<Component>): MutableComponent =
        if (titles.isEmpty()) Component.translatable("contactquests.quest.locked.other_path")
        else Component.translatable("contactquests.quest.locked.mutex_tasks", join(titles))

    @JvmStatic
    fun join(names: List<Component>): Component =
        ComponentUtils.formatList(names, Component.translatable("contactquests.list_separator"))
}
