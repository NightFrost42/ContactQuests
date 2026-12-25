package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.quest.task.ParcelTask
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.icon.IconAnimation
import dev.ftb.mods.ftblibrary.icon.ItemIcon
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.SimpleTextButton
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.ui.input.MouseButton
import dev.ftb.mods.ftblibrary.ui.misc.AbstractButtonListScreen
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.api.ItemFilterAdapter
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen
import dev.ftb.mods.ftbquests.net.EditObjectMessage
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.tags.TagKey
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import kotlin.math.min

/** 寄件包裹任务编辑界面使用的物品标签筛选选择器，选定后写回任务过滤器并同步至服务端。 */
class ParcelTagSelectionScreen(
    private val tags: List<TagKey<Item>>,
    private val parcelTask: ParcelTask,
    private val adapter: ItemFilterAdapter,
    private val questScreen: QuestScreen
) : AbstractButtonListScreen() {
    init {
        title = Component.translatable("ftbquests.task.ftbquests.item.select_tag")
        setHasSearchBox(true)
        setBorder(2, 2, 2)
        showBottomPanel(false)
        showCloseButton(true)
    }

    override fun addButtons(panel: Panel) {
        tags.sortedBy { it.location().toString() }.forEach { panel.add(TagSelectionButton(panel, it, itemsIn(it))) }
    }

    private fun itemsIn(tag: TagKey<Item>): List<ItemStack> =
        BuiltInRegistries.ITEM.getTag(tag).map { set -> set.map { ItemStack(it) } }.orElse(emptyList())

    override fun onInit(): Boolean {
        val widest = tags.maxOfOrNull { theme.getStringWidth(it.location().toString()) } ?: 100
        setSize(min(maxOf(theme.getStringWidth(title), widest) + 90, MailUi.windowWidth - 10), MailUi.windowHeight * 3 / 4)
        return true
    }

    override fun doCancel() {
        questScreen.openGui()
    }

    override fun doAccept() {
        questScreen.openGui()
    }

    private inner class TagSelectionButton(panel: Panel, private val tag: TagKey<Item>, private val items: List<ItemStack>) :
        SimpleTextButton(panel, Component.literal(tag.location().toString()),
            if (items.isEmpty()) Icon.empty() else IconAnimation.fromList(items.take(32).map(ItemIcon::getItemIcon), false)) {
        override fun onClicked(button: MouseButton) {
            questScreen.openGui()
            setTagFilterAndSave(parcelTask, adapter, tag)
        }

        /** 列出标签里的物品，选之前就知道会收哪些东西。 */
        override fun addMouseOverText(list: TooltipList) {
            list.add(title)
            items.take(10).forEach { list.add(Component.literal("- ").append(it.hoverName)) }
            if (items.size > 10) list.add(Component.translatable("contactquests.gui.more_items", items.size - 10))
        }

        override fun draw(graphics: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
            super.draw(graphics, theme, x, y, w, h)
            val note = Component.translatable("contactquests.gui.item_kinds", items.size).string
            MailUi.text(graphics, note, x + w - 6 - MailUi.font.width(note), y + (h - 8) / 2, MailUi.Tone.MUTED.color(theme))
        }

        private fun setTagFilterAndSave(parcelTask: ParcelTask, adapter: ItemFilterAdapter, tag: TagKey<Item>) {
            parcelTask.itemStack = adapter.makeTagFilterStack(tag)
            if (parcelTask.rawTitle.isEmpty()) {
                parcelTask.rawTitle = "Any #${tag.location()}"
            }
            EditObjectMessage(parcelTask).sendToServer()
        }
    }
}
