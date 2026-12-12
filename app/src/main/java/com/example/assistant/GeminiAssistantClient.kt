package com.example.assistant

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_TOOL_ROUNDS = 5

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403|404)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

internal data class AssistantFunctionCall(
    val name: String,
    val args: Map<String, JsonElement>,
)

internal data class AssistantModelResponse(
    val text: String?,
    val functionCalls: List<AssistantFunctionCall>,
)

internal interface AssistantModelSession {
    val history: List<Content>
    suspend fun sendMessage(text: String): AssistantModelResponse
    suspend fun sendMessage(content: Content): AssistantModelResponse
}

internal interface AssistantChatModel {
    fun startSession(history: List<Content>): AssistantModelSession
}

private class FirebaseAssistantChatModel(
    private val generativeModel: GenerativeModel,
) : AssistantChatModel {
    override fun startSession(history: List<Content>): AssistantModelSession {
        val chat = generativeModel.startChat(history = history)
        return object : AssistantModelSession {
            override val history: List<Content>
                get() = chat.history

            override suspend fun sendMessage(text: String): AssistantModelResponse {
                val resp = chat.sendMessage(text)
                return AssistantModelResponse(
                    text = resp.text,
                    functionCalls = resp.functionCalls.map { call ->
                        AssistantFunctionCall(name = call.name, args = call.args)
                    },
                )
            }

            override suspend fun sendMessage(content: Content): AssistantModelResponse {
                val resp = chat.sendMessage(content)
                return AssistantModelResponse(
                    text = resp.text,
                    functionCalls = resp.functionCalls.map { call ->
                        AssistantFunctionCall(name = call.name, args = call.args)
                    },
                )
            }
        }
    }
}

data class ChannelChip(
    val id: Long,
    val name: String,
    val group: String,
)

data class AssistantTurnResult(
    val replyText: String,
    val channelChips: List<ChannelChip> = emptyList(),
    val shouldCloseSheet: Boolean = false,
)

