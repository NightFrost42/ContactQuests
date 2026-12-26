package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.data.ChoiceRewardSavedData
import com.flechazo.contact.common.item.IMailItem
import com.flechazo.contact.common.item.LetterItem
import com.flechazo.contact.common.item.ParcelItem
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.ListTag
import net.minecraft.nbt.Tag
import net.minecraft.world.Container
import net.minecraft.world.item.ItemStack

/**
 * 把信箱里的包裹和信件看成一排货物格子。这里不存东西：看到的就是信箱里的，机器来取时才真正从包裹里拿出来。
 * 每件邮件固定占 [PER_MAIL] 格，取走一件不会让别的换位置。明信片、红包和要玩家亲手处理的邮件看不到，也取不走。
 */
internal class MailboxGoods(private val mailbox: Container) {
    /** 第 [slot] 格的货物，是副本。 */
    operator fun get(slot: Int): ItemStack {
        val mail = mail(slot) ?: return ItemStack.EMPTY
        val contents = contents(mail)
        return contents.getOrNull(find(contents, slot)) ?: ItemStack.EMPTY
    }

    /** 从第 [slot] 格取出最多 [amount] 个。取空的包裹消失。 */
    fun take(slot: Int, amount: Int): ItemStack {
        val mail = mail(slot) ?: return ItemStack.EMPTY
        val contents = contents(mail).toList()
        val item = contents.getOrNull(find(contents, slot)) ?: return ItemStack.EMPTY
        val taken = item.split(minOf(amount, item.maxStackSize))
        if (taken.isEmpty) return taken
        mailbox.setItem(slot / PER_MAIL, if (contents.all { it.isEmpty }) ItemStack.EMPTY else mail.copy().also { write(it, contents) })
        return taken
    }

    /** 还有几件邮件里有货物。 */
    fun mails(): Int = (0 until minOf(mailbox.containerSize, MAILS)).count { index -> mailbox.getItem(index).let { opens(it) && contents(it).any(::isGoods) } }

    /** 全部货物，一格一份。 */
    fun all(): Sequence<ItemStack> = (0 until SLOTS).asSequence().map(::get).filter { !it.isEmpty }

    private fun mail(slot: Int) = (slot / PER_MAIL).takeIf { slot >= 0 && it < mailbox.containerSize }?.let(mailbox::getItem)?.takeIf(::opens)

    /** 包裹只有四格。别的模组塞了更多东西时，剩下的轮流出现在最后一格。没有时返回 -1。 */
    private fun find(contents: List<ItemStack>, slot: Int): Int {
        val column = slot % PER_MAIL
        return if (column < PER_MAIL - 1) column.takeIf { isGoods(contents.getOrElse(it) { ItemStack.EMPTY }) } ?: -1
            else (column until contents.size).firstOrNull { isGoods(contents[it]) } ?: -1
    }

    companion object {
        private const val PER_MAIL = 4
        /** Contact 的信箱能放的邮件数。 */
        const val MAILS = 24
        const val SLOTS = MAILS * PER_MAIL

        /** 红包有祝福语，留给玩家亲手拆；别的模组的邮件不认识，不动。 */
        private fun opens(mail: ItemStack) = (mail.item is ParcelItem || mail.item is LetterItem) && !isPersonal(mail)

        /** 信封里的明信片、套在里面的邮件和线索物品不算货物。 */
        private fun isGoods(item: ItemStack) = !item.isEmpty && item.item !is IMailItem && !isPersonal(item)

        /** 自选奖励的回执，以及右键后才解锁标签的线索物品。 */
        private fun isPersonal(stack: ItemStack) = ChoiceRewardSavedData.hasChoiceMarker(stack) ||
            stack.tag?.contains("ContactQuestsUnlockTags") == true

        /** 包裹里的每一格，取空的格也算。漏斗会反复来问，所以问到哪一格才读哪一格，每次读出来的都是新的一份。 */
        private fun contents(mail: ItemStack): List<ItemStack> {
            val contents = mail.tag?.getList("parcel", Tag.TAG_COMPOUND.toInt()) ?: return emptyList()
            return object : AbstractList<ItemStack>() {
                override val size get() = contents.size
                override fun get(index: Int): ItemStack = ItemStack.of(contents.getCompound(index))
            }
        }

        /** 取空的格留一个空位，后面的才不会往前挪。Contact 打开包裹时会跳过空位。 */
        private fun write(mail: ItemStack, contents: List<ItemStack>) {
            mail.orCreateTag.put("parcel", ListTag().apply { contents.forEach { add(it.save(CompoundTag())) } })
        }
    }
}
