package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.bridge.IQuestExtension
import com.creeperyang.contactquests.network.NetworkHandler
import com.creeperyang.contactquests.network.SyncQuestTextMessage
import dev.architectury.networking.simple.BaseS2CMessage
import dev.ftb.mods.ftbquests.net.CreateObjectResponseMessage
import dev.ftb.mods.ftbquests.net.EditObjectResponseMessage
import dev.ftb.mods.ftbquests.net.UpdateTaskProgressMessage
import dev.ftb.mods.ftbquests.quest.Chapter
import dev.ftb.mods.ftbquests.quest.Quest
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import dev.ftb.mods.ftbquests.quest.reward.Reward
import dev.ftb.mods.ftbquests.quest.task.Task
import it.unimi.dsi.fastutil.longs.LongSet
import net.minecraft.nbt.CompoundTag
import net.minecraft.server.level.ServerPlayer

/** 还没发给玩家的改动。改得少时用 FTB 自己的单个对象消息发送，玩家不必重收整份任务。 */
internal class QuestGraphChanges {
    /** 按加入的先后排列，上级总在前面。 */
    private val created = linkedSetOf<QuestObjectBase>()
    private val edited = linkedSetOf<QuestObjectBase>()
    private val texts = linkedSetOf<Pair<Quest, QuestTexts.Entry>>()
    private val removed = linkedSetOf<Long>()
    /** 删掉的对象连同它们的内容。 */
    private val gone = hashSetOf<Long>()
    private var everything = false

    fun created(obj: QuestObjectBase) {
        created += obj
    }

    fun edited(obj: QuestObjectBase) {
        edited += obj
    }

    /** 客户端上的这条存档覆写已经作废。文字本身随对象数据一起发送。 */
    fun text(quest: Quest, entry: QuestTexts.Entry) {
        texts += quest to entry
    }

    /** FTB 删除时自己已经通知玩家，这里只记下有过删除。 */
    fun removed(ids: Collection<Long>, contents: Collection<Long>) {
        removed += ids
        gone += contents
    }

    /** 单个对象的消息表达不了这次改动，例如挪到别的章节、调换先后。 */
    fun everything() {
        everything = true
    }

    fun add(other: QuestGraphChanges) {
        created += other.created
        edited += other.edited
        texts += other.texts
        removed += other.removed
        gone += other.gone
        everything = everything || other.everything
    }

    /** 从 [before] 到 [now] 增减的对象是否都有记录。脚本或别的模组也可能绕过这里，直接增删任务文件里的对象。 */
    fun explain(before: LongSet, now: LongSet): Boolean {
        val new = created.mapTo(hashSetOf()) { it.id }
        return now.all { it in before || it in new } && before.all { it in now || it in gone }
    }

    /** 逐个发送所需的消息。改动太多、说不清或表达不了时返回 null，应当发整份。 */
    fun messages(file: ServerQuestFile): List<(ServerPlayer) -> Unit>? {
        fun present(obj: QuestObjectBase) = file.getBase(obj.id) === obj
        val new = created.filter(::present)
        // 新任务的前置可能排在它后面，创建时还找不到，所以全部建好后再发一次。
        val changed = edited.filter { present(it) && it !in created } + new.filter { it is Quest && it.hasDependencies() }
        val written = texts.filter { (obj, _) -> present(obj) }
        if (everything || new.size + changed.size + written.size + removed.size !in 1..MAX_UPDATES) return null
        return buildList {
            new.forEach { add(native(CreateObjectResponseMessage(it, extra(it)))) }
            changed.forEach { add(native(EditObjectResponseMessage(it))) }
            // 任务的文字可能有按存档的覆写，客户端也要一起作废，FTB 的消息不会做这件事。
            written.forEach { (quest, entry) ->
                add(own(SyncQuestTextMessage(quest.id, entry.locale, entry.key.ordinal,
                    QuestTexts.get(quest, entry) ?: if (entry.key.list) emptyList<String>() else "", true)))
            }
            // 存档覆写在写入时就已经发出。那时任务还没建好，或者随后又被上面的消息作废，所以最后补发一次。
            (new + written.map { it.first }).distinct().filterIsInstance<Quest>().forEach { quest -> overrides(quest).forEach { add(own(it)) } }
            // 进度也是写入时就已经发出。客户端那时要么没有这个任务，要么还在用旧的数量上限，收到后会丢掉或截断。
            (new + changed).filterIsInstance<Task>().forEach { task -> add { player -> progress(file, player, task)?.sendTo(player) } }
        }
    }

    /** 客户端要先知道种类和所在的章节组，才能建出对象。 */
    private fun extra(obj: QuestObjectBase) = CompoundTag().apply {
        when (obj) {
            is Task -> putString("type", obj.type.typeId.toString())
            is Reward -> putString("type", obj.type.typeId.toString())
            is Chapter -> putLong("group", obj.group.id)
        }
    }

    private fun native(message: BaseS2CMessage): (ServerPlayer) -> Unit = { message.sendTo(it) }

    private fun own(message: SyncQuestTextMessage): (ServerPlayer) -> Unit = { NetworkHandler.sendToPlayer(message, it) }

    private fun progress(file: ServerQuestFile, player: ServerPlayer, task: Task): UpdateTaskProgressMessage? {
        val team = file.getOrCreateTeamData(player) ?: return null
        return team.getProgress(task).takeIf { it > 0 }?.let { UpdateTaskProgressMessage(team, task.id, it) }
    }

    private fun overrides(quest: Quest): List<SyncQuestTextMessage> {
        val extension = (quest as Any) as? IQuestExtension ?: return emptyList()
        return listOf(extension.`contactQuests$getTitleOverrides`(), extension.`contactQuests$getSubtitleOverrides`(), extension.`contactQuests$getDescriptionOverrides`())
            .flatMapIndexed { type, texts -> texts.map { (locale, text) -> SyncQuestTextMessage(quest.id, locale, type, text) } }
    }


    companion object {
        /**
         * 超过这个数就整份重发。实测 300 个任务的任务书，客户端逐个处理 128 处约 7 毫秒，换掉整份约 11 毫秒；
         * 1000 个任务时约 13 毫秒对 37 毫秒。
         */
        const val MAX_UPDATES = 128
    }
}
