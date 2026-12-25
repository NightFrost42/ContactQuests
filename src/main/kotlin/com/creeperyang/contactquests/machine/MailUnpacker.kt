package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.data.ChoiceRewardSavedData
import com.flechazo.contact.common.item.IMailItem
import com.flechazo.contact.common.item.IPackageItem
import com.flechazo.contact.common.item.LetterItem
import com.flechazo.contact.common.item.ParcelItem
import net.minecraft.core.NonNullList
import net.minecraft.core.component.DataComponents
import net.minecraft.world.Container
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemContainerContents

/** 拆开信箱里的包裹和信件，只取货物。明信片、红包和要玩家亲手处理的邮件原样留在信箱里。 */
internal object MailUnpacker {
    /** [taken] 是否取到了东西；[left] 是否还有货物因为放不下而留在信箱里。 */
    class Result(val taken: Boolean, val left: Boolean)

    /** [store] 返回放不下的部分。放得下多少取多少，其余留在原来的包裹里，取空的包裹消失。 */
    fun unpack(mailbox: Container, store: (ItemStack) -> ItemStack): Result {
        var taken = false
        var left = false
        for (index in 0 until mailbox.containerSize) {
            val mail = mailbox.getItem(index)
            if (!opens(mail)) continue
            val contents = contents(mail)
            var changed = false
            for (slot in contents.indices) {
                val item = contents[slot]
                if (item.isEmpty || !isGoods(item)) continue
                val rest = store(item.copy())
                if (rest.count < item.count) {
                    contents[slot] = rest
                    changed = true
                }
                if (!rest.isEmpty) left = true
            }
            if (!changed) continue
            taken = true
            mailbox.setItem(index, if (contents.all { it.isEmpty }) ItemStack.EMPTY
                else mail.copy().also { it[DataComponents.CONTAINER] = ItemContainerContents.fromItems(contents) })
        }
        return Result(taken, left)
    }

    /** 红包有祝福语，留给玩家亲手拆；别的模组的邮件不认识，不动。 */
    private fun opens(mail: ItemStack) = (mail.item is ParcelItem || mail.item is LetterItem) && !isPersonal(mail)

    /** 信封里的明信片、套在里面的邮件和线索物品不算货物。 */
    private fun isGoods(item: ItemStack) = item.item !is IMailItem && !isPersonal(item)

    /** 自选奖励的回执，以及右键后才解锁标签的线索物品。 */
    private fun isPersonal(stack: ItemStack) = ChoiceRewardSavedData.hasChoiceMarker(stack) ||
        stack[DataComponents.CUSTOM_DATA]?.contains("ContactQuestsUnlockTags") == true

    /** 包裹里的每一格，空格也算。 */
    fun contents(mail: ItemStack): NonNullList<ItemStack> {
        val contents = mail.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY)
        val size = maxOf((mail.item as? IPackageItem)?.capacity ?: 0, contents.slots)
        return NonNullList.withSize(size, ItemStack.EMPTY).also(contents::copyInto)
    }
}
