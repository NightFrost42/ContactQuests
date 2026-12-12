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

    fun duration(seconds: Long): String {
        return if (seconds < 60) Component.translatable("contactquests.mail.seconds", seconds).string
        else Component.translatable("contactquests.mail.minutes", seconds / 60, seconds % 60).string
    }

    fun eta(task: ContactTask): Component {
        val left = (pending[task.id]?.due ?: 0) - clock
        return if (left > 0) Component.translatable("contactquests.mail.next", duration((left + 19) / 20))
        else Component.translatable("contactquests.mail.processing")
    }
}
