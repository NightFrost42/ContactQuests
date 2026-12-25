package com.creeperyang.contactquests.client

import com.creeperyang.contactquests.network.MailPageMessage
import com.creeperyang.contactquests.network.TaskTransitMessage
import com.creeperyang.contactquests.quest.task.ContactTask
import dev.ftb.mods.ftbquests.quest.TeamData
import net.minecraft.client.Minecraft
import net.minecraft.network.chat.Component
import java.util.UUID

object ClientMailStatus {
    private data class Transit(val amount: Long, val due: Long)
    private val pending = mutableMapOf<Long, Transit>()
    private var team: UUID? = null
    var page: MailPageMessage? = null
        private set
    val clock: Long get() = Minecraft.getInstance().level?.gameTime ?: 0

    fun clear() {
        pending.clear()
        team = null
        page = null
    }

    fun update(message: TaskTransitMessage) {
        if (message.reset || message.team != team) clear()
        team = message.team
        val now = clock
        message.rows.forEach {
            if (it.amount > 0) pending[it.task] = Transit(it.amount, now + it.ticks)
            else pending.remove(it.task)
        }
    }

    fun receivePage(value: MailPageMessage) {
        if (value.team == team) page = value
    }

    fun pending(task: ContactTask, data: TeamData): Long =
        if (team == data.teamId) pending[task.id]?.amount ?: 0 else 0

    fun remaining(task: ContactTask, data: TeamData): Long =
        (task.getAmountNeeded(data) - pending(task, data)).coerceAtLeast(0)

    fun summary(task: ContactTask, data: TeamData): Component =
        Component.translatable("contactquests.mail.progress", data.getProgress(task), task.count,
            pending(task, data), remaining(task, data))

    /** 还要等多久，精确到秒。 */
    fun duration(seconds: Long): String = when {
        seconds < 60 -> time("seconds", seconds)
        seconds % 60 == 0L && seconds < 3600 -> time("whole_minutes", seconds / 60)
        seconds < 3600 -> time("minutes", seconds / 60, seconds % 60)
        else -> time("hours_minutes", seconds / 3600, seconds % 3600 / 60)
    }

    /** 过去了多久，只说最大的单位。 */
    fun roughly(seconds: Long): String = when {
        seconds < 60 -> time("seconds", seconds)
        seconds < 3600 -> time("whole_minutes", seconds / 60)
        seconds < 86400 -> time("hours", seconds / 3600)
        else -> time("days", seconds / 86400)
    }

    private fun time(key: String, vararg values: Any) = Component.translatable("contactquests.mail.$key", *values).string

    fun eta(task: ContactTask): Component {
        val left = (pending[task.id]?.due ?: 0) - clock
        return if (left > 0) Component.translatable("contactquests.mail.next", duration((left + 19) / 20))
        else Component.translatable("contactquests.mail.processing")
    }
}
