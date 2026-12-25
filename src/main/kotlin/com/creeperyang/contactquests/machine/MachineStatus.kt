package com.creeperyang.contactquests.machine

import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/** 取件台和寄件台此刻的情况。 */
enum class MachineState(val color: ChatFormatting) {
    READY(ChatFormatting.GREEN),
    UNAVAILABLE(ChatFormatting.RED),
    DISABLED(ChatFormatting.RED),
    UNBOUND(ChatFormatting.RED),
    NO_TEAM(ChatFormatting.RED),
    NO_MAILBOX(ChatFormatting.RED),
    OTHER_MAILBOX(ChatFormatting.RED),
    FULL(ChatFormatting.GOLD),
    WAITING(ChatFormatting.GREEN),
    NO_POSTBOX(ChatFormatting.RED),
    NO_RECIPIENT(ChatFormatting.GOLD),
    UNKNOWN_RECIPIENT(ChatFormatting.RED),
    AI_RECIPIENT(ChatFormatting.RED),
    NOT_NEEDED(ChatFormatting.GOLD),
    WRAPPING(ChatFormatting.RED),
    NOT_MAIL(ChatFormatting.RED),
    BY_HAND(ChatFormatting.RED)
}

/** 右键、界面和 Jade 上显示的那句话：正在做什么，或者为什么没有动。 */
class MachineStatus(val state: MachineState, vararg val args: Any) {
    fun text(): MutableComponent = Component.translatable("contactquests.machine.state." + state.name.lowercase(), *args).withStyle(state.color)
}
