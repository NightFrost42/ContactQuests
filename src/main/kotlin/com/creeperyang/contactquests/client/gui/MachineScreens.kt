package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.machine.CollectorMenu
import com.creeperyang.contactquests.machine.DispatcherMenu
import com.creeperyang.contactquests.machine.MachineMenu
import com.creeperyang.contactquests.machine.MailCollectorBlockEntity
import com.creeperyang.contactquests.machine.MailDispatcherBlockEntity
import com.creeperyang.contactquests.network.DispatcherRecipientMessage
import com.creeperyang.contactquests.network.NetworkHandler
import com.creeperyang.contactquests.registry.ModMachines
import com.flechazo.contact.common.registry.ItemRegistry
import dev.ftb.mods.ftblibrary.config.StringConfig
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import net.minecraft.ChatFormatting
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractButton
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.narration.NarrationElementOutput
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.client.renderer.RenderType
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.Slot
import net.minecraft.world.item.ItemStack

/** 取件台和寄件台界面的共同部分：信纸底、格子、说明和玩家背包。 */
abstract class MachineScreen<T : MachineMenu>(menu: T, inventory: Inventory, title: Component, private val textTop: Int, height: Int) :
    AbstractContainerScreen<T>(menu, inventory, title) {

    init {
        imageWidth = 200
        imageHeight = height
    }

    /** 画在空格子里的淡色图标，说明这里放什么。 */
    protected open fun hint(slot: Slot): ItemStack = ItemStack.EMPTY
    protected open fun describe(slot: Slot): Component? = null
    protected open fun isLocked(slot: Slot) = false

    /** 说明占的地方：左、上、右、下。 */
    val textArea get() = intArrayOf(leftPos + 8, topPos + textTop, leftPos + imageWidth - 8, topPos + textTop + TEXT_HEIGHT)

    private fun quest(): Component? = menu.view.quest.takeIf { it != 0L && ClientQuestFile.exists() }?.let { ClientQuestFile.INSTANCE.getQuest(it) }
        ?.let { Component.translatable("contactquests.machine.note.task", it.title) }

    /** 第一行说明此刻的情况，其余是任务和补充。 */
    private fun lines(): List<Component> = menu.view.lines.take(1) + listOfNotNull(quest()) + menu.view.lines.drop(1)

    /** 画出来的几行。任务名只占一行；放不下的文字以省略号结尾，指着说明能看到全部。 */
    val textRows: List<String> get() {
        val width = imageWidth - 24
        fun wrap(line: Component) = font.splitter.splitLines(line, width, Style.EMPTY).map { it.string }
        val rows = menu.view.lines.take(1).flatMap(::wrap) + listOfNotNull(quest()?.let { MailUi.fit(it.string, width) }) + menu.view.lines.drop(1).flatMap(::wrap)
        return if (rows.size <= LINES) rows else rows.take(LINES - 1) + MailUi.fit(rows.drop(LINES - 1).joinToString(" "), width)
    }

    override fun renderBg(g: GuiGraphics, partialTick: Float, mouseX: Int, mouseY: Int) {
        MailUi.paper(g, leftPos, topPos, imageWidth, imageHeight)
        MailUi.airmail(g, leftPos + 1, topPos + 1, imageWidth - 2)
        menu.slots.forEach { drawSlot(g, it) }
        val (left, top, right, bottom) = textArea
        g.fill(left, top, right, bottom, SLOT_EDGE)
        g.fill(left + 1, top + 1, right - 1, bottom - 1, 0xFFFBF6E6.toInt())
    }

    private fun drawSlot(g: GuiGraphics, slot: Slot) {
        val x = leftPos + slot.x
        val y = topPos + slot.y
        g.fill(x - 1, y - 1, x + 17, y + 17, SLOT_EDGE)
        g.fill(x, y, x + 16, y + 16, if (isLocked(slot)) 0xFFC9B78E.toInt() else SLOT)
        val hint = hint(slot)
        if (slot.hasItem() || hint.isEmpty) return
        g.renderFakeItem(hint, x, y)
        g.fill(RenderType.guiGhostRecipeOverlay(), x, y, x + 16, y + 16, 0xB0E2D3AC.toInt())
    }

    override fun renderLabels(g: GuiGraphics, mouseX: Int, mouseY: Int) {
        MailUi.text(g, title, 9, 9, MailUi.INK)
        val team = MailUi.fit(menu.team.string, imageWidth - 30 - font.width(title))
        MailUi.text(g, team, imageWidth - 9 - font.width(team), 9, MailUi.INK_SOFT)
        val rows = textRows
        // 写满时行距收紧一点，才放得下。
        val step = if (rows.size < LINES) 10 else 9
        rows.forEachIndexed { index, line -> MailUi.text(g, line, 12, textTop + 3 + index * step, if (index == 0) MailUi.INK else MailUi.INK_SOFT) }
    }

    override fun render(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        renderBackground(g)
        super.render(g, mouseX, mouseY, partialTick)
        renderTooltip(g, mouseX, mouseY)
        val slot = hoveredSlot
        if (slot != null && !slot.hasItem()) describe(slot)?.let { g.renderTooltip(font, font.split(it, 180), mouseX, mouseY) }
        // 说明放不下时，指着它能看到全部。
        if (isHovering(8, textTop, imageWidth - 16, TEXT_HEIGHT, mouseX.toDouble(), mouseY.toDouble()) && textRows.any { it.endsWith(CommonComponents.ELLIPSIS.string) })
            g.renderTooltip(font, lines().flatMap { font.split(it, 220) }, mouseX, mouseY)
    }

    protected companion object {
        const val LINES = 4
        const val TEXT_HEIGHT = LINES * 9 + 5
        const val SLOT_EDGE = 0xFFB59B6A.toInt()
        const val SLOT = 0xFFE2D3AC.toInt()
    }
}

