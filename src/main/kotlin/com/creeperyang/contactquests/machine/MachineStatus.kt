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
    GOODS(ChatFormatting.GREEN),
    WAITING(ChatFormatting.GREEN),
    NO_POSTBOX(ChatFormatting.RED),
    NO_RECIPIENT(ChatFormatting.GOLD),
    UNKNOWN_RECIPIENT(ChatFormatting.RED),
    AI_RECIPIENT(ChatFormatting.RED),
    NOT_NEEDED(ChatFormatting.GOLD),
    WRAPPING(ChatFormatting.RED),
    NOT_MAIL(ChatFormatting.RED),
    BY_HAND(ChatFormatting.RED),
    /** 以下只在装了派件升级时出现。 */
    NO_TASK(ChatFormatting.GOLD),
    NO_PINNED(ChatFormatting.GOLD),
    UNWANTED(ChatFormatting.GOLD),
    NO_ROOM(ChatFormatting.GOLD)
}

/** 右键、界面和 Jade 上显示的那句话：正在做什么，或者为什么没有动。 */
class MachineStatus(val state: MachineState, vararg val args: Any) {
    /** 正在为哪个任务备货，0 表示没有。 */
    var quest = 0L

    /** 补充说明，例如跳过了哪些任务。 */
    val notes = mutableListOf<Component>()

    fun text(): MutableComponent = Component.translatable("contactquests.machine.state." + state.name.lowercase(), *args).withStyle(state.color)

    fun note(key: String, vararg args: Any) = apply {
        notes.add(Component.translatable("contactquests.machine.note.$key", *args).withStyle(ChatFormatting.GRAY))
    }
}
