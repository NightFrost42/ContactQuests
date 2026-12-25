package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.quest.task.ItemMatchingTask
import dev.ftb.mods.ftblibrary.icon.Color4I
import dev.ftb.mods.ftblibrary.icon.ItemIcon
import dev.ftb.mods.ftblibrary.ui.Button
import dev.ftb.mods.ftblibrary.ui.GuiHelper
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.PanelScrollBar
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.ui.WidgetType
import dev.ftb.mods.ftblibrary.ui.input.MouseButton
import dev.ftb.mods.ftblibrary.util.client.PositionedIngredient
import dev.ftb.mods.ftbquests.FTBQuests
import dev.ftb.mods.ftbquests.integration.RecipeModHelper
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import net.minecraftforge.fml.ModList
import java.util.*
import kotlin.math.max
import kotlin.math.min

abstract class BaseGridTaskScreen<T : ItemMatchingTask>(
    task: T,
    submitKey: String,
    private val validItems: MutableList<ItemStack>
) : BaseValidTaskScreen<T>(task, submitKey) {
    private lateinit var scrollBar: PanelScrollBar
    private val columns = validItems.size.coerceIn(1, 6)

    override fun createMainPanel(): Panel = object : Panel(this) {
        override fun addWidgets() = validItems.forEach { add(ValidItemButton(this, it)) }

        override fun alignWidgets() = widgets.forEachIndexed { index, cell ->
            cell.setPosAndSize(index % columns * CELL, index / columns * CELL, CELL, CELL)
        }

        override fun drawBackground(graphics: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
            theme.drawButton(graphics, x - 1, y - 1, w + 2, h + 2, WidgetType.NORMAL)
            if (validItems.isEmpty()) {
                val text = MailUi.fit(Component.translatable("contactquest.gui.any_item_type").string, w - 6)
                MailUi.centered(graphics, text, x + w / 2, y + (h - 8) / 2, MailUi.Tone.PLAIN.color(theme))
            }
        }
    }

    override fun addWidgets() {
        super.addWidgets()
        mainPanel.setOnlyInteractWithWidgetsInside(true)
        scrollBar = PanelScrollBar(this, mainPanel)
        add(scrollBar)
    }

    override fun alignWidgets() {
        val wanted = max(1, (validItems.size + columns - 1) / columns) * CELL
        val height = arrange(WIDTH, min(wanted, 160) + 6)
        val size = if (validItems.isEmpty()) width - 40 else columns * CELL
        mainPanel.setPosAndSize((width - size) / 2, bodyTop + 2, size, height - 6)
        scrollBar.setPosAndSize(mainPanel.posX + size + 3, mainPanel.posY, 6, mainPanel.height)
        super.alignWidgets()
    }

    override fun stockNote(player: Player): Note {
        val found = player.inventory.items.amountOf { task.itemStack.isEmpty || task.isTargetItem(it) }
        return when {
            task.itemStack.isEmpty -> Note(Component.translatable("contactquest.gui.any_item_requirement", task.count), MailUi.Tone.MUTED)
            found == 0 -> Note(Component.translatable("contactquests.slip.no_items"), MailUi.Tone.WARN)
            else -> Note(Component.translatable("contactquests.slip.in_bag", found), MailUi.Tone.MUTED)
        }
    }

    private class ValidItemButton(panel: Panel, val stack: ItemStack) : Button(panel, Component.empty(), ItemIcon.getItemIcon(stack)) {
        override fun onClicked(button: MouseButton?) {
            val helper = FTBQuests.getRecipeModHelper()
            if (helper !is RecipeModHelper.NoOp) helper.showRecipes(stack)
            else if (ModList.get().isLoaded("jei")) {
                com.creeperyang.contactquests.compat.jei.ContactQuestsJeiPlugin.showRecipes(stack)
            }
        }

        override fun getIngredientUnderMouse(): Optional<PositionedIngredient> {
            return PositionedIngredient.of(stack, this, true)
        }

        override fun draw(graphics: GuiGraphics, theme: Theme?, x: Int, y: Int, w: Int, h: Int) {
            if (isMouseOver) Color4I.WHITE.withAlpha(33).draw(graphics, x, y, w, h)
            graphics.pose().pushPose()
            graphics.pose().translate(x + w / 2.0, y + h / 2.0, 10.0)
            graphics.pose().scale(2f, 2f, 2f)
            GuiHelper.drawItem(graphics, stack, 0, true, null)
            graphics.pose().popPose()
        }
    }

    private companion object {
        const val CELL = 36
    }
}