class CollectorScreen(menu: CollectorMenu, inventory: Inventory, title: Component) : MachineScreen<CollectorMenu>(menu, inventory, title, 80, 206) {
    override fun describe(slot: Slot): Component? = if (slot.index < MailCollectorBlockEntity.SHOWN) Component.translatable("contactquests.machine.slot.preview") else null

    /** 指着货物时也说明它还在邮箱里。 */
    override fun getTooltipFromContainerItem(stack: ItemStack): List<Component> {
        val lines = super.getTooltipFromContainerItem(stack)
        return if ((hoveredSlot?.index ?: Int.MAX_VALUE) < MailCollectorBlockEntity.SHOWN) lines + Component.translatable("contactquests.machine.slot.preview.item").withStyle(ChatFormatting.GRAY) else lines
    }
}

class DispatcherScreen(menu: DispatcherMenu, inventory: Inventory, title: Component) : MachineScreen<DispatcherMenu>(menu, inventory, title, 101, 228) {
    lateinit var recipientButton: PaperButton
        private set
    lateinit var strategyButton: PaperButton
        private set
    lateinit var completeButton: PaperButton
        private set

    override fun init() {
        super.init()
        recipientButton = addRenderableWidget(PaperButton(leftPos + 11, topPos + 21, 178, 16, "recipient") { pickRecipient() })
        strategyButton = addRenderableWidget(PaperButton(leftPos + 118, topPos + 63, 71, 18, "strategy") { back ->
            press(if (back) DispatcherMenu.PREVIOUS_STRATEGY else DispatcherMenu.NEXT_STRATEGY)
        })
        completeButton = addRenderableWidget(PaperButton(leftPos + 97, topPos + 83, 92, 15, "complete") { press(DispatcherMenu.TOGGLE_COMPLETE) })
        containerTick()
    }

    private fun press(button: Int) = minecraft!!.gameMode!!.handleInventoryButtonClick(menu.containerId, button)

    override fun containerTick() {
        super.containerTick()
        val view = menu.view
        strategyButton.visible = menu.upgraded
        completeButton.visible = menu.upgraded
        recipientButton.message = when {
            view.recipient.isEmpty() -> Component.translatable("contactquests.machine.recipient.none")
            menu.upgraded -> Component.translatable("contactquests.machine.recipient.sealed", view.recipient)
            else -> Component.translatable("contactquests.machine.recipient.name", view.recipient)
        }
        strategyButton.message = Component.translatable("contactquests.machine.strategy." + view.strategy.name.lowercase())
        strategyButton.setTooltip(Tooltip.create(Component.translatable("contactquests.machine.strategy." + view.strategy.name.lowercase() + ".tooltip")))
        completeButton.message = Component.translatable("contactquests.machine.complete." + if (view.onlyComplete) "on" else "off")
    }

