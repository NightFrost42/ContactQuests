package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.config.ContactConfig
import com.flechazo.contact.common.item.IPackageItem
import com.flechazo.contact.common.registry.ItemRegistry
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemContainerContents
import java.util.EnumMap

/** 三种包装材料，以及用它包出来的邮件。 */
internal enum class Wrap(material: () -> Item, mail: () -> Item) {
    ENVELOPE({ ItemRegistry.ENVELOPE.get() }, { ItemRegistry.LETTER.get() }),
    PAPER({ ItemRegistry.WRAPPING_PAPER.get() }, { ItemRegistry.PARCEL.get() }),
    ENDER({ ItemRegistry.ENDER_WRAPPING_PAPER.get() }, { ItemRegistry.ENDER_PARCEL.get() });

    val material by lazy(material)
    val mail by lazy(mail)
    val capacity get() = (mail as IPackageItem).capacity

    companion object {
        fun of(stack: ItemStack): Wrap? = if (stack.isEmpty) null else entries.firstOrNull { stack.`is`(it.material) }
    }
}

/** 一封包好的邮件和里面的物品。 */
internal class PackedMail(val mail: ItemStack, val items: List<ItemStack>)

/** 把货物按 Contact 包裹的容量分开包好，和手动寄件一样消耗材料。[missing] 不为 0 时材料不够，不能寄。 */
internal class Packing(val mails: List<PackedMail>, val used: Map<Wrap, Int>, val missing: Int) {
    companion object {
        /** 单独一格的用信封，没有信封再用纸；末影包装纸最贵，只在没有别的材料时使用。[goods] 的顺序不变，也不合并。 */
        fun pack(goods: List<ItemStack>, stock: (Wrap) -> Int): Packing {
            val free = !ContactConfig.automationNeedsWrapping.get()
            val used = EnumMap<Wrap, Int>(Wrap::class.java)
            var missing = 0
            val mails = goods.chunked(Wrap.PAPER.capacity) { part ->
                val items = part.map { it.copy() }
                val fitting = Wrap.entries.filter { items.size <= it.capacity }
                val wrap = if (free) fitting.first() else fitting.firstOrNull { stock(it) > (used[it] ?: 0) }
                if (wrap == null) missing++ else if (!free) used.merge(wrap, 1, Int::plus)
                PackedMail(ItemStack((wrap ?: Wrap.PAPER).mail).also { it[DataComponents.CONTAINER] = ItemContainerContents.fromItems(items) }, items)
            }
            return Packing(mails, used, missing)
        }
    }
}
