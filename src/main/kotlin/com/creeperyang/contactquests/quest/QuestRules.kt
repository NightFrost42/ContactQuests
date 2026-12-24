package com.creeperyang.contactquests.quest

import com.creeperyang.contactquests.bridge.ITeamDataExtension
import com.creeperyang.contactquests.utils.QuestObjectText
import dev.ftb.mods.ftbquests.quest.BaseQuestFile
import dev.ftb.mods.ftbquests.quest.QuestObject
import dev.ftb.mods.ftbquests.quest.TeamData
import dev.ftb.mods.ftbquests.quest.task.Task
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.Tag
import net.minecraft.network.FriendlyByteBuf
import net.minecraft.network.chat.Component

/** 一个任务的标签条件与互斥条件：判断、保存和同步。 */
class QuestRules {
    @JvmField val requiredTags = mutableListOf<String>()
    @JvmField var tagMode = DependencyMode.ALL
    @JvmField var hideWithoutTags = false
    @JvmField val mutexIds = mutableListOf<String>()
    @JvmField var mutexMode = MutexMode.ANY
    @JvmField var mutexCount = 1
    @JvmField var hideIfLocked = false

    /** 队伍还没有拿到需要的标签。 */
    fun lacksTags(team: TeamData): Boolean {
        if (requiredTags.isEmpty()) return false
        val tags = (team as Any) as? ITeamDataExtension ?: return false
        return if (tagMode == DependencyMode.ANY) requiredTags.none(tags::`contactQuests$hasTag`)
            else !requiredTags.all(tags::`contactQuests$hasTag`)
    }

    /** 队伍完成的互斥任务已经足够锁定本任务。被编辑器删除的任务不参与判断，否则“全部完成”永远不会成立。 */
    fun lockedByMutex(file: BaseQuestFile, team: TeamData): Boolean {
        if (mutexIds.isEmpty()) return false
        val targets = mutexTargets(file)
        val completed = targets.count(team::isCompleted)
        return when (mutexMode) {
            MutexMode.ALL -> targets.isNotEmpty() && completed == targets.size
            MutexMode.ANY -> completed > 0
            MutexMode.NUMBER -> completed >= mutexCount
        }
    }

    fun hides(file: BaseQuestFile, team: TeamData): Boolean =
        hideIfLocked && lockedByMutex(file, team) || hideWithoutTags && lacksTags(team)

    fun mutexTargets(file: BaseQuestFile): List<QuestObject> = mutexIds.mapNotNull { id ->
        runCatching { file.getBase(file.getID(id)) as? QuestObject }.getOrNull()
    }

    /** 说明互斥时给玩家看的任务标题：只列已经完成的。编辑模式下列出全部。 */
    fun mutexTitles(file: BaseQuestFile, team: TeamData, editing: Boolean): List<Component> = mutexTargets(file)
        .filter { editing || team.isCompleted(it) }
        .map { (it as? Task)?.quest ?: it }
        .distinct()
        .map { QuestObjectText.safeTitle(it) }

    fun save(nbt: CompoundTag) {
        if (requiredTags.isNotEmpty()) {
            nbt.put("cq_req_tags", QuestGraphSettings.list(requiredTags))
            nbt.putString("cq_tag_mode", tagMode.name)
        }
        if (hideWithoutTags) nbt.putBoolean("cq_hide_no_tags", true)
        if (mutexIds.isNotEmpty()) {
            nbt.put("cq_mutex_ids", QuestGraphSettings.list(mutexIds))
            nbt.putString("cq_mutex_mode", mutexMode.name)
            nbt.putInt("cq_mutex_count", mutexCount)
        }
        if (hideIfLocked) nbt.putBoolean("cq_hide_locked", true)
    }

    fun load(nbt: CompoundTag) {
        requiredTags.clear()
        if (nbt.contains("cq_req_tags")) {
            nbt.getList("cq_req_tags", Tag.TAG_STRING.toInt()).forEach { requiredTags.add(it.asString) }
            if (nbt.contains("cq_tag_mode")) {
                tagMode = DependencyMode.entries.find { it.name == nbt.getString("cq_tag_mode") } ?: DependencyMode.ALL
            }
        }
        hideWithoutTags = nbt.getBoolean("cq_hide_no_tags")

        mutexIds.clear()
        if (nbt.contains("cq_mutex_ids")) {
            nbt.getList("cq_mutex_ids", Tag.TAG_STRING.toInt()).forEach { mutexIds.add(it.asString) }
            if (nbt.contains("cq_mutex_mode")) {
                mutexMode = MutexMode.entries.find { it.name == nbt.getString("cq_mutex_mode") } ?: MutexMode.ANY
            }
            if (nbt.contains("cq_mutex_count")) mutexCount = nbt.getInt("cq_mutex_count")
        }
        hideIfLocked = nbt.getBoolean("cq_hide_locked")
    }

    fun write(buffer: FriendlyByteBuf) {
        buffer.writeVarInt(requiredTags.size)
        requiredTags.forEach { buffer.writeUtf(it) }
        buffer.writeEnum(tagMode)
        buffer.writeBoolean(hideWithoutTags)
        buffer.writeVarInt(mutexIds.size)
        mutexIds.forEach { buffer.writeUtf(it) }
        buffer.writeEnum(mutexMode)
        buffer.writeVarInt(mutexCount)
        buffer.writeBoolean(hideIfLocked)
    }

    fun read(buffer: FriendlyByteBuf) {
        requiredTags.clear()
        repeat(buffer.readVarInt()) { requiredTags.add(buffer.readUtf()) }
        tagMode = buffer.readEnum(DependencyMode::class.java)
        hideWithoutTags = buffer.readBoolean()
        mutexIds.clear()
        repeat(buffer.readVarInt()) { mutexIds.add(buffer.readUtf()) }
        mutexMode = buffer.readEnum(MutexMode::class.java)
        mutexCount = buffer.readVarInt()
        hideIfLocked = buffer.readBoolean()
    }
}
