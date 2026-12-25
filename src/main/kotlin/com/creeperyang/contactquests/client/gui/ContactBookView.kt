package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.client.ClientMailStatus
import com.creeperyang.contactquests.data.ContactBook.Contact
import com.creeperyang.contactquests.data.ContactBook.Want
import com.creeperyang.contactquests.data.MailState
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import dev.ftb.mods.ftbquests.quest.Quest
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/** 邮件记录里的通讯录：每行一位联系人，左边是印着名字首字的邮票，右边是他在等的东西。 */
internal class ContactBookView {
    /** 行内的一个物品格。[text] 只用在“还有几样”那一格。 */
    private class Slot(val icon: Icon?, val amount: Long, val quest: Quest, val lines: List<Component>, val text: String = "")

    var query = ""
        set(value) {
            field = value
            due = 0
        }
    private var due = 0L
    private var shown = emptyList<Contact>()

    /** 符合搜索的联系人。任务、进度和在途数量随时会变，每半秒重新整理一次。 */
    fun contacts(): List<Contact> {
        val now = ClientMailStatus.clock
        if (now >= due || now < due - REFRESH) {
            due = now + REFRESH
            val words = query.trim()
            shown = ClientMailStatus.contacts().filter { contact ->
                words.isEmpty() || contact.name.contains(words, true) || contact.wants.any { it.task.contentName(1).string.contains(words, true) }
            }
        }
        return shown
    }

    fun draw(g: GuiGraphics, theme: Theme, contact: Contact, x: Int, y: Int, odd: Boolean, hovered: Boolean) {
        val tone = when {
            contact.missing > 0 || stuck(contact) -> MailUi.Tone.WARN
            contact.onTheWay > 0 -> MailUi.Tone.INFO
            contact.chatty -> MailUi.Tone.GOOD
            else -> MailUi.Tone.MUTED
        }
        MailUi.row(g, theme, x, y, WIDTH, HEIGHT, odd, hovered && target(contact, -1) != null, tone.color(theme))
        MailUi.monogram(g, contact.name, x + 6, y + 4)
        val slots = slots(contact)
        slots.forEachIndexed { index, slot ->
            val left = x + slotX(index, slots.size)
            MailUi.slot(g, slot.icon ?: Icon.empty(), left, y + 4)
            if (slot.icon == null) MailUi.centered(g, slot.text, left + 10, y + 10, 0xFFFFFFFF.toInt())
            else if (slot.amount > 1) MailUi.amount(g, slot.amount, left, y + 4)
        }
        val room = WIDTH - 31 - 5 - slots.size * SLOT
        MailUi.text(g, MailUi.fit(contact.name, room), x + 31, y + 5, MailUi.Tone.PLAIN.color(theme))
        MailUi.text(g, MailUi.fit(summary(contact), room), x + 31, y + 15, (if (tone == MailUi.Tone.WARN) tone else MailUi.Tone.MUTED).color(theme))
    }

    /** 名字下面的一行：先说他在等什么，再说在途和最近的来往。 */
    private fun summary(contact: Contact): String {
        val parts = mutableListOf<Component>()
        val waiting = contact.wants.filter { it.remaining > 0 }
        when {
            contact.missing > 1 -> parts.add(label("wants_many", contact.missing))
            waiting.isNotEmpty() -> parts.add(label("wants", waiting[0].let { it.task.contentName(it.remaining) }))
            contact.choices.isNotEmpty() -> parts.add(label("wants_card"))
        }
        if (contact.onTheWay > 0) parts.add(if (stuck(contact)) state(contact) else label("on_the_way_short", contact.onTheWay))
        if (parts.isEmpty() && contact.chatty) parts.add(label("chat"))
        last(contact)?.let(parts::add)
        if (parts.isEmpty()) parts.add(label("nothing"))
        return parts.joinToString(" · ") { it.string }
    }

    private fun last(contact: Contact): MutableComponent? = contact.mail?.time?.takeIf { it > 0 }
        ?.let { label("last", ClientMailStatus.roughly((ClientMailStatus.clock - it).coerceAtLeast(0) / 20)) }

    private fun stuck(contact: Contact) = when (contact.mail?.state) {
        null, MailState.TRANSIT, MailState.DELIVERED -> false
        else -> true
    }

    private fun state(contact: Contact) = Component.translatable("contactquests.mail.state.${contact.mail?.state?.name?.lowercase()}")

