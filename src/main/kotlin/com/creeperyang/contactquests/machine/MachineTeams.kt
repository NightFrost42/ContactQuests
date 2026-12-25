package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.data.DisbandedTeams
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import dev.ftb.mods.ftbteams.api.Team
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.CustomData
import net.neoforged.neoforge.common.util.FakePlayer
import java.util.UUID

/** 取件台和寄件台属于哪支队伍。 */
internal object MachineTeams {
    private const val TAG = "ContactQuestsTeam"

    class Binding(val team: UUID, val name: String)

    /** 玩家当前的队伍，两端都能用。 */
    fun of(player: Player): Team? {
        val api = FTBTeamsAPI.api()
        return if (player.level().isClientSide) api.takeIf { it.isClientManagerLoaded }?.clientManager?.takeIf { it.isValid }?.selfTeam()
        else api.takeIf { it.isManagerLoaded }?.manager?.getTeamForPlayerID(player.uuid)?.orElse(null)?.takeIf { it.isValid }
    }

    /** 机械手之类的假玩家不算队员。 */
    fun realPlayer(entity: Entity?): ServerPlayer? = (entity as? ServerPlayer)?.takeUnless { it is FakePlayer }

    /** 还能替它收寄邮件的队伍。队伍已解散时改用放置者现在的队伍；个人队伍的主人加入别的队后不再有效。 */
    fun find(id: UUID, placer: UUID?): Team? {
        val api = FTBTeamsAPI.api()
        if (!api.isManagerLoaded) return null
        val team = api.manager.getTeamByID(id).orElse(null) ?: placer?.let { DisbandedTeams.replacement(id, it) } ?: return null
        return team.takeIf { it.isValid && (!it.isPlayerTeam || api.manager.getTeamForPlayerID(it.id).orElse(null)?.id == it.id) }
    }

    fun read(stack: ItemStack): Binding? {
        val tag = stack[DataComponents.CUSTOM_DATA]?.takeIf { it.contains(TAG) }?.copyTag()?.getCompound(TAG) ?: return null
        return if (tag.hasUUID("id")) Binding(tag.getUUID("id"), tag.getString("name")) else null
    }

    fun write(stack: ItemStack, team: Team) = CustomData.update(DataComponents.CUSTOM_DATA, stack) { data ->
        data.put(TAG, CompoundTag().apply {
            putUUID("id", team.id)
            putString("name", team.name.string)
        })
    }
}
