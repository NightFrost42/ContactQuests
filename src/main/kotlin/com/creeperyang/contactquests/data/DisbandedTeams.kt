package com.creeperyang.contactquests.data

import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import dev.ftb.mods.ftbteams.api.Team
import java.util.UUID

/** 判断邮件记录的原队伍是否已经解散，供各投递队列决定改投、退回或清理。 */
internal object DisbandedTeams {
    /**
     * 原队伍不存在、但玩家已有其他有效队伍时，返回玩家当前的队伍；否则返回 null。
     * 玩家自己的队伍尚未加载时不算解散，避免在数据未就绪时误处理。
     */
    fun replacement(teamId: UUID?, playerId: UUID): Team? {
        if (teamId == null) return null
        val manager = FTBTeamsAPI.api().manager
        if (manager.getTeamByID(teamId).isPresent) return null
        return manager.getTeamForPlayerID(playerId).orElse(null)?.takeIf { it.isValid && it.id != teamId }
    }
}
