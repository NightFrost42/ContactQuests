package com.creeperyang.contactquests.data

import com.creeperyang.contactquests.bridge.IMailboxTeamAccessor
import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.compat.kubejs.KubeJSMailQueueSavedData
import com.creeperyang.contactquests.llm.NpcLlmSavedData
import com.creeperyang.contactquests.quest.task.ContactTask
import com.flechazo.contact.platform.PlatformHelper
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import dev.ftb.mods.ftbteams.api.Team
import net.minecraft.core.GlobalPos
import net.minecraft.server.MinecraftServer
import java.util.EnumMap
import java.util.UUID

/** 汇总还没送达的邮件和它们卡在哪里，供管理员查看。只读，也不涉及信件内容。[player] 为 null 时统计全部玩家。 */
internal class MailOverview(private val server: MinecraftServer, private val player: UUID?) {
    /** [stuck] 表示要等某件事发生才会继续，不只是还在路上。 */
    enum class Reason(val stuck: Boolean) {
        ON_THE_WAY(false), CONFIRMING(false), OFFLINE(true), UNBOUND(true), FULL(true), WAITING_TEAM(true), LOCKED(true),
        TASK_REMOVED(true), NPC_REMOVED(true)
    }

    /** 同一玩家、同一种类、因同一原因卡住的邮件合并成一行。 */
    data class Holdup(val player: UUID, val kind: MailKind, val reason: Reason)

    enum class Mailbox { OK, MISMATCH, UNLOADED }

    private val level = server.overworld()
    val counts = EnumMap<MailKind, MutableMap<Reason, Int>>(MailKind::class.java)
    val holdups = linkedMapOf<Holdup, Int>()

    /** 各 NPC 替玩家收着的物品数量，包括 AI NPC 决定留下或打算随奖励退回的。 */
    val stored = sortedMapOf<String, Int>()

    val ai = NpcLlmSavedData.get(level)
    val conversations = ai.all().filter { player == null || it.owner == player || it.pendingPlayer == player || it.lastPlayer == player }
    val mailboxes = linkedMapOf<Team, Mailbox>()

    init {
        TaskDeliverySavedData[level].pending().forEach { (mail, _) ->
            add(mail.playerUUID, MailKind.TASK, when {
                ServerQuestFile.INSTANCE?.getTask(mail.taskId) !is ContactTask -> Reason.TASK_REMOVED
                mail.blocked -> Reason.LOCKED
                else -> Reason.ON_THE_WAY
            })
        }
        RewardDeliverySavedData.get(level).pending().forEach { (mail, _) ->
            add(mail.playerUUID, MailKind.REWARD, when (mail.state) {
                MailState.UNBOUND -> Reason.UNBOUND
                MailState.FULL -> Reason.FULL
                MailState.WAITING_TEAM -> Reason.WAITING_TEAM
                else -> Reason.ON_THE_WAY
            })
        }
        KubeJSMailQueueSavedData.get(level).pending().forEach { (mail, ticks) ->
            add(mail.playerUUID, MailKind.NPC, when {
                !NpcTargetResolver.isNpc(level, mail.recipient) -> Reason.NPC_REMOVED
                ticks > 0 -> Reason.ON_THE_WAY
                else -> waiting(mail.playerUUID, mail.teamId)
            })
        }
        ChoiceRewardSavedData.get(level).pending().forEach {
            add(it.playerId, MailKind.CHOICE, if (it.ticks > 0) Reason.CONFIRMING else waiting(it.playerId, it.teamId))
        }

        CollectionSavedData.get(level).held().forEach { (owner, npc, items) -> store(owner, npc, items) }
        conversations.forEach { c ->
            store(null, c.npc, c.keptItems.sumOf { it.count })
            c.rewardItems.forEach { escrow -> store(escrow.playerId, c.npc, escrow.items.sumOf { it.count }) }
        }
        ContactCompat.call(ContactCompat.Feature.MAILBOX, Unit) { checkMailboxes() }
    }

    private fun add(owner: UUID, kind: MailKind, reason: Reason) {
        if (player != null && owner != player) return
        counts.getOrPut(kind) { EnumMap(Reason::class.java) }.merge(reason, 1, Int::plus)
        if (reason.stuck) holdups.merge(Holdup(owner, kind, reason), 1, Int::plus)
    }

    private fun store(owner: UUID?, npc: String, items: Int) {
        if (items > 0 && (player == null || owner == null || owner == player)) stored.merge(npc, items, Int::plus)
    }

    /** 到了时间还没处理，是在等玩家上线，或等玩家回到寄信时的队伍。 */
    private fun waiting(owner: UUID, team: UUID?): Reason {
        val online = server.playerList.getPlayer(owner) ?: return Reason.OFFLINE
        val current = FTBTeamsAPI.api().manager.getTeamForPlayer(online).orElse(null)?.id
        return if (team != null && current != team) Reason.WAITING_TEAM else Reason.CONFIRMING
    }

    private fun checkMailboxes() {
        FTBTeamsAPI.api().manager.teams.filter { it.isValid && (player == null || player in it.members) }.forEach { team ->
            val pos = PlatformHelper.getMailboxPos(team.id) ?: return@forEach
            mailboxes[team] = check(team, pos)
        }
    }

    /** 邮箱方块上的标记要和 Contact 记录的归属一致。没有加载的区块不去加载，只说未知。 */
    private fun check(team: Team, pos: GlobalPos): Mailbox {
        val level = server.getLevel(pos.dimension()) ?: return Mailbox.MISMATCH
        if (!level.hasChunkAt(pos.pos())) return Mailbox.UNLOADED
        val marker = (level.getBlockEntity(pos.pos()) as? IMailboxTeamAccessor ?: return Mailbox.MISMATCH).`contactQuests$getTeamId`()
        // 个人邮箱没有队伍标记。
        return if (marker == team.id || marker == null && team.isPlayerTeam) Mailbox.OK else Mailbox.MISMATCH
    }
}
