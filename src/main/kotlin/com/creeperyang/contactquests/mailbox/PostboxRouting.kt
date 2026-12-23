package com.creeperyang.contactquests.mailbox

import com.creeperyang.contactquests.compat.contact.ContactCompat
import com.creeperyang.contactquests.data.ChoiceRewardSavedData
import com.creeperyang.contactquests.data.DataManager
import com.flechazo.contact.common.item.LetterItem
import com.flechazo.contact.common.item.ParcelItem
import com.flechazo.contact.common.item.PostcardItem
import com.flechazo.contact.common.item.RedPacketItem
import com.flechazo.contact.common.screenhandler.PostboxScreenHandler
import com.flechazo.contact.network.ActionMessage
import net.minecraft.core.component.DataComponents
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemContainerContents
import java.util.Locale

/** 接管玩家在 Contact 邮筒寄给 NPC 的信，并把 NPC 加进收件人补全。寄给其他玩家的信仍由 Contact 处理。 */
object PostboxRouting {
    private const val MAX_RECIPIENTS = 4

    /** 玩家点击寄出。收件人名称与某个 NPC 完全一致时由这里处理，返回 true 表示 Contact 不必再处理。 */
    @JvmStatic
    fun send(player: ServerPlayer, name: String): Boolean {
        if (player.containerMenu !is PostboxScreenHandler) return false
        val targets = DataManager.resolveTargets(player)
        return (name in targets.visible || name in targets.hidden) && intercept(player, name)
    }

    /** 处理邮筒里寄给 [recipient] 的信；收件人不是 NPC 时返回 false。 */
    @JvmStatic
    fun intercept(player: ServerPlayer, recipient: String): Boolean {
        val menu = player.containerMenu as? PostboxScreenHandler ?: return false
        val mail = menu.parcel.getItem(0)
        if (mail.isEmpty) return true
        DataManager.ensureTargetsFresh()
        val npc = resolveName(player, recipient) ?: recipient

        if (ChoiceRewardSavedData.hasChoiceMarker(mail) || DataManager.isChoiceAddress(npc)) {
            val remainder = DataManager.receiveChoiceCard(player, mail, npc)
            if (remainder.count < mail.count) {
                menu.parcel.setItem(0, remainder)
                ActionMessage(1, "").sendTo(player)
            } else {
                player.sendSystemMessage(ChoiceRewardSavedData.get(player.serverLevel()).explainRejection(player, mail, npc))
                menu.parcel.setItem(0, mail)
            }
            return true
        }

        if (!DataManager.acceptsNpcMail(player, npc)) return false
        val accepted = when (mail.item) {
            is PostcardItem -> DataManager.matchPostcardTaskItem(player, mail, npc)
            is RedPacketItem -> DataManager.matchRedPacketTaskItem(player, mail, npc)
            is ParcelItem, is LetterItem -> DataManager.matchParcelTaskItem(
                player, mail, mail.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY), npc
            )
            else -> false
        }
        if (accepted) {
            menu.parcel.setItem(0, ItemStack.EMPTY)
            ActionMessage(1, "").sendTo(player)
        }
        return true
    }

    /** 把 NPC 名字插到 Contact 的候选列表前面。隐藏的收件人只在名字输入完整后出现。 */
    @JvmStatic
    fun addRecipients(player: ServerPlayer, input: String, names: MutableList<String>, ticks: MutableList<Int>) {
        // 寄信入口没有接入时不能显示 NPC，否则 Contact 会给它们写入空 UUID，损坏邮箱存档。
        if (!ContactCompat.isAvailable(ContactCompat.Feature.SENDING)) return
        val targets = DataManager.resolveTargets(player)
        fun insert(index: Int, target: Map.Entry<String, Int>) {
            names.add(index, target.key)
            ticks.add(index, target.value)
        }
        targets.visible.entries
            .filter { (name, _) -> name.isNotBlank() && lower(name).startsWith(input) && name !in names }
            .sortedWith(compareBy({ lower(it.key) != input }, { it.key.length }, { it.key }))
            .forEachIndexed(::insert)
        if (names.firstOrNull()?.let(::lower) != input) {
            targets.hidden.entries.firstOrNull { it.key.isNotBlank() && lower(it.key) == input }?.let { insert(0, it) }
        }
        while (names.size > MAX_RECIPIENTS) {
            names.removeAt(names.lastIndex)
            ticks.removeAt(ticks.lastIndex)
        }
    }

    private fun lower(name: String) = name.lowercase(Locale.ROOT)

    /** 名称完全一致时不必扫描可见性，只在大小写不同时才逐一比对。 */
    private fun resolveName(player: ServerPlayer, input: String): String? {
        if (DataManager.acceptsNpcMail(player, input)) return input
        val targets = DataManager.resolveTargets(player)
        return sequenceOf(
            DataManager.parcelReceiver.keys, DataManager.redPacketReceiver.keys, DataManager.postcardReceiver.keys,
            DataManager.rewardSenders, targets.visible.keys, targets.hidden.keys
        ).flatten().firstOrNull { it.equals(input, true) }
    }
}
