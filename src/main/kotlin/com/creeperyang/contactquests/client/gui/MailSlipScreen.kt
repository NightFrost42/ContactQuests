package com.creeperyang.contactquests.client.gui

import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.ui.BaseScreen
import dev.ftb.mods.ftblibrary.ui.Button
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import dev.ftb.mods.ftbquests.client.gui.FTBQuestsTheme
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.entity.player.Player
import kotlin.math.min

/** 寄件单样式的界面：信封边、写着收件人的纸面标签、邮票，按钮上方直接写明现在的情况。 */
abstract class MailSlipScreen : BaseScreen() {
    protected class Note(val text: Component, val tone: MailUi.Tone)
    private class FullText(val x: Int, val y: Int, val w: Int, val h: Int, val text: Component)

    private val shortened = mutableListOf<FullText>()
    private var noteLines = 2

    abstract val recipient: String
    protected abstract fun contentLine(): Component
    protected abstract fun stampIcon(): Icon
    /** 按钮上方的说明，最要紧的放在前面；窗口矮时只显示第一行。 */
    protected abstract fun notes(player: Player): List<Note>
    /** 标签与内容之间的高度，进度条一类画在这里。 */
    protected open fun detailHeight(): Int = 0
    protected open fun drawDetail(g: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int) {}
    protected open fun postmarked(): Boolean = false

    protected val bodyTop: Int get() = HEADER + detailHeight()

    /** 按窗口高度决定内容能占多高，并设好整个界面的大小。 */
    protected fun arrange(slipWidth: Int, wantedHeight: Int): Int {
        val free = MailUi.windowHeight - 4 - bodyTop - BUTTONS
        val wantedLines = Minecraft.getInstance().player?.let { noteLines(it, slipWidth) }?.size ?: 1
        noteLines = if (wantedLines > 1 && wantedHeight + 2 * LINE <= free) 2 else 1
        val body = min(wantedHeight, free - noteLines * LINE)
        setSize(min(slipWidth, MailUi.windowWidth - 4), bodyTop + body + noteLines * LINE + BUTTONS)
        return body
    }

    private fun noteLines(player: Player, w: Int): List<Pair<FormattedCharSequence, MailUi.Tone>> =
        notes(player).flatMap { note -> MailUi.font.split(note.text, w - 16).map { it to note.tone } }

    /** 在底部并排放按钮，按给定比例分配宽度。 */
    protected fun placeButtons(vararg row: Pair<Button, Int>) {
        val total = row.sumOf { it.second }
        val space = width - 16 - (row.size - 1) * 3
        var left = 8
        row.forEachIndexed { index, (button, share) ->
            val size = if (index == row.lastIndex) width - 8 - left else space * share / total
            button.setPosAndSize(left, height - 24, size, 20)
            left += size + 3
        }
    }

    /** 画一行字；放不下时用省略号，悬停可看全文。 */
    protected fun line(g: GuiGraphics, text: Component, x: Int, y: Int, w: Int, color: Int) {
        val shown = MailUi.fit(text.string, w)
        if (shown != text.string) shortened.add(FullText(x, y - 1, w, LINE, text))
        MailUi.text(g, shown, x, y, color)
    }

    override fun drawBackground(g: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
        super.drawBackground(g, theme, x, y, w, h)
        shortened.clear()
        MailUi.airmail(g, x + 3, y + 3, w - 6)
        MailUi.paper(g, x + 8, y + 9, w - 16, 23)
        val room = w - 16 - 5 - 42
        line(g, Component.translatable("contactquests.mail.to", recipient), x + 13, y + 12, room, MailUi.INK)
        line(g, contentLine(), x + 13, y + 22, room, MailUi.INK_SOFT)
        MailUi.stamp(g, stampIcon(), x + w - 32, y + 10)
        // 寄出前是信封上淡淡的底纹，完成后盖上清楚的绿色邮戳。
        MailUi.postmark(g, x + w - 50, y + 10, 21, if (postmarked()) 0xE02E7D4F.toInt() else 0x604A3A22)
        drawDetail(g, theme, x + 8, y + HEADER, w - 16)
        val player = Minecraft.getInstance().player ?: return
        val lines = noteLines(player, w).take(noteLines)
        var top = y + h - BUTTONS - noteLines * LINE + (noteLines - lines.size) * LINE / 2 + 2
        for ((text, tone) in lines) {
            MailUi.text(g, text, x + (w - MailUi.font.width(text)) / 2, top, tone.color(theme))
            top += LINE
        }
    }

    override fun addMouseOverText(list: TooltipList) {
        super.addMouseOverText(list)
        shortened.firstOrNull { isMouseOver(it.x, it.y, it.w, it.h) }?.let { list.add(it.text) }
    }

    override fun getTheme(): Theme = FTBQuestsTheme.INSTANCE
    override fun doesGuiPauseGame(): Boolean = ClientQuestFile.exists() && ClientQuestFile.INSTANCE.isPauseGame

    companion object {
        const val WIDTH = 246
        private const val HEADER = 35
        private const val BUTTONS = 29
        const val LINE = 10
    }
}
