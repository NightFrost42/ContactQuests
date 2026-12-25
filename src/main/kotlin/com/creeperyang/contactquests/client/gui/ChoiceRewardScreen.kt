package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.client.util.TooltipUtils
import com.creeperyang.contactquests.data.ChoiceRewardSavedData
import com.creeperyang.contactquests.network.RequestChoiceMessage
import com.creeperyang.contactquests.quest.reward.ParcelChoiceReward
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.ui.Button
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.PanelScrollBar
import dev.ftb.mods.ftblibrary.ui.SimpleTextButton
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.ui.input.MouseButton
import dev.ftb.mods.ftblibrary.util.TooltipList
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player
import com.creeperyang.contactquests.network.NetworkHandler
import kotlin.math.min

/** 自选邮寄包裹奖励的选项列表界面，供玩家挑选希望寄回的奖励条目。 */
class ChoiceRewardScreen(val reward: ParcelChoiceReward) : MailSlipScreen() {
    val optionButtons = mutableListOf<Button>()
    private lateinit var cards: Panel
    private lateinit var scrollBar: PanelScrollBar
    private lateinit var backButton: Button

    override val recipient: String get() = reward.claimRecipient
    override fun contentLine(): Component = Component.translatable("contactquests.choice.title")
    override fun stampIcon(): Icon = Icon.getIcon("contact:item/postcard")
    override fun notes(player: Player): List<Note> =
        if (player.inventory.items.any(ChoiceRewardSavedData::isEditablePostcard))
            listOf(Note(Component.translatable("contactquests.choice.postcard_required"), MailUi.Tone.MUTED))
        else listOf(Note(Component.translatable("contactquests.choice.no_postcard"), MailUi.Tone.WARN))

    override fun addWidgets() {
        optionButtons.clear()
        cards = object : Panel(this) {
            override fun addWidgets() {
                reward.table?.weightedRewards.orEmpty().forEachIndexed { index, entry ->
                    val hidden = reward.isContentsHiddenForViewer()
                    val card = OptionCard(this, reward.optionLabel(index, hidden), if (hidden) reward.sealedIcon() else entry.reward.icon,
                        { if (!hidden) entry.reward.addMouseOverText(it) }) {
                        NetworkHandler.sendToServer(RequestChoiceMessage(reward.id, index))
                    }
                    optionButtons.add(card)
                    add(card)
                }
            }

            override fun alignWidgets() = widgets.forEachIndexed { index, card ->
                if (columns() == 1) card.setPosAndSize(0, index * ROW, width, ROW - 3)
                else card.setPosAndSize(index % 2 * (width / 2 + 1), index / 2 * ROW, width / 2 - 2, ROW - 3)
            }
        }
        cards.setOnlyInteractWithWidgetsInside(true)
        scrollBar = PanelScrollBar(this, cards)
        backButton = MailButton(this, Component.translatable("contactquest.gui.back")) { onBack() }
        add(cards)
        add(scrollBar)
        add(backButton)
    }

    private fun columns() = if (reward.table?.weightedRewards.orEmpty().size > 3) 2 else 1

    override fun alignWidgets() {
        val rows = (reward.table?.weightedRewards.orEmpty().size + columns() - 1) / columns()
        val wanted = rows.coerceAtLeast(1) * ROW - 3
        val height = arrange(if (columns() == 1) WIDTH else 300, min(wanted, 6 * ROW - 3) + 2)
        // 面板自身的排列早于这里，宽度定下后要再排一次。
        val scrolling = wanted > height - 2
        cards.setPosAndSize(8, bodyTop, width - 16 - if (scrolling) 9 else 0, height - 2)
        cards.alignWidgets()
        scrollBar.setPosAndSize(width - 14, bodyTop, 6, height - 2)
        placeButtons(backButton to 1)
    }

    /** 一份奖励：左边图标，右边最多两行名称。 */
    private class OptionCard(
        panel: Panel, private val label: Component, icon: Icon,
        private val details: (TooltipList) -> Unit, private val choose: () -> Unit
    ) : SimpleTextButton(panel, label, icon) {
        override fun onClicked(button: MouseButton?) {
            if (button?.isLeft == false) return
            playClickSound()
            choose()
        }

        override fun addMouseOverText(list: TooltipList) {
            list.add(label)
            details(list)
            list.add(Component.translatable("contactquests.choice.postcard_required"))
            TooltipUtils.wrap(list)
        }

        override fun draw(graphics: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
            drawBackground(graphics, theme, x, y, w, h)
            MailUi.slot(graphics, icon, x + 4, y + (h - 20) / 2)
            val room = w - 34
            val text = MailUi.font.split(label, room)
            val color = theme.getContentColor(widgetType).rgba()
            if (text.size <= 1) MailUi.text(graphics, label, x + 29, y + (h - 8) / 2, color)
            else {
                MailUi.text(graphics, text[0], x + 29, y + h / 2 - 9, color)
                val rest = if (text.size == 2) text[1] else null
                if (rest != null) MailUi.text(graphics, rest, x + 29, y + h / 2 + 1, color)
                else MailUi.text(graphics, MailUi.secondLine(label.string, room), x + 29, y + h / 2 + 1, color)
            }
        }
    }

    private companion object {
        const val ROW = 29
    }
}
