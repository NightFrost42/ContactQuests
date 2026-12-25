package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.client.util.PostcardAutoFiller
import com.creeperyang.contactquests.data.ChoiceRewardSavedData
import com.creeperyang.contactquests.quest.task.PostcardTask
import com.creeperyang.contactquests.utils.PostcardUtils
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player
import kotlin.math.max

class ValidPostcardItemsScreen(task: PostcardTask) :
    BaseValidTaskScreen<PostcardTask>(task, "contactquests.slip.write_postcard") {

    override fun stampIcon(): Icon = Icon.getIcon("contact:item/postcard")

    private fun text(): String = task.getResolvedText(ClientQuestFile.INSTANCE?.selfTeamData, Minecraft.getInstance().player)

    override fun createMainPanel(): Panel = object : Panel(this) {
        override fun addWidgets() { /* 不需要子控件 */ }
        override fun alignWidgets() {}
        override fun drawBackground(graphics: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) =
            MailUi.postcard(graphics, task.postcardStyle, text(), x, y, w, h)
    }

    override fun alignWidgets() {
        val (cardWidth, cardHeight) = MailUi.cardSize(task.postcardStyle)
        val height = arrange(max(WIDTH, cardWidth + 16), cardHeight + 4)
        mainPanel.setPosAndSize(8, bodyTop, width - 16, height)
        super.alignWidgets()
    }

    override fun missingPaper(): Component =
        if (task.postcardStyle.isEmpty()) Component.translatable("contactquests.slip.no_postcard")
        else Component.translatable("contactquests.slip.no_postcard_style", PostcardUtils.styleName(task.postcardStyle))

    override fun stockNote(player: Player): Note? = when {
        tooLong() -> Note(Component.translatable("contactquests.postcard.text_too_long"), MailUi.Tone.BAD)
        task.postcardText.isEmpty() -> Note(Component.translatable("contactquests.slip.free_text"), MailUi.Tone.MUTED)
        else -> null
    }

    private fun tooLong(): Boolean = text().let { it.length >= 1024 || MailUi.extraLines(task.postcardStyle, it) > 0 }

    override fun findValidSlot(player: Player): Int {
        val expected = PostcardUtils.normalizeStyleId(task.postcardStyle)
        if (task.postcardStyle.isNotEmpty() && expected == null) return -1
        return player.inventory.items.indexOfFirst {
            ChoiceRewardSavedData.isEditablePostcard(it) && (expected == null || PostcardUtils.styleOf(it) == expected)
        }
    }

    override fun scheduleAutoFiller() {
        PostcardAutoFiller.schedule(task)
    }

    override fun addSubmitTooltip(list: TooltipList, hasValidSlot: Boolean) {
        if (hasValidSlot) {
            list.add(Component.translatable("contactquest.gui.fill_postcard").withStyle(ChatFormatting.GRAY))
            if (tooLong()) list.add(Component.translatable("contactquests.postcard.text_too_long").withStyle(ChatFormatting.RED))
        } else {
            list.add(Component.translatable("contactquest.gui.missing_postcard").withStyle(ChatFormatting.RED))
            if (task.postcardStyle.isNotEmpty()) {
                list.add(Component.translatable("contactquest.gui.postcard_style", PostcardUtils.styleName(task.postcardStyle))
                    .withStyle(ChatFormatting.DARK_RED))
            }
        }
    }
}
