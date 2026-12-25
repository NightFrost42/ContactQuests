package com.creeperyang.contactquests.client.util

import com.creeperyang.contactquests.client.ClientMailStatus
import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.config.ContactClientConfig
import com.creeperyang.contactquests.data.ChoiceRewardSavedData
import com.creeperyang.contactquests.data.TaskMailAllocator
import com.creeperyang.contactquests.order.OrderMarks
import com.creeperyang.contactquests.quest.task.ContactTask
import com.creeperyang.contactquests.quest.task.ParcelTask
import com.flechazo.contact.client.gui.screen.PostboxScreen
import com.flechazo.contact.common.item.LetterItem
import com.flechazo.contact.common.item.ParcelItem
import com.flechazo.contact.common.screenhandler.PostboxScreenHandler
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.resources.sounds.SimpleSoundInstance
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.sounds.SoundEvents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemContainerContents
import net.neoforged.api.distmarker.Dist
import net.neoforged.api.distmarker.OnlyIn
import net.neoforged.bus.api.SubscribeEvent
import net.neoforged.neoforge.client.event.ClientTickEvent
import net.neoforged.neoforge.client.event.ScreenEvent
import java.util.stream.Collectors

/**
 * 玩家从任务书打包信件后，在 Contact 的邮筒里填好收件人，不必再复制粘贴。
 * 只看邮筒里实际放着的那一封，所以同时带着几封寄给不同人的信也不会填错。
 */
@OnlyIn(Dist.CLIENT)
object RecipientFiller {
    private const val PARTLY = 1
    private const val FITS = 2
    private const val EXACT = 3
    private const val MAX_REMEMBERED = 64
    private const val MAX_OPTIONS = 6

    private const val READY: Byte = 1
    private const val SENT: Byte = 2

    /** 玩家打包过的一封信：寄给谁，以及某封信有多像它（0 表示不是）。 */
    private class Packed(val recipient: String, val fit: (ItemStack) -> Int)

    /** 从旧到新。键是任务 ID 或领奖明信片的凭证，同一个任务只记一次。 */
    private val packed = LinkedHashMap<Any, Packed>()

    private var screen: PostboxScreen? = null
    private var mail = ItemStack.EMPTY
    private var sent = false

    /** 我们填进去的名字。换成一封不认识的信时要清掉，以免寄错人。 */
    private var filled: String? = null

    /** 上一封信的收件人，下一封放进来时可以替换。 */
    private var previous: String? = null

    /** 这封信可能寄给的人，最可能的在前。 */
    var options: List<String> = emptyList()
        private set

    fun remember(task: ContactTask) = remember(task.id, Packed(task.targetAddressee) { fit(task, it) })

    fun remember(recipient: String, card: ItemStack) {
        val token = ChoiceRewardSavedData.cardToken(card) ?: return
        remember(token, Packed(recipient) { if (ChoiceRewardSavedData.cardToken(it) == token) EXACT else 0 })
    }

    private fun remember(key: Any, entry: Packed) {
        if (entry.recipient.isBlank()) return
        packed.remove(key)
        packed[key] = entry
        if (packed.size > MAX_REMEMBERED) packed.remove(packed.keys.first())
    }

    fun clear() {
        packed.clear()
        leave()
    }

    private fun leave() {
        screen = null
        mail = ItemStack.EMPTY
        sent = false
        filled = null
        previous = null
        options = emptyList()
    }

    @SubscribeEvent
    fun onClientTick(@Suppress("UNUSED_PARAMETER") event: ClientTickEvent.Post) =
        ContactCompat.call(ContactCompat.Feature.AUTO_FILL, Unit) { tick() }

    private fun tick() {
        val open = Minecraft.getInstance().screen as? PostboxScreen
        if (open !== screen) {
            leave()
            screen = open
        }
        if (open == null) return
        if (!ContactClientConfig.fillRecipient.get()) {
            mail = ItemStack.EMPTY
            options = emptyList()
            return
        }
        val menu = open.menu
        if (menu.status == SENT && !sent) delivered(menu.playerName)
        sent = menu.status == SENT
        val current = menu.parcel.getItem(0)
        if (menu.status != READY || current.isEmpty) {
            mail = ItemStack.EMPTY
            options = emptyList()
        } else if (!ItemStack.matches(mail, current)) {
            mail = current.copy()
            placed(open, menu)
        }
    }

