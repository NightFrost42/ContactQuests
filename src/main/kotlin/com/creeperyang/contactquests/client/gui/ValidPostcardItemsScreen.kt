package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.client.util.PostcardAutoFiller
import com.creeperyang.contactquests.data.ChoiceRewardSavedData
import com.creeperyang.contactquests.quest.task.PostcardTask
import com.creeperyang.contactquests.utils.PostcardUtils
import com.flechazo.contact.client.gui.hud.TexturePos
import com.flechazo.contact.data.PostcardStyle
import com.mojang.blaze3d.systems.RenderSystem
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.ui.WidgetType
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.client.renderer.GameRenderer
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import kotlin.math.max
import com.flechazo.contact.helper.GuiHelper as ContactGuiHelper

class ValidPostcardItemsScreen(task: PostcardTask) :
    BaseValidTaskScreen<PostcardTask>(task, "contactquest.task.ftbquests.postcard.valid_for", task.targetAddressee) {


    override fun createMainPanel(): Panel {
        return object : Panel(this) {
            override fun addWidgets() { /* 不需要子控件 */ }
            override fun alignWidgets() {
                val (cardWidth, cardHeight) = PostcardUtils.readStyle(task.postcardStyle, 200 to 133) { it.cardWidth() to it.cardHeight() }

                setSize(cardWidth + 20, cardHeight + 20)

                val screen = this@ValidPostcardItemsScreen

                val minScreenWidth = max(cardWidth + 40, theme.getStringWidth(screen.titleComponent) + 30)

                screen.setWidth(max(246, minScreenWidth))
                screen.setHeight(height + 72)

                setPos((screen.width - width) / 2, 44)

                backButton.setPosAndSize(posX, height + 46, 70, 20)
                submitButton.setPosAndSize(posX + width - 70, height + 46, 70, 20)
            }

            override fun drawBackground(graphics: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
                theme.drawButton(graphics, x, y, w, h, WidgetType.NORMAL)
                RenderSystem.setShader(GameRenderer::getPositionTexShader)
                RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F)

                PostcardUtils.readStyle(task.postcardStyle, Unit) { drawCard(graphics, it, x, y, w, h) }
            }
        }
    }

    private fun drawCard(graphics: GuiGraphics, card: PostcardStyle, x: Int, y: Int, w: Int, h: Int) {
        val cardX = x + (w - card.cardWidth()) / 2
        val cardY = y + (h - card.cardHeight()) / 2

        ContactGuiHelper.drawLayerBySize(
            graphics, card.getCardTexture(), cardX, cardY,
            TexturePos(0, 0, card.cardWidth(), card.cardHeight()),
            card.cardWidth(), card.cardHeight()
        )
        if (task.postcardText.isEmpty()) return

        val font = Minecraft.getInstance().font
        val textX = cardX + card.textPosX()
        val textY = cardY + card.textPosY()
        val textW = card.textWidth()
        val textH = card.textHeight()
        val textToDraw = task.getResolvedText(ClientQuestFile.INSTANCE.selfTeamData, Minecraft.getInstance().player)
        graphics.enableScissor(textX, textY, textX + textW, textY + textH)
        try {
            font.split(Component.literal(textToDraw), textW).take(textH / 12).forEachIndexed { index, line ->
                graphics.drawString(font, line, textX, textY + index * 12, card.textColor(), false)
            }
        } finally {
            graphics.disableScissor()
        }
    }

    override fun findValidSlot(player: Player): Int {
        val expected = normalizeStyleId(task.postcardStyle)
        if (task.postcardStyle.isNotEmpty() && expected == null) return -1
        for (i in 0 until player.inventory.items.size) {
            val stack = player.inventory.items[i]
            if (!ChoiceRewardSavedData.isEditablePostcard(stack)) continue
            if (expected == null) return i
            if (getStackStyleId(stack) == expected) return i
        }
        return -1
    }

    override fun scheduleAutoFiller() {
        PostcardAutoFiller.schedule(task)
    }

    override fun addSubmitTooltip(list: TooltipList, hasValidSlot: Boolean) {
        if (hasValidSlot) {
            list.add(Component.translatable("contactquest.gui.fill_postcard").withStyle(ChatFormatting.GRAY))
            val mc = Minecraft.getInstance()
            val text = task.getResolvedText(ClientQuestFile.INSTANCE.selfTeamData, mc.player)
            val tooTall = PostcardUtils.readStyle(task.postcardStyle, false) {
                mc.font.wordWrapHeight(text, it.textWidth()) > it.textHeight() * mc.font.lineHeight / 12
            }
            if (text.length >= 1024 || tooTall) {
                list.add(Component.translatable("contactquests.postcard.text_too_long").withStyle(ChatFormatting.RED))
            }
        } else {
            list.add(Component.translatable("contactquest.gui.missing_postcard").withStyle(ChatFormatting.RED))
            if (task.postcardStyle.isNotEmpty()) {
                val rl = ResourceLocation.tryParse(task.postcardStyle)
                val styleName = if (rl != null) Component.translatable("tooltip.postcard.${rl.namespace}.${rl.path}")
                else Component.literal(task.postcardStyle)
                list.add(Component.translatable("contactquest.gui.postcard_style", styleName).withStyle(ChatFormatting.DARK_RED))
            }
        }
    }

    private fun normalizeStyleId(value: String): ResourceLocation? {
        val id = value.trim()
        if (id.isEmpty()) return null
        return ResourceLocation.tryParse(if (":" in id) id else "contact:$id")
    }

    private fun getStackStyleId(stack: ItemStack): ResourceLocation? {
        val tag = stack.tag ?: return null
        val id = tag.getString("CardID").ifEmpty { tag.getCompound("Info").getString("ID") }
        return normalizeStyleId(id)
    }
}
