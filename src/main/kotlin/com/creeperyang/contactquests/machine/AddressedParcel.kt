package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.utils.ContactMailNbt
import com.flechazo.contact.common.item.IMailItem
import com.flechazo.contact.common.item.LetterItem
import com.flechazo.contact.common.item.ParcelItem
import com.flechazo.contact.common.item.PostcardItem
import com.flechazo.contact.common.item.RedPacketItem
import net.minecraft.core.registries.Registries
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.resources.ResourceLocation
import net.minecraft.tags.TagKey
import net.minecraft.world.item.ItemStack

/** 能整件放进寄件台的邮件：机械动力的包裹，或 Contact 已经封好、还没有寄过的邮件（[sealed]）。 */
internal class AddressedParcel(val address: String, val items: List<ItemStack>, val sealed: Boolean) {
    companion object {
        // 只按标签和 NBT 读取机械动力的包裹，不依赖它的类，没有安装时读不到任何东西。
        private val packages = TagKey.create(Registries.ITEM, ResourceLocation("create", "packages"))

        /** 机械动力包裹里的物品，装在 ItemStackHandler 保存的格式里；不是装好的包裹时返回 null。 */
        private fun contents(stack: ItemStack): CompoundTag? =
            stack.tag?.takeIf { it.contains("Items", Tag.TAG_COMPOUND.toInt()) && stack.`is`(packages) }?.getCompound("Items")

        /** 是不是邮件或装好的包裹；它们只能放进整件格，不算散装货物。 */
        fun isMail(stack: ItemStack) = stack.item is IMailItem || contents(stack) != null

        /** 不是这两种、里面是空的、已经寄过，或者包裹里还装着别的邮件时返回 null。 */
        fun read(stack: ItemStack): AddressedParcel? {
            contents(stack)?.let { contents ->
                val items = contents.getList("Items", Tag.TAG_COMPOUND.toInt()).map { ItemStack.of(it as CompoundTag) }.filter { !it.isEmpty }
                return if (items.isEmpty() || items.any(::isMail)) null
                else AddressedParcel(stack.tag?.getString("Address").orEmpty(), items, false)
            }
            val items = when (stack.item) {
                is ParcelItem, is LetterItem -> ContactMailNbt.readContents(stack)
                is RedPacketItem, is PostcardItem -> listOf(stack.copyWithCount(1))
                else -> return null
            }
            return AddressedParcel("", items, true).takeIf { items.isNotEmpty() && ContactMailNbt.getSender(stack).isNullOrEmpty() }
        }
    }
}
