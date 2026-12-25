package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.client.util.RedPacketAutoFiller
import com.creeperyang.contactquests.quest.task.RedPacketTask
import com.flechazo.contact.common.item.RedPacketEnvelopeItem
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack

class ValidRedPacketItemsScreen(task: RedPacketTask, validItems: MutableList<ItemStack>) :
    BaseGridTaskScreen<RedPacketTask>(task, "contactquests.slip.pack_red_packet", validItems) {

    override fun stampIcon(): Icon = Icon.getIcon("contact:item/red_packet")
    override fun missingPaper(): Component = Component.translatable("contactquests.slip.no_red_packet")

    /** 红纸条上的祝福语，换行显示成空格。 */
    private fun blessing(): String = task.getResolvedText(ClientQuestFile.INSTANCE?.selfTeamData, Minecraft.getInstance().player)
        .replace("\\n", "\n").replace('\n', ' ').trim()

    override fun detailHeight(): Int = super.detailHeight() + if (task.blessing.isBlank()) 0 else STRIP

    override fun drawDetail(g: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int) {
        super.drawDetail(g, theme, x, y, w)
        if (task.blessing.isBlank()) return
        val top = y + super.detailHeight() + 1
        g.fill(x, top, x + w, top + STRIP - 4, 0xFFD9A441.toInt())
        g.fill(x + 1, top + 1, x + w - 1, top + STRIP - 5, 0xFFB3202A.toInt())
        val text = Component.translatable("contactquests.slip.blessing", blessing())
        line(g, text, x + (w - MailUi.font.width(text)).coerceAtLeast(8) / 2, top + 3, w - 8, 0xFFFFE08A.toInt())
    }

    override fun findValidSlot(player: Player): Int {
        return player.inventory.items.indexOfFirst { !it.isEmpty && it.item is RedPacketEnvelopeItem }
    }

    override fun scheduleAutoFiller() {
        RedPacketAutoFiller.schedule(task)
    }

    override fun addSubmitTooltip(list: TooltipList, hasValidSlot: Boolean) {
        val player = Minecraft.getInstance().player ?: return
        val hasQuestItem = task.itemStack.isEmpty || player.inventory.items.any { !it.isEmpty && task.checkContent(it) }

        if (task.itemStack.isEmpty) {
            list.add(Component.translatable("contactquest.gui.any_item_requirement", task.count).withStyle(ChatFormatting.GRAY))
        }

        if (hasValidSlot && hasQuestItem) {
            list.add(Component.translatable("contactquest.gui.put_in_redpacket").withStyle(ChatFormatting.GRAY))
        } else {
            list.add(Component.translatable("contactquest.gui.missing_requirements").withStyle(ChatFormatting.RED))
            if (!hasValidSlot) {
                list.add(Component.literal("- ").append(Component.translatable("item.contact.red_packet_envelope")).withStyle(ChatFormatting.DARK_RED))
            }
            if (!hasQuestItem) {
                list.add(Component.translatable("contactquest.gui.item_requirement", task.count, task.itemStack.hoverName)
                    .withStyle(ChatFormatting.DARK_RED))
            }
        }
    }

    private companion object {
        const val STRIP = 18
    }
}
