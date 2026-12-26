package com.creeperyang.contactquests.llm

import com.creeperyang.contactquests.data.forEachRecord
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.ItemStack
import net.minecraft.world.level.saveddata.SavedData
import java.util.UUID

/** 按 NPC、团队与可选玩家维度隔离保存对话历史；挂起工具/回复状态重启后直接续跑，避免重复调用写操作工具。 */
class NpcLlmSavedData : SavedData() {
    data class Turn(val role: String, val text: String)
    data class Mail(val id: UUID, val playerId: UUID, val text: String, val items: List<ItemStack>)
    data class RewardEscrow(val playerId: UUID, val items: MutableList<ItemStack> = mutableListOf())
    /** [round] 是第几轮，从 0 开始；一封信可能要用好几轮工具。 */
    data class ToolState @JvmOverloads constructor(
        val id: String,
        val name: String,
        val arguments: String,
        var result: String? = null,
        val round: Int = 0
    )
    data class Conversation(
        val key: String,
        val npc: String,
        val teamId: UUID,
        val owner: UUID?,
        val turns: MutableList<Turn> = mutableListOf(),
        val published: MutableMap<String, String> = linkedMapOf(),
        var lastTick: Long = Long.MIN_VALUE,
        var pendingId: UUID? = null,
        var pendingPlayer: UUID? = null,
        var pendingText: String = "",
        var replyText: String = "",
        var retryAfterTick: Long = Long.MIN_VALUE,
        val inbox: MutableList<Mail> = mutableListOf(),
        val keptItems: MutableList<ItemStack> = mutableListOf(),
        val rewardItems: MutableList<RewardEscrow> = mutableListOf(),
        var mailPolicy: String = "",
        var resolved: Boolean = false,
        val pendingTools: MutableList<ToolState> = mutableListOf(),
        var toolReplyText: String = "",
        var toolMailPolicy: String = "",
        // 寄存物本身不记录来源；队伍解散时退给最后一位寄件人。
        var lastPlayer: UUID? = null,
        // 当前信件连续失败的次数；重启后接着计数，不会重新从短间隔开始。
        var failures: Int = 0
    ) {
        // An already resolved keep can yield the head of the inbox without surrendering its items.
        val heldMail = mutableListOf<Mail>()
        val queuedCount get() = inbox.size + heldMail.size
    }

    private val conversations = linkedMapOf<String, Conversation>()

    /** 改动后要调用 [setDirty]。 */
    val usage = NpcLlmUsage()

    fun conversation(npc: String, team: UUID, player: UUID, scope: String): Conversation {
        val key = "$npc|$team|${if (scope == "team") "team" else player}"
        return conversations.getOrPut(key) {
            Conversation(key, npc, team, player.takeUnless { scope == "team" }).also { setDirty() }
        }
    }

    fun hasActiveConversation(npc: String, team: UUID, player: UUID, scope: String): Boolean {
        val key = "$npc|$team|${if (scope == "team") "team" else player}"
        val c = conversations[key] ?: return false
        return c.turns.isNotEmpty() || c.queuedCount > 0 || c.pendingId != null ||
            c.published.isNotEmpty() || c.rewardItems.isNotEmpty() || c.keptItems.isNotEmpty()
    }

    fun all(): List<Conversation> = conversations.values.toList()

    fun remove(conversation: Conversation) {
        if (conversations.remove(conversation.key, conversation)) setDirty()
    }

