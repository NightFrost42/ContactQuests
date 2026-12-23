package com.creeperyang.contactquests.data

import com.creeperyang.contactquests.config.ContactConfig
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.saveddata.SavedData
import java.util.UUID

enum class MailKind { TASK, REWARD, NPC, CHOICE }
enum class MailState { TRANSIT, DELIVERED, UNBOUND, FULL, WAITING_TEAM, LOCKED, REMOVED, CONFIRMING, CONFIRMED, CANCELLED }

/** Only a summary. Never retain stack components, postcard bodies, choice tokens or dialogue. */
data class MailRecord(
    val kind: MailKind, val state: MailState, val peer: String,
    val amount: Long = 1, val ticks: Int = 0, val time: Long = 0, val item: String = ""
)

/** Short-lived view of one queue. Only the selected page needs to materialize rows. */
internal class MailSource(val size: Int, val read: (offset: Int, count: Int) -> List<MailRecord>) {
    constructor(rows: List<MailRecord>) : this(rows.size, { offset, count -> rows.subList(offset, offset + count) })
}

class MailHistorySavedData : SavedData() {
    private data class Entry(val team: UUID?, val record: MailRecord)
    private val history = mutableMapOf<UUID, ArrayDeque<Entry>>()
    private var limit = ContactConfig.mailHistoryLimit.get()

    fun applyLimit() {
        val configured = ContactConfig.mailHistoryLimit.get()
        if (limit == configured) return
        limit = configured
        if (limit == 0) history.clear() else history.values.forEach { rows ->
            while (rows.size > limit) rows.removeLast()
        }
        setDirty()
    }

    fun record(player: UUID, team: UUID?, row: MailRecord) {
        applyLimit()
        if (limit == 0) return
        val rows = history.getOrPut(player) { ArrayDeque() }
        rows.addFirst(Entry(team, row.copy(peer = row.peer.take(80), item = row.item.take(128))))
        if (rows.size > limit) rows.removeLast()
        setDirty()
    }

    fun recent(player: UUID, team: UUID?): List<MailRecord> {
        applyLimit()
        return history[player].orEmpty().mapNotNull { if (it.team == team) it.record else null }
    }

    override fun save(tag: CompoundTag, provider: HolderLookup.Provider): CompoundTag {
        applyLimit()
        val list = ListTag()
        history.forEach { (player, rows) ->
            rows.asReversed().forEach { (team, row) ->
                list.add(CompoundTag().apply {
                    putUUID("Player", player)
                    team?.let { putUUID("Team", it) }
                    putString("Kind", row.kind.name)
                    putString("State", row.state.name)
                    putString("Peer", row.peer)
                    putLong("Amount", row.amount)
                    putLong("Time", row.time)
                    putString("Item", row.item)
                })
            }
        }
        tag.put("History", list)
        return tag
    }

    companion object {
        fun get(level: ServerLevel): MailHistorySavedData = level.server.overworld().dataStorage
            .computeIfAbsent(Factory(::MailHistorySavedData, ::load), "contactquests_mail_history")

        fun load(tag: CompoundTag, provider: HolderLookup.Provider): MailHistorySavedData {
            val data = MailHistorySavedData()
            val rows = tag.getList("History", Tag.TAG_COMPOUND.toInt())
            rows.forEachRecord("contactquests_mail_history") { n ->
                if (!n.hasUUID("Player")) return@forEachRecord
                val kind = MailKind.entries.find { it.name == n.getString("Kind") } ?: return@forEachRecord
                val state = MailState.entries.find { it.name == n.getString("State") } ?: return@forEachRecord
                data.record(n.getUUID("Player"), if (n.hasUUID("Team")) n.getUUID("Team") else null,
                    MailRecord(kind, state, n.getString("Peer"), n.getLong("Amount"), time = n.getLong("Time"),
                        item = n.getString("Item")))
            }
            if (rows.isNotEmpty()) data.setDirty()
            return data
        }
    }
}
