package com.creeperyang.contactquests.machine

import com.flechazo.contact.common.component.ContactDataComponents
import com.flechazo.contact.common.item.IMailItem
import com.flechazo.contact.common.item.LetterItem
import com.flechazo.contact.common.item.ParcelItem
import com.flechazo.contact.common.item.PostcardItem
import com.flechazo.contact.common.item.RedPacketItem
import net.minecraft.core.component.DataComponentType
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.ResourceLocation
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemContainerContents

/** 能整件放进寄件台的邮件：机械动力的包裹，或 Contact 已经封好、还没有寄过的邮件（[sealed]）。 */
internal class AddressedParcel(val address: String, val items: List<ItemStack>, val sealed: Boolean) {
    companion object {
        // 只按编号读取机械动力的数据，不依赖它的类，没有安装时读不到任何东西。
        private val contentsType by lazy { component("package_contents") }
        private val addressType by lazy { component("package_address") }

        private fun component(path: String): DataComponentType<*>? =
            BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(ResourceLocation.fromNamespaceAndPath("create", path)).orElse(null)

        private fun contents(stack: ItemStack) = contentsType?.let { stack.get(it) } as? ItemContainerContents

        /** 是不是邮件或装好的包裹；它们只能放进整件格，不算散装货物。 */
        fun isMail(stack: ItemStack) = stack.item is IMailItem || contents(stack) != null

        /** 不是这两种、里面是空的、已经寄过，或者包裹里还装着别的邮件时返回 null。 */
        fun read(stack: ItemStack): AddressedParcel? {
            contents(stack)?.let { contents ->
                val items = contents.nonEmptyItemsCopy().toList()
                return if (items.isEmpty() || items.any(::isMail)) null
                else AddressedParcel(addressType?.let { stack.get(it) } as? String ?: "", items, false)
            }
            val items = when (stack.item) {
                is ParcelItem, is LetterItem -> MailUnpacker.contents(stack).filter { !it.isEmpty }
                is RedPacketItem, is PostcardItem -> listOf(stack.copyWithCount(1))
                else -> return null
            }
            return AddressedParcel("", items, true).takeIf { items.isNotEmpty() && stack[ContactDataComponents.POSTCARD_SENDER.get()].isNullOrEmpty() }
        }
    }
}
