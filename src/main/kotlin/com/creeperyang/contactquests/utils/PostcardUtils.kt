package com.creeperyang.contactquests.utils

import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.flechazo.contact.common.item.PostcardItem
import com.flechazo.contact.data.PostcardDataManager
import com.flechazo.contact.data.PostcardStyle
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ItemLore

object PostcardUtils {
    val DEFAULT_STYLE_ID: ResourceLocation = ResourceLocation.fromNamespaceAndPath("contact", "stripes")

    fun resolveStyleId(style: String): ResourceLocation = ResourceLocation.tryParse(style) ?: DEFAULT_STYLE_ID

    fun normalizeStyleId(style: String?): ResourceLocation? {
        val trimmed = style?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        return if (':' in trimmed) ResourceLocation.tryParse(trimmed)
        else ResourceLocation.tryBuild("contact", trimmed)
    }

    /** 款式名称。附属包没有给卡面起名时显示编号，不露出语言键。 */
    fun styleName(style: String): Component {
        val id = ResourceLocation.tryParse(style) ?: return Component.literal(style)
        return Component.translatableWithFallback("tooltip.postcard.${id.namespace}.${id.path}", id.path)
    }

    @Suppress("UNCHECKED_CAST")
    fun styleOf(card: ItemStack): ResourceLocation? {
        val id = ResourceLocation.fromNamespaceAndPath("contact", "postcard_style_id")
        return (BuiltInRegistries.DATA_COMPONENT_TYPE[id] as? DataComponentType<ResourceLocation>)?.let { card[it] }
    }

    /** 可选的全部卡面，第一项是空字符串，表示不指定。 */
    fun styleIds(): List<String> = listOf("") + ContactCompat.call(ContactCompat.Feature.CARDS, emptyList()) {
        PostcardDataManager.getPostcards().keys.map { it.toString() }.sorted()
    }

    /** 读取卡面数据。Contact 改掉卡面格式时返回 [fallback]，界面留空而不崩溃。 */
    inline fun <T> readStyle(styleId: String, fallback: T, read: (PostcardStyle) -> T): T =
        ContactCompat.call(ContactCompat.Feature.CARDS, fallback) { read(PostcardDataManager.getPostcard(resolveStyleId(styleId))) }

    /** 生成明信片。Contact 改掉相关接口时改发写有同样正文的纸，领奖和打开任务书都不会因此崩溃。 */
    @JvmStatic
    fun create(style: ResourceLocation, isEnder: Boolean, text: String = "", sender: String = ""): ItemStack {
        val card = ContactCompat.call(ContactCompat.Feature.CARDS, null) {
            PostcardItem.getPostcard(style, isEnder).let { if (text.isEmpty()) it else PostcardItem.setText(it, text) }
        } ?: writtenPaper(text)
        if (sender.isNotEmpty()) setSender(card, sender)
        return card
    }

    private fun writtenPaper(text: String) = ItemStack(Items.PAPER).apply {
        set(DataComponents.ITEM_NAME, Component.translatable("item.contact.postcard"))
        if (text.isNotEmpty()) set(DataComponents.LORE, ItemLore(text.lines().take(ItemLore.MAX_LINES).map { Component.literal(it) }))
    }

    @Suppress("UNCHECKED_CAST")
    private fun setSender(card: ItemStack, sender: String) {
        val id = ResourceLocation.fromNamespaceAndPath("contact", "postcard_sender")
        val type = BuiltInRegistries.DATA_COMPONENT_TYPE[id] as? DataComponentType<String> ?: return
        card[type] = sender
    }
}
