package com.creeperyang.contactquests.client.gui

import dev.ftb.mods.ftblibrary.config.ConfigCallback
import dev.ftb.mods.ftblibrary.config.StringConfig
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.icon.Icons
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.SimpleButton
import dev.ftb.mods.ftblibrary.ui.SimpleTextButton
import dev.ftb.mods.ftblibrary.ui.TextBox
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.ui.VerticalSpaceWidget
import dev.ftb.mods.ftblibrary.ui.Widget
import dev.ftb.mods.ftblibrary.ui.input.MouseButton
import dev.ftb.mods.ftblibrary.ui.misc.AbstractButtonListScreen
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import kotlin.math.min

/** 从已经用过的名字里选一个。在搜索框里输入没有用过的名字，也可以直接使用。 */
abstract class NamePickerScreen(
    val config: StringConfig,
    val callback: ConfigCallback,
    titleKey: String,
    private val createKey: String,
    private val icon: Icon
) : AbstractButtonListScreen() {
    /** 一个名字和右侧的附注。 */
    protected class Entry(val name: String, val note: Component? = null)

    private var isCreating = false
    private var newName = ""

    init {
        title = Component.translatable(titleKey)
        setHasSearchBox(true)
        setBorder(2, 2, 2)
    }

    protected abstract fun entries(): List<Entry>

    protected open fun select(name: String) {
        config.setCurrentValue(name)
        callback.save(true)
    }

    override fun onInit(): Boolean {
        setSize(min(240, MailUi.windowWidth - 10), MailUi.windowHeight * 3 / 4)
        return true
    }

    override fun doCancel() {
        callback.save(false)
    }

    override fun doAccept() {
        callback.save(true)
    }

    private fun searchText() = topPanel.widgets.filterIsInstance<TextBox>().firstOrNull()?.text?.trim().orEmpty()

    /** 用输入内容新建的那一行不受筛选影响。 */
    override fun getFilterText(widget: Widget): String =
        if (widget is UseTypedButton) searchText().lowercase() else super.getFilterText(widget)

    override fun addButtons(panel: Panel) {
        if (isCreating) {
            panel.add(CreationRowPanel(panel))
        } else {
            panel.add(object : SimpleTextButton(panel, Component.translatable(createKey), Icons.ADD) {
                override fun onClicked(btn: MouseButton) {
                    playClickSound()
                    startCreating()
                }
            })
        }
        val entries = entries()
        val typed = if (isCreating) "" else searchText()
        if (typed.isNotEmpty() && entries.none { it.name == typed }) panel.add(UseTypedButton(panel, typed))
        panel.add(VerticalSpaceWidget(panel, 2))
        entries.forEach { panel.add(NameButton(panel, it)) }
    }

    private fun startCreating() {
        isCreating = true
        newName = ""
        setHasSearchBox(false)
        refreshWidgets()
    }

    private fun cancelCreating() {
        isCreating = false
        newName = ""
        setHasSearchBox(true)
        refreshWidgets()
    }

    private fun confirmCreating() {
        if (newName.isNotBlank()) select(newName.trim())
    }

    private inner class UseTypedButton(panel: Panel, private val name: String) :
        SimpleTextButton(panel, Component.translatable("contactquests.gui.use_name", name), Icons.ACCEPT) {
        override fun onClicked(button: MouseButton) {
            playClickSound()
            select(name)
        }
    }

    private inner class NameButton(panel: Panel, private val entry: Entry) :
        SimpleTextButton(panel, Component.literal(entry.name), icon) {
        override fun onClicked(button: MouseButton) {
            playClickSound()
            select(entry.name)
        }

        override fun draw(graphics: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
            super.draw(graphics, theme, x, y, w, h)
            val note = MailUi.fit(entry.note?.string.orEmpty(), w - 34 - theme.getStringWidth(title))
            MailUi.text(graphics, note, x + w - 6 - MailUi.font.width(note), y + (h - 8) / 2, MailUi.Tone.MUTED.color(theme))
        }
    }

    private inner class CreationRowPanel(parent: Panel) : Panel(parent) {
        private val textBox: TextBox
        private val acceptBtn: SimpleButton
        private val cancelBtn: SimpleButton

        init {
            height = 20

            textBox = object : TextBox(this) {
                override fun onTextChanged() {
                    newName = this.text
                }

                override fun onEnterPressed() {
                    confirmCreating()
                }
            }
            textBox.text = newName
            textBox.isFocused = true

            acceptBtn = object : SimpleButton(this, Component.translatable("gui.accept"), Icons.ACCEPT, { _, _ ->
                playClickSound()
                confirmCreating()
            }) {}

            cancelBtn = object : SimpleButton(this, Component.translatable("gui.cancel"), Icons.CANCEL, { _, _ ->
                playClickSound()
                cancelCreating()
            }) {}
        }

        override fun setWidth(newWidth: Int) {
            if (width != newWidth) {
                super.setWidth(newWidth)
                alignWidgets()
            }
        }

        override fun addWidgets() {
            add(textBox)
            add(acceptBtn)
            add(cancelBtn)
        }

        override fun alignWidgets() {
            val btnSize = height
            if (width > 0) {
                cancelBtn.setPosAndSize(width - btnSize, 0, btnSize, btnSize)
                acceptBtn.setPosAndSize(width - btnSize * 2 - 2, 0, btnSize, btnSize)
                textBox.setPosAndSize(0, (height - 12) / 2, width - btnSize * 2 - 6, 12)
            }
        }

        override fun getTitle(): Component {
            return Component.literal("creation_row")
        }
    }
}
