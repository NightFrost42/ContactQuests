package com.creeperyang.contactquests.llm

import com.google.gson.*
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ExecutionException
import java.util.concurrent.Flow
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

object NpcLlmTransport {
    private const val TASK_DATA = "The player mails these to you. contactquests:parcel_task and contactquests:red_packet_task need item, " +
        "a full item ID such as minecraft:apple, and count. contactquests:postcard_task needs postcard_text, words the letter has to contain."
    private const val REWARD_DATA = "You mail these to the player. contactquests:parcel and contactquests:red_packet need item, a full item ID, " +
        "and count; a red packet may add blessing. contactquests:postcard needs postcard_text. contactquests:parcel_random, " +
        "contactquests:parcel_all_table and contactquests:parcel_choice need table_data, for example " +
        "{\"rewards\":[{\"type\":\"contactquests:parcel\",\"item\":\"minecraft:apple\",\"count\":3}]}."

    private const val CHECKMARK_NOTE = "ftbquests:checkmark is finished by a single click and checks nothing. " +
        "Never use it when the player has to bring, make or hunt something; use a task that is mailed to you."

    data class Tool(val id: String, val name: String, val arguments: JsonObject)
    data class Response(val text: String, val tools: List<Tool>, val mailPolicy: String? = null)

    /** 服务商报告的一次请求的用量，单位是 token。 */
    data class Usage(val input: Long, val output: Long)
    data class Input @JvmOverloads constructor(
        val npc: String,
        val persona: String,
        val model: String,
        val reasoning: String,
        val history: List<NpcLlmSavedData.Turn>,
        val text: String,
        val tools: Set<String>,
        val rewardLimits: NpcLlmConfig.RewardLimits = NpcLlmConfig.RewardLimits(),
        val allowCheckmarkTasks: Boolean = true,
        /** 这段对话里已经发过、现在还在的任务：键名和标题。不告诉模型，它就只能乱猜键名。 */
        val quests: Map<String, String> = emptyMap(),
        /** 玩家的游戏语言，例如 zh_cn。信里没有写字时，模型只能靠它决定用什么语言回信。 */
        val language: String = ""
    )
    /** 模型要求的一轮工具调用，和服务器给出的结果。 */
    class Round(val request: Response, val results: List<String>) {
        init { require(results.size == request.tools.size) }
    }
    private val client: HttpClient by lazy {
        HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15))
            // 本地 OpenAI 兼容网关通常仅提供 HTTP/1.1，避免长耗时 POST 请求触发 h2c 协议升级协商。
            .version(HttpClient.Version.HTTP_1_1).followRedirects(HttpClient.Redirect.NEVER).build()
    }

    /** 服务商报告了用量时交给 [spent]；回信不合格也已经计费，所以先于检查内容。 */
    @JvmOverloads
    fun call(provider: NpcLlmConfig.Provider, input: Input, spent: (Usage) -> Unit = {}): Response {
        if (provider.transport == "mock") {
            val command = input.text.lineSequence().firstOrNull { it.startsWith("CQ_MOCK_") }.orEmpty()
            if (command == "CQ_MOCK_FAIL") error("Fixed mock connection failure")
            val tools = if (command == "CQ_MOCK_PUBLISH" && "publish_quest" in input.tools) listOf(
                Tool(
                    "fixed_publish",
                    "publish_quest",
                    JsonParser.parseString(
                        """{"key":"intro","options":{"title":"Mock NPC quest","x":4,"y":5},""" +
                            """"tasks":[{"type":"contactquests:parcel_task",""" +
                            """"data":{"item":"minecraft:diamond","count":2}}],""" +
                            """"rewards":[{"type":"contactquests:parcel",""" +
                            """"data":{"item":"minecraft:apple","count":3}}]}"""
                    ).asJsonObject
                )
            ) else emptyList()
            return Response(
                "${input.text}\nhistory=${input.history.size}, model=${input.model}, " +
                    "reasoning=${input.reasoning}\n${input.persona}",
                tools,
                when {
                    command == "CQ_MOCK_RETURN" -> "return"
                    command == "CQ_MOCK_WITH_REWARDS" -> "withReward"
                    command == "CQ_MOCK_DISCARD" -> "discard"
                    else -> "keep"
                }
            )
        }
        // 模型偶尔会调用没有给它的工具。这时照常执行并驳回，它还能接着写信；当成错误就要从头再请求一次。
        return send(provider, input, messages(input), input.tools, spent, true)
    }

    @JvmOverloads
    fun followUp(
        provider: NpcLlmConfig.Provider,
        input: Input,
        response: Response,
        results: List<String>,
        spent: (Usage) -> Unit = {}
    ): Response = followUp(provider, input, listOf(Round(response, results)), emptySet(), spent)

    /** 把每一轮工具的结果交给模型。[tools] 是它还能用的工具，为空时只能写回信。 */
    fun followUp(
        provider: NpcLlmConfig.Provider,
        input: Input,
        rounds: List<Round>,
        tools: Set<String>,
        spent: (Usage) -> Unit
    ): Response {
        if (provider.transport == "mock") return rounds.last().let {
            Response(it.request.text + "\n" + it.results.joinToString("\n"), emptyList(), it.request.mailPolicy)
        }
        val messages = messages(input)
        rounds.forEach { round ->
            messages.add(JsonObject().apply {
                addProperty("role", "assistant")
                addProperty("content", round.request.text)
                add("tool_calls", JsonArray().apply {
                    round.request.tools.forEach { tool ->
                        add(JsonObject().apply {
                            addProperty("id", tool.id)
                            addProperty("type", "function")
                            add("function", JsonObject().apply {
                                addProperty("name", tool.name)
                                addProperty("arguments", tool.arguments.toString())
                            })
                        })
                    }
                })
            })
            round.request.tools.zip(round.results).forEach { (tool, result) ->
                messages.add(JsonObject().apply {
                    addProperty("role", "tool")
                    addProperty("tool_call_id", tool.id)
                    addProperty("content", result)
                })
            }
        }
        return send(provider, input, messages, tools, spent)
    }

    /** 需要密钥却没有设置时，请求不会发出。 */
    fun hasCredential(provider: NpcLlmConfig.Provider) = provider.apiKeyEnv.isBlank() || System.getenv(provider.apiKeyEnv) != null

    private fun messages(input: Input) = JsonArray().apply {
        add(JsonObject().apply {
            addProperty("role", "system")
            addProperty(
                "content",
                input.persona +
                    "\nYou are writing a Contact postcard to the player. " +
                    "Your final response MUST be a JSON object with exactly two string fields: " +
                    "reply and mail_policy. reply is the exact text that will be written on the outgoing " +
                    "Contact postcard. " +
                    "Write a short, natural letter, usually three to six lines\u003b " +
                    "keep internal identifiers and diagnostic metadata out of normal conversation. " +
                    "Longer letters are sent on consecutive cards without losing their words. " +
                    "Write the letter and every quest text in the language the player writes in, unless your role says otherwise. " +
                    "mail_policy is mandatory and is your decision about the received items: " +
                    "keep retains them for this NPC's future conversation, " +
                    "return sends current and previously kept items back unchanged, " +
                    "withReward stores the current items until this NPC's quest reward is claimed " +
                    "and returns them in the same reward delivery, " +
                    "and discard discards the current items. Choose the policy yourself\u003b never omit it. " +
                    "Do not invent tool results. Quest tools are restricted by server authorization." +
                    (if ("publish_quest" !in input.tools) "" else " Only say that you have given out a quest " +
                        "after publish_quest returned its ID. If it was rejected, correct it or do not mention a quest.")
            )
        })
        input.history.forEach {
            add(JsonObject().apply {
                addProperty("role", it.role)
                addProperty("content", it.text)
            })
        }
        add(JsonObject().apply {
            addProperty("role", "user")
            // 语言提示要紧跟在来信后面；写在开头的说明里，模型会顺着自己上一封信的语言写下去。
            addProperty("content", input.text + (if (input.quests.isEmpty()) "" else
                "\n[Quests you gave earlier, key = title: " + input.quests.entries.joinToString("; ") { "${it.key} = ${it.value}" } + "]") +
                (if (input.language.isBlank()) "" else
                    "\n[If this mail contains no words written by the player, answer in the language of their game, ${input.language}, even if your earlier letters used another one.]"))
        })
    }

    private fun send(
        provider: NpcLlmConfig.Provider,
        input: Input,
        messages: JsonArray,
        tools: Set<String>,
        spent: (Usage) -> Unit,
        mayCall: Boolean = tools.isNotEmpty()
    ): Response {
        val hasTools = tools.isNotEmpty()
        val body = JsonObject().apply {
            addProperty("model", input.model)
            addProperty(provider.maxTokensField, provider.maxTokens)
            add("messages", messages)
            if (!hasTools) add("response_format", JsonObject().apply { addProperty("type", "json_object") })
            if (input.reasoning != "default") addProperty("reasoning_effort", input.reasoning)
            if (hasTools) add("tools", JsonArray().apply {
                tools.sorted().forEach { name -> add(schema(name, input.rewardLimits, input.allowCheckmarkTasks)) }
            })
        }
        val key = if (provider.apiKeyEnv.isBlank()) "" else System.getenv(provider.apiKeyEnv)
            ?: error("Configured API credential is absent")
        val endpoint = provider.endpoint.trimEnd('/').let {
            if (it.endsWith("/chat/completions")) it else "$it/chat/completions"
        }
        val builder = HttpRequest.newBuilder(URI(endpoint))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
        // 部分网关会拒绝 Java 默认的客户端标识；留空则使用 Java 默认值。
        if (provider.userAgent.isNotBlank()) builder.header("User-Agent", provider.userAgent)
        if (key.isNotBlank()) builder.header("Authorization", "Bearer $key")
        val result = await(client.sendAsync(builder.build(), boundedBodyHandler(262144)), provider.timeoutSeconds)
        val text = String(result.body(), Charsets.UTF_8)
        require(result.statusCode() in 200..299) { "Provider request failed (${result.statusCode()})" }
        val envelope = parseObject(text, "HTTP response")
        usage(envelope)?.let(spent)
        val choices = envelope["choices"]?.takeIf { it.isJsonArray }?.asJsonArray
            ?: error("Provider HTTP response has no choices array")
        require(!choices.isEmpty) { "Provider HTTP response has no choices" }
        val choice = choices.first().takeIf { it.isJsonObject }?.asJsonObject
        // 会先思考的模型很容易用完上限，留下空的或只有一半的回信；说清楚原因，否则看起来像是格式错误。
        require((choice?.get("finish_reason") as? JsonPrimitive)?.asString != "length") {
            "The answer was cut off at maxTokens = ${provider.maxTokens}. Raise maxTokens, or lower reasoning"
        }
        val message = choice?.get("message")
            ?.takeIf { it.isJsonObject }?.asJsonObject
            ?: error("Provider HTTP response has no message object")
        val content = message["content"]?.takeUnless { it.isJsonNull }?.asString.orEmpty()
        val calls = message["tool_calls"]?.takeUnless { it.isJsonNull }
        require(calls == null || calls.isJsonArray) { "Provider tool_calls must be an array" }
        val called = calls?.asJsonArray?.map { raw ->
            val t = raw.takeIf { it.isJsonObject }?.asJsonObject ?: error("Provider tool call must be an object")
            val f = t.getAsJsonObject("function") ?: error("Provider tool call has no function object")
            val arguments = f["arguments"]?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                ?: error("Provider tool arguments must be a JSON string")
            Tool(
                t["id"]?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                    ?: error("Provider tool call ID must be a string"),
                f["name"]?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                    ?: error("Provider tool name must be a string"),
                parseToolArguments(arguments)
            )
        }.orEmpty()
        require(called.size <= 4 && content.length <= 8192 && (mayCall || called.isEmpty())) {
            "Provider output exceeds limit"
        }
        if (called.isNotEmpty()) return Response(content, called)
        val reaction = parseReaction(content)
        require(reaction.keySet().all { it in setOf("reply", "mail_policy") }) { "Unknown NPC response fields" }
        val replyValue = reaction["reply"] ?: error("NPC reply is required")
        require(replyValue.isJsonPrimitive && replyValue.asJsonPrimitive.isString) { "NPC reply must be a string" }
        val reply = replyValue.asString
        require(reply.isNotBlank()) { "NPC postcard reply must not be blank" }
        val policyValue = reaction["mail_policy"]
            ?: error("NPC mail_policy is required\u003b item disposition must be decided by the NPC")
        require(policyValue.isJsonPrimitive && policyValue.asJsonPrimitive.isString) {
            "NPC mail_policy must be a string"
        }
        val policy = normalizeMailPolicy(policyValue.asString)
        require(reply.length <= 2000 && policy in setOf("keep", "return", "withReward", "discard")) {
            "Invalid NPC reaction"
        }
        return Response(reply, emptyList(), policy)
    }

    /** HttpRequest 自带的超时只等到响应头；这里限制整次请求，服务商发到一半卡住时也能按时断开。 */
    private fun <T> await(pending: CompletableFuture<T>, seconds: Int): T = try {
        pending.get(seconds.toLong(), TimeUnit.SECONDS)
    } catch (timeout: TimeoutException) {
        pending.cancel(true)
        throw IllegalStateException("Provider did not finish within $seconds seconds", timeout)
    } catch (interrupted: InterruptedException) {
        pending.cancel(true)
        throw interrupted
    } catch (failure: ExecutionException) {
        throw failure.cause ?: failure
    }

    private fun boundedBodyHandler(limit: Int): HttpResponse.BodyHandler<ByteArray> =
        HttpResponse.BodyHandler { _ ->
            object : HttpResponse.BodySubscriber<ByteArray> {
                private val body = ByteArrayOutputStream()
                private val result = CompletableFuture<ByteArray>()
                private lateinit var subscription: Flow.Subscription

                override fun getBody(): CompletionStage<ByteArray> = result
                override fun onSubscribe(value: Flow.Subscription) {
                    subscription = value
                    value.request(1)
                }
                override fun onNext(buffers: List<ByteBuffer>) {
                    try {
                        for (buffer in buffers) {
                            val size = buffer.remaining()
                            require(body.size() + size <= limit) { "Provider response exceeds limit" }
                            val bytes = ByteArray(size)
                            buffer.get(bytes)
                            body.write(bytes)
                        }
                        subscription.request(1)
                    } catch (error: Throwable) {
                        subscription.cancel()
                        result.completeExceptionally(error)
                    }
                }
                override fun onError(error: Throwable) {
                    result.completeExceptionally(error)
                }
                override fun onComplete() {
                    result.complete(body.toByteArray())
                }
            }
        }

    private fun usage(envelope: JsonObject): Usage? {
        val usage = envelope["usage"] as? JsonObject ?: return null
        fun tokens(key: String) = runCatching { usage[key].asLong }.getOrNull()?.takeIf { it >= 0 }
        return Usage(tokens("prompt_tokens") ?: return null, tokens("completion_tokens") ?: return null)
    }

    private fun normalizeMailPolicy(policy: String): String = when (policy) {
        "with_rewards", "with_reward" -> "withReward"
        else -> policy
    }

    private fun parseObject(json: String, stage: String): JsonObject = try {
        JsonParser.parseString(json).takeIf { it.isJsonObject }?.asJsonObject
            ?: throw IllegalArgumentException("Provider $stage must be a JSON object")
    } catch (error: RuntimeException) {
        if (error is IllegalArgumentException && error.message == "Provider $stage must be a JSON object") throw error
        throw IllegalArgumentException("Malformed provider $stage", error)
    }

    /** 部分 OpenAI 兼容网关会用一对单引号包裹合法的 JSON 工具参数文本。 */
    private fun parseToolArguments(raw: String): JsonObject {
        val trimmed = raw.trim()
        return try {
            parseObject(trimmed, "tool arguments")
        } catch (direct: IllegalArgumentException) {
            if (trimmed.length >= 2 && trimmed.first() == '\'' && trimmed.last() == '\'') {
                parseObject(trimmed.substring(1, trimmed.length - 1), "tool arguments")
            } else throw direct
        }
    }

    /** 部分本地网关会在 JSON 回信决策外层额外包裹一对单引号。 */
    private fun parseReaction(raw: String): JsonObject {
        val trimmed = raw.trim()
        return try {
            parseObject(trimmed, "NPC reaction")
        } catch (direct: IllegalArgumentException) {
            if (trimmed.length >= 2 && trimmed.first() == '\'' && trimmed.last() == '\'') {
                parseObject(trimmed.substring(1, trimmed.length - 1), "NPC reaction")
            } else if (trimmed.startsWith("```") && trimmed.endsWith("```") && trimmed.length >= 6) {
                val inner = trimmed.indexOf('\n')
                    .let { if (it >= 0) trimmed.substring(it + 1) else trimmed.removePrefix("```") }
                    .removeSuffix("```").trim()
                parseObject(inner, "NPC reaction")
            } else throw direct
        }
    }

    @JvmOverloads
    fun schema(
        name: String,
        limits: NpcLlmConfig.RewardLimits = NpcLlmConfig.RewardLimits(),
        allowCheckmark: Boolean = true
    ): JsonObject = JsonParser.parseString(
        if (name == "get_quest")
            "\n        " +
                """{"type":"function","function":{"name":"get_quest",""" +
                """"description":"Read a quest you gave earlier in this conversation: its title, whether it is completed and its progress.",""" +
                """"parameters":{"type":"object","properties":{"key":{"type":"string"}},""" +
                """"required":["key"],"additionalProperties":false}}}""" +
                "\n    "
        else
            "\n        " +
                """{"type":"function","function":{"name":"publish_quest",""" +
                """"description":"Publish one quest in the configured chapter, scoped to this player or team. """ +
                """Reusing key is idempotent. Only ask for items that exist in Minecraft or its mods; """ +
                """if an item is rejected, ask for a real one instead and keep the texts in line with it.","parameters":{"type":"object","properties":{""" +
                """"key":{"type":"string"},"options":{"type":"object","properties":{""" +
                """"title":{"type":"string"},"subtitle":{"type":"string"},""" +
                """"description":{"type":"array","items":{"type":"string"}},""" +
                """"x":{"type":"number"},"y":{"type":"number"}},"additionalProperties":false},""" +
                """"tasks":{"type":"array","items":{"type":"object","properties":{""" +
                """"type":{"type":"string"},"data":{"type":"object"}},""" +
                """"required":["type"],"additionalProperties":false}},""" +
                """"rewards":{"type":"array","items":{"type":"object","properties":{""" +
                """"type":{"type":"string"},"data":{"type":"object"}},""" +
                """"required":["type"],"additionalProperties":false}}},""" +
                """"required":["key","tasks","rewards"],"additionalProperties":false}}}""" +
                "\n    "
    ).asJsonObject.also { schema ->
        if (name == "publish_quest") {
            val function = schema.getAsJsonObject("function")
            // 事先告诉模型上限，减少因超限被拒绝的发布。
            function.addProperty("description", function["description"].asString +
                " Server limits per quest: at most ${limits.maxRewards} rewards, ${limits.maxItemCount} of one item, " +
                "${limits.maxTotalItems} items in total, counting random bonuses and every table entry given." +
                (if (limits.allowItemData) "" else " Reward items must not carry custom data.") +
                (if (limits.allowedItems.isEmpty()) "" else " Allowed reward items: ${limits.allowedItems.joinToString().take(1000)}.") +
                (if (limits.deniedItems.isEmpty()) "" else " Forbidden reward items: ${limits.deniedItems.joinToString().take(1000)}."))
            val properties = function.getAsJsonObject("parameters").getAsJsonObject("properties")
            val types = mapOf("tasks" to NpcLlmTools.taskTypes(allowCheckmark), "rewards" to NpcLlmTools.rewardTypes)
            for ((field, allowed) in types) {
                val type = properties.getAsJsonObject(field)
                    .getAsJsonObject("items")
                    .getAsJsonObject("properties")
                    .getAsJsonObject("type")
                type.add("enum", JsonArray().apply { allowed.sorted().forEach { add(it) } })
                properties.getAsJsonObject(field).getAsJsonObject("items").getAsJsonObject("properties").getAsJsonObject("data")
                    .addProperty("description", if (field == "tasks") TASK_DATA else REWARD_DATA)
                if (field == "tasks" && allowCheckmark) type.addProperty("description", CHECKMARK_NOTE)
            }
        }
    }
}
