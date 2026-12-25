package com.creeperyang.contactquests.llm

import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

/** 今天向 AI 服务商请求了几次、用了多少 token、给每位玩家回了几封信。按服务器所在时区换日，换日后从零开始。 */
class NpcLlmUsage {
    class Total {
        var requests = 0
        var input = 0L
        var output = 0L

        /** 服务商没有返回用量的请求次数。 */
        var unreported = 0
    }

    private class Letters(var answered: Int = 0, var refused: Boolean = false)

    private var day = LocalDate.now(clock)
    private val totals = linkedMapOf<String, Total>()
        get() {
            startNewDay()
            return field
        }
    private val letters = linkedMapOf<Pair<String, UUID>, Letters>()
        get() {
            startNewDay()
            return field
        }

    private fun startNewDay() {
        val today = LocalDate.now(clock)
        if (day == today) return
        day = today
        totals.clear()
        letters.clear()
    }

    fun sent(npc: String) {
        totals.getOrPut(npc, ::Total).requests++
    }

    fun received(npc: String, usage: NpcLlmTransport.Usage?) {
        val total = totals.getOrPut(npc, ::Total)
        if (usage == null) total.unreported++ else {
            total.input += usage.input
            total.output += usage.output
        }
    }

    fun answered(npc: String, player: UUID) {
        letters.getOrPut(npc to player, ::Letters).answered++
    }

    /** 登记一次退信；今天第一次退这位玩家的信时返回 true。 */
    fun refused(npc: String, player: UUID): Boolean {
        val record = letters.getOrPut(npc to player, ::Letters)
        return !record.refused.also { record.refused = true }
    }

    fun requests(npc: String): Int = totals[npc]?.requests ?: 0

    /** 今天给这位玩家回了几封信，只算 [counted] 选中的 NPC。 */
    fun letters(player: UUID, counted: (String) -> Boolean): Int =
        letters.entries.sumOf { (key, value) -> if (key.second == player && counted(key.first)) value.answered else 0 }

    /** 全部 NPC 的合计。 */
    fun total(): Total = totals.values.fold(Total()) { sum, each ->
        sum.apply {
            requests += each.requests
            input += each.input
            output += each.output
            unreported += each.unreported
        }
    }

    fun save(): CompoundTag = CompoundTag().apply {
        put("npcs", ListTag().apply {
            totals.forEach { (npc, total) ->
                add(CompoundTag().apply {
                    putString("npc", npc)
                    putInt("requests", total.requests)
                    putLong("input", total.input)
                    putLong("output", total.output)
                    putInt("unreported", total.unreported)
                })
            }
        })
        put("letters", ListTag().apply {
            letters.forEach { (key, value) ->
                add(CompoundTag().apply {
                    putString("npc", key.first)
                    putUUID("player", key.second)
                    putInt("answered", value.answered)
                    putBoolean("refused", value.refused)
                })
            }
        })
        putString("day", day.toString())
    }

    /** 旧存档没有这些记录，从零开始；不是今天的记录在第一次使用时清空。 */
    fun load(tag: CompoundTag) {
        val saved = runCatching { LocalDate.parse(tag.getString("day")) }.getOrNull() ?: return
        tag.getList("npcs", Tag.TAG_COMPOUND.toInt()).forEach { raw ->
            val entry = raw as CompoundTag
            totals[entry.getString("npc")] = Total().apply {
                requests = entry.getInt("requests")
                input = entry.getLong("input")
                output = entry.getLong("output")
                unreported = entry.getInt("unreported")
            }
        }
        tag.getList("letters", Tag.TAG_COMPOUND.toInt()).forEach { raw ->
            val entry = raw as CompoundTag
            if (entry.hasUUID("player")) {
                letters[entry.getString("npc") to entry.getUUID("player")] = Letters(entry.getInt("answered"), entry.getBoolean("refused"))
            }
        }
        day = saved
    }

    companion object {
        /** 决定今天是哪一天；测试用它换日。 */
        @JvmStatic
        var clock: Clock = Clock.systemDefaultZone()
    }
}
