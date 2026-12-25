package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.client.ClientMailStatus
import com.creeperyang.contactquests.client.util.TooltipUtils
import com.creeperyang.contactquests.data.MailKind
import com.creeperyang.contactquests.data.MailRecord
import com.creeperyang.contactquests.data.MailState
import com.creeperyang.contactquests.network.RequestBinderMessage
import com.creeperyang.contactquests.network.RequestMailPage
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.icon.ItemIcon
import dev.ftb.mods.ftblibrary.ui.BaseScreen
import dev.ftb.mods.ftblibrary.ui.Button
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.ui.WidgetType
import dev.ftb.mods.ftblibrary.ui.input.MouseButton
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.client.gui.FTBQuestsTheme
import dev.ftb.mods.ftbquests.client.gui.quests.TabButton
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.world.item.Item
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

    private fun button(key: String, x: Int, y: Int, w: Int, enabled: () -> Boolean = { true }, action: () -> Unit): Button {
        val widget = MailButton(this, label(key), enabled, action)
        widget.setPosAndSize(x, y, w, 18)
        add(widget)
        return widget
    }

    override fun addWidgets() {
        setSize(WIDTH, 220)
        activeButton = tab("active", 10, false)
        recentButton = tab("recent", 158, true)
        button("previous", 10, 195, 45, ::hasPrevious) { request(recent, page - 1) }
        nextButton = button("next_page", 102, 195, 45, ::hasNext) { request(recent, page + 1) }
        binderButton = button("binder", 152, 195, 92, {
            current()?.records?.any { it.state == MailState.UNBOUND } == true
        }) { PacketDistributor.sendToServer(RequestBinderMessage) }
        button("back", 249, 195, 51) { onBack() }
        request(recent, page)
    }

    /** 分类标签，当前的一个保持高亮。 */
    private fun tab(key: String, x: Int, history: Boolean): Button {
        val widget = object : MailButton(this, label(key), { recent != history }, { request(history, 0) }) {
            override fun getWidgetType() = if (recent == history) WidgetType.MOUSE_OVER else super.getWidgetType()
        }
        widget.setPosAndSize(x, 21, 142, 18)
        add(widget)
        return widget
    }

    private fun hasPrevious() = page > 0
    private fun hasNext() = (page + 1) * RequestMailPage.PAGE_SIZE < (current()?.total ?: 0)

    /** 滚轮翻页，向下是下一页。 */
    override fun mouseScrolled(mouseX: Double, mouseY: Double, xDelta: Double, yDelta: Double): Boolean {
        val step = if (yDelta < 0) 1 else if (yDelta > 0) -1 else return false
        if (if (step > 0) !hasNext() else !hasPrevious()) return false
        request(recent, page + step)
        return true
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
        val font = MailUi.font
        MailUi.airmail(g, x + 3, y + 3, w - 6)
        MailUi.centered(g, label("title"), x + w / 2, y + 10, MailUi.Tone.PLAIN.color(theme))
        val tabX = x + if (recent) 158 else 10
        g.fill(tabX, y + 39, tabX + 142, y + 40, (if (recent) MailUi.Tone.GOOD else MailUi.Tone.INFO).color(theme))
        val pages = ((data?.total ?: 0) + RequestMailPage.PAGE_SIZE - 1) / RequestMailPage.PAGE_SIZE
        MailUi.centered(g, "${page + 1}/${pages.coerceAtLeast(1)}", x + 78, y + 200, MailUi.Tone.PLAIN.color(theme))
        if (data == null || data.records.isEmpty()) {
            drawEmpty(g, theme, x, y, when {
                data == null -> "loading"
                recent && !data.enabled -> "disabled"
                recent -> "empty_history"
                else -> "empty"
            })
            return
        }
        data.records.forEachIndexed { i, record -> drawRow(g, theme, x + 10, y + ROWS + i * ROW, record, data.now, i) }
    }

    private fun drawEmpty(g: GuiGraphics, theme: Theme, x: Int, y: Int, key: String) {
        if (key != "loading") Icon.getIcon("contact:item/postcard").draw(g, x + width / 2 - 16, y + 80, 32, 32)
        MailUi.centered(g, label(key), x + width / 2, y + 118, MailUi.Tone.PLAIN.color(theme))
        if (key.startsWith("empty")) MailUi.font.split(label("empty_hint"), width - 60).forEachIndexed { index, line ->
            MailUi.text(g, line, x + (width - MailUi.font.width(line)) / 2, y + 132 + index * 10, MailUi.Tone.MUTED.color(theme))
        }
    }

    private fun drawRow(g: GuiGraphics, theme: Theme, x: Int, y: Int, row: MailRecord, now: Long, index: Int) {
        val font = MailUi.font
        val color = tone(row).color(theme)
        val muted = MailUi.Tone.MUTED.color(theme)
        val hovered = isMouseOver(x, y, 290, ROW - 2)
        g.fill(x, y, x + 290, y + ROW - 2, when {
            MailUi.isDark(theme) -> if (hovered) 0x30FFFFFF else if (index % 2 == 0) 0x55232C39 else 0x55303F50
            else -> if (hovered) 0x38705030 else if (index % 2 == 0) 0x20705030 else 0x14705030
        })
        g.fill(x, y, x + 2, y + ROW - 2, color)
        MailUi.slot(g, icon(row), x + 6, y + 4)
        val stateText = MailUi.fit(state(row).string, 150)
        val timeText = MailUi.fit(timing(row, now)?.string.orEmpty(), 150)
        if (row.state == MailState.DELIVERED || row.state == MailState.CONFIRMED) {
            MailUi.postmark(g, x + 245 - maxOf(font.width(stateText), font.width(timeText)), y, 27, color and 0xFFFFFF or (0xB0 shl 24))
        }
        fun line(text: String, right: String, top: Int, leftColor: Int, rightColor: Int) {
            val start = x + 285 - font.width(right)
            MailUi.text(g, MailUi.fit(text, start - x - 38), x + 31, top, leftColor)
            MailUi.text(g, right, start, top, rightColor)
        }
        line(peer(row).string, stateText, y + 5, MailUi.Tone.PLAIN.color(theme), color)
        line(content(row).string, timeText, y + 15, muted, muted)
    }

    override fun addMouseOverText(list: TooltipList) {
        super.addMouseOverText(list)
        val data = current() ?: return
        val row = data.records.getOrNull((mouseY - y - ROWS).floorDiv(ROW)) ?: return
        if (!isMouseOver(x + 10, y + ROWS, 290, data.records.size * ROW)) return
        list.add(peer(row))
        list.add(content(row).copy().withStyle(ChatFormatting.GRAY))
        list.add(state(row).copy().withStyle(when (tone(row)) {
            MailUi.Tone.GOOD -> ChatFormatting.GREEN
            MailUi.Tone.INFO -> ChatFormatting.AQUA
            else -> ChatFormatting.GOLD
        }))
        timing(row, data.now)?.let { list.add(it.copy().withStyle(ChatFormatting.DARK_GRAY)) }
        val advice = Component.translatableWithFallback("contactquests.mail.advice.${row.state.name.lowercase()}", "")
        if (advice.string.isNotEmpty()) list.add(advice.withStyle(ChatFormatting.YELLOW))
        TooltipUtils.wrap(list)
    }

    private fun tone(row: MailRecord) = when (row.state) {
        MailState.DELIVERED, MailState.CONFIRMED -> MailUi.Tone.GOOD
        MailState.TRANSIT, MailState.CONFIRMING -> MailUi.Tone.INFO
        else -> MailUi.Tone.WARN
    }

    private fun peer(row: MailRecord): Component = label(if (row.kind == MailKind.REWARD) "from" else "to", row.peer)
    private fun state(row: MailRecord): Component = label("state." + row.state.name.lowercase())

    private fun content(row: MailRecord): Component {
        val name = if (row.item.isNotBlank()) Component.translatable(row.item) else label("kind." + row.kind.name.lowercase())
        return if (row.kind == MailKind.TASK) name.append(" ×${row.amount}") else name
    }

    private fun timing(row: MailRecord, now: Long): Component? {
        val left = ClientMailStatus.duration((row.ticks + 19L) / 20)
        return when {
            recent -> label("age", ClientMailStatus.roughly((now - row.time).coerceAtLeast(0) / 20))
            row.ticks <= 0 -> null
            row.state == MailState.TRANSIT -> label("eta", left)
            row.state == MailState.CONFIRMING -> label("confirm_in", left)
            else -> label("retry", left)
        }
    }

    /** 记录里只有物品名称，按名称找回图标；内容未知或已隐藏时按邮件种类显示。 */
    private fun icon(row: MailRecord): Icon = items[row.item]?.let { ItemIcon.getItemIcon(it) }
        ?: Icon.getIcon(if (row.kind == MailKind.NPC || row.kind == MailKind.CHOICE) "contact:item/postcard" else "contact:item/parcel")

    private companion object {
        const val WIDTH = 310
        const val ROWS = 45
        const val ROW = 29
        val items: Map<String, Item> by lazy {
            BuiltInRegistries.ITEM.filter { it != Items.AIR }.reversed().associateBy { it.descriptionId }
        }
    }
}