    private fun slots(contact: Contact): List<Slot> {
        val waiting = contact.wants.filter { it.remaining > 0 }
        val slots = waiting.map { Slot(it.task.icon, it.remaining, it.task.quest, describe(it)) } +
            contact.choices.map { Slot(Icon.getIcon("contact:item/postcard"), 1, it.quest, listOf(label("wants_card").withStyle(ChatFormatting.GOLD), quest(it.quest))) }
        if (slots.size <= MAX_SLOTS) return slots
        val rest = slots.drop(MAX_SLOTS - 1)
        return slots.take(MAX_SLOTS - 1) + Slot(null, 0, rest[0].quest, rest.take(TOOLTIP_ROWS).flatMap { it.lines }, "+${rest.size}")
    }

    private fun slotX(index: Int, count: Int) = WIDTH - 3 - (count - index) * SLOT

    private fun slotAt(contact: Contact, mouseX: Int): Slot? {
        val slots = slots(contact)
        return slots.withIndex().firstOrNull { (index, _) -> mouseX in slotX(index, slots.size) until slotX(index, slots.size) + SLOT }?.value
    }

    /** 点这一行（[mouseX] 相对行首）会打开的任务；点在某个物品上就打开那一样的任务。 */
    fun target(contact: Contact, mouseX: Int): Quest? =
        slotAt(contact, mouseX)?.quest ?: contact.wants.firstOrNull()?.task?.quest ?: contact.choices.firstOrNull()?.quest

    fun open(contact: Contact, mouseX: Int): Boolean {
        ClientQuestFile.openBookToQuestObject((target(contact, mouseX) ?: return false).id)
        return true
    }

    fun tooltip(contact: Contact, mouseX: Int, list: TooltipList) {
        list.add(Component.literal(contact.name))
        val slot = slotAt(contact, mouseX)
        if (slot != null) slot.lines.forEach(list::add)
        else {
            last(contact)?.let { list.add(it.withStyle(ChatFormatting.DARK_GRAY)) }
            val rows = contact.wants.map(::describe) + contact.choices.map { listOf(label("wants_card").withStyle(ChatFormatting.GOLD), quest(it.quest)) }
            rows.take(TOOLTIP_ROWS).flatten().forEach(list::add)
            if (rows.size > TOOLTIP_ROWS) list.add(label("more", rows.size - TOOLTIP_ROWS).withStyle(ChatFormatting.GRAY))
            if (contact.onTheWay > 0) {
                list.add(label("on_the_way", contact.onTheWay).withStyle(ChatFormatting.AQUA))
                if (stuck(contact)) {
                    list.add(state(contact).withStyle(ChatFormatting.GOLD))
                    val advice = Component.translatableWithFallback("contactquests.mail.advice.${contact.mail?.state?.name?.lowercase()}", "")
                    if (advice.string.isNotEmpty()) list.add(advice.withStyle(ChatFormatting.YELLOW))
                }
            }
            if (contact.chatty) list.add(label("chat_hint").withStyle(ChatFormatting.GREEN))
        }
        if (target(contact, mouseX) != null) list.add(label("open").withStyle(ChatFormatting.YELLOW))
    }

    /** 要寄的东西，以及它属于哪个任务、寄到哪一步了。 */
    private fun describe(want: Want): List<Component> {
        val name = if (want.remaining > 0) label("wants", want.task.contentName(want.remaining)).withStyle(ChatFormatting.GOLD)
        else label("enough", want.task.contentName(1)).withStyle(ChatFormatting.AQUA)
        val progress = want.task.takeIf { it.count > 1 }
            ?.let { ClientMailStatus.summary(it, ClientQuestFile.INSTANCE.selfTeamData).copy().withStyle(ChatFormatting.GRAY) }
        return listOfNotNull(name, quest(want.task.quest), progress)
    }

    private fun quest(quest: Quest): Component = label("quest", quest.title).withStyle(ChatFormatting.GRAY)

    private fun label(key: String, vararg args: Any): MutableComponent = Component.translatable("contactquests.contacts.$key", *args)

    companion object {
        const val WIDTH = 290
        const val HEIGHT = 27
        private const val SLOT = 21
        private const val MAX_SLOTS = 5
        private const val TOOLTIP_ROWS = 5
        private const val REFRESH = 10L
    }
}
