package com.creeperyang.contactquests.order

import net.minecraft.server.MinecraftServer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** 判断该不该更换订单时用的两种时间：游戏时间和现实时间。 */
class OrderTime(val dayTime: Long, val millis: Long, val zone: ZoneId) {
    companion object {
        fun now(server: MinecraftServer) = OrderTime(server.overworld().dayTime, System.currentTimeMillis(), ZoneId.systemDefault())
    }
}

/** 多久一换。[inGame] 时按游戏里的天数，在天亮时更换；否则按现实小时，整天的倍数在服务器当地零点更换。 */
class OrderPeriod(val inGame: Boolean, val length: Int) {
    private val span = if (inGame) length * DAY else length * HOUR

    /** 记在存档里，用来发现作者改了周期。 */
    val id = (if (inGame) "days " else "hours ") + length

    fun now(time: OrderTime): Long = if (inGame) time.dayTime else time.millis

    /** 下一次更换的时间。总是落在固定的整点上，所以服务器关多久都不会让更换时间越来越晚。 */
    fun next(time: OrderTime): Long {
        if (inGame) return (Math.floorDiv(time.dayTime, span) + 1) * span
        val here = Instant.ofEpochMilli(time.millis).atZone(time.zone)
        if (length % 24 == 0) {
            // 1970-01-05 是星期一，所以 168 小时的订单在星期一更换。
            val days = length / 24L
            val today = here.toLocalDate().toEpochDay() - MONDAY
            return LocalDate.ofEpochDay((Math.floorDiv(today, days) + 1) * days + MONDAY).atStartOfDay(time.zone).toInstant().toEpochMilli()
        }
        val offset = here.offset.totalSeconds * 1000L
        return (Math.floorDiv(time.millis + offset, span) + 1) * span - offset
    }

    /** [due] 比一个周期还远，说明时间被往回调过。夏令时会让一天多出一小时。 */
    fun tooFar(due: Long, time: OrderTime): Boolean = due - now(time) > span + if (inGame) 0 else HOUR

    companion object {
        const val DAY = 24000L
        const val HOUR = 3600_000L
        private const val MONDAY = 4L
    }
}