    private fun pickRecipient() = RecipientPicker(menu.recipients, menu.view.recipient) { name ->
        // 选好后回到寄件台，服务端的界面一直开着。
        minecraft!!.setScreen(this)
        if (name != null) NetworkHandler.sendToServer(DispatcherRecipientMessage(menu.containerId, name.take(MailDispatcherBlockEntity.MAX_NAME)))
    }.openGui()

    override fun hint(slot: Slot): ItemStack = when (slot.containerSlot.takeIf { slot.index < MailDispatcherBlockEntity.SLOTS }) {
        MailDispatcherBlockEntity.WRAPS.first -> ItemStack(ItemRegistry.ENVELOPE.get())
        MailDispatcherBlockEntity.WRAPS.first + 1 -> ItemStack(ItemRegistry.WRAPPING_PAPER.get())
        MailDispatcherBlockEntity.WRAPS.first + 2 -> ItemStack(ItemRegistry.ENDER_WRAPPING_PAPER.get())
        MailDispatcherBlockEntity.PARCEL -> ItemStack(ItemRegistry.PARCEL.get())
        MailDispatcherBlockEntity.UPGRADE -> ItemStack(ModMachines.DISPATCH_UPGRADE.get())
        else -> ItemStack.EMPTY
    }

    override fun isLocked(slot: Slot) = !menu.upgraded && slot.index in MailDispatcherBlockEntity.LOOSE until MailDispatcherBlockEntity.WRAPS.first

    override fun describe(slot: Slot): Component? = when {
        slot.index >= MailDispatcherBlockEntity.SLOTS -> null
        isLocked(slot) -> "locked"
        slot.index in MailDispatcherBlockEntity.GOODS -> "goods"
        slot.index in MailDispatcherBlockEntity.WRAPS -> if (menu.view.needsWrapping) "wrapping" else "wrapping_free"
        slot.index == MailDispatcherBlockEntity.PARCEL -> "parcel"
        else -> "upgrade"
    }?.let { Component.translatable("contactquests.machine.slot.$it") }

    /** 画在信纸上的按钮。右键点击时传入 true。 */
    class PaperButton(x: Int, y: Int, width: Int, height: Int, name: String, private val action: (Boolean) -> Unit) :
        AbstractButton(x, y, width, height, Component.empty()) {
        private var back = false

        init {
            setTooltip(Tooltip.create(Component.translatable("contactquests.machine.$name.tooltip")))
        }

        override fun isValidClickButton(button: Int): Boolean {
            back = button == 1
            return button == 0 || button == 1
        }

        override fun onPress() {
            action(back)
            back = false
        }

        override fun renderWidget(g: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
            g.fill(x, y, x + width, y + height, if (isHoveredOrFocused) 0xFF8A5A2B.toInt() else 0xFFB59B6A.toInt())
            g.fill(x + 1, y + 1, x + width - 1, y + height - 1, if (isHoveredOrFocused) 0xFFFFF3D2.toInt() else 0xFFEBDCB6.toInt())
            val text = MailUi.fit(message.string, width - 6)
            MailUi.centered(g, text, x + width / 2, y + (height - 8) / 2, MailUi.INK)
        }

        override fun updateWidgetNarration(output: NarrationElementOutput) = defaultButtonNarrationText(output)
    }
}

/** 给寄件台选收件人。只列出玩家现在看得到的，其他名字可以自己输入。选好或取消后调用 [done]，取消时为 null。 */
class RecipientPicker private constructor(private val names: List<String>, private val choice: StringConfig, private val done: (String?) -> Unit) :
    NamePickerScreen(choice, { }, "contactquests.gui.select_recipient", "contactquests.gui.enter_recipient", Icon.getIcon("contact:item/postcard")) {

    constructor(names: List<String>, current: String, done: (String?) -> Unit) : this(names, StringConfig().also { it.setCurrentValue(current) }, done)

    override fun entries(): List<Entry> = names.map { Entry(it) }
    override fun select(name: String) = done(name)
    override fun doCancel() = done(null)
    override fun keep() = done(null)
    override fun onBack() = done(null)
}