    /** 把玩家个人的对话连同寄存物移到新队伍；目标对话也有信件在处理时返回 false，稍后再试。 */
    fun moveToTeam(c: Conversation, team: UUID): Boolean {
        val key = "${c.npc}|$team|${c.owner}"
        val existing = conversations[key]
        if (existing?.pendingId != null && c.pendingId != null) return false
        val target = existing ?: Conversation(key, c.npc, team, c.owner)
        target.turns.addAll(c.turns)
        c.published.forEach { (id, quest) -> target.published.putIfAbsent(id, quest) }
        target.inbox.addAll(c.inbox)
        target.heldMail.addAll(c.heldMail)
        target.keptItems.addAll(c.keptItems)
        c.rewardItems.forEach { escrow ->
            target.rewardItems.firstOrNull { it.playerId == escrow.playerId }?.items?.addAll(escrow.items)
                ?: target.rewardItems.add(escrow)
        }
        target.lastTick = maxOf(target.lastTick, c.lastTick)
        target.lastPlayer = c.lastPlayer ?: target.lastPlayer
        if (c.pendingId != null) {
            target.pendingId = c.pendingId
            target.pendingPlayer = c.pendingPlayer
            target.pendingText = c.pendingText
            target.replyText = c.replyText
            target.retryAfterTick = c.retryAfterTick
            target.failures = c.failures
            target.mailPolicy = c.mailPolicy
            target.resolved = c.resolved
            target.pendingTools.addAll(c.pendingTools)
            target.toolReplyText = c.toolReplyText
            target.toolMailPolicy = c.toolMailPolicy
        }
        conversations.remove(c.key)
        conversations[key] = target
        setDirty()
        return true
    }

    fun history(npc: String, team: UUID, player: UUID, scope: String): List<Turn> =
        conversation(npc, team, player, scope).turns.toList()

    fun trim(conversation: Conversation, turns: Int) {
        while (conversation.turns.size > turns * 2) conversation.turns.removeAt(0)
        setDirty()
    }

    override fun save(tag: CompoundTag, provider: HolderLookup.Provider): CompoundTag {
        tag.put("Conversations", ListTag().apply {
            conversations.values.forEach { c ->
                add(CompoundTag().apply {
                    putString("key", c.key)
                    putString("npc", c.npc)
                    putUUID("team", c.teamId)
                    c.owner?.let { putUUID("owner", it) }
                    c.pendingId?.let { putUUID("pending", it) }
                    c.pendingPlayer?.let { putUUID("player", it) }
                    c.lastPlayer?.let { putUUID("last_player", it) }
                    putLong("last_tick", c.lastTick)
                    putString("pending_text", c.pendingText)
                    putString("reply", c.replyText)
                    putLong("retry_after_tick", c.retryAfterTick)
                    if (c.failures > 0) putInt("failures", c.failures)
                    putString("mail_policy", c.mailPolicy)
                    putBoolean("resolved", c.resolved)
                    putString("tool_reply", c.toolReplyText)
                    putString("tool_mail_policy", c.toolMailPolicy)
                    put("pending_tools", ListTag().apply {
                        c.pendingTools.forEach { tool ->
                            add(CompoundTag().apply {
                                putString("id", tool.id)
                                putString("name", tool.name)
                                putString("arguments", tool.arguments)
                                tool.result?.let { putString("result", it) }
                                if (tool.round > 0) putInt("round", tool.round)
                            })
                        }
                    })
                    put("inbox", encodeMail(c.inbox, provider))
                    if (c.heldMail.isNotEmpty()) put("held_mail", encodeMail(c.heldMail, provider))
                    put("kept_items", encodeItems(c.keptItems, provider))
                    put("reward_items", ListTag().apply {
                        c.rewardItems.forEach { escrow ->
                            add(CompoundTag().apply {
                                putUUID("player", escrow.playerId)
                                put("items", encodeItems(escrow.items, provider))
                            })
                        }
                    })
                    put("turns", ListTag().apply {
                        c.turns.forEach { turn ->
                            add(CompoundTag().apply {
                                putString("role", turn.role)
                                putString("text", turn.text)
                            })
                        }
                    })
                    put("published", CompoundTag().apply {
                        c.published.forEach { (key, id) -> putString(key, id) }
                    })
                })
            }
        })
        tag.put("Usage", usage.save())
        return tag
    }

