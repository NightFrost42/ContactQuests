package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.client.util.MailItemInteraction
import com.creeperyang.contactquests.client.util.PostcardAutoFiller
import com.creeperyang.contactquests.client.util.RecipientFiller
import com.creeperyang.contactquests.client.util.TooltipUtils
import com.creeperyang.contactquests.data.ChoiceRewardSavedData
import com.creeperyang.contactquests.network.ChoicePostcardMessage
import com.creeperyang.contactquests.network.PrepareChoicePostcardMessage
import com.creeperyang.contactquests.utils.PostcardUtils
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.ui.Button
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.util.TooltipList
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player
import com.creeperyang.contactquests.network.NetworkHandler
import org.lwjgl.glfw.GLFW
import kotlin.math.max

/** 自选包裹奖励选中后的回邮引导界面，展示收件 NPC 与预设回信内容，并协助复制文本或自动填卡寄出。 */
class ChoicePostcardScreen(val request: ChoicePostcardMessage) : MailSlipScreen() {
    lateinit var writeButton: Button
    private lateinit var backButton: Button
    private lateinit var copyButton: Button
    private lateinit var letter: Panel

    override val recipient: String get() = request.recipient
    override fun contentLine(): Component = Component.translatable("contactquests.choice.letter")
    override fun stampIcon(): Icon = Icon.getIcon("contact:item/postcard")

    /** 会用到的那张明信片的款式；背包里没有时按默认款式预览。 */
    private fun style(): String {
        val slot = findPostcard()
        if (slot < 0) return ""
        return PostcardUtils.styleOf(Minecraft.getInstance().player!!.inventory.getItem(slot))?.toString().orEmpty()
    }

    override fun notes(player: Player): List<Note> = listOfNotNull(
        if (findPostcard() < 0) Note(Component.translatable("contactquests.slip.no_postcard"), MailUi.Tone.WARN) else null,
        if (MailUi.extraLines(style(), request.text) > 0)
            Note(Component.translatable("contactquests.postcard.text_too_long"), MailUi.Tone.BAD) else null
    )

    override fun addWidgets() {
        letter = object : Panel(this) {
            override fun addWidgets() {}
            override fun alignWidgets() {}
            override fun drawBackground(graphics: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) =
                MailUi.postcard(graphics, style(), request.text, x, y, w, h)
        }
        backButton = MailButton(this, Component.translatable("contactquest.gui.back")) { onBack() }
        copyButton = MailButton(this, Component.translatable("contactquests.choice.copy_text")) { copyToClipboard(request.text) }
        writeButton = object : MailButton(this, Component.translatable("contactquests.choice.write_postcard"),
            { findPostcard() >= 0 }, { writePostcard() }) {
            override fun addMouseOverText(list: TooltipList) {
                list.add(Component.translatable("contactquests.choice.send_hint", request.recipient))
                TooltipUtils.wrap(list)
            }
        }
        listOf(letter, backButton, copyButton, writeButton).forEach(::add)
    }

    override fun alignWidgets() {
        val (cardWidth, cardHeight) = MailUi.cardSize(style())
        val height = arrange(max(WIDTH + 24, cardWidth + 16), cardHeight + 4)
        letter.setPosAndSize(8, bodyTop, width - 16, height)
        placeButtons(backButton to 4, copyButton to 7, writeButton to 8)
    }

    private fun findPostcard(): Int =
        Minecraft.getInstance().player?.inventory?.items?.indexOfFirst { ChoiceRewardSavedData.isEditablePostcard(it) } ?: -1

    fun writePostcard() {
        val slot = findPostcard()
        if (slot < 0) return
        NetworkHandler.sendToServer(PrepareChoicePostcardMessage(request.rewardId, slot))
    }

    companion object {
        fun copyToClipboard(text: String) {
            if (text.isEmpty()) return
            val mc = Minecraft.getInstance()
            val window = mc.window
            for (attempt in 0 until 10) {
                var platformBusy = false
                // Windows 的全局剪贴板锁在瞬时竞争时会返回 GLFW_PLATFORM_ERROR，需要短退避重试并保持原回调不被释放。
                val prev = GLFW.glfwSetErrorCallback { error, description ->
                    if (error == GLFW.GLFW_PLATFORM_ERROR && attempt < 9) {
                        platformBusy = true
                    } else {
                        window.defaultErrorCallback(error, description)
                    }
                }
                try {
                    mc.keyboardHandler.clipboard = text
                } finally {
                    GLFW.glfwSetErrorCallback(prev)?.free()
                }
                if (!platformBusy) return
                Thread.sleep(10L)
            }
        }

        fun openPrepared(request: ChoicePostcardMessage) {
            val mc = Minecraft.getInstance()
            val player = mc.player ?: return
            val slot = request.preparedSlot
            if (slot !in player.inventory.items.indices || !ChoiceRewardSavedData.isEditablePostcard(player.inventory.getItem(slot))) return
            RecipientFiller.remember(request.recipient, player.inventory.getItem(slot))
            PostcardAutoFiller.schedule(request.text)
            MailItemInteraction.open(slot)
        }
    }
}
