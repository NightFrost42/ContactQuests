package com.creeperyang.contactquests.compat.kubejs

import com.creeperyang.contactquests.quest.reward.ParcelReward
import com.creeperyang.contactquests.quest.reward.PostcardReward
import com.creeperyang.contactquests.quest.reward.RedPacketReward
import com.creeperyang.contactquests.quest.task.ParcelTask
import com.creeperyang.contactquests.quest.task.PostcardTask
import com.creeperyang.contactquests.quest.task.RedPacketTask
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import net.minecraft.world.item.ItemStack
import java.util.IdentityHashMap
import kotlin.reflect.KMutableProperty0

/**
 * `editXxxSaved` 直接改内存中的任务对象，而任务文件由所有存档共用。
 * 这里记住被覆写字段的原值，写任务文件时临时换回，避免覆写值泄漏到其他存档。
 */
object SavedOverrideBaselines {
    private class Entry(val baseline: Any?, val value: Any?)

    private val entries = IdentityHashMap<QuestObjectBase, MutableMap<String, Entry>>()

    @Suppress("UNCHECKED_CAST")
    private fun fields(obj: QuestObjectBase): Map<String, KMutableProperty0<Any?>> = when (obj) {
        is ParcelTask -> mapOf("item" to obj::itemStack, "count" to obj::count, "target" to obj::targetAddressee)
        is RedPacketTask -> mapOf("item" to obj::itemStack, "count" to obj::count, "blessing" to obj::blessing,
            "target" to obj::targetAddressee)
        is PostcardTask -> mapOf("style" to obj::postcardStyle, "text" to obj::postcardText,
            "target" to obj::targetAddressee)
        is ParcelReward -> mapOf("item" to obj::item, "count" to obj::count, "randomBonus" to obj::randomBonus,
            "target" to obj::targetAddressee)
        is RedPacketReward -> mapOf("item" to obj::item, "count" to obj::count, "randomBonus" to obj::randomBonus,
            "blessing" to obj::blessing, "target" to obj::targetAddressee)
        is PostcardReward -> mapOf("style" to obj::postcardStyle, "text" to obj::postcardText,
            "target" to obj::targetAddressee)
        else -> emptyMap()
    } as Map<String, KMutableProperty0<Any?>>

    private fun copy(value: Any?) = if (value is ItemStack) value.copy() else value

    // 数量由独立的 count 字段保存，任务对象里 ItemStack 自身的数量读盘后会变成 1，不能算作修改。
    private fun same(a: Any?, b: Any?) =
        if (a is ItemStack && b is ItemStack) ItemStack.isSameItemSameComponents(a, b) else a == b

    /** 执行一次按存档覆写，并记录实际发生变化的字段。 */
    internal fun <R> track(obj: QuestObjectBase, edit: () -> R): R {
        val fields = fields(obj)
        if (fields.isEmpty()) return edit()
        val before = fields.mapValues { (_, field) -> copy(field.get()) }
        val result = edit()
        fields.forEach { (key, field) ->
            val now = field.get()
            // 重复覆写同一字段时保留最初的原值；中间被管理员改过的，以改后的值为原值。
            val known = entries[obj]?.get(key)?.takeIf { same(it.value, before[key]) }
            if (known == null && same(before[key], now)) return@forEach
            val baseline = if (known != null) known.baseline else before[key]
            entries.getOrPut(obj) { hashMapOf() }[key] = Entry(baseline, copy(now))
        }
        return result
    }

    /** 用 [obj] 的原值执行 [read]，不受当前存档的覆写影响。 */
    internal fun <R> withoutOverrides(obj: QuestObjectBase, read: () -> R): R {
        val known = entries[obj] ?: return read()
        val saved = QuestOverrideSavedData.get((obj.questFile as ServerQuestFile).server.overworld()).getOverride(obj.id) ?: return read()
        val fields = fields(obj)
        val overridden = known.filter { (key, entry) -> saved.contains(key) && same(fields.getValue(key).get(), entry.value) }
        val current = overridden.keys.associateWith { fields.getValue(it).get() }
        try {
            overridden.forEach { (key, entry) -> fields.getValue(key).set(copy(entry.baseline)) }
            return read()
        } finally {
            current.forEach { (key, value) -> fields.getValue(key).set(value) }
        }
    }

    /** 用原值执行 [write]，随后恢复当前存档的覆写值。管理员在覆写之后改过的字段以新值为准，对应覆写作废。 */
    @JvmStatic
    fun writeGlobal(file: ServerQuestFile, write: Runnable) {
        if (entries.isEmpty()) {
            write.run()
            return
        }
        entries.keys.removeIf { file.getBase(it.id) !== it }
        val saved = QuestOverrideSavedData.get(file.server.overworld())
        val restore = mutableListOf<() -> Unit>()
        try {
            entries.forEach { (obj, known) ->
                val fields = fields(obj)
                val iterator = known.entries.iterator()
                while (iterator.hasNext()) {
                    val (key, entry) = iterator.next()
                    val field = fields.getValue(key)
                    val current = field.get()
                    if (saved.getOverride(obj.id)?.contains(key) != true) {
                        iterator.remove()
                    } else if (!same(current, entry.value)) {
                        saved.clearOverride(obj.id, key)
                        iterator.remove()
                    } else {
                        restore.add { field.set(current) }
                        field.set(copy(entry.baseline))
                    }
                }
            }
            write.run()
        } finally {
            restore.forEach { it() }
        }
    }

    @JvmStatic
    fun clear() = entries.clear()
}
