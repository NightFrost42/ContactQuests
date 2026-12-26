package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.config.ContactClientConfig
import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.config.saveAll
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.gui.components.AbstractWidget
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.components.CycleButton
import net.minecraft.client.gui.components.EditBox
import net.minecraft.client.gui.components.Tooltip
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import kotlin.math.min

/** 模组设置。左边只影响自己，右边在自己开的世界里生效；填错时标红并说明，不会悄悄改成别的值。 */
class ContactConfigScreen(private val parent: Screen) : Screen(Component.translatable("contactquests.config.title")) {
    /** 一个输入框和它的检查：返回错误说明，没有错误时为 null。 */
    private class Field(val box: EditBox, val label: Component, val check: (String) -> Component?)

    private lateinit var fillRecipientButton: CycleButton<Boolean>
    private lateinit var mailSoundButton: CycleButton<Boolean>
    private lateinit var mailboxIconButton: CycleButton<Boolean>
    private lateinit var autoFillSpeedBox: EditBox
    private lateinit var enableDeliveryButton: CycleButton<Boolean>
    private lateinit var retryIntervalBox: EditBox
    private lateinit var historyLimitBox: EditBox
    private lateinit var defaultRecipientBox: EditBox
    private lateinit var automationButton: CycleButton<Int>
    private lateinit var doneButton: Button
    private val fields = mutableListOf<Field>()

    private val columnWidth: Int get() = min(190, (width - 24) / 2)
    private val leftColumn: Int get() = width / 2 - 4 - columnWidth
    private val rightColumn: Int get() = width / 2 + 4

