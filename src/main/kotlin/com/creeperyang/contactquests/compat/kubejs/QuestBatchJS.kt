package com.creeperyang.contactquests.compat.kubejs

import com.creeperyang.contactquests.quest.QuestGraphBatch
import dev.latvian.mods.kubejs.event.KubeEvent
import net.minecraft.server.MinecraftServer

/** `ContactQuests.batch` 里的 `b`，也是 `ContactEvents.quests` 的事件对象。 */
class QuestBatchJS internal constructor(val server: MinecraftServer, private val batch: QuestGraphBatch) : KubeEvent {
    /** 有一段脚本中途出错，整批都要撤回。 */
    internal var stopped = false

    @JvmOverloads
    fun chapter(key: String, definition: Any? = null): String = batch.chapter(key, ScriptValues.titled(definition))

    @JvmOverloads
    fun quest(chapter: String, key: String, definition: Any? = null): String = batch.quest(chapter, key, ScriptValues.titled(definition))

    /** 套用一个任务样板，返回建好的任务的键名，例如 `b.template('send_item', { chapter: …, key: …, npc: …, item: … })`。 */
    fun template(name: String, parameters: Any?): List<String> = batch.template(name, ScriptValues.options(parameters))

    /** 删除任务、章节、子任务或奖励。已经不存在时返回 false。 */
    fun remove(key: String): Boolean = batch.remove(key)
}
