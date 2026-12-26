package com.creeperyang.contactquests.order

import com.creeperyang.contactquests.bridge.IQuestExtension
import dev.ftb.mods.ftbquests.quest.Quest
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent

/** 截止时间和“已截止”写在任务自己的设置里，随任务一起发给客户端，两边都从这里读。 */
object OrderMarks {
    /** 已截止的订单要求这个谁也没有的标签，所以没有寄过的队伍看不到它。 */
    const val CLOSED = "cq_order_closed"
    private const val DAY = "cq_order_day_"
    private const val TIME = "cq_order_time_"

    internal fun deadline(period: OrderPeriod, due: Long): String =
        if (period.inGame) DAY + due / OrderPeriod.DAY else TIME + due / 1000

    /** 已经截止，不再收新的寄件。 */
    @JvmStatic
    fun closed(quest: Quest): Boolean = CLOSED in ((quest as Any) as? IQuestExtension)?.`contactQuests$getRequiredTags`().orEmpty()

    internal fun expired(quest: Quest, dayTime: Long, millis: Long) = quest.tags.any { tag ->
        when {
            tag.startsWith(DAY) -> tag.removePrefix(DAY).toLongOrNull()?.let { dayTime >= it * OrderPeriod.DAY } == true
            tag.startsWith(TIME) -> tag.removePrefix(TIME).toLongOrNull()?.let { millis >= it * 1000 } == true
            else -> false
        }
    }

    /** 给玩家看的截止说明；不是轮换订单时为 null。 */
    @JvmStatic
    fun note(quest: Quest, dayTime: Long, millis: Long): MutableComponent? {
        if (closed(quest)) return Component.translatable("contactquests.order.closed")
        for (tag in quest.tags) {
            val (inGame, end) = when {
                tag.startsWith(DAY) -> true to (tag.removePrefix(DAY).toLongOrNull() ?: continue) * OrderPeriod.DAY
                tag.startsWith(TIME) -> false to (tag.removePrefix(TIME).toLongOrNull() ?: continue) * 1000
                else -> continue
            }
            val seconds = if (inGame) (end - dayTime + 19) / 20 else (end - millis + 999) / 1000
            return if (seconds <= 0) Component.translatable("contactquests.order.closing")
                else Component.translatable(if (inGame) "contactquests.order.left_in_game" else "contactquests.order.left", duration(seconds))
        }
        return null
    }

    /** 还要多久，只说最大的两个单位。 */
    fun duration(seconds: Long): Component = when {
        seconds < 60 -> time("seconds", seconds)
        seconds < 3600 && seconds % 60 == 0L -> time("whole_minutes", seconds / 60)
        seconds < 3600 -> time("minutes", seconds / 60, seconds % 60)
        seconds < 86400 -> time("hours_minutes", seconds / 3600, seconds % 3600 / 60)
        seconds % 86400 < 3600 -> time("days", seconds / 86400)
        else -> time("days_hours", seconds / 86400, seconds % 86400 / 3600)
    }

    private fun time(key: String, vararg values: Any) = Component.translatable("contactquests.mail.$key", *values)
}
