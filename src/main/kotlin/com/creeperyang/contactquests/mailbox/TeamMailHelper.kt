package com.creeperyang.contactquests.mailbox

import com.flechazo.contact.common.handler.MailboxManager
import com.flechazo.contact.platform.PlatformHelper
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.item.ItemStack
import java.util.UUID

/** 负责将任务奖励包裹或回信物品直接投递到指定 FTB 团队绑定的 Contact 邮箱，并通知在线成员。 */
object TeamMailHelper {

    @JvmOverloads
    fun sendParcelToTeam(
        level: ServerLevel,
        teamId: UUID,
        content: ItemStack,
        senderName: String = "Quest System",
        preserveSender: Boolean = false
    ): String? {
        val pos = PlatformHelper.getMailboxPos(teamId) ?: return "message.contact.mailbox.no_owner"

        if (PlatformHelper.isMailboxFull(teamId)) {
            return "message.contact.mailbox.full"
        }

        val toSend = content.copy()

        if (!preserveSender) toSend.orCreateTag.putString("Sender", senderName)
        // Contact 的 addMailboxContents 会给编号相同的玩家立刻弹一次提示，单人队伍正是这样，会和合并后的提示重复。
        val mailbox = PlatformHelper.getMailboxContents(teamId)
        mailbox.setItem((0 until mailbox.containerSize).first { mailbox.getItem(it).isEmpty }, toSend)
        PlatformHelper.setMailboxContents(teamId, mailbox)

        val mailboxLevel = level.server.getLevel(pos.dimension())
        if (mailboxLevel != null && mailboxLevel.hasChunkAt(pos.pos())) {
            MailboxManager.updateState(mailboxLevel, pos.pos())
        }

        MailArrivals.add(level.server, teamId, senderName)
        return null
    }
}