    companion object {
        // 空物品无法序列化；一件坏物品不应让整份对话存档写盘失败。
        private fun encodeItems(items: List<ItemStack>, provider: HolderLookup.Provider) = ListTag().apply {
            items.forEach { if (!it.isEmpty) add(it.save(provider)) }
        }

        private fun decodeItems(t: CompoundTag, key: String, provider: HolderLookup.Provider) =
            t.getList(key, Tag.TAG_COMPOUND.toInt())
                .map { ItemStack.parseOptional(provider, it as CompoundTag) }
                .filter { !it.isEmpty }

        private fun encodeMail(mails: List<Mail>, provider: HolderLookup.Provider) = ListTag().apply {
            mails.forEach { mail ->
                add(CompoundTag().apply {
                    putUUID("id", mail.id)
                    putUUID("player", mail.playerId)
                    putString("text", mail.text)
                    put("items", encodeItems(mail.items, provider))
                })
            }
        }

        private fun decodeMail(t: CompoundTag, key: String, target: MutableList<Mail>, provider: HolderLookup.Provider) {
            t.getList(key, Tag.TAG_COMPOUND.toInt()).forEachRecord("contactquests_npc_llm/$key") { mail ->
                target.add(Mail(
                    mail.getUUID("id"),
                    mail.getUUID("player"),
                    mail.getString("text"),
                    decodeItems(mail, "items", provider)
                ))
            }
        }

        fun get(level: ServerLevel): NpcLlmSavedData = level.server.overworld().dataStorage.computeIfAbsent(
            Factory(::NpcLlmSavedData, ::load),
            "contactquests_npc_llm"
        )

        fun load(tag: CompoundTag, provider: HolderLookup.Provider): NpcLlmSavedData = NpcLlmSavedData().apply {
            usage.load(tag.getCompound("Usage"))
            tag.getList("Conversations", Tag.TAG_COMPOUND.toInt()).forEachRecord("contactquests_npc_llm") { t ->
                val c = Conversation(
                    t.getString("key"),
                    t.getString("npc"),
                    t.getUUID("team"),
                    if (t.hasUUID("owner")) t.getUUID("owner") else null
                )
                t.getList("turns", Tag.TAG_COMPOUND.toInt()).forEach {
                    c.turns.add(Turn((it as CompoundTag).getString("role"), it.getString("text")))
                }
                t.getCompound("published").let { p ->
                    p.allKeys.forEach { c.published[it] = p.getString(it) }
                }
                c.lastTick = t.getLong("last_tick")
                c.pendingText = t.getString("pending_text")
                c.replyText = t.getString("reply")
                c.retryAfterTick =
                    if (t.contains("retry_after_tick")) t.getLong("retry_after_tick") else Long.MIN_VALUE
                c.failures = t.getInt("failures")
                c.mailPolicy = t.getString("mail_policy")
                c.resolved = t.getBoolean("resolved")
                c.toolReplyText = t.getString("tool_reply")
                c.toolMailPolicy = t.getString("tool_mail_policy")
                t.getList("pending_tools", Tag.TAG_COMPOUND.toInt()).forEach { rawTool ->
                    val tool = rawTool as CompoundTag
                    c.pendingTools.add(ToolState(
                        tool.getString("id"),
                        tool.getString("name"),
                        tool.getString("arguments"),
                        if (tool.contains("result")) tool.getString("result") else null,
                        tool.getInt("round")
                    ))
                }
                decodeMail(t, "inbox", c.inbox, provider)
                decodeMail(t, "held_mail", c.heldMail, provider)
                c.keptItems.addAll(decodeItems(t, "kept_items", provider))
                t.getList("reward_items", Tag.TAG_COMPOUND.toInt()).forEach { rawEscrow ->
                    val escrow = rawEscrow as CompoundTag
                    if (escrow.hasUUID("player")) {
                        val items = decodeItems(escrow, "items", provider).toMutableList()
                        if (items.isNotEmpty()) c.rewardItems.add(RewardEscrow(escrow.getUUID("player"), items))
                    }
                }
                if (t.hasUUID("pending")) c.pendingId = t.getUUID("pending")
                if (t.hasUUID("player")) c.pendingPlayer = t.getUUID("player")
                if (t.hasUUID("last_player")) c.lastPlayer = t.getUUID("last_player")
                conversations[c.key] = c
            }
        }
    }
}
