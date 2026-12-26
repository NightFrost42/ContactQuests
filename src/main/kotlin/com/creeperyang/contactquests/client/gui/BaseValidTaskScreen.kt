package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.client.ClientMailStatus
import com.creeperyang.contactquests.client.util.MailItemInteraction
import com.creeperyang.contactquests.client.util.RecipientFiller
import com.creeperyang.contactquests.client.util.TooltipUtils
import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.order.OrderMarks
import com.creeperyang.contactquests.quest.task.ContactTask
import dev.ftb.mods.ftblibrary.ui.Button
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.ui.input.Key
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import dev.ftb.mods.ftbquests.quest.TeamData
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player

/** 任务提交界面：一张写明寄给谁、寄什么、还差多少的寄件单。 */
abstract class BaseValidTaskScreen<T : ContactTask>(val task: T, private val submitKey: String) : MailSlipScreen() {
    lateinit var mainPanel: Panel
    lateinit var backButton: Button
    lateinit var submitButton: Button

    abstract fun createMainPanel(): Panel
    abstract fun findValidSlot(player: Player): Int
    abstract fun scheduleAutoFiller()
    abstract fun addSubmitTooltip(list: TooltipList, hasValidSlot: Boolean)
    /** 背包里缺少书写或包装用的物品时的说明。 */
    protected abstract fun missingPaper(): Component
    /** 与背包或正文有关的其他说明。 */
    protected abstract fun stockNote(player: Player): Note?

    override val recipient: String get() = task.targetAddressee
    override fun contentLine(): Component = task.contentName()
    override fun postmarked(): Boolean = team()?.isCompleted(task) == true
    override fun detailHeight() = 20

    override fun addWidgets() {
        mainPanel = createMainPanel()
        add(mainPanel)
        backButton = MailButton(this, Component.translatable("contactquest.gui.back")) { onBack() }
        submitButton = object : MailButton(this, Component.translatable(submitKey),
            { Minecraft.getInstance().player?.let(::blocker) == null }, { submit() }) {
            override fun addMouseOverText(list: TooltipList) {
                val player = Minecraft.getInstance().player ?: return
                val slot = validSlot(player) != -1
                val reason = blocker(player)
                if (reason != null && slot) list.add(reason) else addSubmitTooltip(list, slot)
                TooltipUtils.wrap(list)
            }
        }
        add(backButton)
        add(submitButton)
    }

    override fun alignWidgets() = placeButtons(backButton to 1, submitButton to 2)

    private fun team(): TeamData? = ClientQuestFile.INSTANCE?.selfTeamData

    fun coveredByTransit(): Boolean {
        val data = team() ?: return false
        return ClientMailStatus.pending(task, data) > 0 && ClientMailStatus.remaining(task, data) == 0L
    }

    private fun validSlot(player: Player): Int = ContactCompat.call(ContactCompat.Feature.AUTO_FILL, -1) { findValidSlot(player) }

    /** 现在不能寄的原因；可以寄时为 null。 */
    private fun blocker(player: Player): Component? = when {
        postmarked() -> Component.translatable("contactquests.slip.completed")
        coveredByTransit() -> Component.translatable("contactquests.mail.covered")
        OrderMarks.closed(task.quest) -> Component.translatable("contactquests.order.closed")
        team()?.canStartTasks(task.quest) == false -> Component.translatable("contactquests.slip.locked")
        validSlot(player) == -1 -> missingPaper()
        else -> null
    }

    override fun notes(player: Player): List<Note> {
        val reason = blocker(player)
        val waiting = team()?.let { ClientMailStatus.pending(task, it) > 0 } == true
        return listOfNotNull(
            reason?.let { Note(it, if (postmarked()) MailUi.Tone.GOOD else if (coveredByTransit()) MailUi.Tone.INFO else MailUi.Tone.WARN) },
            // 已经截止或全部寄出后，就不用再提醒时间了。
            if (coveredByTransit() || OrderMarks.closed(task.quest)) null else ClientMailStatus.deadline(task.quest)?.let { Note(it, MailUi.Tone.INFO) },
            if (postmarked() || coveredByTransit()) null else stockNote(player),
            if (waiting) Note(ClientMailStatus.eta(task), MailUi.Tone.INFO) else null
        )
    }

    private fun submit() {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: return
        if (mc.connection == null) return
        val slot = validSlot(player)
        if (slot == -1) {
            ContactQuests.debug("屏幕：未找到有效槽位。")
            return
        }
        RecipientFiller.remember(task)
        scheduleAutoFiller()
        MailItemInteraction.open(slot)
    }

    override fun drawDetail(g: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int) {
        val data = team() ?: return
        val delivered = data.getProgress(task).coerceIn(0, task.count)
        MailUi.progress(g, x, y, w, task.count, delivered, ClientMailStatus.pending(task, data))
        val text = ClientMailStatus.summary(task, data)
        line(g, text, x + (w - MailUi.font.width(text)).coerceAtLeast(0) / 2, y + 9, w, MailUi.Tone.MUTED.color(theme))
    }

    override fun keyPressed(key: Key): Boolean {
        if (super.keyPressed(key)) return true
        if (key.esc()) { onBack(); return true }
        return false
    }

    override fun onClosedByKey(key: Key?): Boolean { if (super.onClosedByKey(key)) onBack(); return false }
}
