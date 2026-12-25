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

    /** 物品上预先写好的绑定，[by] 是绑定它的队员。 */
    class Binding(val team: UUID, val name: String, val by: UUID)

    /** 玩家当前的队伍，两端都能用。 */
    fun of(player: Player): Team? {
        val api = FTBTeamsAPI.api()
        return if (player.level().isClientSide) api.takeIf { it.isClientManagerLoaded }?.clientManager?.takeIf { it.isValid }?.selfTeam()
        else of(player.uuid)
    }

    /** 玩家当前的队伍，不在线也能查，只能在服务端用。 */
    fun of(player: UUID): Team? =
        FTBTeamsAPI.api().takeIf { it.isManagerLoaded }?.manager?.getTeamForPlayerID(player)?.orElse(null)?.takeIf { it.isValid }

    /** 机械手之类的假玩家不算队员。 */
    fun realPlayer(entity: Entity?): ServerPlayer? = (entity as? ServerPlayer)?.takeUnless { it is FakePlayer }

    /** 还能替它收寄邮件的队伍。队伍已解散时改用放置者现在的队伍；个人队伍的主人加入别的队后不再有效。 */
    fun find(id: UUID, placer: UUID?): Team? {
        val api = FTBTeamsAPI.api()
        if (!api.isManagerLoaded) return null
        val team = api.manager.getTeamByID(id).orElse(null) ?: placer?.let { DisbandedTeams.replacement(id, it) } ?: return null
        return team.takeIf { it.isValid && (!it.isPlayerTeam || api.manager.getTeamForPlayerID(it.id).orElse(null)?.id == it.id) }
    }

    /** 预先绑定的队伍。绑定的人已经不在那支队伍时不再算数，免得离队的人拿着旧方块取走原队伍的邮件。 */
    fun find(binding: Binding): Team? = find(binding.team, binding.by)?.takeIf { of(binding.by)?.id == it.id }

    fun read(stack: ItemStack): Binding? {
        val tag = stack[DataComponents.CUSTOM_DATA]?.takeIf { it.contains(TAG) }?.copyTag()?.getCompound(TAG) ?: return null
        return if (tag.hasUUID("id") && tag.hasUUID("by")) Binding(tag.getUUID("id"), tag.getString("name"), tag.getUUID("by")) else null
    }

    fun write(stack: ItemStack, team: Team, by: Player) = CustomData.update(DataComponents.CUSTOM_DATA, stack) { data ->
        data.put(TAG, CompoundTag().apply {
            putUUID("id", team.id)
            putString("name", team.name.string)
            putUUID("by", by.uuid)
        })
    }
}
