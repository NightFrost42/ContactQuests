package com.creeperyang.contactquests.quest.task

import com.creeperyang.contactquests.client.ClientMailStatus
import com.creeperyang.contactquests.order.OrderMarks
import com.creeperyang.contactquests.config.ContactConfig
import com.creeperyang.contactquests.config.RecipientConfig
import dev.ftb.mods.ftblibrary.config.ConfigGroup
import dev.ftb.mods.ftblibrary.icon.Icon
import dev.ftb.mods.ftblibrary.icon.IconAnimation
import dev.ftb.mods.ftblibrary.icon.ItemIcon
import dev.ftb.mods.ftblibrary.ui.Button
import dev.ftb.mods.ftblibrary.util.TooltipList
import dev.ftb.mods.ftbquests.client.gui.CustomToast
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.TeamData
import dev.ftb.mods.ftbquests.quest.task.Task
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.core.HolderLookup
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.neoforged.api.distmarker.Dist
import net.neoforged.api.distmarker.OnlyIn
import java.util.function.Predicate
import kotlin.math.max
import kotlin.math.min

abstract class ContactTask(id: Long, quest: Quest) : Task(id, quest), Predicate<ItemStack> {

    var targetAddressee: String = ContactConfig.defaultTargetAddressee.get()
    var count: Long = 1

    override fun getMaxProgress(): Long = count

    /** 要寄的东西，不含数量，例如“铁锭”。 */
    abstract fun itemName(): Component

    /** 要寄的东西和数量，例如“铁锭 ×64”。 */
    fun contentName(): Component = contentName(count)

    fun contentName(amount: Long): Component =
        if (amount > 1) Component.empty().append(itemName()).append(" ×$amount") else itemName()

    /** 要求按顺序完成的任务里，是否已经轮到这一项。 */
    fun isNext(teamData: TeamData): Boolean = checkTaskSequence(teamData)

    /** 作者没写标题时，直接说明寄什么、寄给谁。 */
    override fun getAltTitle(): Component =
        if (targetAddressee.isBlank()) contentName()
        else Component.translatable("contactquests.task.title", targetAddressee, contentName())

    /** 通讯录、手动寄件、机器试算和实际收件共用同一套判定。 */
    fun canReceive(teamData: TeamData): Boolean =
        !teamData.isLocked && !teamData.isCompleted(this) && teamData.canStartTasks(quest) &&
            !OrderMarks.closed(quest) && isNext(teamData)

    /** 重新放回任务书的旧订单只恢复了完成状态，角标仍按做完显示。 */
    override fun formatProgress(teamData: TeamData, progress: Long): String =
        super.formatProgress(teamData, if (teamData.isCompleted(this)) maxProgress else progress)

    fun getAmountNeeded(teamData: TeamData): Long {
        return max(0L, count - teamData.getProgress(this))
    }

    fun insert(teamData: TeamData, stack: ItemStack, simulate: Boolean, needTest: Boolean = true): ItemStack {
        val test = if (needTest) {
            test(stack)
        } else true
        if (test && canReceive(teamData)) {
            val add = min(stack.count.toLong(), count - teamData.getProgress(this))

            if (add > 0L) {
                if (!simulate && teamData.file.isServerSide) {
                    teamData.addProgress(this, add)
                }

                val copy = stack.copy()
                copy.count = (stack.count - add).toInt()
                return copy
            }
        }
        return stack
    }

    override fun writeData(nbt: CompoundTag, provider: HolderLookup.Provider) {
        super.writeData(nbt, provider)
        nbt.putString("TargetAddressee", targetAddressee)
        if (count > 1) nbt.putLong("count", count)
    }

    override fun readData(nbt: CompoundTag, provider: HolderLookup.Provider) {
        super.readData(nbt, provider)
        targetAddressee = nbt.getString("TargetAddressee")
        count = max(nbt.getLong("count"), 1L)
    }

    override fun writeNetData(buffer: RegistryFriendlyByteBuf) {
        super.writeNetData(buffer)
        buffer.writeUtf(targetAddressee)
        buffer.writeVarLong(count)
    }

    override fun readNetData(buffer: RegistryFriendlyByteBuf) {
        super.readNetData(buffer)
        targetAddressee = buffer.readUtf()
        count = buffer.readVarLong()
    }

    @OnlyIn(Dist.CLIENT)
    override fun fillConfigGroup(config: ConfigGroup) {
        super.fillConfigGroup(config)
        config.add("target_addressee", RecipientConfig(), targetAddressee, { targetAddressee = it }, ContactConfig.defaultTargetAddressee.get())
            .setNameKey("contactquest.task.parcel.recipient_setting").setOrder(1)
        config.addLong("count", count, { v: Long? -> count = v!! }, 1, 1, Long.MAX_VALUE).setOrder(3)
    }

    @OnlyIn(Dist.CLIENT)
    override fun onButtonClicked(button: Button?, canClick: Boolean) {
        button!!.playClickSound()

        val validItems = getValidDisplayItems().filter {
            !it.isEmpty && it.item != Items.AIR && it.count > 0
        }.toMutableList()

        if (validItems.isEmpty() && !allowsEmptyDisplayItems()) {
            Minecraft.getInstance().toasts.addToast(
                CustomToast(
                    Component.translatable("contactquest.task.no_valid_items"),
                    ItemIcon.getItemIcon("ftbquests:missing_item"),
                    Component.translatable("contactquest.task.error_check")
                )
            )
        } else {
            openTaskGui(validItems)
        }
    }

    abstract fun getValidDisplayItems(): MutableList<ItemStack>

    protected open fun allowsEmptyDisplayItems(): Boolean = false

    @OnlyIn(Dist.CLIENT)
    abstract fun openTaskGui(validItems: MutableList<ItemStack>)

    @OnlyIn(Dist.CLIENT)
    override fun addMouseOverText(list: TooltipList, teamData: TeamData) {
        list.blankLine()
        list.add(ClientMailStatus.summary(this, teamData).copy().withStyle(ChatFormatting.AQUA))
        if (ClientMailStatus.pending(this, teamData) > 0) {
            list.add(ClientMailStatus.eta(this).copy().withStyle(ChatFormatting.GOLD))
        }
        ClientMailStatus.deadline(quest)?.let { list.add(it.copy().withStyle(ChatFormatting.GOLD)) }
        list.add(
            Component.translatable("contactquest.task.click_to_submit")
                .withStyle(ChatFormatting.YELLOW, ChatFormatting.UNDERLINE)
        )
    }

    @OnlyIn(Dist.CLIENT)
    override fun getAltIcon(): Icon? {
        val icons = ArrayList<Icon?>()
        for (stack in getValidDisplayItems()) {
            val copy = stack.copy()
            copy.count = 1
            val icon = ItemIcon.getItemIcon(copy)
            if (!icon.isEmpty) icons.add(icon)
        }

        if (icons.isEmpty()) {
            return ItemIcon.getItemIcon("ftbquests:missing_item")
        }
        return IconAnimation.fromList(icons, false)
    }

}
