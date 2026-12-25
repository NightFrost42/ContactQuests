package com.creeperyang.contactquests.client.gui

import com.creeperyang.contactquests.utils.PostcardUtils
import com.flechazo.contact.data.PostcardStyle
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.math.Axis
import dev.ftb.mods.ftblibrary.icon.Color4I
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.icon.ImageIcon
import dev.ftb.mods.ftblibrary.ui.Panel
import dev.ftb.mods.ftblibrary.ui.SimpleTextButton
import dev.ftb.mods.ftblibrary.ui.Theme
import dev.ftb.mods.ftblibrary.ui.WidgetType
import dev.ftb.mods.ftblibrary.ui.input.MouseButton
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.Font
import net.minecraft.client.gui.GuiGraphics
import net.minecraft.network.chat.CommonComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil
import kotlin.math.max
import net.minecraft.util.FormattedCharSequence

/** 邮寄界面共用的绘制：信封边、纸面标签、邮票、进度条、邮戳和明信片。底色沿用当前任务书主题。 */
object MailUi {
    const val INK = 0xFF4A3A22.toInt()
    const val INK_SOFT = 0xFF806A45.toInt()
    const val PAPER = 0xFFF3E7C9.toInt()
    const val PAPER_EDGE = 0xFFB59B6A.toInt()
    const val DELIVERED = 0xFF63CB87.toInt()
    const val TRANSIT = 0xFFE8B55B.toInt()
    /** 明信片上每行字的高度，与 Contact 一致。 */
    const val CARD_LINE = 12
    const val STAMP = 20

    /** 说明文字的颜色。浅色主题的整合包改用深色字，保证看得清。 */
    enum class Tone(private val onDark: Int, private val onLight: Int) {
        PLAIN(0xF2F5F8, 0x2B2F36), MUTED(0xB8C6D8, 0x55606E), GOOD(0x94E5AA, 0x1F7A3D),
        INFO(0x90D7FF, 0x1F5F8C), WARN(0xFFCB7B, 0x8A5200), BAD(0xFF9C8C, 0xA32A1C);

        fun color(theme: Theme): Int = (if (isDark(theme)) onDark else onLight) or (0xFF shl 24)
    }

    /** 主题的底色是不是深色，由它的文字颜色判断。 */
    fun isDark(theme: Theme): Boolean = isBright(theme.getContentColor(WidgetType.NORMAL).rgba())

    private fun isBright(color: Int) = (color shr 16 and 0xFF) + (color shr 8 and 0xFF) + (color and 0xFF) > 440

    val font: Font get() = Minecraft.getInstance().font
    val windowWidth: Int get() = Minecraft.getInstance().window.guiScaledWidth
    val windowHeight: Int get() = Minecraft.getInstance().window.guiScaledHeight

    /** 深色字不带阴影，否则在浅色底上发糊。 */
    fun text(g: GuiGraphics, text: FormattedCharSequence, x: Int, y: Int, color: Int) { g.drawString(font, text, x, y, color, isBright(color)) }
    fun text(g: GuiGraphics, text: Component, x: Int, y: Int, color: Int) = text(g, text.visualOrderText, x, y, color)
    fun text(g: GuiGraphics, text: String, x: Int, y: Int, color: Int) = text(g, Component.literal(text), x, y, color)
    fun centered(g: GuiGraphics, text: Component, x: Int, y: Int, color: Int) = text(g, text, x - font.width(text) / 2, y, color)
    fun centered(g: GuiGraphics, text: String, x: Int, y: Int, color: Int) = centered(g, Component.literal(text), x, y, color)

    /** 放不下的文字以省略号结尾，不直接截断。 */
    fun fit(text: String, width: Int): String {
        if (font.width(text) <= width) return text
        val dots = CommonComponents.ELLIPSIS.string
        return font.plainSubstrByWidth(text, max(0, width - font.width(dots))).trimEnd() + dots
    }

    /** 需要三行以上的文字只显示两行时，第二行的内容。 */
    fun secondLine(text: String, width: Int): String {
        val first = font.splitter.splitLines(text, width, Style.EMPTY).first().string
        return fit(text.substring(first.length).trimStart(), width)
    }

    /** 航空信封的红蓝斜纹边。 */
    fun airmail(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int = 3) {
        g.fill(x, y, x + w, y + h, 0xFFEFEFEF.toInt())
        for (row in 0 until h) {
            var left = x - row - 3
            var red = true
            while (left < x + w) {
                val from = max(x, left)
                val to = minOf(x + w, left + 6)
                if (to > from) g.fill(from, y + row, to, y + row + 1, if (red) 0xFFC41E1E.toInt() else 0xFF2A3B9C.toInt())
                left += 9
                red = !red
            }
        }
    }

