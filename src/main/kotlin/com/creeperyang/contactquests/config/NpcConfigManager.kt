package com.creeperyang.contactquests.config

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.compat.kubejs.KubeJSNpcSavedData
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.annotations.SerializedName
import com.google.gson.reflect.TypeToken
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import net.minecraft.server.level.ServerLevel
import net.minecraft.world.level.Level
import net.minecraftforge.fml.loading.FMLPaths
import java.io.File
import java.nio.file.Files
import kotlin.random.Random

enum class ErrorSolveType {
    @SerializedName("NOW")
    NOW,

    @SerializedName("Save")
    SAVE,

    @SerializedName("WithReward")
    WITHREWARDS,

    @SerializedName("Discard")
    DISCARD;
}

enum class StyleType {
    @SerializedName("Random")
    RANDOM,

    @SerializedName("Specific")
    SPECIFIC,

    @SerializedName("Same")
    SAME;
}

data class MessageData(
    /** `<default>` 是自带的回信，见 [com.creeperyang.contactquests.data.DefaultReplies]。 */
    var text: String = "<default>",
    var style: String = "default",
    var isEnder: Boolean = false,
    var weight: Int = 1
)

data class ErrorSolveData(
    var count: Int = 1,

    var returnType: ErrorSolveType = ErrorSolveType.NOW,

    var styleType: StyleType = StyleType.RANDOM,

    var style: String = "default",

    var isAllEnder: Boolean = false,

    var message: MutableList<MessageData> = mutableListOf(MessageData())
)

data class NpcData(
    var deliveryTime: Int = 0,
    var errorSolve: MutableList<ErrorSolveData> = mutableListOf(ErrorSolveData())
)

object NpcConfigManager {
    private val GSON: Gson = GsonBuilder().setPrettyPrinting().create()
    private val CONFIG_DIR: File = FMLPaths.CONFIGDIR.get().resolve("contactquests").toFile()
    private val CONFIG_FILE: File = CONFIG_DIR.resolve("npc_config.json")

    private val npcMap: MutableMap<String, NpcData> = mutableMapOf()

    // Only the last successfully read version may be replaced. A failed reload freezes writes.
    private var loadedBytes: ByteArray? = null

    /** 配置文件没有生效的原因，正常时为 null。 */
    var problem: String? = null
        private set

    fun initFile() {
        CONFIG_DIR.mkdirs()
        loadFromDisk()
    }

    fun reload() {
        if (loadFromDisk()) ContactQuests.info("从硬盘重载NPC数据")
    }

    private val pendingNames = linkedSetOf<String>()
    private var retries = 0

    internal fun clearPending() {
        pendingNames.clear()
        retries = 0
    }

    /** 只重试自动补写的名字。每次重新核对文件，禁止拿旧快照覆盖管理员的修改。 */
    fun retrySync() {
        if (pendingNames.isEmpty()) return
        val names = pendingNames.toSet()
        pendingNames.clear()
        syncWithQuests(names)
    }

    private fun loadFromDisk(): Boolean {
        clearPending()
        loadedBytes = null
        try {
            val path = CONFIG_FILE.toPath()
            if (Files.notExists(path)) {
                Files.write(path, GSON.toJson(npcMap).toByteArray(), java.nio.file.StandardOpenOption.CREATE_NEW)
            }
            val bytes = Files.readAllBytes(path)
            val json = bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
            val loaded = JsonReader(json.reader()).use { reader ->
                require(reader.peek() == JsonToken.BEGIN_OBJECT) { "Expected an NPC configuration object" }
                val type = object : TypeToken<Map<String, NpcData>>() {}
                val entries = requireNotNull(GSON.getAdapter(type).read(reader))
                require(reader.peek() == JsonToken.END_DOCUMENT) { "Unexpected trailing data" }
                entries
            }
            // Gson can assign null even to non-null Kotlin fields, notably for unknown enum names.
            loaded.values.forEach { npc ->
                requireNotNull(npc)
                requireNotNull(npc.errorSolve).forEach { rule ->
                    requireNotNull(rule)
                    requireNotNull(rule.returnType)
                    requireNotNull(rule.styleType)
                    requireNotNull(rule.style)
                    requireNotNull(rule.message).forEach { message ->
                        requireNotNull(message)
                        requireNotNull(message.text)
                        requireNotNull(message.style)
                    }
                }
            }
            npcMap.clear()
            npcMap.putAll(loaded)
            loadedBytes = bytes
            problem = null
            return true
        } catch (e: Exception) {
            problem = ConfigFiles.reason(e)
            ContactQuests.error("读取 npc_config.json 失败，保留原配置并暂停写入，请修复后重载。%s", e)
            return false
        }
    }

