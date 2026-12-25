package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.utils.PostcardUtils
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.SimpleTextButton
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.ui.input.MouseButton
import dev.ftb.mods.ftblibrary.ui.misc.AbstractButtonListScreen
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import kotlin.math.min

/** 按卡面缩略图选择明信片款式。 */
class PostcardStyleScreen(private val styleName: (String) -> Component, private val onSelected: (String) -> Unit) : AbstractButtonListScreen() {
    init {
        title = Component.translatable("contactquest.task.postcard.style")
        setHasSearchBox(true)
        setBorder(2, 2, 2)
        showBottomPanel(false)
        showCloseButton(true)
    }

    override fun onInit(): Boolean {
        setSize(min(220, MailUi.windowWidth - 10), MailUi.windowHeight * 3 / 4)
        return true
    }

    override fun addButtons(panel: Panel) = PostcardUtils.styleIds().forEach { panel.add(StyleButton(panel, it)) }

    override fun doCancel() = closeGui()
    override fun doAccept() = closeGui()

    private inner class StyleButton(panel: Panel, private val style: String) :
        SimpleTextButton(panel, styleName(style), PostcardStyleIcon(style)) {
        init {
            setHeight(34)
        }

        override fun onClicked(button: MouseButton) {
            playClickSound()
            onSelected(style)
            closeGui()
        }

        override fun draw(graphics: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
            drawBackground(graphics, theme, x, y, w, h)
            drawIcon(graphics, theme, x + 4, y + 3, 42, 28)
            MailUi.text(graphics, MailUi.fit(title.string, w - 58), x + 53, y + (h - 8) / 2, theme.getContentColor(widgetType).rgba())
        }
    }
}
