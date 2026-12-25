package com.creeperyang.contactquests.utils

import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.flechazo.contact.common.item.PostcardItem
import com.flechazo.contact.data.PostcardDataManager
import com.flechazo.contact.data.PostcardStyle
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.StringTag
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

object PostcardUtils {
    val DEFAULT_STYLE_ID: ResourceLocation = ResourceLocation("contact", "stripes")

    fun resolveStyleId(style: String): ResourceLocation = normalizeStyleId(style) ?: DEFAULT_STYLE_ID

    fun normalizeStyleId(style: String?): ResourceLocation? {
        val trimmed = style?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return if (':' in trimmed) ResourceLocation.tryParse(trimmed)
        else ResourceLocation.tryParse("contact:$trimmed")
    }

    /** 款式名称。附属包没有给卡面起名时显示编号，不露出语言键。 */
    fun styleName(style: String): Component {
        val id = ResourceLocation.tryParse(style) ?: return Component.literal(style)
        return Component.translatableWithFallback("tooltip.postcard.${id.namespace}.${id.path}", id.path)
    }

    fun styleOf(card: ItemStack): ResourceLocation? = normalizeStyleId(ContactMailNbt.getPostcardStyleRaw(card))

    /** 可选的全部卡面，第一项是空字符串，表示不指定。 */
    fun styleIds(): List<String> = listOf("") + ContactCompat.call(ContactCompat.Feature.CARDS, emptyList()) {
        PostcardDataManager.getPostcards().keys.map { it.toString() }.sorted()
    }

    /** 读取卡面数据。Contact 改掉卡面格式时返回 [fallback]，界面留空而不崩溃。 */
    inline fun <T> readStyle(styleId: String, fallback: T, read: (PostcardStyle) -> T): T =
        ContactCompat.call(ContactCompat.Feature.CARDS, fallback) {
            read(PostcardDataManager.getPostcard(resolveStyleId(styleId)))
        }

    /** 生成明信片。Contact 改掉相关接口时改发写有同样正文的纸，领奖和打开任务书都不会因此崩溃。 */
    @JvmStatic
    fun create(style: ResourceLocation, isEnder: Boolean, text: String = "", sender: String = ""): ItemStack {
        val card = ContactCompat.call(ContactCompat.Feature.CARDS, null) {
            PostcardItem.getPostcard(style, isEnder).let { if (text.isEmpty()) it else PostcardItem.setText(it, text) }
        } ?: writtenPaper(text)
        ContactMailNbt.setSender(card, sender)
        return card
    }

    private fun writtenPaper(text: String) = ItemStack(Items.PAPER).apply {
        setHoverName(Component.translatable("item.contact.postcard").withStyle { it.withItalic(false) })
        if (text.isNotEmpty()) getOrCreateTagElement("display").put("Lore", ListTag().apply {
            text.lines().forEach { add(StringTag.valueOf(Component.Serializer.toJson(Component.literal(it)))) }
        })
    }
}