    fun syncWithQuests(
        parcelNpcs: Set<String>,
        redPacketNpcs: Set<String> = emptySet(),
        postcardNpcs: Set<String> = emptySet(),
        rewardNpcs: Set<String> = emptySet()
    ) {
        if (loadedBytes == null) return
        val names = parcelNpcs + redPacketNpcs + postcardNpcs + rewardNpcs
        if (npcMap.keys.containsAll(names)) return
        // 手工改过、还没重载：先读进来再补名字，两边都留下。读不懂就原样放着，不去覆盖。
        if (editedByHand() && !loadFromDisk()) return
        val missing = names - npcMap.keys
        if (missing.isEmpty()) return
        if (pendingNames.isNotEmpty()) {
            pendingNames += missing
            return
        }
        val updated = npcMap + missing.associateWith { NpcData() }
        if (persist(updated, automatic = true)) {
            retries = 0
            npcMap.putAll(updated)
            ContactQuests.info("同步新NPC到配置文件")
        }
    }

    private fun editedByHand(): Boolean = try {
        !loadedBytes.contentEquals(Files.readAllBytes(CONFIG_FILE.toPath()))
    } catch (_: java.io.IOException) {
        // 暂时读不到时，由写入那一步决定重试还是报错。
        false
    }

    fun removeUnusedNpcs(activeNpcs: Set<String>): Int {
        check(loadedBytes != null) { "Repair npc_config.json and reload before pruning" }
        val retained = npcMap.filterKeys { it in activeNpcs }
        val removedCount = npcMap.size - retained.size
        if (removedCount > 0) {
            check(persist(retained)) { "Could not save npc_config.json" }
            npcMap.keys.retainAll(activeNpcs)
            ContactQuests.info("已通过命令清理 $removedCount 个未使用的NPC配置")
        }
        return removedCount
    }

    fun getAllNpcNames(): Set<String> {
        return npcMap.keys
    }

    fun getNpcData(name: String): NpcData {
        return npcMap.getOrDefault(name, NpcData())
    }

    fun getDeliveryTime(name: String, level: Level? = null): Int {
        if (level is ServerLevel) {
            val kubeConfig = KubeJSNpcSavedData.get(level).getNpcData(name)
            if (kubeConfig != null) {
                return kubeConfig.deliveryTime
            }
        }
        return getNpcData(name).deliveryTime
    }

    fun getErrorSolve(name: String, limit: Int): ErrorSolveData? {
        if (com.creeperyang.contactquests.llm.NpcLlmConfig.npc(name) != null) return null
        val data = getNpcData(name)
        return data.errorSolve
            .filter { it.count <= limit }
            .maxByOrNull { it.count }
    }

    fun getMessage(data: ErrorSolveData): MessageData {
        if (data.message.isEmpty()) return MessageData()

        val totalWeight = data.message.sumOf { it.weight }
        if (totalWeight <= 0) return data.message.random()

        var randomNum = Random.nextInt(totalWeight)
        for (msg in data.message) {
            randomNum -= msg.weight
            if (randomNum < 0) return msg
        }
        return data.message.last()
    }

    private fun save(): Boolean = persist(npcMap)

    private fun persist(updated: Map<String, NpcData>, automatic: Boolean = false): Boolean {
        val previous = loadedBytes ?: return false
        val path = CONFIG_FILE.toPath()
        return try {
            val next = GSON.toJson(updated).toByteArray()
            check(previous.contentEquals(Files.readAllBytes(path))) { "File changed since last load" }
            val write = if (automatic) ConfigFiles::replaceOnce else ConfigFiles::replace
            write(path.resolveSibling("npc_config.json.bak"), previous)
            write(path, next)
            loadedBytes = next
            true
        } catch (e: Exception) {
            // Windows 上文件被占用时，报的可能是拒绝访问，也可能是正在使用。
            if (automatic && e is java.nio.file.FileSystemException && ++retries < 10) {
                pendingNames += updated.keys - npcMap.keys
                return false
            }
            clearPending()
            loadedBytes = null
            problem = ConfigFiles.reason(e)
            ContactQuests.error("保存 npc_config.json 失败，暂停写入，请检查后重载。%s", e)
            false
        }
    }

}
