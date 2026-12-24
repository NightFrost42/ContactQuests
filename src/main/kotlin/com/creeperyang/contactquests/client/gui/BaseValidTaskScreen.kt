package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.client.ClientMailStatus
import com.creeperyang.contactquests.quest.task.ContactTask
import com.creeperyang.contactquests.client.util.TooltipUtils
import com.creeperyang.contactquests.client.util.MailItemInteraction
import com.creeperyang.contactquests.compat.contact.ContactCompat
import dev.ftb.mods.ftblibrary.icon.Color4I
import dev.ftb.mods.ftblibrary.ui.*
import dev.ftb.mods.ftblibrary.ui.input.Key
import dev.ftb.mods.ftblibrary.ui.input.MouseButton
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import dev.ftb.mods.ftbquests.client.gui.FTBQuestsTheme
import dev.ftb.mods.ftbquests.quest.task.Task
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player
import kotlin.math.max

abstract class BaseValidTaskScreen<T : Task>(
    val task: T,
    titleKey: String,
    val targetAddressee: String
) : BaseScreen() {

    protected val titleComponent: Component = Component.translatable(titleKey, task.title)

    lateinit var mainPanel: Panel
    lateinit var backButton: Button
    lateinit var submitButton: Button

    abstract fun createMainPanel(): Panel
    abstract fun findValidSlot(player: Player): Int
    abstract fun scheduleAutoFiller()
    abstract fun addSubmitTooltip(list: TooltipList, hasValidSlot: Boolean)

    override fun addWidgets() {
        setWidth(max(246, theme.getStringWidth(titleComponent) + 12))

        mainPanel = createMainPanel()
        mainPanel.setPosAndSize(0, 44, 144, 0)
        add(mainPanel)

        backButton = object : SimpleTextButton(this, Component.translatable("contactquest.gui.back"), Color4I.empty()) {
            override fun onClicked(button: MouseButton?) {
                playClickSound()
                onBack()
            }
            override fun renderTitleInCenter() = true
        }

        submitButton = object : SimpleTextButton(this, Component.translatable("contactquest.gui.submit"), Color4I.empty()) {
            override fun onClicked(button: MouseButton?) {
                playClickSound()
                handleSubmit()
            }
            override fun renderTitleInCenter() = true
            override fun addMouseOverText(list: TooltipList) {
                if (coveredByTransit()) {
                    list.add(Component.translatable("contactquests.mail.covered"))
                    return
                }
                val hasSlot = validSlot(Minecraft.getInstance().player ?: return) != -1
                addSubmitTooltip(list, hasSlot)
                TooltipUtils.wrap(list)
            }
            override fun getWidgetType(): WidgetType {
                val hasSlot = validSlot(Minecraft.getInstance().player ?: return WidgetType.DISABLED) != -1
                return if (hasSlot && !coveredByTransit()) WidgetType.NORMAL else WidgetType.DISABLED
            }
        }

        add(backButton)
        add(submitButton)
    }

    fun coveredByTransit(): Boolean {
        val mail = task as? ContactTask ?: return false
        val data = ClientQuestFile.INSTANCE?.selfTeamData ?: return false
        return ClientMailStatus.pending(mail, data) > 0 && ClientMailStatus.remaining(mail, data) == 0L
    }

    private fun validSlot(player: Player): Int = ContactCompat.call(ContactCompat.Feature.AUTO_FILL, -1) { findValidSlot(player) }

    private fun handleSubmit() {
        if (coveredByTransit()) return
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        if (mc.connection == null) return

        val slot = validSlot(player)
        if (slot == -1) {
            ContactQuests.debug("屏幕：未找到有效槽位。")
            return
        }

        mc.keyboardHandler.clipboard = targetAddressee
        player.sendSystemMessage(
            Component.translatable("contactquest.msg.copied", targetAddressee).withStyle(ChatFormatting.GREEN)
        )

        scheduleAutoFiller()
        MailItemInteraction.open(slot)
    }

    override fun getTheme(): Theme = FTBQuestsTheme.INSTANCE

    override fun drawBackground(graphics: GuiGraphics?, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
        super.drawBackground(graphics, theme, x, y, w, h)
        if (graphics != null) {
            theme.drawString(graphics, titleComponent, x + w / 2, y + 5, Color4I.WHITE, Theme.CENTERED)
            val mail = task as? ContactTask ?: return
            val data = ClientQuestFile.INSTANCE?.selfTeamData ?: return
            val font = Minecraft.getInstance().font
            val progress = ClientMailStatus.summary(mail, data).string
            val span = w - 20
            val left = x + 10
            val delivered = data.getProgress(mail).coerceIn(0, mail.count)
            val pending = ClientMailStatus.pending(mail, data).coerceAtMost(mail.count - delivered)
            fun end(amount: Long) = left + (amount.toDouble() / mail.count * span).toInt()
            graphics.drawCenteredString(font, font.plainSubstrByWidth(progress, span), x + w / 2, y + 16, 0xCCEDFF)
            graphics.fill(left, y + 27, left + span, y + 30, 0xFF414852.toInt())
            graphics.fill(left, y + 27, end(delivered), y + 30, 0xFF63CB87.toInt())
            graphics.fill(end(delivered), y + 27, end(delivered + pending), y + 30, 0xFFE8B55B.toInt())
            if (pending > 0) {
                graphics.drawCenteredString(font, ClientMailStatus.eta(mail), x + w / 2, y + 32, 0xFFE197)
            }
        }
    }

    override fun keyPressed(key: Key): Boolean {
        if (super.keyPressed(key)) return true
        if (key.esc()) { onBack(); return true }
        return false
    }

    override fun doesGuiPauseGame(): Boolean = ClientQuestFile.exists() && ClientQuestFile.INSTANCE.isPauseGame

    override fun onClosedByKey(key: Key?): Boolean { if (super.onClosedByKey(key)) onBack(); return false }
}
