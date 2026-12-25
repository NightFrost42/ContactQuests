package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.client.ClientMailStatus
import com.creeperyang.contactquests.client.util.TooltipUtils
import com.creeperyang.contactquests.data.ContactBook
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
import dev.ftb.mods.ftblibrary.ui.TextBox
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

/** 正在投递、历史记录和通讯录。 */
class MailLogScreen : BaseScreen() {
    private enum class View(val key: String, val title: String, val tone: MailUi.Tone) {
        ACTIVE("active", "title", MailUi.Tone.INFO), RECENT("recent", "title", MailUi.Tone.GOOD), CONTACTS("contacts", "contacts", MailUi.Tone.WARN)
    }

    private var view = last
    private var page = 0
    private var refresh = 0L
    private val book = ContactBookView()
    lateinit var recentButton: Button
    lateinit var activeButton: Button
    lateinit var contactsButton: Button
    lateinit var nextButton: Button
    lateinit var binderButton: Button

    private val recent get() = view == View.RECENT

    private fun request() {
        refresh = ClientMailStatus.clock + if (view == View.CONTACTS) 40 else 20
        PacketDistributor.sendToServer(RequestMailPage(recent, if (view == View.CONTACTS) RequestMailPage.CONTACTS else page))
    }

    private fun turn(number: Int) {
        page = number
        if (view != View.CONTACTS) request()
    }

    private fun show(target: View) {
        view = target
        last = target
        page = 0
        refreshWidgets()
    }

    private fun button(key: String, x: Int, y: Int, w: Int, enabled: () -> Boolean = { true }, action: () -> Unit): Button {
        val widget = MailButton(this, label(key), enabled, action)
        widget.setPosAndSize(x, y, w, 18)
        add(widget)
        return widget
    }

    override fun addWidgets() {
        setSize(WIDTH, 220)
        activeButton = tab(View.ACTIVE)
        recentButton = tab(View.RECENT)
        contactsButton = tab(View.CONTACTS)
        button("previous", 10, 195, 45, ::hasPrevious) { turn(page - 1) }
        nextButton = button("next_page", 102, 195, 45, ::hasNext) { turn(page + 1) }
        if (view == View.CONTACTS) add(SearchBox())
        else binderButton = button("binder", 152, 195, 92, {
            current()?.records?.any { it.state == MailState.UNBOUND } == true
        }) { PacketDistributor.sendToServer(RequestBinderMessage) }
        button("back", 249, 195, 51) { onBack() }
        request()
    }

    private inner class SearchBox : TextBox(this) {
        init {
            ghostText = Component.translatable("contactquests.contacts.search").string
            setPosAndSize(152, 195, 92, 18)
            setText(book.query, false)
        }

        /** 深色主题的输入框没有边线，补上才看得出这里可以输入。 */
        override fun drawTextBox(g: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
            super.drawTextBox(g, theme, x, y, w, h)
            if (MailUi.isDark(theme)) g.fill(x, y, x + w, y + h, 0x50000000)
            g.renderOutline(x, y, w, h, MailUi.Tone.MUTED.color(theme) and 0xFFFFFF or (0x80 shl 24))
        }


        override fun onTextChanged() {
            book.query = text
            page = 0
        }
    }

    /** 分类标签，当前的一个保持高亮。 */
    private fun tab(target: View): Button {
        val widget = object : MailButton(this, label(target.key), { view != target }, { show(target) }) {
            override fun getWidgetType() = if (view == target) WidgetType.MOUSE_OVER else super.getWidgetType()
        }
        widget.setPosAndSize(tabX(target), 21, TAB, 18)
        add(widget)
        return widget
    }

    private fun tabX(target: View) = 10 + target.ordinal * (TAB + 4)

    private fun total() = if (view == View.CONTACTS) book.contacts().size else current()?.total ?: 0
    private fun hasPrevious() = page > 0
    private fun hasNext() = (page + 1) * RequestMailPage.PAGE_SIZE < total()

    /** 滚轮翻页，向下是下一页。 */
    override fun mouseScrolled(mouseX: Double, mouseY: Double, xDelta: Double, yDelta: Double): Boolean {
        val step = if (yDelta < 0) 1 else if (yDelta > 0) -1 else return false
        if (if (step > 0) !hasNext() else !hasPrevious()) return false
        turn(page + step)
        return true
    }

