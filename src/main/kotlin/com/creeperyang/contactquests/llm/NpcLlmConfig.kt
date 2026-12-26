package com.creeperyang.contactquests.llm

import com.creeperyang.contactquests.ContactQuests
import com.creeperyang.contactquests.config.ConfigFiles
import com.creeperyang.contactquests.quest.QuestKeys
import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.minecraft.resources.ResourceLocation
import net.minecraftforge.fml.loading.FMLPaths
import java.net.URI
import java.nio.file.Files

/** 仅服务端读取的 AI NPC 私人配置：鉴权凭据只保存环境变量名，绝不下发至客户端。 */
object NpcLlmConfig {
    const val DEFAULT_USER_AGENT = "Magpie/0.1.3933"

    /** [timeoutSeconds] 是一次请求从发出到收完响应的总时限。 */
    data class Provider @JvmOverloads constructor(
        val transport: String = "mock",
        val endpoint: String = "",
        val apiKeyEnv: String = "",
        val model: String = "fixed-mock",
        val reasoning: String = "default",
        val timeoutSeconds: Int = 30,
        val maxTokens: Int = 4096,
        val tools: List<String> = emptyList(),
        val userAgent: String = DEFAULT_USER_AGENT,
        val maxTokensField: String = "max_tokens"
    )

    /** 请求失败后的处理：第 n 次重试等待 `delayTicks × 2^(n-1)`，不超过 [maxDelayTicks]。 */
    data class Retry @JvmOverloads constructor(
        val maxRetries: Int = 5,
        val delayTicks: Int = 200,
        val maxDelayTicks: Int = 12000,
        /** 次数用尽后：`wait` 保留信件并按最长间隔继续重试；`return` 退回信件和附件。 */
        val onFailure: String = "wait",
        val pauseWhenOffline: Boolean = true
    ) {
        fun delayAfter(failures: Int): Long =
            if (failures > maxRetries) maxDelayTicks.toLong()
            else (delayTicks.toLong() shl (failures - 1).coerceIn(0, 30)).coerceAtMost(maxDelayTicks.toLong())
    }

    /** AI 发布的单个任务最多能给出的奖励；数量按随机加成的最大值计算。名单支持物品 ID 和 `#标签`。 */
    data class RewardLimits @JvmOverloads constructor(
        val maxRewards: Int = 4,
        val maxItemCount: Int = 64,
        val maxTotalItems: Int = 128,
        val allowItemData: Boolean = false,
        val allowedItems: List<String> = emptyList(),
        val deniedItems: List<String> = emptyList()
    )

    /**
     * 每天的上限，服务器所在时区的零点重新计数，0 表示不限。写在 NPC 里时，这个 NPC 的信单独计数；
     * [maxRequests] 此时只限制这个 NPC，全部 NPC 的合计仍受全局设置限制。
     */
    data class DailyLimit @JvmOverloads constructor(
        val maxLettersPerPlayer: Int = 100,
        /** 发给服务商的次数，包括失败后的重试，以及使用工具后的第二次请求。 */
        val maxRequests: Int = 1000,
        /** 到上限后随信退回的话；留空时用自带的，跟随玩家的语言。 */
        val reply: String = ""
    )

    /** [retry]、[rewardLimits]、[allowCheckmarkTasks]、[dailyLimit] 留空时使用全局设置。 */
    data class Npc @JvmOverloads constructor(
        val enabled: Boolean = false,
        val provider: String = "mock",
        val persona: String = "You are a helpful quest NPC.",
        val scope: String = "player",
        val historyTurns: Int = 12,
        val model: String = "",
        val reasoning: String = "",
        val tools: List<String> = emptyList(),
        val chapterId: String = "",
        val questPrefix: String = "npc",
        val maxPublishedQuests: Int = 16,
        val cooldownTicks: Int = 40,
        val autoFill: Boolean = false,
        val retry: Retry? = null,
        val rewardLimits: RewardLimits? = null,
        val allowCheckmarkTasks: Boolean? = null,
        val dailyLimit: DailyLimit? = null
    )

    data class Config @JvmOverloads constructor(
        val enabled: Boolean = false,
        val providers: Map<String, Provider> = mapOf("mock" to Provider()),
        val npcs: Map<String, Npc> = emptyMap(),
        val workerThreads: Int = 2,
        val retry: Retry = Retry(),
        val rewardLimits: RewardLimits = RewardLimits(),
        val allowCheckmarkTasks: Boolean = true,
        val dailyLimit: DailyLimit = DailyLimit()
    )

    val toolNames = setOf("publish_quest", "get_quest")
    private val reasoningLevels = setOf("default", "none", "minimal", "low", "medium", "high", "xhigh", "max")
    private val npcOverrides = listOf("retry", "rewardLimits", "dailyLimit")
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create()
    private val path get() = FMLPaths.CONFIGDIR.get().resolve("contactquests/npc_llm.json")

    @Volatile private var config = Config()