    /** 寄给同一个人的记录排到最后：内容相同、寄给不同人的下一封会轮到另一个人。 */
    private fun delivered(recipient: String) {
        previous = recipient
        packed.entries.filter { it.value.recipient == recipient }.forEach { (key, entry) ->
            packed.remove(key)
            // 领奖明信片寄出后就用完了。
            if (key is Long) packed.putFirst(key, entry)
        }
    }

    private fun <K, V> LinkedHashMap<K, V>.putFirst(key: K, value: V) {
        val rest = toList()
        clear()
        put(key, value)
        putAll(rest)
    }

    private fun placed(screen: PostboxScreen, menu: PostboxScreenHandler) {
        val remembered = packed.values.reversed().map { it.recipient to it.fit(mail) }
            .filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
        options = (remembered + openTasks(mail)).distinct().take(MAX_OPTIONS)
        val current = menu.playerName
        val name = remembered.firstOrNull()
        val box = nameBox(screen)
        when {
            name == null -> if (box != null && current.isNotEmpty() && current == filled) box.value = ""
            current.isNotEmpty() && current != filled && current != previous -> return
            box == null -> offerCopy(name)
            else -> {
                filled = name
                box.value = name
            }
        }
    }

    /** 没有从任务书打包过，但内容正好合用的任务。只列出名字，不替玩家填。 */
    private fun openTasks(mail: ItemStack): List<String> {
        val file = ClientQuestFile.INSTANCE ?: return emptyList()
        val data = file.selfTeamData ?: return emptyList()
        return file.allChapters.asSequence().flatMap { it.quests }.filter { it.isVisible(data) }
            .flatMap { it.tasks }.filterIsInstance<ContactTask>().filter { it.targetAddressee.isNotBlank() }
            .map { it.targetAddressee to fit(it, mail) }.filter { it.second >= FITS }
            .sortedByDescending { it.second }.map { it.first }.toList()
    }

    private fun fit(task: ContactTask, mail: ItemStack): Int {
        val player = Minecraft.getInstance().player ?: return 0
        val data = ClientQuestFile.INSTANCE?.selfTeamData ?: return 0
        if (ChoiceRewardSavedData.hasChoiceMarker(mail) || !data.canStartTasks(task.quest) || data.isCompleted(task) || OrderMarks.closed(task.quest)) return 0
        val needed = ClientMailStatus.remaining(task, data)
        if (needed <= 0) return 0
        val parts = if (task is ParcelTask) contents(mail) else listOf(mail)
        val (fitting, others) = parts.partition { TaskMailAllocator.matches(task, player, data, it) }
        if (fitting.isEmpty()) return 0
        val amount = fitting.sumOf { TaskMailAllocator.progressStack(task, it).count.toLong() }
        return if (others.isNotEmpty()) PARTLY else if (amount == needed) EXACT else FITS
    }

    private fun contents(mail: ItemStack): List<ItemStack> =
        if (mail.item !is ParcelItem && mail.item !is LetterItem) emptyList()
        else mail.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
            .stream().filter { !it.isEmpty }.collect(Collectors.toList())

    private fun nameBox(screen: PostboxScreen): EditBox? = screen.children().filterIsInstance<EditBox>().firstOrNull()

