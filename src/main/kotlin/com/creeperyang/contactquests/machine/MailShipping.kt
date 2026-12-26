package com.creeperyang.contactquests.machine

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.data.MailSender
import com.creeperyang.contactquests.data.RewardDistributionManager
import com.creeperyang.contactquests.data.TaskMailAllocator
import com.creeperyang.contactquests.data.DataManager
import dev.ftb.mods.ftbquests.quest.TeamData
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.ItemStack

/** 替一支队伍寄件。之后的运送、记录和退回与玩家亲手寄的邮件相同。 */
internal class MailShipping(val level: ServerLevel, val data: TeamData, val sender: MailSender) {
    fun allocate(recipient: String, mail: PackedMail) = DataManager.allocate(sender, data, mail.mail, mail.items, recipient)

    /** 寄出 [mails]，[allocate] 返回每封里没有用上的物品。用不上的物品合在一起，只算寄错一次。 */
    fun send(recipient: String, mails: List<PackedMail>, allocate: (PackedMail) -> List<ItemStack>) {
        val waiting = ArrayDeque(mails)
        val surplus = mutableListOf<ItemStack>()
        try {
            while (waiting.isNotEmpty()) {
                surplus.addAll(allocate(waiting.first()))
                waiting.removeFirst()
            }
            if (surplus.isEmpty()) return
            val delay = mails.maxOf { TaskMailAllocator.calculateEffectiveSendTime(level, recipient, it.mail) }
            TaskMailAllocator.receiveSurplus(sender, data.teamId, recipient, surplus, delay, mails.first().mail)
        } catch (error: Throwable) {
            // 物品已经离开寄件台，出错时必须退回，不能丢。
            (waiting.flatMap { it.items } + surplus).forEach {
                RewardDistributionManager.distributeTo(sender.id, data.teamId, it, recipient, false)
            }
            if (error !is Exception) throw error
            ContactQuests.error("Could not finish an automatic mailing to %s; the items were returned", recipient, error)
        }
    }
}
