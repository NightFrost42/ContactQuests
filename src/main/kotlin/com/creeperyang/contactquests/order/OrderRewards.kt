package com.creeperyang.contactquests.order

import com.creeperyang.contactquests.bridge.ITeamDataExtension
import com.creeperyang.contactquests.order.OrderSavedData.Debt
import com.creeperyang.contactquests.quest.QuestKeys
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.QuestObject
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbquests.quest.TeamData
import dev.ftb.mods.ftbquests.quest.reward.Reward
import dev.ftb.mods.ftbquests.quest.task.Task
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.server.level.ServerPlayer
import java.util.Date
import java.util.UUID

/** 旧订单从任务书移走之前，记下谁还有哪些奖励没领；本人上线后重新放回去，再照着记录补给他。 */
internal object OrderRewards {
    /** 能领取一笔奖励的人，以及奖励记在哪支队伍上。 */
    class Receiver(val player: ServerPlayer, val team: TeamData)

    /** [team] 完成 [quest] 后还没有领的奖励，每人一笔，整队共用的另算一笔。 */
    fun unclaimed(team: TeamData, quest: Quest): List<Debt> {
        if (quest.rewards.isEmpty() || !team.isCompleted(quest)) return emptyList()
        val members = FTBTeamsAPI.api().manager.getTeamByID(team.teamId).orElse(null) ?: return emptyList()
        val time = team.getCompletedTime(quest.id).map { it.time }.orElse(0L)
        val (shared, personal) = quest.rewards.partition { it.isTeamReward }
        fun debt(player: UUID, rewards: List<Reward>, shared: Boolean): Debt? {
            val left = rewards.filter { !team.isRewardClaimed(player, it) }.ifEmpty { return null }
            return Debt(quest.id, team.teamId, player, shared, time, left.mapTo(linkedSetOf()) { it.id })
        }
        return listOfNotNull(debt(members.owner, shared, true)) + members.members.mapNotNull { debt(it, personal, false) }
    }

    /** 现在能把 [debt] 交给谁。个人的要本人在线，整队的有队员在线就行；队伍锁定或不许领奖时先等着。 */
    fun receiver(file: ServerQuestFile, debt: Debt): Receiver? {
        val manager = FTBTeamsAPI.api().manager
        val own = file.server.playerList.getPlayer(debt.player)
        // 队伍已经解散的话，整队共用的那一份交给原来的队长。
        val original = if (debt.shared) manager.getTeamByID(debt.team).orElse(null) else null
        val player = if (original == null) own else original.onlineMembers.let { online -> online.find { it === own } ?: online.firstOrNull() }
        val team = original ?: manager.getTeamForPlayer(player ?: return null).orElse(null)
        val data = file.getOrCreateTeamData(team ?: return null)
        return if (player == null || data.isLocked || data.areRewardsBlocked()) null else Receiver(player, data)
    }

    /** 补上 [debt]：自动寄出的立刻寄，其余的恢复成可以领取。[quest] 已经放回任务书。 */
    fun pay(file: ServerQuestFile, quest: Quest, debt: Debt, receiver: Receiver) {
        val team = receiver.team
        val player = receiver.player.uuid
        val now = System.currentTimeMillis()
        if (!team.isCompleted(quest)) {
            // 移走时所有人的领奖记录都清掉了，先标成领过，免得别人再领一遍。
            val members = FTBTeamsAPI.api().manager.getTeamByID(team.teamId).orElse(null)?.members.orEmpty() + player
            for (reward in quest.rewards) {
                if (reward.isTeamReward) team.markRewardAsClaimed(player, reward, now)
                else members.forEach { team.markRewardAsClaimed(it, reward, now) }
            }
            // 用原来的完成时间，自选奖励靠它核对是哪一次完成。
            val time = Date(debt.completedAt.takeIf { it > 0 } ?: now)
            for (part in quest.tasks + quest) {
                if (!team.isStarted(part)) team.setStarted(part.id, time)
                if (!team.isCompleted(part)) team.setCompleted(part.id, time)
            }
        }
        show(team, quest)
        for (reward in quest.rewards) {
            if (reward.isTeamReward != debt.shared) continue
            if (reward.id in debt.rewards) team.resetReward(player, reward) else team.markRewardAsClaimed(player, reward, now)
        }
        file.withPlayerContext(receiver.player) { team.checkAutoCompletion(quest) }
    }

    /** 已截止的任务对大家都锁着，单独对 [team] 放行。脚本屏蔽过的不动。 */
    fun show(team: TeamData, quest: Quest) {
        val extension = (team as Any) as ITeamDataExtension
        if (!extension.`contactQuests$isQuestForced`(quest.id) && !extension.`contactQuests$isQuestBlocked`(quest.id)) extension.`contactQuests$forceQuest`(quest.id)
    }

    fun hide(team: TeamData, quest: Quest) {
        val extension = (team as Any) as ITeamDataExtension
        if (extension.`contactQuests$isQuestForced`(quest.id)) extension.`contactQuests$unforceQuest`(quest.id)
    }

    /** FTB 删除时会拆开父子关系。先记录所有子任务，等整批操作成功后再清理，回滚时不动队伍进度。 */
    class Progress(quests: List<Quest>) {
        private val parts: List<QuestObject> = quests.flatMap { it.tasks + it }
        private val rewardIds = quests.flatMap { q -> q.rewards.map { it.id } }

        fun forget(file: ServerQuestFile, deleted: Boolean) {
            if (deleted) QuestKeys.forget(parts.map { it.id } + rewardIds)
            for (team in file.allTeamData) for (part in parts) {
                if (part is Task) team.resetProgress(part)
                if (team.isCompleted(part)) team.setCompleted(part.id, null)
                if (team.isStarted(part)) team.setStarted(part.id, null)
            }
        }
    }
}
