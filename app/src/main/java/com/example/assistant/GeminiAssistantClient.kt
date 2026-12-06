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

class GeminiAssistantClient(
    private val toolRegistry: ToolRegistry,
) {
    private val history = mutableListOf<Content>()

    private val systemPrompt: Content by lazy {
        content {
            text(
                """
                You are the PureStream Live TV and TV Guide assistant.
                Always use your tools to act rather than guessing channel names, ids, or schedules.
                Never invent channels, programmes, or claim an action succeeded without running a tool.
                Guidelines:
                - When the user asks to find, watch, or play a channel, call search_channels first unless you already have its exact channel_id from this chat.
                - When the user asks what is on TV, what sports/shows/movies/hockey are on tonight or right now, call search_guide or whats_on_now.
                - If the user asks to play or watch a channel or programme found in the search results, call play_channel immediately using its numeric channel_id.
                - If search_channels or search_guide returns 0 matches, clearly tell the user no matches were found and offer to search differently.
                - If several channels or programmes match, keep your reply short and invite the user to tap one of the channel chips below your message or tell you which to play.
                - If the user asks to open a screen (live, guide, favorites, settings, playlists), call open_screen.
                - If the user asks about movies & series addons, Stremio VOD, recording, or catch-up, explain briefly that you currently handle Live TV, TV Guide, Favorites, and navigation.
                - Keep replies concise (1 to 3 short sentences).
                """.trimIndent(),
            )
        }
    }

    private val declaredTools: List<Tool> by lazy {
        listOf(Tool.functionDeclarations(buildFunctionDeclarations()))
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel {
        return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            tools = declaredTools,
            systemInstruction = systemPrompt,
        )
    }

    private val primaryModel: GenerativeModel by lazy {
        createModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackModel: GenerativeModel by lazy {
        createModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    fun clearHistory() {
        history.clear()
    }

    suspend fun sendMessage(userText: String): AssistantTurnResult {
        val cleanInput = userText.trim()
        require(cleanInput.isNotEmpty()) { "Message cannot be empty." }

        val historySnapshot = history.toList()
        return runWithFallback { model ->
            val chat = model.startChat(history = historySnapshot)
            val matchedChips = mutableListOf<ChannelChip>()
            var shouldCloseSheet = false

            var response = chat.sendMessage(cleanInput)
            var rounds = 0

            while (rounds < MAX_TOOL_ROUNDS) {
                val calls = response.functionCalls
                if (calls.isEmpty()) break

                rounds += 1
                val responseParts = mutableListOf<FunctionResponsePart>()

                for (call in calls) {
                    val toolArgs = ToolArguments(jsonMapToKotlinMap(call.args))
                    val toolResult = toolRegistry.execute(call.name, toolArgs)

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

                val functionResponseContent = content("function") {
                    responseParts.forEach { part(it) }
                }
                response = chat.sendMessage(functionResponseContent)
            }

            val finalText = response.text?.trim().orEmpty().ifEmpty {
                if (shouldCloseSheet) {
                    "Done."
                } else {
                    "I could not complete that request. Try rephrasing it."
                }
            }

            history.clear()
            history.addAll(chat.history)

            AssistantTurnResult(
                replyText = finalText,
                channelChips = matchedChips.take(5),
                shouldCloseSheet = shouldCloseSheet,
            )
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
        block: suspend (GenerativeModel) -> T,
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
            is ToolResult.Error -> mapOf("error" to result.message)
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