class GeminiAssistantClient internal constructor(
    private val toolRegistry: ToolRegistry,
    private val primaryModelOverride: AssistantChatModel?,
    private val fallbackModelOverride: AssistantChatModel?,
) {
    constructor(toolRegistry: ToolRegistry) : this(
        toolRegistry = toolRegistry,
        primaryModelOverride = null,
        fallbackModelOverride = null,
    )

    private val history = mutableListOf<Content>()

    internal fun currentHistory(): List<Content> = history.toList()

    private val systemPrompt: Content by lazy {
        content {
            text(
                """
                You are the PureStream Live TV, TV Guide, and Movies & Series assistant.
                Always use your tools to act rather than guessing channel names, titles, ids, or schedules.
                Never invent channels, programmes, movies, series, or streams, and never claim an action succeeded without running a tool.
                Guidelines:
                - Live TV: call search_channels to find channels, and play_channel using its numeric channel_id to start playback.
                - TV Guide: call search_guide or whats_on_now to answer what is on TV now or upcoming, and play_channel when the user asks to watch a programme.
                - Movies & Series (addons and provider VOD): call search_titles to search movies/series across both sources, get_title_details for year/rating/cast/description/seasons, list_streams(id, season, episode) to see playable streams (including from your provider), and play_stream(index) to start playing the chosen stream.
                - Playback History: call get_recent_history(limit) (up to 10) to answer what the user was recently watching, and call play_last_watched() when asked to play or resume what they were watching.
                - If a search returns 0 matches, clearly tell the user no matches were found and suggest checking Playlists or Addons.
                - If several Live TV channels match, keep your reply short and invite the user to tap one of the channel chips below your message or tell you which to play.
                - If the user asks to open a screen (live, guide, vod, favorites, settings, playlists), call open_screen.
                - If the user asks about recording or catch-up, explain briefly that you handle Live TV, TV Guide, Movies & Series addons, Favorites, and navigation.
                - Keep replies concise (1 to 3 short sentences). Never output or guess URLs or server addresses.
                """.trimIndent(),
            )
        }
    }

    private val declaredTools: List<Tool> by lazy {
        listOf(Tool.functionDeclarations(buildFunctionDeclarations()))
    }

    private fun createModel(modelName: String, level: ThinkingLevel): AssistantChatModel {
        val generativeModel = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            tools = declaredTools,
            systemInstruction = systemPrompt,
        )
        return FirebaseAssistantChatModel(generativeModel)
    }

    private val primaryModel: AssistantChatModel by lazy {
        primaryModelOverride ?: createModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackModel: AssistantChatModel by lazy {
        fallbackModelOverride ?: createModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    fun clearHistory() {
        history.clear()
    }

    suspend fun sendMessage(userText: String): AssistantTurnResult {
        val cleanInput = userText.trim()
        require(cleanInput.isNotEmpty()) { "Message cannot be empty." }

        val historySnapshot = sanitizeHistoryRoles(history)
        return runWithFallback { model ->
            val session = model.startSession(history = historySnapshot)
            val matchedChips = mutableListOf<ChannelChip>()
            var shouldCloseSheet = false

            var response = session.sendMessage(cleanInput)
            var rounds = 0
            var stoppedAtMaxRounds = false

            while (response.functionCalls.isNotEmpty()) {
                if (rounds >= MAX_TOOL_ROUNDS) {
                    stoppedAtMaxRounds = true
                    break
                }

                rounds += 1
                val calls = response.functionCalls
                val responseParts = mutableListOf<FunctionResponsePart>()

                for (call in calls) {
                    val toolArgs = ToolArguments(jsonMapToKotlinMap(call.args))
                    val toolResult = try {
                        toolRegistry.execute(call.name, toolArgs)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        ToolResult.Error(
                            sanitizeMetadataText(
                                t.message?.takeIf { it.isNotBlank() } ?: "Tool '${call.name}' failed.",
                            ),
                        )
                    }

                    if ((call.name == LiveAssistantToolNames.SEARCH_CHANNELS ||
                            call.name == LiveAssistantToolNames.SEARCH_GUIDE ||
                            call.name == LiveAssistantToolNames.WHATS_ON_NOW) &&
                        toolResult is ToolResult.Success
                    ) {
                        val chips = extractChannelChips(toolResult.data)
                        if (chips.isNotEmpty()) {
                            matchedChips.clear()
                            matchedChips.addAll(chips.take(5))
                        }
                    }

                    if ((call.name == LiveAssistantToolNames.PLAY_CHANNEL ||
                            call.name == LiveAssistantToolNames.PLAY_STREAM ||
                            call.name == LiveAssistantToolNames.PLAY_LAST_WATCHED ||
                            call.name == LiveAssistantToolNames.OPEN_SCREEN) &&
                        toolResult is ToolResult.Success
                    ) {
                        shouldCloseSheet = true
                    }

                    responseParts.add(
                        FunctionResponsePart(
                            name = call.name,
                            response = toolResultToJsonObject(toolResult),
                        ),
                    )
                }

                // Gemini API requires tool response messages to use role "user" (never "function").
                val functionResponseContent = content(role = "user") {
                    responseParts.forEach { part(it) }
                }
                response = session.sendMessage(functionResponseContent)
            }

            val finalText = when {
                stoppedAtMaxRounds && response.text.isNullOrBlank() ->
                    "I reached the maximum number of steps ($MAX_TOOL_ROUNDS) for that request. Please try asking in a simpler way."
                !response.text.isNullOrBlank() -> response.text!!.trim()
                shouldCloseSheet -> "Done."
                else -> "I could not complete that request. Try rephrasing it."
            }

            history.clear()
            history.addAll(sanitizeHistoryRoles(session.history))

            AssistantTurnResult(
                replyText = finalText,
                channelChips = matchedChips.take(5),
                shouldCloseSheet = shouldCloseSheet,
            )
        }
    }

    private fun sanitizeHistoryRoles(items: List<Content>): List<Content> {
        return items.map { item ->
            val currentRole = item.role
            val normalizedRole = when {
                currentRole == "model" -> "model"
                currentRole == "user" -> "user"
                item.parts.any { it is FunctionResponsePart } -> "user"
                else -> "user"
            }
            if (normalizedRole == currentRole) {
                item
            } else {
                Content(role = normalizedRole, parts = item.parts)
            }
        }
    }

    private fun buildFunctionDeclarations(): List<FunctionDeclaration> {
        return toolRegistry.allTools().map { def ->
            val paramSchemas = def.parameters.associate { param ->
                param.name to param.toSchema()
            }
            val optional = def.parameters.filter { !it.required }.map { it.name }
            FunctionDeclaration(
                name = def.name,
                description = def.description,
                parameters = paramSchemas,
                optionalParameters = optional,
            )
        }
    }

    private fun ToolParameter.toSchema(): Schema {
        return when (type) {
            ToolParamType.STRING -> Schema.string(description = description)
            ToolParamType.INTEGER -> Schema.integer(description = description)
            ToolParamType.NUMBER -> Schema.double(description = description)
            ToolParamType.BOOLEAN -> Schema.boolean(description = description)
            ToolParamType.ENUM -> Schema.enumeration(
                values = enumValues,
                description = description,
            )
        }
    }

    private fun extractChannelChips(data: Map<String, Any?>): List<ChannelChip> {
        val rawProgrammes = data["programmes"] as? List<*>
        if (rawProgrammes != null) {
            return rawProgrammes.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                val id = (map["channel_id"] as? Number)?.toLong() ?: return@mapNotNull null
                val channelName = (map["channel_name"] as? String).orEmpty().ifBlank { return@mapNotNull null }
                val title = (map["title"] as? String).orEmpty()
                ChannelChip(id = id, name = channelName, group = title)
            }.distinctBy { it.id }
        }

        val rawChannels = data["channels"] as? List<*> ?: return emptyList()
        return rawChannels.mapNotNull { entry ->
            val map = entry as? Map<*, *> ?: return@mapNotNull null
            val id = ((map["channel_id"] ?: map["id"]) as? Number)?.toLong() ?: return@mapNotNull null
            val name = ((map["channel_name"] ?: map["name"]) as? String).orEmpty().ifBlank { return@mapNotNull null }
            val group = (map["group"] as? String).orEmpty()
            ChannelChip(id = id, name = name, group = group)
        }.distinctBy { it.id }
    }

    private suspend fun <T> runWithFallback(
        block: suspend (AssistantChatModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(ASSISTANT_LOG_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(ASSISTANT_LOG_TAG, "Primary model hit transient error; failing over: ${formatSafeErrorDetails(e)}", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message ||
                "service_disabled" in message ||
                "not_found" in message ||
                "is not found" in message ||
                NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)
            ) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private fun jsonMapToKotlinMap(raw: Map<String, JsonElement>): Map<String, Any?> {
        return raw.mapValues { (_, element) -> jsonElementToKotlin(element) }
    }

    private fun jsonElementToKotlin(element: JsonElement): Any? {
        return when (element) {
            is JsonNull -> null
            is JsonPrimitive -> {
                if (element.isString) {
                    element.content
                } else {
                    element.booleanOrNull ?: element.longOrNull ?: element.doubleOrNull ?: element.content
                }
            }
            is JsonObject -> element.mapValues { (_, child) -> jsonElementToKotlin(child) }
            is JsonArray -> element.map { child -> jsonElementToKotlin(child) }
        }
    }

    private fun toolResultToJsonObject(result: ToolResult): JsonObject {
        val payload: Map<String, Any?> = when (result) {
            is ToolResult.Success -> result.data
            is ToolResult.Error -> mapOf("error" to sanitizeMetadataText(result.message))
            is ToolResult.RequiresConfirmation -> mapOf(
                "requires_confirmation" to true,
                "action_title" to result.actionTitle,
                "action_description" to result.actionDescription,
            )
        }
        return kotlinToJsonElement(payload) as JsonObject
    }

    private fun kotlinToJsonElement(value: Any?): JsonElement {
        return when (value) {
            null -> JsonNull
            is JsonElement -> value
            is Boolean -> JsonPrimitive(value)
            is Number -> JsonPrimitive(value)
            is String -> JsonPrimitive(value)
            is Map<*, *> -> JsonObject(
                value.entries
                    .filter { it.key != null }
                    .associate { (k, v) -> k.toString() to kotlinToJsonElement(v) },
            )
            is Iterable<*> -> JsonArray(value.map { kotlinToJsonElement(it) })
            else -> JsonPrimitive(value.toString())
        }
    }
}
