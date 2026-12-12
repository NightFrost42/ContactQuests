package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.client.ClientMailStatus
import com.creeperyang.contactquests.data.MailKind
import com.creeperyang.contactquests.data.MailRecord
import com.creeperyang.contactquests.data.MailState
import com.creeperyang.contactquests.network.RequestBinderMessage
import com.creeperyang.contactquests.network.RequestMailPage
import dev.ftb.mods.ftblibrary.icon.Color4I
import dev.ftb.mods.ftblibrary.icon.ItemIcon
import dev.ftb.mods.ftblibrary.ui.*
import dev.ftb.mods.ftblibrary.ui.input.MouseButton
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.client.gui.FTBQuestsTheme
import dev.ftb.mods.ftbquests.client.gui.quests.TabButton
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.world.item.Items
import net.neoforged.neoforge.network.PacketDistributor

private fun label(key: String, vararg args: Any) = Component.translatable("contactquests.mail.$key", *args)

class MailLogButton(panel: Panel) : TabButton(panel, label("title"), ItemIcon.getItemIcon(Items.WRITABLE_BOOK)) {
    override fun onClicked(button: MouseButton) {
        playClickSound()
        MailLogScreen().openGui()
    }

    override fun addMouseOverText(list: TooltipList) {
        list.add(title)
        list.add(label("hint"))
    }
}

class MailLogScreen : BaseScreen() {
    private var recent = false
    private var page = 0
    private var refresh = 0L
    lateinit var recentButton: Button
    lateinit var activeButton: Button
    lateinit var nextButton: Button
    lateinit var binderButton: Button

    private fun request(history: Boolean, number: Int) {
        recent = history
        page = number
        refresh = ClientMailStatus.clock + 20
        PacketDistributor.sendToServer(RequestMailPage(history, number))
    }

    private fun button(key: String, x: Int, y: Int, w: Int, enabled: () -> Boolean = { true },
                       action: () -> Unit): Button {
        val widget = object : SimpleTextButton(this, label(key), Color4I.empty()) {
            override fun renderTitleInCenter() = true
            override fun getWidgetType() = if (enabled()) WidgetType.NORMAL else WidgetType.DISABLED
            override fun onClicked(button: MouseButton?) {
                if (!enabled()) return
                playClickSound()
                action()
            }
        }
        widget.setPosAndSize(x, y, w, 18)
        add(widget)
        return widget
    }

    override fun addWidgets() {
        setSize(310, 220)
        activeButton = button("active", 10, 22, 142, { recent }) { request(false, 0) }
        recentButton = button("recent", 158, 22, 142, { !recent }) { request(true, 0) }
        button("previous", 10, 194, 45, { page > 0 }) { request(recent, page - 1) }
        nextButton = button("next_page", 102, 194, 45, {
            (page + 1) * RequestMailPage.PAGE_SIZE < (current()?.total ?: 0)
        }) { request(recent, page + 1) }
        binderButton = button("binder", 152, 194, 92, {
            current()?.records?.any { it.state == MailState.UNBOUND } == true
        }) { PacketDistributor.sendToServer(RequestBinderMessage) }
        button("back", 249, 194, 51) { onBack() }
        request(recent, page)
    }

    private fun current() = ClientMailStatus.page?.takeIf { it.recent == recent && it.page == page }
    override fun getTheme(): Theme = FTBQuestsTheme.INSTANCE
    override fun alignWidgets() {}
    override fun doesGuiPauseGame() = false

    override fun drawBackground(g: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
        super.drawBackground(g, theme, x, y, w, h)
        val now = ClientMailStatus.clock
        if (now >= refresh) {
            val response = ClientMailStatus.page
            if (response != null && response.recent == recent && page > 0 && page * RequestMailPage.PAGE_SIZE >= response.total) page = 0
            request(recent, page)
        }
        val data = current()
        val font = Minecraft.getInstance().font
        g.drawCenteredString(font, label("title"), x + w / 2, y + 8, 0xFFE2AA)
        // Show the selected tab even when the theme dims a disabled button.
        val tabX = x + if (recent) 158 else 10
        g.fill(tabX, y + 40, tabX + 142, y + 41, if (recent) 0xFF94E5AA.toInt() else 0xFF90D7FF.toInt())
        val pages = ((data?.total ?: 0) + RequestMailPage.PAGE_SIZE - 1) / RequestMailPage.PAGE_SIZE
        g.drawCenteredString(font, "${page + 1}/${pages.coerceAtLeast(1)}", x + 78, y + 199, 0xFFFFFF)
        if (data == null || data.records.isEmpty()) {
            val key = when {
                data == null -> "loading"
                recent && !data.enabled -> "disabled"
                recent -> "empty_history"
                else -> "empty"
            }
            g.drawCenteredString(font, label(key), x + w / 2, y + 109, 0xC5CFD9)
            return
        }
        data.records.forEachIndexed { i, record ->
            drawRow(g, x + 10, y + 44 + i * 29, record, data.now, i)
        }
    }

    private fun drawRow(g: GuiGraphics, x: Int, y: Int, row: MailRecord, now: Long, index: Int) {
        val font = Minecraft.getInstance().font
        val incoming = row.kind == MailKind.REWARD
        val color = when (row.state) {
            MailState.DELIVERED, MailState.CONFIRMED -> 0x94E5AA
            MailState.TRANSIT, MailState.CONFIRMING -> 0x90D7FF
            else -> 0xFFCB7B
        }
        g.fill(x, y, x + 290, y + 27, if (index % 2 == 0) 0x55232C39 else 0x55303F50)
        g.fill(x, y, x + 2, y + 27, color or (0xFF shl 24))
        val title = (if (incoming) "← " else "→ ") + row.peer
        val state = label("state." + row.state.name.lowercase()).string
        val detail = if (row.item.isNotBlank()) Component.translatable(row.item).string else label("kind." + row.kind.name.lowercase()).string
        val info = if (row.kind == MailKind.TASK) "$detail ×${row.amount}" else detail
        val timing = when {
            recent -> label("age", ClientMailStatus.duration((now - row.time).coerceAtLeast(0) / 20)).string
            row.ticks <= 0 -> ""
            row.state == MailState.TRANSIT || row.state == MailState.CONFIRMING -> label("eta", ClientMailStatus.duration((row.ticks + 19L) / 20)).string
            else -> label("retry", ClientMailStatus.duration((row.ticks + 19L) / 20)).string
        }
        fun line(text: String, right: String, top: Int, tint: Int) {
            val start = x + 284 - font.width(right)
            g.drawString(font, font.plainSubstrByWidth(text, (start - x - 14).coerceAtLeast(0)), x + 7, top, tint)
            g.drawString(font, right, start, top, if (top == y + 4) color else 0xB8C6D8)
        }
        line(title, state, y + 4, 0xFFFFFF)
        line(info, timing, y + 15, 0xB8C6D8)
    }
}
