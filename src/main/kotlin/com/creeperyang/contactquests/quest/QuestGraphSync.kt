package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.compat.kubejs.ContactKubeJSPlugin
import com.creeperyang.contactquests.compat.kubejs.SavedOverrideBaselines
import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.mixin.QuestFileAccessor
import dev.ftb.mods.ftblibrary.util.NetworkHelper
import dev.ftb.mods.ftbquests.net.SyncEditorPermissionMessage
import dev.ftb.mods.ftbquests.net.SyncQuestsMessage
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import it.unimi.dsi.fastutil.longs.LongOpenHashSet
import java.util.UUID
import net.minecraft.server.level.ServerPlayer
import net.neoforged.fml.ModList

/**
 * 任务图谱改动的统一出口。缓存和索引立即刷新，写盘与同步合并到 tick 末一次，
 * 脚本一次改几百个任务也只写一次文件。改得少时只发改动的对象，改得多时整份发一次。
 */
object QuestGraphSync {
    private var file: ServerQuestFile? = null
    private var save = false
    private var broadcast = false
    private var retrySaveAt = 0L
    private var retrySyncAt = 0L
    private var saveFailures = 0
    private var syncFailures = 0
    private var pending = QuestGraphChanges()
    /** 上次同步时已有的对象。 */
    private var known = LongOpenHashSet()
    /** 这个 tick 里进来的玩家。整份任务可能是在改动之前也可能是在之后发给他们的，逐个发送会漏掉或重复。 */
    private val joined = hashSetOf<UUID>()

    /** 改动记在这里。批次撤回时，它自己的那一份直接丢掉。 */
    internal val changes: QuestGraphChanges get() = QuestGraphBatch.active?.changes ?: pending


    /** 按现有对象重建 ID 表。 */
    internal fun refreshIds(file: ServerQuestFile) = ((file as Any) as QuestFileAccessor).`contactQuests$refreshIdMap`()

    /** 把刚加进来的 [obj] 登记到 ID 表，之后才能按 ID 找到它。 */
    internal fun index(file: ServerQuestFile, obj: QuestObjectBase) {
        ((file as Any) as QuestFileAccessor).`contactQuests$objects`().put(obj.id, obj)
        changes.created(obj)
    }

    /** 增删了任务对象，需要重建 ID 表、收件人索引与进度缓存。 */
    fun graphChanged(changed: ServerQuestFile) {
        refreshIds(changed)
        changed.clearCachedData()
        changed.clearCachedProgress()
        changed.markDirty()
        DataManager.ensureTargetsFresh()
        schedule(changed, saveToDisk = true, sync = true)
    }

    /**
     * 只登记后续动作，由调用方负责刷新所改对象的缓存，并在 [changes] 里记下改了什么；没有记录时整份发送。
     * [saveToDisk] 为 false 表示改动只属于当前存档。
     */
    fun schedule(changed: ServerQuestFile, saveToDisk: Boolean, sync: Boolean) {
        if (file != null && file !== changed) clear()
        file = changed
        save = save || saveToDisk
        broadcast = broadcast || sync
    }

    @JvmStatic
    fun joined(player: ServerPlayer) {
        joined += player.uuid
    }

    /** 立即把任务文件写盘，不发同步包。停服前也会调用。 */
    @JvmStatic
    fun saveNow() {
        val current = file ?: return
        if (!save) return
        DataManager.ensureTargetsFresh()
        try {
            writeBook(current)
        } catch (changed: LinkageError) {
            ContactQuests.warn("Saving through FTB Quests itself: %s", changed)
            current.markDirty()
            current.saveNow()
        }
        save = false
        retrySaveAt = 0
        saveFailures = 0
    }

    /** 连续失败时，每次多等一倍，最多 64 倍，免得一直刷日志、反复写整本任务书。 */
    private fun later(ticks: Long, failures: Int) = ticks shl (failures - 1).coerceAtMost(6)

    /**
     * 只写任务和文字，不写队伍进度。进度要由自动保存和邮件、背包一起写：先写进度的话，
     * 服务器这时被强制结束，奖励会显示已领取，邮件却还没存下来。
     */
    private fun writeBook(file: ServerQuestFile) {
        val folder = file.folder ?: return
        SavedOverrideBaselines.writeGlobal(file) { file.writeDataFull(folder, file.server.registryAccess()) }
        file.translationManager.saveToNBT(folder.resolve("lang"), false)
        DataManager.ensureTargetsFresh()
    }

    /** 每个服务端 tick 末调用一次。 */
    @JvmStatic
    fun flush() {
        val current = file ?: return clear()
        if (current !== ServerQuestFile.INSTANCE) return clear()
        val now = current.server.overworld().gameTime
        // 写盘与同步独立重试。磁盘暂时不可写时，客户端仍能收到改动，服务器也不会每刻重写整本书。
        if (save && now >= retrySaveAt) {
            try {
                saveNow()
            } catch (e: Exception) {
                retrySaveAt = now + later(100, ++saveFailures)
                ContactQuests.error("Failed to save quest changes; will retry", e)
            }
        }
        if (broadcast && now >= retrySyncAt) {
            try {
                broadcast(current)
                broadcast = false
                pending = QuestGraphChanges()
                joined.clear()
                syncFailures = 0
            } catch (e: Exception) {
                // 部分玩家可能收到了部分消息，下一次用完整任务书重新对齐。
                pending.everything()
                retrySyncAt = now + later(20, ++syncFailures)
                ContactQuests.error("Failed to synchronize quest changes; will retry", e)
            }
        }
        if (!save && !broadcast) clear()
    }

    @JvmStatic
    fun clear() {
        file = null
        retrySaveAt = 0
        retrySyncAt = 0
        saveFailures = 0
        syncFailures = 0
        save = false
        broadcast = false
        pending = QuestGraphChanges()
        joined.clear()
    }

    private fun broadcast(file: ServerQuestFile) {
        val now = LongOpenHashSet(((file as Any) as QuestFileAccessor).`contactQuests$objects`().keys)
        val explained = pending.explain(known, now)
        known = now
        if (file.server.playerList.players.isEmpty()) return
        // FTB 改了这些消息的话，退回整份发送，那是它登录时也要用的。
        val updates = if (!explained) null
            else runCatching { pending.messages(file) }.onFailure { ContactQuests.error("Failed to send single quest changes; sending all quests", it) }.getOrNull()
        val (everything, single) = file.server.playerList.players.partition { updates == null || it.uuid in joined }
        single.forEach { player -> updates?.forEach { send -> send(player) } }
        if (everything.isEmpty()) return
        val message = SyncQuestsMessage(file)
        // 全量同步会重建客户端的任务文件，编辑权限、原生翻译和按存档覆写的文本都要随后补发。
        everything.forEach {
            NetworkHelper.sendTo(it, message)
            NetworkHelper.sendTo(it, SyncEditorPermissionMessage.forPlayer(it))
            file.translationManager.sendTranslationsToPlayer(it)
            if (ModList.get().isLoaded("kubejs")) ContactKubeJSPlugin.syncAllOverridesToPlayer(it)
        }
    }
}
