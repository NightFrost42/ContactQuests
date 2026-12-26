package com.creeperyang.contactquests.client.util

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.compat.contact.ContactCompat
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.player.Player
import net.minecraft.world.inventory.AbstractContainerMenu
import net.minecraft.world.inventory.ClickType
import net.minecraftforge.api.distmarker.Dist
import net.minecraftforge.api.distmarker.OnlyIn
import net.minecraftforge.event.TickEvent

@OnlyIn(Dist.CLIENT)
abstract class BaseAutoFiller<T> {

    protected var taskData: T? = null
    protected var isTaskScheduled = false
    protected var actionDelay = 0
    private var awaitingScreenTicks = 0
    private var boundScreen: Screen? = null
    private var boundMenu: AbstractContainerMenu? = null
    private var boundContainerId = -1
    private var lastFilled = -1

    // 服务器短时掉速时，客户端仍以正常速度计时。只放宽首次等界面的窗口，绑定后的关闭立即取消。
    private val maxTimeoutTicks = 200
    private var waitingPlayer: Player? = null
    private var waitingSlot = -1

    protected open val checkContainerId: Boolean = true

    fun schedule(data: T) {
        ContactQuests.debug("${this.javaClass.simpleName}: 任务已调度")
        this.taskData = data
        this.isTaskScheduled = true
        this.actionDelay = 0
        clearBinding()
        resetState()
    }

    protected open fun finishTask(reason: String) {
        ContactQuests.debug("${this.javaClass.simpleName}: 任务结束 ($reason)")
        isTaskScheduled = false
        taskData = null
        clearBinding()
        resetState()
    }

    /** 没能填完时停止，并把原因告诉玩家。 */
    protected fun stop(player: Player, reason: Component) {
        player.sendSystemMessage(reason.copy().withStyle(ChatFormatting.YELLOW))
        manualHelp()?.let(player::sendSystemMessage)
        finishTask(reason.string)
    }

    /** 自动填写失败后，帮助玩家手动完成的附加提示。 */
    protected open fun manualHelp(): Component? = null

    /**
     * 每次搬运前调用，[filled] 为容器内已有的数量。
     * 上一次搬运后数量没有增加，说明格子拒收，此时停止并返回 false，避免无限重复点击。
     */
    protected fun beginTransfer(player: Player, filled: Int): Boolean {
        if (filled <= lastFilled) {
            stop(player, Component.translatable("contactquests.autofill.rejected"))
            return false
        }
        lastFilled = filled
        return true
    }

    private fun clearBinding() {
        lastFilled = -1
        awaitingScreenTicks = 0
        waitingPlayer = null
        waitingSlot = -1
        boundScreen = null
        boundMenu = null
        boundContainerId = -1
    }

    fun onScreenClosed(screen: Screen) {
        // 玩家可能在相邻两个客户端 tick 之间快速关闭并重开同类信件界面。
        if (isTaskScheduled && (screen === boundScreen ||
                    ContactCompat.call(ContactCompat.Feature.AUTO_FILL, true) { isValidScreen(screen) })) {
            finishTask("原寄件界面已关闭")
        }
    }

    protected abstract fun resetState()

    protected abstract fun isValidScreen(screen: net.minecraft.client.gui.screens.Screen?): Boolean

    protected abstract fun runLogic(mc: Minecraft, player: Player, screen: net.minecraft.client.gui.screens.Screen)

    open fun onClientTick(event: TickEvent.ClientTickEvent) {
        if (event.phase != TickEvent.Phase.END || !isTaskScheduled) return
        if (ContactCompat.call(ContactCompat.Feature.AUTO_FILL, false) { advance(); true }) return
        Minecraft.getInstance().player?.let { stop(it, ContactCompat.unavailable(listOf(ContactCompat.Feature.AUTO_FILL))) }
            ?: finishTask("Contact 界面已改变")
    }

    private fun advance() {
        val mc = Minecraft.getInstance()
        val player = mc.player ?: run {
            finishTask("玩家已离开世界")
            return
        }
        val currentScreen = mc.screen
        if (boundScreen == null) {
            if (waitingPlayer == null) {
                waitingPlayer = player
                waitingSlot = player.inventory.selected
            } else if (waitingPlayer !== player || waitingSlot != player.inventory.selected) {
                finishTask("等待期间玩家或手持栏位已更换")
                return
            }
        }

        if (boundScreen != null && (currentScreen !== boundScreen ||
                    checkContainerId && (player.containerMenu !== boundMenu ||
                    player.containerMenu.containerId != boundContainerId))) {
            finishTask("寄件界面或容器已更换")
            return
        }

        if (!isValidScreen(currentScreen) || checkContainerId &&
            (player.containerMenu.containerId == 0 ||
                    (currentScreen as? AbstractContainerScreen<*>)?.menu !== player.containerMenu)) {
            // 预填调度早于 Contact 原生延迟打开界面的时机，此处使用独立等待计时器，避免正常点击延时耗尽超时额度。
            if (++awaitingScreenTicks > maxTimeoutTicks) {
                stop(player, Component.translatable("contactquests.autofill.not_opened"))
            }
            return
        }

        if (boundScreen == null) {
            boundScreen = currentScreen
            boundMenu = player.containerMenu
            boundContainerId = player.containerMenu.containerId
            awaitingScreenTicks = 0
        }

        if (actionDelay > 0) {
            actionDelay--
            return
        }

        runLogic(mc, player, currentScreen!!)
    }

    protected fun click(mc: Minecraft, containerId: Int, slotId: Int, button: Int, type: ClickType, player: Player) {
        mc.gameMode?.handleInventoryMouseClick(containerId, slotId, button, type, player)
    }
}
