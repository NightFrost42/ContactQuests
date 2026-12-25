package com.creeperyang.contactquests.compat.jade

import com.creeperyang.contactquests.bridge.IMailboxTeamAccessor
import com.creeperyang.contactquests.machine.MailMachineBlock
import com.creeperyang.contactquests.machine.MailMachineBlockEntity
import com.flechazo.contact.common.block.MailboxBlock
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI
import net.minecraft.client.Minecraft
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.resources.ResourceLocation
import snownee.jade.api.*
import snownee.jade.api.config.IPluginConfig
import snownee.jade.api.config.IWailaConfig
import snownee.jade.api.ui.ScreenDirection
import java.util.Optional
import kotlin.math.floor
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.nbt.Tag
import net.minecraft.server.level.ServerLevel

@WailaPlugin
class ContactJadePlugin : IWailaPlugin {

    override fun register(registration: IWailaCommonRegistration) {
        registration.registerBlockDataProvider(MailboxComponentProvider, MailboxBlock::class.java)
        registration.registerBlockDataProvider(MachineComponentProvider, MailMachineBlockEntity::class.java)
    }

    override fun registerClient(registration: IWailaClientRegistration) {
        registration.registerBlockComponent(MailboxComponentProvider, MailboxBlock::class.java)
        registration.registerBlockComponent(MachineComponentProvider, MailMachineBlock::class.java)
    }
}

/** Jade 文本组件本身不会自动换行；需按主题内边距、方块图标与屏幕安全边距预留空间后再按字体实际宽度折行。 */
private fun ITooltip.addLines(component: Component, uid: ResourceLocation) {
    val minecraft = Minecraft.getInstance()
    val overlay = IWailaConfig.get().overlay
    val scale = overlay.overlayScale.coerceAtLeast(0.1f)
    val style = overlay.theme.tooltipStyle
    val padding = style.padding(ScreenDirection.LEFT) + style.padding(ScreenDirection.RIGHT)
    val iconWidth = if (overlay.shouldShowIcon()) 32 else 0
    val width = (floor((minecraft.window.guiScaledWidth - 8) / scale).toInt() - padding - iconWidth - 2)
        .coerceIn(1, 220)
    minecraft.font.splitter.splitLines(component, width, Style.EMPTY).forEach { text ->
        val line = Component.empty()
        text.visit({ textStyle, value ->
            line.append(Component.literal(value).withStyle(textStyle))
            Optional.empty<Unit>()
        }, Style.EMPTY)
        add(line, uid)
    }
}

/** 取件台和寄件台：属于哪支队伍，此刻的情况。情况只给队员看，免得外人看到本队的任务。 */
object MachineComponentProvider : IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    private val UID = ResourceLocation.fromNamespaceAndPath("contactquests", "mail_machine")
    private const val LINES = "ContactQuestsMachine"

    override fun appendServerData(data: CompoundTag, accessor: BlockAccessor) {
        val machine = accessor.blockEntity as? MailMachineBlockEntity ?: return
        val team = machine.findTeam()
        val lines = mutableListOf<Component>()
        if (team != null) lines.add(Component.translatable("jade.contactquests.team_owner", team.name).withStyle(net.minecraft.ChatFormatting.GOLD))
        if (team == null || accessor.player.uuid in team.members) (accessor.level as? ServerLevel)?.let { lines.addAll(machine.view(it).lines) }
        data.put(LINES, ListTag().apply { lines.forEach { add(StringTag.valueOf(Component.Serializer.toJson(it, accessor.level.registryAccess()))) } })
    }

    override fun appendTooltip(tooltip: ITooltip, accessor: BlockAccessor, config: IPluginConfig) =
        accessor.serverData.getList(LINES, Tag.TAG_STRING.toInt()).forEach { line ->
            Component.Serializer.fromJson(line.asString, accessor.level.registryAccess())?.let { tooltip.addLines(it, UID) }
        }

    override fun getUid(): ResourceLocation = UID
}

object MailboxComponentProvider : IBlockComponentProvider, IServerDataProvider<BlockAccessor> {

    private val UID = ResourceLocation.fromNamespaceAndPath("contactquests", "mailbox_team_info")
    private const val NBT_KEY_TEAM_ID = "ContactQuestsTeamID"

    override fun appendServerData(data: CompoundTag, accessor: BlockAccessor) {
        val be = accessor.blockEntity
        if (be is IMailboxTeamAccessor) {
            val teamId = be.`contactQuests$getTeamId`()
            if (teamId != null) {
                data.putUUID(NBT_KEY_TEAM_ID, teamId)
            }
        }
    }

    override fun appendTooltip(
        tooltip: ITooltip,
        accessor: BlockAccessor,
        config: IPluginConfig
    ) {
        val serverData = accessor.serverData
        if (serverData.hasUUID(NBT_KEY_TEAM_ID)) {
            val teamId = serverData.getUUID(NBT_KEY_TEAM_ID)

            // 刚进服时队伍数据可能还没同步过来。
            val team = FTBTeamsAPI.api().takeIf { it.isClientManagerLoaded }?.clientManager?.getTeamByID(teamId)?.orElse(null)

            val textComponent = if (team != null) {
                Component.translatable("jade.contactquests.team_owner", team.name)
                    .withStyle(net.minecraft.ChatFormatting.GOLD)
            } else {
                Component.translatable("jade.contactquests.unknown_team")
                    .withStyle(net.minecraft.ChatFormatting.RED)
            }

            tooltip.addLines(textComponent, UID)
        }
    }

    override fun getUid(): ResourceLocation {
        return UID
    }
}
