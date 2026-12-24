package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.compat.kubejs.ContactKubeJSPlugin
import com.creeperyang.contactquests.data.DataManager
import com.creeperyang.contactquests.mixin.QuestFileAccessor
import dev.ftb.mods.ftblibrary.util.NetworkHelper
import dev.ftb.mods.ftbquests.net.SyncEditorPermissionMessage
import dev.ftb.mods.ftbquests.net.SyncQuestsMessage
import dev.ftb.mods.ftbquests.quest.QuestObjectBase
import dev.ftb.mods.ftbquests.quest.ServerQuestFile
import net.neoforged.fml.ModList

/**
 * 任务图谱改动的统一出口。缓存和索引立即刷新，写盘与全服同步合并到 tick 末一次，
 * 脚本一次改几百个任务也只写一次文件、发一次包。
 */
object QuestGraphSync {
    private var file: ServerQuestFile? = null
    private var save = false
    private var broadcast = false

    /** 按现有对象重建 ID 表。 */
    internal fun refreshIds(file: ServerQuestFile) = ((file as Any) as QuestFileAccessor).`contactQuests$refreshIdMap`()

    /** 把刚加进来的 [obj] 登记到 ID 表，之后才能按 ID 找到它。 */
    internal fun index(file: ServerQuestFile, obj: QuestObjectBase) {
        ((file as Any) as QuestFileAccessor).`contactQuests$objects`().put(obj.id, obj)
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

    /** 只登记后续动作，由调用方负责刷新所改对象的缓存。[saveToDisk] 为 false 表示改动只属于当前存档。 */
    fun schedule(changed: ServerQuestFile, saveToDisk: Boolean, sync: Boolean) {
        if (file !== changed) clear()
        file = changed
        save = save || saveToDisk
        broadcast = broadcast || sync
    }

    /** 立即写盘，不发同步包。另有存档需要和任务文件同时落盘时使用，停服前也会调用。 */
    @JvmStatic
    fun saveNow() {
        val current = file ?: return
        if (!save) return
        save = false
        current.markDirty()
        current.saveNow()
    }

    /** 每个服务端 tick 末调用一次。 */
    @JvmStatic
    fun flush() {
        val current = file ?: return
        try {
            if (current !== ServerQuestFile.INSTANCE) return
            saveNow()
            if (broadcast) broadcast(current)
        } catch (e: Exception) {
            ContactQuests.error("Failed to save or synchronize quest changes", e)
        } finally {
            clear()
        }
    }

    @JvmStatic
    fun clear() {
        file = null
        save = false
        broadcast = false
    }

    private fun broadcast(file: ServerQuestFile) {
        val players = file.server.playerList.players
        if (players.isEmpty()) return
        NetworkHelper.sendToAll(file.server, SyncQuestsMessage(file))
        // 全量同步会重建客户端的任务文件，编辑权限、原生翻译和按存档覆写的文本都要随后补发。
        players.forEach {
            NetworkHelper.sendTo(it, SyncEditorPermissionMessage.forPlayer(it))
            file.translationManager.sendTranslationsToPlayer(it)
            if (ModList.get().isLoaded("kubejs")) ContactKubeJSPlugin.syncAllOverridesToPlayer(it)
        }
    }
}
