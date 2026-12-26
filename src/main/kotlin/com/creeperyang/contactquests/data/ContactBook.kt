package com.creeperyang.contactquests.data

import com.creeperyang.contactquests.llm.NpcLlmConfig
import com.creeperyang.contactquests.llm.NpcLlmSavedData
import com.creeperyang.contactquests.network.RequestMailPage
import com.creeperyang.contactquests.order.OrderMarks
import com.creeperyang.contactquests.quest.reward.ParcelChoiceReward
import com.creeperyang.contactquests.quest.reward.ParcelRewardBase
import com.creeperyang.contactquests.quest.task.ContactTask
import dev.ftb.mods.ftbquests.quest.BaseQuestFile
import dev.ftb.mods.ftbquests.quest.TeamData
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.server.level.ServerPlayer
import java.util.UUID

/**
 * 玩家的通讯录：认识哪些 NPC，他们现在在等什么。
 * 没接触过的 NPC 一律不出现。认识是指：现在就能做的任务要寄给他，给他寄过任务物品，收过他寄来的奖励，或者有过邮件来往。
 */
object ContactBook {
    /** 服务器一次最多告诉客户端这么多人的来往情况。 */
    const val MAX_MET = 128

    /** 邮件记录里的名字最长这么多字，更长的名字按开头对上。 */
    private const val NAME = 80
    private const val MAX_MAIL = 2000

    /** 对方在等的一样东西。[remaining] 已经扣掉在途的数量，为 0 表示路上的已经足够。 */
    class Want(val task: ContactTask, val remaining: Long)

    class Contact(val name: String) {
        /** 现在就能做的任务，还缺东西的在前。 */
        var wants: List<Want> = emptyList()
            internal set

        /** 等玩家寄回明信片的自选奖励。 */
        var choices: List<ParcelChoiceReward> = emptyList()
            internal set

        /** 服务器记得的来往情况，见 [met]。 */
        var mail: MailRecord? = null
            internal set

        /** 还等着玩家寄几样东西。 */
        val missing: Int get() = wants.count { it.remaining > 0 } + choices.size
        /** 在途的邮件数，包裹、信件、红包和明信片都算。 */
        val onTheWay: Long get() = mail?.amount ?: 0
        val chatty: Boolean get() = mail?.kind == MailKind.NPC
    }

    /** [pending] 是某个任务在途的数量，[met] 是服务器给出的来往情况。 */
    fun list(file: BaseQuestFile, data: TeamData, player: UUID, met: List<MailRecord>, pending: (ContactTask) -> Long): List<Contact> {
        val book = linkedMapOf<String, Contact>()
        fun at(name: String) = book.getOrPut(name.take(NAME)) { Contact(name) }
        for (chapter in file.allChapters) for (quest in chapter.quests) {
            val visible = !chapter.isAlwaysInvisible && quest.isVisible(data)
            for (task in quest.tasks) {
                if (task !is ContactTask || task.targetAddressee.isBlank()) continue
                if (data.isCompleted(task)) at(task.targetAddressee)
                else {
                    if (data.getProgress(task) > 0) at(task.targetAddressee)
                    if (visible && data.canStartTasks(quest) && !OrderMarks.closed(quest) && task.isNext(data)) {
                        val remaining = (task.getAmountNeeded(data) - pending(task)).coerceAtLeast(0)
                        at(task.targetAddressee).run { wants = wants + Want(task, remaining) }
                    }
                }
            }
            for (reward in quest.rewards) {
                if (reward !is ParcelRewardBase || reward.targetAddressee.isBlank()) continue
                if (data.isRewardClaimed(player, reward)) at(reward.targetAddressee)
                else if (reward is ParcelChoiceReward && visible && data.isCompleted(quest) && !data.isRewardBlocked(reward)) {
                    at(reward.targetAddressee).run { choices = choices + reward }
                }
            }
        }
        for (row in met) at(row.peer).run {
            mail = row
            // 选好的明信片已经在路上的，不用再寄。
            choices = choices.drop(row.ticks)
        }
        book.values.forEach { contact -> contact.wants = contact.wants.sortedBy { it.remaining == 0L } }
        return book.values.sortedWith(
            compareByDescending<Contact> { it.missing > 0 }.thenByDescending { it.onTheWay > 0 }
                .thenByDescending { it.mail?.time ?: 0L }.thenBy { it.name }
        )
    }

    /**
     * 客户端自己不知道的来往情况，每个 NPC 一行：[MailRecord.amount] 是在途的邮件数，[MailRecord.time] 是最近一次送达的时间，
     * [MailRecord.state] 在邮件卡住时写明原因，[MailRecord.ticks] 是其中为自选奖励寄回的明信片数，
     * [MailRecord.kind] 为 [MailKind.NPC] 表示可以随时寄明信片聊聊。
     */
    fun met(player: ServerPlayer): List<MailRecord> {
        val level = player.server.overworld()
        val team = FTBTeamsAPI.api().manager.getTeamForPlayer(player).orElse(null)?.id
        val book = linkedMapOf<String, MailRecord>()
        MailHistorySavedData.get(level).recent(player.uuid, team).forEach { row ->
            if (row.peer.isNotBlank()) book.putIfAbsent(row.peer, MailRecord(MailKind.TASK, MailState.DELIVERED, row.peer, 0, time = row.time))
        }
        RequestMailPage.onTheWay(level, player.uuid, team).forEach { source ->
            source.read(0, minOf(source.size, MAX_MAIL)).forEach { row ->
                val name = row.peer.take(NAME)
                if (name.isBlank()) return@forEach
                val known = book[name] ?: MailRecord(MailKind.TASK, MailState.DELIVERED, name, 0)
                val chosen = row.state == MailState.CONFIRMING
                val state = if (known.state != MailState.DELIVERED && known.state != MailState.TRANSIT) known.state
                else if (chosen) MailState.TRANSIT else row.state
                book[name] = known.copy(state = state, amount = known.amount + 1, ticks = known.ticks + if (chosen) 1 else 0)
            }
        }
        val config = NpcLlmConfig.current()
        if (config.enabled && team != null) config.npcs.forEach { (npc, settings) ->
            val name = npc.take(NAME)
            if (settings.enabled && (name in book || NpcLlmSavedData.get(level).hasActiveConversation(npc, team, player.uuid, settings.scope))) {
                book[name] = (book[name] ?: MailRecord(MailKind.NPC, MailState.DELIVERED, name, 0)).copy(kind = MailKind.NPC)
            }
        }
        return book.values.sortedWith(compareByDescending<MailRecord> { it.amount > 0 }.thenByDescending { it.time }).take(MAX_MET)
    }
}
