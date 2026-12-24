package com.creeperyang.contactquests.client.util

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.client.ClientMailStatus
import com.creeperyang.contactquests.mixin.RedPacketEnvelopeScreenAccessor
import com.creeperyang.contactquests.quest.task.RedPacketTask
import com.flechazo.contact.client.gui.screen.RedPacketEnvelopeScreen
import com.flechazo.contact.common.screenhandler.RedPacketEnvelopeScreenHandler
import dev.ftb.mods.ftbquests.client.ClientQuestFile
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.ClickType
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.api.distmarker.OnlyIn
import net.minecraftforge.eventbus.api.SubscribeEvent
import net.minecraftforge.event.TickEvent

@OnlyIn(Dist.CLIENT)
object RedPacketAutoFiller : BaseAutoFiller<RedPacketTask>() {

    private enum class State { IDLE, PICKUP_SOURCE, DEPOSIT, RETURN_REST }

    private const val CLICKS_PER_TICK = 4

    private var currentState = State.IDLE
    private var currentSourceSlot = -1
    private var itemsToDeposit = 0
    private var blessingWritten = false

    override fun resetState() {
        currentState = State.IDLE
        currentSourceSlot = -1
        itemsToDeposit = 0
        blessingWritten = false
        actionDelay = 0
    }

    override fun isValidScreen(screen: Screen?): Boolean {
        return screen is RedPacketEnvelopeScreen
    }

    @SubscribeEvent
    override fun onClientTick(event: TickEvent.ClientTickEvent) {
        super.onClientTick(event)
    }

    override fun runLogic(mc: Minecraft, player: Player, screen: Screen) {
        val menu = (screen as RedPacketEnvelopeScreen).menu
        when (currentState) {
            State.IDLE -> handleIdleState(mc, screen, menu, player)
            State.PICKUP_SOURCE -> handlePickupSource(mc, menu, player)
            State.DEPOSIT -> handleDeposit(mc, menu, player)
            State.RETURN_REST -> handleReturnRest(mc, menu, player)
        }
    }

    private fun handleIdleState(
        mc: Minecraft, screen: RedPacketEnvelopeScreen, menu: RedPacketEnvelopeScreenHandler, player: Player
    ) {
        if (!player.containerMenu.carried.isEmpty) return

        val task = taskData
        val needed = amountNeeded()
        if (task == null || needed <= 0) {
            finishTask("任务无效或已完成")
            return
        }

        if (!blessingWritten) {
            blessingWritten = true
            if (writeBlessing(task, screen, menu, player)) {
                actionDelay = 2
                return
            }
        }

        if (task.itemStack.isEmpty) {
            finishTask("物品种类不限，由玩家自行放入")
            return
        }

        val target = menu.getSlot(0)
        val present = target.item
        val stillNeeded = needed - present.count
        if (!present.isEmpty) {
            if (!task.checkContent(present)) {
                stop(player, Component.translatable("contactquests.autofill.wrong_item"))
                return
            }
            if (stillNeeded <= 0) {
                finishTask("需求已满足")
                return
            }
            if (FillSlots.room(target, present) == 0) {
                stop(player, Component.translatable("contactquests.autofill.envelope_full", stillNeeded))
                return
            }
        }

        val source = (RedPacketEnvelopeScreenHandler.CONTENT_COUNT until menu.slots.size).firstOrNull {
            val stack = menu.getSlot(it).item
            !stack.isEmpty && task.checkContent(stack) && FillSlots.room(target, stack) > 0
        }
        if (source == null) {
            stop(player, Component.translatable("contactquests.autofill.missing", stillNeeded))
            return
        }

        if (!beginTransfer(player, present.count)) return
        val stack = menu.getSlot(source).item
        val amount = FillSlots.amount(target, stack, stillNeeded)
        if (stack.count <= amount) {
            click(mc, menu.containerId, source, 0, ClickType.QUICK_MOVE, player)
        } else {
            currentSourceSlot = source
            itemsToDeposit = amount
            currentState = State.PICKUP_SOURCE
        }
        actionDelay = 1
    }

    /** 写入任务要求的祝福语。任务没有要求时保留玩家写的内容；返回是否改动了文字。 */
    private fun writeBlessing(
        task: RedPacketTask, screen: RedPacketEnvelopeScreen, menu: RedPacketEnvelopeScreenHandler, player: Player
    ): Boolean {
        val blessing = RedPacketTask.normalizeBlessing(task.getResolvedText(ClientQuestFile.INSTANCE.selfTeamData, player))
        if (blessing.isEmpty() || menu.blessings == blessing) return false
        // 输入框只能显示一行 64 字，封装时发送的是容器里的完整祝福语。
        val box = (screen as? RedPacketEnvelopeScreenAccessor)?.`contactQuests$getBlessingsBox`()
        if (box != null) box.value = blessing.replace('\n', ' ')
        else ContactQuests.warn("The red packet blessing box is not accessible; only the saved text was filled in")
        menu.blessings = blessing
        return true
    }

    private fun handlePickupSource(mc: Minecraft, menu: RedPacketEnvelopeScreenHandler, player: Player) {
        click(mc, menu.containerId, currentSourceSlot, 0, ClickType.PICKUP, player)
        currentState = State.DEPOSIT
        actionDelay = 1
    }

    private fun handleDeposit(mc: Minecraft, menu: RedPacketEnvelopeScreenHandler, player: Player) {
        val carried = player.containerMenu.carried
        if (carried.isEmpty) {
            itemsToDeposit = 0
            currentState = State.IDLE
            return
        }

        val target = menu.getSlot(0)
        val stillNeeded = if (taskData?.checkContent(carried) == true) {
            FillSlots.amount(target, carried, amountNeeded() - target.item.count)
        } else 0
        itemsToDeposit = minOf(itemsToDeposit, stillNeeded)

        var clicksThisTick = 0
        while (itemsToDeposit > 0 && clicksThisTick < CLICKS_PER_TICK) {
            click(mc, menu.containerId, 0, 1, ClickType.PICKUP, player)
            itemsToDeposit--
            clicksThisTick++
        }

        if (itemsToDeposit <= 0) {
            currentState = if (player.containerMenu.carried.isEmpty) State.IDLE else State.RETURN_REST
        }
    }

    private fun handleReturnRest(mc: Minecraft, menu: RedPacketEnvelopeScreenHandler, player: Player) {
        click(mc, menu.containerId, currentSourceSlot, 0, ClickType.PICKUP, player)
        currentState = State.IDLE
        actionDelay = 1
    }

    private fun amountNeeded(): Long {
        val task = taskData ?: return 0
        val teamData = ClientQuestFile.INSTANCE?.selfTeamData ?: return 0
        return if (teamData.isCompleted(task)) 0 else ClientMailStatus.remaining(task, teamData)
    }
}