    override fun init() {
        super.init()
        // 改变窗口大小会重新建立控件，已经填好的内容要留下。
        val kept = fields.map { it.box.value }
        val switches = if (::doneButton.isInitialized)
            listOf(fillRecipientButton, mailSoundButton, mailboxIconButton, enableDeliveryButton).map { it.value } else null
        val automation = if (::doneButton.isInitialized) automationButton.value else when {
            !ContactConfig.mailAutomation.get() -> 0
            ContactConfig.automationNeedsWrapping.get() -> 1
            else -> 2
        }
        fields.clear()

        fillRecipientButton = switch(leftColumn, 0, "fill_recipient", switches?.get(0) ?: ContactClientConfig.fillRecipient.get())
        mailSoundButton = switch(leftColumn, 1, "mail_sound", switches?.get(1) ?: ContactClientConfig.mailSound.get())
        mailboxIconButton = switch(leftColumn, 2, "mailbox_icon", switches?.get(2) ?: ContactClientConfig.mailboxIcon.get())
        autoFillSpeedBox = number(leftColumn, 3, "auto_fill_speed", ContactConfig.autoFillSpeed.get(), 0..100)

        enableDeliveryButton = switch(rightColumn, 0, "enable_delivery", switches?.get(3) ?: ContactConfig.enableDeliveryTime.get())
        retryIntervalBox = number(rightColumn, 1, "retry_interval", ContactConfig.retryInterval.get(), 1..12000)
        historyLimitBox = number(rightColumn, 2, "mail_history_limit", ContactConfig.mailHistoryLimit.get(), 0..100)
        defaultRecipientBox = field(rightColumn, 3, "default_recipient", ContactConfig.defaultTargetAddressee.get()) {
            if (it.isBlank()) Component.translatable("contactquests.config.error.blank") else null
        }

        // 两项配置合成一个按钮：不用、使用、使用而且不消耗包装材料。
        automationButton = addRenderableWidget(CycleButton.builder<Int> { Component.translatable("contactquests.config.automation.$it") }
            .withValues(0, 1, 2).withInitialValue(automation)
            .create(rightColumn, top(4) + 7, columnWidth, 20, Component.translatable("contactquests.config.automation")) { _, _ -> })
        describe(automationButton, "automation")

        doneButton = addRenderableWidget(Button.builder(CommonComponents.GUI_DONE) { saveAndClose() }
            .bounds(width / 2 - 105, height - 26, 100, 20).build())
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL) { onClose() }
            .bounds(width / 2 + 5, height - 26, 100, 20).build())
        kept.forEachIndexed { index, value -> fields[index].box.value = value }
        refresh()
    }

    private fun top(row: Int) = 42 + row * ROW

    private fun describe(widget: AbstractWidget, key: String) =
        widget.setTooltip(Tooltip.create(Component.translatable("contactquests.config.$key.tooltip")))

    private fun switch(x: Int, row: Int, key: String, value: Boolean): CycleButton<Boolean> {
        val button = CycleButton.onOffBuilder(value)
            .create(x, top(row) + 7, columnWidth, 20, Component.translatable("contactquests.config.$key")) { _, _ -> }
        describe(button, key)
        return addRenderableWidget(button)
    }

    private fun field(x: Int, row: Int, key: String, value: String, check: (String) -> Component?): EditBox {
        val label = Component.translatable("contactquests.config.$key")
        val box = EditBox(font, x + 1, top(row) + 11, columnWidth - 2, 16, label)
        box.setMaxLength(256)
        box.value = value
        box.setResponder { refresh() }
        describe(box, key)
        fields.add(Field(box, label, check))
        return addRenderableWidget(box)
    }

    private fun number(x: Int, row: Int, key: String, value: Int, range: IntRange) = field(x, row, key, value.toString()) {
        if (it.trim().toIntOrNull() in range) null
        else Component.translatable("contactquests.config.error.range", range.first, range.last)
    }

    private fun refresh() {
        fields.forEach { it.box.setTextColor(if (it.check(it.box.value) == null) 0xE0E0E0 else 0xFF7060) }
        if (::doneButton.isInitialized) doneButton.active = error() == null
    }

    private fun error(): Component? = fields.firstNotNullOfOrNull { field ->
        field.check(field.box.value)?.let { Component.translatable("contactquests.config.error", field.label, it) }
    }

    private fun saveAndClose() {
        if (error() != null) return
        ContactClientConfig.SPEC.saveAll(mapOf(
            ContactClientConfig.fillRecipient to fillRecipientButton.value,
            ContactClientConfig.mailSound to mailSoundButton.value,
            ContactClientConfig.mailboxIcon to mailboxIconButton.value
        ))
        ContactConfig.SPEC.saveAll(buildMap {
            put(ContactConfig.autoFillSpeed, autoFillSpeedBox.value.trim().toInt())
            put(ContactConfig.enableDeliveryTime, enableDeliveryButton.value)
            put(ContactConfig.retryInterval, retryIntervalBox.value.trim().toInt())
            put(ContactConfig.mailHistoryLimit, historyLimitBox.value.trim().toInt())
            put(ContactConfig.defaultTargetAddressee, defaultRecipientBox.value.trim())
            put(ContactConfig.mailAutomation, automationButton.value != 0)
            if (automationButton.value != 0) put(ContactConfig.automationNeedsWrapping, automationButton.value == 1)
        })
        onClose()
    }

    override fun render(guiGraphics: GuiGraphics, mouseX: Int, mouseY: Int, partialTick: Float) {
        super.render(guiGraphics, mouseX, mouseY, partialTick)
        guiGraphics.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF)
        MailUi.airmail(guiGraphics, leftColumn, 22, rightColumn + columnWidth - leftColumn)
        guiGraphics.drawString(font, Component.translatable("contactquests.config.mine"), leftColumn, 32, 0xFFE2AA)
        guiGraphics.drawString(font, Component.translatable("contactquests.config.world"), rightColumn, 32, 0xFFE2AA)
        fields.forEach { guiGraphics.drawString(font, MailUi.fit(it.label.string, columnWidth), it.box.x, it.box.y - 10, 0xC8CDD4) }
        error()?.let { guiGraphics.drawCenteredString(font, it, width / 2, height - 38, 0xFF7060) }
    }

    override fun onClose() {
        minecraft!!.setScreen(parent)
    }

    private companion object {
        const val ROW = 31
    }
}
