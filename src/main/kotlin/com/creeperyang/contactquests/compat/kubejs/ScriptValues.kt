package com.creeperyang.contactquests.compat.kubejs

import dev.latvian.mods.rhino.Undefined
import dev.latvian.mods.rhino.Wrapper
import net.minecraft.nbt.Tag

/** 把脚本传来的值换成普通的 Java 值。拼接出来的字符串、数组和对象在 Rhino 里都是它自己的类型。 */
internal object ScriptValues {
    fun plain(value: Any?): Any? = when (value) {
        is Tag -> value
        is Wrapper -> plain(value.unwrap())
        is CharSequence -> value.toString()
        is Map<*, *> -> value.entries.associateTo(linkedMapOf()) { (key, entry) -> plain(key) to plain(entry) }
        is Collection<*> -> value.map(::plain)
        else -> value.takeUnless { Undefined.isUndefined(it) }
    }

    /** 设置对象。[value] 为 null 或空白时返回空的设置。 */
    fun options(value: Any?): Map<String, Any?> {
        val plain = plain(value)
        if (plain == null || plain is String && plain.isBlank()) return emptyMap()
        require(plain is Map<*, *>) { "Settings must be an object such as { title: 'My quest' }" }
        return plain.entries.associate { (key, entry) ->
            require(key is String) { "Setting names must be strings" }
            key to entry
        }
    }

    /** 设置对象，或者只写一个标题。 */
    fun titled(value: Any?): Map<String, Any?> = when (val plain = plain(value)) {
        is String -> mapOf("title" to plain)
        else -> options(plain)
    }
}
