package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.quest.task.PostcardTask.PostcardPlaceholderSupport
import dev.ftb.mods.ftblibrary.ui.BaseScreen
import dev.ftb.mods.ftblibrary.ui.MultilineTextBox
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.PanelScrollBar
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.ui.input.Key
import dev.ftb.mods.ftblibrary.ui.input.MouseButton
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import dev.ftb.mods.ftbquests.client.gui.FTBQuestsTheme
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import kotlin.math.min

/** 编辑明信片正文：左边写，右边实时看到写在卡面上的样子。[finish] 收到新内容，取消时收到 null。 */
class PostcardTextScreen(private val initial: String, private val style: String, private val finish: (String?) -> Unit) : BaseScreen() {
    val textBox: MultilineTextBox by lazy { MultilineTextBox(editor).apply { text = initial; isFocused = true } }
    private lateinit var editor: Panel
    private lateinit var scrollBar: PanelScrollBar
    private val left: Int get() = (width - 24) / 2
    private val areaHeight: Int get() = height - 24 - 50

    override fun onInit(): Boolean {
        setSize(min(450, MailUi.windowWidth - 8), min(224, MailUi.windowHeight - 8))
        return true
    }

    override fun addWidgets() {
        if (!::editor.isInitialized) {
            editor = object : Panel(this) {
                override fun addWidgets() = add(textBox)
                override fun alignWidgets() = textBox.setPos(0, 0)
                /** 输入框的文字固定是浅色，垫一层深色，换成浅色主题也看得清。 */
                override fun drawBackground(graphics: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
                    graphics.fill(x, y, x + w, y + h, 0x60FFFFFF)
                    graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, 0xD0181C22.toInt())
                }

                /** 点在文字下方的空白处也开始输入。 */
                override fun mousePressed(button: MouseButton): Boolean {
                    if (super.mousePressed(button)) return true
                    if (!isMouseOver) return false
                    textBox.isFocused = true
                    return true
                }
            }
            editor.setOnlyRenderWidgetsInside(true)
            editor.setOnlyInteractWithWidgetsInside(true)
            scrollBar = PanelScrollBar(this, editor)
        }
        add(editor)
        add(scrollBar)
        PLACEHOLDERS.forEachIndexed { index, (token, key) ->
            val button = object : MailButton(this, Component.translatable(key), action = {
                textBox.insertText(token)
                textBox.isFocused = true
            }) {
                override fun addMouseOverText(list: TooltipList) {
                    list.add(Component.translatable("contactquests.gui.insert", token))
                }
            }
            val size = (left - 4) / 3
            button.setPosAndSize(8 + index * (size + 2), height - 47, size, 16)
            add(button)
        }
        val half = (width - 19) / 2
        add(MailButton(this, Component.translatable("gui.cancel")) { cancel() }.also { it.setPosAndSize(8, height - 25, half, 20) })
        add(MailButton(this, Component.translatable("gui.done")) { finish(textBox.text) }.also { it.setPosAndSize(width - 8 - half, height - 25, half, 20) })
    }

    override fun alignWidgets() {
        editor.setPosAndSize(8, 24, left, areaHeight)
        textBox.setWidth(left - 16)
        scrollBar.setPosAndSize(8 + left - 7, 25, 6, areaHeight - 2)
    }

    private fun cancel() {
        if (textBox.text == initial) finish(null)
        else openYesNo(Component.translatable("ftblibrary.unsaved_changes"), Component.empty()) { finish(null) }
    }

    override fun keyPressed(key: Key): Boolean {
        if (key.esc()) { cancel(); return true }
        return super.keyPressed(key)
    }

    override fun onClosedByKey(key: Key): Boolean {
        if (key.esc()) cancel()
        return false
    }

    override fun getTheme(): Theme = FTBQuestsTheme.INSTANCE

    override fun drawBackground(g: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
        super.drawBackground(g, theme, x, y, w, h)
        MailUi.airmail(g, x + 3, y + 3, w - 6)
        MailUi.centered(g, Component.translatable("contactquest.task.postcard.text"), x + w / 2, y + 11, MailUi.Tone.PLAIN.color(theme))
        val player = Minecraft.getInstance().player
        val data = ClientQuestFile.INSTANCE?.selfTeamData
        val text = if (player != null && data != null) PostcardPlaceholderSupport.replace(textBox.text, player, data) else textBox.text
        val previewX = x + left + 16
        val previewWidth = w - left - 24
        MailUi.postcard(g, style, text, previewX, y + 24, previewWidth, areaHeight)
        val extra = MailUi.extraLines(style, text)
        val note = if (extra > 0) Component.translatable("contactquests.gui.lines_over", extra)
        else Component.translatable("contactquests.gui.lines_left", -extra)
        val shown = MailUi.fit(note.string, previewWidth)
        MailUi.centered(g, shown, previewX + previewWidth / 2, y + h - 43, (if (extra > 0) MailUi.Tone.BAD else MailUi.Tone.MUTED).color(theme))
    }

    private companion object {
        val PLACEHOLDERS = listOf(
            "<player_name>" to "contactquests.gui.placeholder.player",
            "<team_name>" to "contactquests.gui.placeholder.team",
            "<team_size>" to "contactquests.gui.placeholder.size"
        )
    }
}