    fun paper(g: GuiGraphics, x: Int, y: Int, w: Int, h: Int) {
        g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x50000000)
        g.fill(x, y, x + w, y + h, PAPER_EDGE)
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, PAPER)
    }

    /** 贴在信封纸面上的邮票，边长 [STAMP]。略微贴歪、颜色印淡，看上去是信封的一部分，不会被当成按钮。 */
    fun stamp(g: GuiGraphics, icon: Icon, x: Int, y: Int) {
        val pose = g.pose()
        pose.pushPose()
        pose.translate(x + STAMP / 2f, y + STAMP / 2f, 0f)
        pose.mulPose(Axis.ZP.rotationDegrees(5f))
        pose.translate(-STAMP / 2f, -STAMP / 2f, 0f)
        perforated(g, 1, 0x40000000)
        perforated(g, 0, 0xFFFBF6E6.toInt())
        g.fill(2, 2, STAMP - 2, STAMP - 2, 0xFFC9D6D6.toInt())
        icon.draw(g, 2, 2, 16, 16)
        g.fill(2, 2, STAMP - 2, STAMP - 2, 0x58F3E7C9)
        pose.popPose()
    }

    /** 边缘带齿孔的方块。边长是 3 的倍数加 2 时齿孔左右对称。 */
    private fun perforated(g: GuiGraphics, at: Int, color: Int) {
        val end = at + STAMP
        g.fill(at + 1, at + 1, end - 1, end - 1, color)
        for (offset in at + 1 until end - 1 step 3) {
            g.fill(offset, at, offset + 2, at + 1, color)
            g.fill(offset, end - 1, offset + 2, end, color)
            g.fill(at, offset, at + 1, offset + 2, color)
            g.fill(end - 1, offset, end, offset + 2, color)
        }
    }

    /** 物品框，边长 20。 */
    fun slot(g: GuiGraphics, icon: Icon, x: Int, y: Int) {
        g.fill(x, y, x + 20, y + 20, 0x60000000)
        g.fill(x + 1, y + 1, x + 19, y + 19, 0x40FFFFFF)
        icon.draw(g, x + 2, y + 2, 16, 16)
    }

    /** 物品框右下角的数量，太大的数字缩写成几个字。 */
    fun amount(g: GuiGraphics, amount: Long, x: Int, y: Int) {
        val shown = when {
            amount < 1000 -> amount.toString()
            amount < 1_000_000 -> "${amount / 1000}K"
            else -> "${(amount / 1_000_000).coerceAtMost(9999)}M"
        }
        val scale = minOf(1f, 18f / font.width(shown))
        val pose = g.pose()
        pose.pushPose()
        pose.translate(x + 20 - font.width(shown) * scale, y + 20 - 8 * scale, 200f)
        pose.scale(scale, scale, 1f)
        text(g, shown, 0, 0, 0xFFFFFFFF.toInt())
        pose.popPose()
    }

    /** 列表里的一行：深浅相间的底色，左边一条表示状态的颜色。 */
    fun row(g: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int, odd: Boolean, hovered: Boolean, color: Int) {
        g.fill(x, y, x + w, y + h, when {
            isDark(theme) -> if (hovered) 0x30FFFFFF else if (odd) 0x55303F50 else 0x55232C39
            else -> if (hovered) 0x38705030 else if (odd) 0x14705030 else 0x20705030
        })
        g.fill(x, y, x + 2, y + h, color)
    }

    /** 印着名字第一个字的邮票。同一个名字的颜色总是一样，方便在列表里认人。 */
    fun monogram(g: GuiGraphics, name: String, x: Int, y: Int) {
        val pose = g.pose()
        pose.pushPose()
        pose.translate(x.toFloat(), y.toFloat(), 0f)
        perforated(g, 0, 0xFFFBF6E6.toInt())
        g.fill(2, 2, STAMP - 2, STAMP - 2, SEALS[Math.floorMod(name.hashCode(), SEALS.size)])
        val letter = name.trim().let { if (it.isEmpty()) "?" else String(Character.toChars(it.codePointAt(0))).uppercase() }
        text(g, letter, (STAMP - font.width(letter) + 1) / 2, 6, 0xFFFFFFFF.toInt())
        pose.popPose()
    }

    private val SEALS = intArrayOf(0xFF9C3B34.toInt(), 0xFF3D5C94.toInt(), 0xFF3F7A54.toInt(), 0xFF8A6A2C.toInt(),
        0xFF6B4A8C.toInt(), 0xFF2F7480.toInt(), 0xFF94506E.toInt(), 0xFF5D6470.toInt())

    /** 任务书按钮左上角的邮寄角标。右上角是完成标记，右下角是数量，都不遮挡。 */
    fun badge(g: GuiGraphics, icon: Icon, x: Int, y: Int, h: Int) {
        val size = if (h >= 32) 16 else 10
        g.pose().pushPose()
        g.pose().translate(0f, 0f, 300f)
        RenderSystem.enableBlend()
        icon.draw(g, x, y, size, size)
        RenderSystem.disableBlend()
        g.pose().popPose()
    }

    /** 投递进度：绿色已送达，黄色在途。 */
    fun progress(g: GuiGraphics, x: Int, y: Int, w: Int, total: Long, delivered: Long, transit: Long) {
        g.fill(x, y, x + w, y + 6, 0xFF1C2128.toInt())
        g.fill(x + 1, y + 1, x + w - 1, y + 5, 0xFF414852.toInt())
        val span = w - 2
        fun end(amount: Long) = x + 1 + (amount.coerceIn(0, total).toDouble() / max(1, total) * span).toInt()
        g.fill(x + 1, y + 1, end(delivered), y + 5, DELIVERED)
        g.fill(end(delivered), y + 1, end(delivered + transit), y + 5, TRANSIT)
    }

    /** Contact 自己的邮戳图案，按 [color] 染色。 */
    fun postmark(g: GuiGraphics, x: Int, y: Int, h: Int, color: Int) = PostcardUtils.readStyle("", Unit) {
        ImageIcon(it.postmarkTexture).withTint(Color4I.rgba(color)).draw(g, x, y, it.postmarkWidth() * h / max(1, it.postmarkHeight()), h)
    }

    /** 画一张写好字的明信片。放不下时整张按比例缩小，字不会画出书写区。 */
    fun postcard(g: GuiGraphics, style: String, text: String, x: Int, y: Int, w: Int, h: Int) =
        PostcardUtils.readStyle(style, Unit) { drawPostcard(g, it, text.replace("\\n", "\n"), x, y, w, h) }

    /** 卡面大小。Contact 改掉卡面格式时按标准大小留空。 */
    fun cardSize(style: String): Pair<Int, Int> = PostcardUtils.readStyle(style, 200 to 133) { it.cardWidth() to it.cardHeight() }

    /** 这段文字比卡面能写的多出几行；没有超出时为 0 或负数。 */
    fun extraLines(style: String, text: String): Int = PostcardUtils.readStyle(style, 0) {
        if (text.isEmpty()) -it.textHeight() / CARD_LINE
        else font.split(Component.literal(text.replace("\\n", "\n")), it.textWidth()).size - it.textHeight() / CARD_LINE
    }

    private fun drawPostcard(g: GuiGraphics, card: PostcardStyle, text: String, x: Int, y: Int, w: Int, h: Int) {
        val scale = minOf(1f, w.toFloat() / max(1, card.cardWidth()), h.toFloat() / max(1, card.cardHeight()))
        val cardX = x + ((w - card.cardWidth() * scale) / 2).toInt()
        val cardY = y + ((h - card.cardHeight() * scale) / 2).toInt()
        val pose = g.pose()
        pose.pushPose()
        if (scale < 1f) {
            pose.translate(cardX.toFloat(), cardY.toFloat(), 0f)
            pose.scale(scale, scale, 1f)
            pose.translate(-cardX.toFloat(), -cardY.toFloat(), 0f)
        }
        g.fill(cardX + 1, cardY + 1, cardX + card.cardWidth() + 1, cardY + card.cardHeight() + 1, 0x50000000)
        ImageIcon(card.cardTexture).draw(g, cardX, cardY, card.cardWidth(), card.cardHeight())
        if (text.isNotEmpty()) {
            val left = card.textPosX()
            val top = card.textPosY()
            fun screenX(offset: Int) = cardX + ceil(offset * scale).toInt()
            fun screenY(offset: Int) = cardY + ceil(offset * scale).toInt()
            g.enableScissor(screenX(left), screenY(top), screenX(left + card.textWidth()), screenY(top + card.textHeight()))
            try {
                font.split(Component.literal(text), card.textWidth()).take(card.textHeight() / CARD_LINE).forEachIndexed { index, line ->
                    g.drawString(font, line, cardX + left, cardY + top + index * CARD_LINE, card.textColor(), false)
                }
            } finally {
                g.disableScissor()
            }
        }
        pose.popPose()
    }
}

/** 居中文字的按钮；不可用时变灰，点了没有反应。 */
open class MailButton(
    panel: Panel,
    title: Component,
    private val enabled: () -> Boolean = { true },
    private val action: () -> Unit
) : SimpleTextButton(panel, title, Color4I.empty()) {
    override fun renderTitleInCenter() = true
    override fun getWidgetType(): WidgetType = if (enabled()) super.getWidgetType() else WidgetType.DISABLED
    override fun draw(graphics: GuiGraphics, theme: Theme, x: Int, y: Int, w: Int, h: Int) {
        drawBackground(graphics, theme, x, y, w, h)
        MailUi.centered(graphics, MailUi.fit(getTitle().string, w - 6), x + w / 2, y + (h - 8) / 2, theme.getContentColor(widgetType).rgba())
    }
    override fun onClicked(button: MouseButton?) {
        if (!enabled()) return
        playClickSound()
        action()
    }
}

fun Iterable<ItemStack>.amountOf(test: (ItemStack) -> Boolean): Int = filter { !it.isEmpty && test(it) }.sumOf { it.count }