    /** 找不到输入框时，让玩家点一下复制，而不是擅自改动剪贴板。 */
    private fun offerCopy(name: String) {
        if (filled == name) return
        filled = name
        Minecraft.getInstance().player?.sendSystemMessage(
            Component.translatable("contactquests.autofill.recipient", name).append(" ").append(
                Component.translatable("contactquests.autofill.copy_recipient").withStyle { style ->
                    style.withColor(ChatFormatting.AQUA).withUnderlined(true)
                        .withClickEvent(ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, name))
                        .withHoverEvent(HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(name)))
                }
            )
        )
    }

    // region 邮筒上方的名字标签

    /** 一张可以点击的名字标签；名字太长时 [text] 是截短后的文字。 */
    class NameTag(val name: String, val text: String, val x: Int, val y: Int, val width: Int) {
        fun contains(mouseX: Double, mouseY: Double) = mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + TAG_HEIGHT
    }

    private const val TAG_HEIGHT = 13
    private const val TAG_GAP = 3
    private const val MAX_TEXT = 90

    /** 从左到右排列，放不下就换行，整体贴着 [bottom] 往上长。 */
    internal fun layout(names: List<String>, font: Font, left: Int, bottom: Int, span: Int, indent: Int): List<NameTag> {
        val rows = mutableListOf(mutableListOf<Triple<String, String, Int>>())
        var x = indent
        for (name in names) {
            val text = if (font.width(name) <= MAX_TEXT) name else font.plainSubstrByWidth(name, MAX_TEXT - font.width("…")) + "…"
            val width = font.width(text) + 8
            if (x + width > span && rows.last().isNotEmpty()) {
                rows.add(mutableListOf())
                x = indent
            }
            rows.last().add(Triple(name, text, x))
            x += width + TAG_GAP
        }
        return rows.flatMapIndexed { row, tags ->
            val y = bottom - (rows.size - row) * (TAG_HEIGHT + TAG_GAP)
            tags.map { (name, text, offset) -> NameTag(name, text, left + offset, y, font.width(text) + 8) }
        }
    }

    /** 只有一个名字而且已经填好时，不需要再列出来。 */
    fun nameTags(): List<NameTag> {
        val open = screen ?: return emptyList()
        if (options.isEmpty() || options.size == 1 && options[0] == open.menu.playerName) return emptyList()
        val font = Minecraft.getInstance().font
        return layout(options, font, (open.width - 176) / 2, (open.height - 166) / 2 + 16, 176, font.width(tagLabel()) + 6)
    }

    private fun tagLabel(): Component = Component.translatable("contactquests.postbox.send_to")

    @SubscribeEvent
    fun onRender(event: ScreenEvent.Render.Post) {
        if (event.screen !== screen) return
        ContactCompat.call(ContactCompat.Feature.AUTO_FILL, Unit) { draw(event.guiGraphics, event.mouseX, event.mouseY) }
    }

    private fun draw(graphics: GuiGraphics, mouseX: Int, mouseY: Int) {
        val tags = nameTags().ifEmpty { return }
        val mc = Minecraft.getInstance()
        val current = screen?.menu?.playerName
        graphics.drawString(mc.font, tagLabel(), (graphics.guiWidth() - 176) / 2, tags[0].y + 3, 0xFFFFFF)
        for (tag in tags) {
            val hovered = tag.contains(mouseX.toDouble(), mouseY.toDouble())
            val edge = if (tag.name == current) 0xFF5C8F4A else if (hovered) 0xFFC0504D else 0xFFB59B6A
            graphics.fill(tag.x, tag.y, tag.x + tag.width, tag.y + TAG_HEIGHT, edge.toInt())
            graphics.fill(tag.x + 1, tag.y + 1, tag.x + tag.width - 1, tag.y + TAG_HEIGHT - 1,
                if (hovered) 0xFFFFF8E4.toInt() else 0xFFF3E7C9.toInt())
            graphics.drawString(mc.font, tag.text, tag.x + 4, tag.y + 3, 0x4A3A22, false)
        }
        tags.firstOrNull { it.text != it.name && it.contains(mouseX.toDouble(), mouseY.toDouble()) }
            ?.let { graphics.renderTooltip(mc.font, Component.literal(it.name), mouseX, mouseY) }
    }

    @SubscribeEvent
    fun onMousePressed(event: ScreenEvent.MouseButtonPressed.Pre) {
        if (event.button != 0 || event.screen !== screen) return
        ContactCompat.call(ContactCompat.Feature.AUTO_FILL, Unit) {
            val tag = nameTags().firstOrNull { it.contains(event.mouseX, event.mouseY) } ?: return
            event.isCanceled = true
            choose(tag.name)
        }
    }

    fun choose(name: String) {
        val open = screen ?: return
        Minecraft.getInstance().soundManager.play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f))
        val box = nameBox(open) ?: return offerCopy(name)
        filled = name
        box.value = name
    }

    // endregion
}
