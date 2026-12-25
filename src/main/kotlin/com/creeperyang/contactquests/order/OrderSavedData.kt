package com.creeperyang.contactquests.order

import com.creeperyang.contactquests.data.forEachRecord
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.nbt.Tag
import net.minecraft.server.MinecraftServer
import net.minecraft.util.datafix.DataFixTypes
import net.minecraft.world.level.saveddata.SavedData

/** 每组订单现在是哪些、什么时候更换。重启后照着恢复，不会重新抽取。 */
internal class OrderSavedData : SavedData() {
    /** 一个出现在任务书里的订单。[quests] 是展开后的任务定义，之后改文件也不影响已经贴出来的订单。 */
    class Live(val key: String, val quests: String, val text: String, var closedAt: Long = 0) {
        val open get() = closedAt == 0L
    }

    class Group {
        /** 上一次正确的文件内容。文件写错时继续用它。 */
        var source = ""
        var chapter = ""
        /** 换过几次。只增不减，所以键名不会重复，进度总是从零开始。 */
        var serial = 0
        /** 按顺序出时，下一个轮到哪一项。 */
        var cursor = 0
        var period = ""
        var due = 0L
        val live = mutableListOf<Live>()
    }

    /** 键是文件名。文件删掉后记录仍然保留，[Group.serial] 才不会从头开始。 */
    val groups = sortedMapOf<String, Group>()

    override fun save(tag: CompoundTag, provider: HolderLookup.Provider): CompoundTag {
        tag.put("groups", ListTag().apply { groups.forEach { (name, group) -> add(CompoundTag().apply {
            putString("name", name)
            put("source", pages(group.source))
            putString("chapter", group.chapter)
            putInt("serial", group.serial)
            putInt("cursor", group.cursor)
            putString("period", group.period)
            putLong("due", group.due)
            put("live", ListTag().apply { group.live.forEach { order -> add(CompoundTag().apply {
                putString("key", order.key)
                put("quests", pages(order.quests))
                put("text", pages(order.text))
                putLong("closed", order.closedAt)
            }) } })
        }) } })
        return tag
    }

    companion object {
        private const val PAGE = 8192

        /** 存盘的单个字符串最长 65535 字节，长的内容分段存。 */
        private fun pages(text: String) = ListTag().apply { text.chunked(PAGE).forEach { add(StringTag.valueOf(it)) } }
        private fun CompoundTag.text(key: String) = getList(key, Tag.TAG_STRING.toInt()).joinToString("") { it.asString }

        fun get(server: MinecraftServer): OrderSavedData =
            server.overworld().dataStorage.computeIfAbsent(Factory(::OrderSavedData, ::load, DataFixTypes.LEVEL), "contactquests_orders")

        fun load(tag: CompoundTag, @Suppress("UNUSED_PARAMETER") provider: HolderLookup.Provider): OrderSavedData {
            val data = OrderSavedData()
            tag.getList("groups", Tag.TAG_COMPOUND.toInt()).forEachRecord("contactquests_orders") { entry ->
                data.groups[entry.getString("name")] = Group().apply {
                    source = entry.text("source")
                    chapter = entry.getString("chapter")
                    serial = entry.getInt("serial")
                    cursor = entry.getInt("cursor")
                    period = entry.getString("period")
                    due = entry.getLong("due")
                    entry.getList("live", Tag.TAG_COMPOUND.toInt()).forEachRecord("contactquests_orders") {
                        live += Live(it.getString("key"), it.text("quests"), it.text("text"), it.getLong("closed"))
                    }
                }
            }
            return data
        }
    }
}