    /** 点联系人那一行，打开他在等的任务。 */
    override fun mousePressed(button: MouseButton): Boolean {
        if (super.mousePressed(button)) return true
        val contact = hovered() ?: return false
        if (!button.isLeft || !book.open(contact, mouseX - x - 10)) return false
        playClickSound()
        return true
    }

    /** 鼠标停在第几行；没有停在任何一行时为 -1。 */
    private fun hoveredRow(): Int = if (isMouseOver(x + 10, y + ROWS, 290, RequestMailPage.PAGE_SIZE * ROW)) (mouseY - y - ROWS) / ROW else -1

    private fun hovered(): ContactBook.Contact? =
        if (view == View.CONTACTS && hoveredRow() >= 0) book.contacts().getOrNull(page * RequestMailPage.PAGE_SIZE + hoveredRow()) else null

    private fun current() = ClientMailStatus.page?.takeIf { it.recent == recent && it.page == page }
    override fun getTheme(): Theme = FTBQuestsTheme.INSTANCE
    override fun alignWidgets() {}
    override fun doesGuiPauseGame() = false

    override fun drawBackground(g: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
        super.drawBackground(g, theme, x, y, w, h)
        val now = ClientMailStatus.clock
        if (now >= refresh) {
            val response = ClientMailStatus.page
            if (view != View.CONTACTS && response != null && response.recent == recent && page > 0 && page * RequestMailPage.PAGE_SIZE >= response.total) page = 0
            request()
        }
        if (view == View.CONTACTS && page > 0 && page * RequestMailPage.PAGE_SIZE >= total()) page = 0
        val data = current()
        MailUi.airmail(g, x + 3, y + 3, w - 6)
        MailUi.centered(g, label(view.title), x + w / 2, y + 10, MailUi.Tone.PLAIN.color(theme))
        g.fill(x + tabX(view), y + 39, x + tabX(view) + TAB, y + 40, view.tone.color(theme))
        val pages = (total() + RequestMailPage.PAGE_SIZE - 1) / RequestMailPage.PAGE_SIZE
        MailUi.centered(g, "${page + 1}/${pages.coerceAtLeast(1)}", x + 78, y + 200, MailUi.Tone.PLAIN.color(theme))
        if (view == View.CONTACTS) return drawContacts(g, theme, x, y)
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

    private fun drawContacts(g: GuiGraphics, theme: Theme, x: Int, y: Int) {
        val rows = book.contacts().drop(page * RequestMailPage.PAGE_SIZE).take(RequestMailPage.PAGE_SIZE)
        if (rows.isEmpty()) return drawEmpty(g, theme, x, y, if (book.query.isBlank()) "empty_contacts" else "no_match")
        rows.forEachIndexed { i, contact -> book.draw(g, theme, contact, x + 10, y + ROWS + i * ROW, i % 2 == 1, hoveredRow() == i) }
    }

    private fun drawEmpty(g: GuiGraphics, theme: Theme, x: Int, y: Int, key: String) {
        if (key != "loading") Icon.getIcon("contact:item/postcard").draw(g, x + width / 2 - 16, y + 80, 32, 32)
        MailUi.centered(g, label(key), x + width / 2, y + 118, MailUi.Tone.PLAIN.color(theme))
        val hint = if (key == "empty_contacts") label("contacts_hint") else label("empty_hint")
        if (key.startsWith("empty")) MailUi.font.split(hint, width - 40).forEachIndexed { index, line ->
            MailUi.text(g, line, x + (width - MailUi.font.width(line)) / 2, y + 132 + index * 10, MailUi.Tone.MUTED.color(theme))
        }
    }

    private fun drawRow(g: GuiGraphics, theme: Theme, x: Int, y: Int, row: MailRecord, now: Long, index: Int) {
        val font = MailUi.font
        val color = tone(row).color(theme)
        val muted = MailUi.Tone.MUTED.color(theme)
        MailUi.row(g, theme, x, y, 290, ROW - 2, index % 2 == 1, isMouseOver(x, y, 290, ROW - 2), color)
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
        hovered()?.let {
            book.tooltip(it, mouseX - x - 10, list)
            TooltipUtils.wrap(list)
        }
        if (view == View.CONTACTS) return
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
        const val TAB = 94
        const val ROWS = 45
        const val ROW = 29

        /** 上次停在哪一页，下次打开还在那里。 */
        var last = View.ACTIVE
        val items: Map<String, Item> by lazy {
            BuiltInRegistries.ITEM.filter { it != Items.AIR }.reversed().associateBy { it.descriptionId }
        }
    }
}