    fun current() = config
    fun names(): Set<String> = if (config.enabled) config.npcs.filterValues { it.enabled }.keys else emptySet()
    fun npc(name: String): Npc? = config.npcs[name]?.takeIf { config.enabled && it.enabled }
    fun retry(npc: Npc): Retry = npc.retry ?: config.retry
    fun rewardLimits(npc: Npc): RewardLimits = npc.rewardLimits ?: config.rewardLimits
    fun allowCheckmarkTasks(npc: Npc): Boolean = npc.allowCheckmarkTasks ?: config.allowCheckmarkTasks
    fun dailyLimit(npc: Npc): DailyLimit = npc.dailyLimit ?: config.dailyLimit

    /** 配置文件没有生效的原因，正常时为 null。 */
    @Volatile var problem: String? = null
        private set

    fun reload() {
        problem = null
        try {
            Files.createDirectories(path.parent)
            if (Files.notExists(path)) Files.writeString(path, gson.toJson(Config()))
            val bytes = Files.readAllBytes(path)
            val root = JsonParser.parseString(bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF"))
            require(root.isJsonObject) { "npc_llm.json must contain a JSON object" }
            configure(parse(root.asJsonObject))
            addMissingSettings(root.asJsonObject, bytes)
        } catch (e: Exception) {
            problem = ConfigFiles.reason(e)
            ContactQuests.warn("NPC LLM configuration rejected, keeping the previous one: %s", e.message)
        }
    }

    /** 单个 NPC 只写了部分字段时，其余字段沿用全局设置，而不是程序内置的默认值。 */
    private fun parse(root: JsonObject): Config {
        val tree = withoutNulls(root).asJsonObject
        (tree["npcs"] as? JsonObject)?.entrySet()?.forEach { (_, npc) ->
            if (npc !is JsonObject) return@forEach
            npcOverrides.forEach { key ->
                val own = npc[key] as? JsonObject ?: return@forEach
                (tree[key] as? JsonObject)?.entrySet()?.forEach { (field, value) -> if (!own.has(field)) own.add(field, value) }
            }
        }
        return gson.fromJson(tree, Config::class.java)
    }

    /** Gson 会把显式的 null 写进 Kotlin 非空字段；一律按“未填写”处理。 */
    private fun withoutNulls(element: JsonElement): JsonElement = when {
        element.isJsonObject -> JsonObject().also { copy ->
            element.asJsonObject.entrySet().forEach { (key, value) -> if (!value.isJsonNull) copy.add(key, withoutNulls(value)) }
        }
        else -> element.deepCopy()
    }

    /** 旧配置补上新版本增加的字段，方便直接修改；已有内容和未知字段都不动，原文件留作备份。 */
    private fun addMissingSettings(root: JsonObject, original: ByteArray) {
        val updated = root.deepCopy()
        val defaults = withoutNulls(gson.toJsonTree(Config())).asJsonObject
        fun fill(target: JsonObject, source: JsonObject) = source.entrySet().forEach { (key, value) ->
            if (!target.has(key)) target.add(key, value.deepCopy())
        }
        fill(updated, defaults)
        npcOverrides.forEach { key -> (updated[key] as? JsonObject)?.let { fill(it, defaults.getAsJsonObject(key)) } }
        val provider = gson.toJsonTree(Provider()).asJsonObject.apply {
            entrySet().map { it.key }.filter { it != "userAgent" && it != "maxTokensField" }.forEach(::remove)
        }
        (updated["providers"] as? JsonObject)?.entrySet()?.forEach { (_, value) -> (value as? JsonObject)?.let { fill(it, provider) } }
        if (updated == root) return
        try {
            check(original.contentEquals(Files.readAllBytes(path))) { "File changed while it was being read" }
            ConfigFiles.replace(path.resolveSibling("npc_llm.json.bak"), original)
            ConfigFiles.replace(path, gson.toJson(updated).toByteArray())
            ContactQuests.info("Added new default settings to npc_llm.json; the previous file is kept as npc_llm.json.bak")
        } catch (e: Exception) {
            // 当前配置已经生效，补写失败只影响文件里能否看到新字段。
            ContactQuests.warn("Could not add new default settings to npc_llm.json", e)
        }
    }

    fun configure(replacement: Config) {
        require(replacement.providers.size <= 64) { "At most 64 providers are supported" }
        require(replacement.npcs.size <= 256) { "At most 256 NPCs are supported" }
        require(replacement.workerThreads in 1..16) { "workerThreads must be 1..16" }
        validate(replacement.retry, "retry")
        validate(replacement.rewardLimits, "rewardLimits")
        validate(replacement.dailyLimit, "dailyLimit")
        replacement.providers.forEach { (id, provider) -> validate(id, provider) }
        replacement.npcs.forEach { (name, npc) -> validate(name, npc, replacement) }
        config = replacement.copy(
            providers = replacement.providers.mapValues { it.value.copy(tools = it.value.tools.toList()) },
            npcs = replacement.npcs.mapValues { it.value.copy(tools = it.value.tools.toList()) }
        )
    }

    private fun validate(id: String, p: Provider) {
        val at = "providers.$id"
        require(id.matches(Regex("[a-z0-9_-]{1,64}"))) { "$at: name may only contain a-z, 0-9, _ and -" }
        require(p.transport in setOf("mock", "openai_compatible")) { "$at.transport must be mock or openai_compatible" }
        require(p.model.length in 1..128) { "$at.model must contain 1..128 characters" }
        require(p.apiKeyEnv.matches(Regex("[A-Za-z_][A-Za-z0-9_]{0,127}|"))) {
            "$at.apiKeyEnv must be the name of an environment variable, not the key itself"
        }
        require(p.reasoning in reasoningLevels) { "$at.reasoning must be one of $reasoningLevels" }
        require(p.timeoutSeconds in 1..180) { "$at.timeoutSeconds must be 1..180" }
        require(p.maxTokens in 64..8192) { "$at.maxTokens must be 64..8192" }
        require(p.tools.all { it in toolNames }) { "$at.tools may only contain $toolNames" }
        require(p.userAgent.length <= 200 && p.userAgent.all { it in ' '..'~' }) {
            "$at.userAgent must be at most 200 printable ASCII characters"
        }
        require(p.maxTokensField in setOf("max_tokens", "max_completion_tokens")) {
            "$at.maxTokensField must be max_tokens or max_completion_tokens"
        }
        if (p.transport != "openai_compatible") return
        val uri = runCatching { URI(p.endpoint) }.getOrNull()
        require(uri?.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null) {
            "$at.endpoint must be a plain URL without credentials, query or fragment"
        }
        require(uri.scheme == "https" || uri.scheme == "http" &&
            uri.host in setOf("localhost", "127.0.0.1", "::1", "[::1]")) {
            "$at.endpoint must use https unless it points to this computer"
        }
    }

    private fun validate(name: String, npc: Npc, config: Config) {
        val at = "npcs.$name"
        require(name.isNotBlank() && name.length <= 128) { "$at: name must contain 1..128 characters" }
        require(npc.provider in config.providers) { "$at.provider '${npc.provider}' is not defined in providers" }
        require(npc.persona.isNotBlank() && npc.persona.length <= 8192) { "$at.persona must contain 1..8192 characters" }
        require(npc.scope in setOf("player", "team")) { "$at.scope must be player or team" }
        require(npc.historyTurns in 1..64) { "$at.historyTurns must be 1..64" }
        require(npc.maxPublishedQuests in 0..128) { "$at.maxPublishedQuests must be 0..128" }
        require(npc.cooldownTicks in 0..12000) { "$at.cooldownTicks must be 0..12000" }
        require(npc.tools.all { it in toolNames }) { "$at.tools may only contain $toolNames" }
        require(npc.questPrefix.matches(Regex("[a-z0-9_/-]{1,48}"))) { "$at.questPrefix may only contain a-z, 0-9, _, / and -" }
        require("publish_quest" !in npc.tools || QuestKeys.isReference(npc.chapterId)) {
            "$at.chapterId must be the key or the 16-digit ID of a chapter when publish_quest is enabled"
        }
        require(npc.model.length <= 128) { "$at.model must contain at most 128 characters" }
        require(npc.reasoning.isBlank() || npc.reasoning in reasoningLevels) { "$at.reasoning must be one of $reasoningLevels" }
        npc.retry?.let { validate(it, "$at.retry") }
        npc.rewardLimits?.let { validate(it, "$at.rewardLimits") }
        npc.dailyLimit?.let { validate(it, "$at.dailyLimit") }
    }

    private fun validate(limit: DailyLimit, at: String) {
        require(limit.maxLettersPerPlayer in 0..1_000_000) { "$at.maxLettersPerPlayer must be 0..1000000" }
        require(limit.maxRequests in 0..1_000_000) { "$at.maxRequests must be 0..1000000" }
        require(limit.reply.length <= 2000) { "$at.reply must contain at most 2000 characters" }
    }

    private fun validate(retry: Retry, at: String) {
        require(retry.maxRetries in 0..1000) { "$at.maxRetries must be 0..1000" }
        require(retry.delayTicks in 20..1_728_000) { "$at.delayTicks must be 20..1728000" }
        require(retry.maxDelayTicks in retry.delayTicks..1_728_000) { "$at.maxDelayTicks must be between delayTicks and 1728000" }
        require(retry.onFailure in setOf("wait", "return")) { "$at.onFailure must be wait or return" }
    }

    private fun validate(limits: RewardLimits, at: String) {
        require(limits.maxRewards in 1..64) { "$at.maxRewards must be 1..64" }
        require(limits.maxItemCount in 1..1_000_000) { "$at.maxItemCount must be 1..1000000" }
        require(limits.maxTotalItems in 1..1_000_000) { "$at.maxTotalItems must be 1..1000000" }
        for ((field, items) in listOf("allowedItems" to limits.allowedItems, "deniedItems" to limits.deniedItems)) {
            val bad = items.firstOrNull { ResourceLocation.tryParse(it.removePrefix("#")) == null }
            require(bad == null) { "$at.$field contains an invalid item ID or #tag: $bad" }
        }
    }
}
