package com.example.assistant

import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.content
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiAssistantClientTest {

    @Test
    fun toolResponsesUseUserRoleAndPreserveModelRoleInHistory() = runTest {
        val registry = ToolRegistry().apply {
            register(
                ToolDefinition(
                    name = "search_channels",
                    description = "Search channels",
                    parameters = listOf(
                        ToolParameter("query", "Query", ToolParamType.STRING, required = true),
                    ),
                    handler = { args ->
                        val query = args.string("query").orEmpty()
                        ToolResult.Success(
                            mapOf(
                                "channels" to listOf(
                                    mapOf("id" to 42L, "name" to "Sports $query", "group" to "Sports"),
                                ),
                            ),
                        )
                    },
                ),
            )
        }

        val recordedSentContents = mutableListOf<Content>()
        val fakeModel = FakeAssistantChatModel { callCount, history ->
            when (callCount) {
                1 -> AssistantModelResponse(
                    text = null,
                    functionCalls = listOf(
                        AssistantFunctionCall(
                            name = "search_channels",
                            args = mapOf("query" to JsonPrimitive("HD")),
                        ),
                    ),
                )
                else -> AssistantModelResponse(
                    text = "I found Sports HD for you.",
                    functionCalls = emptyList(),
                )
            }
        }.also { it.recordedContents = recordedSentContents }

        val client = GeminiAssistantClient(
            toolRegistry = registry,
            primaryModelOverride = fakeModel,
            fallbackModelOverride = fakeModel,
        )

        val result = client.sendMessage("Find sports HD")

        assertEquals("I found Sports HD for you.", result.replyText)
        assertEquals(1, result.channelChips.size)
        assertEquals("Sports HD", result.channelChips.first().name)

        // Check that the FunctionResponsePart content sent back to the model uses role "user", never "function"
        assertEquals(1, recordedSentContents.size)
        val sentToolResponse = recordedSentContents.first()
        assertEquals("user", sentToolResponse.role)
        assertTrue(sentToolResponse.parts.any { it is FunctionResponsePart })

        // Verify persisted chat history contains only "user" and "model" roles
        val savedHistory = client.currentHistory()
        assertTrue(savedHistory.isNotEmpty())
        assertTrue(savedHistory.all { it.role == "user" || it.role == "model" })
        assertFalse(savedHistory.any { it.role == "function" })
        assertTrue(savedHistory.any { it.role == "model" && it.parts.any { part -> part is FunctionCallPart } })
        assertTrue(savedHistory.any { it.role == "user" && it.parts.any { part -> part is FunctionResponsePart } })
    }

    @Test
    fun multipleToolCallsAreSentBackTogetherAndToolExceptionsBecomeErrorResults() = runTest {
        val registry = ToolRegistry().apply {
            register(
                ToolDefinition(
                    name = "good_tool",
                    description = "Succeeds",
                    parameters = emptyList(),
                    handler = { ToolResult.Success(mapOf("ok" to true)) },
                ),
            )
            register(
                ToolDefinition(
                    name = "crashing_tool",
                    description = "Throws exception",
                    parameters = emptyList(),
                    handler = { throw IllegalStateException("Database temporarily busy") },
                ),
            )
        }

        val recordedSentContents = mutableListOf<Content>()
        val fakeModel = FakeAssistantChatModel { callCount, _ ->
            when (callCount) {
                1 -> AssistantModelResponse(
                    text = null,
                    functionCalls = listOf(
                        AssistantFunctionCall(name = "good_tool", args = emptyMap()),
                        AssistantFunctionCall(name = "crashing_tool", args = emptyMap()),
                    ),
                )
                else -> AssistantModelResponse(
                    text = "One tool succeeded and the other reported that the database is busy.",
                    functionCalls = emptyList(),
                )
            }
        }.also { it.recordedContents = recordedSentContents }

        val client = GeminiAssistantClient(
            toolRegistry = registry,
            primaryModelOverride = fakeModel,
            fallbackModelOverride = fakeModel,
        )

        val result = client.sendMessage("Run both tools")
        assertEquals("One tool succeeded and the other reported that the database is busy.", result.replyText)

        // All tool responses from the round must be batched into one "user" message
        assertEquals(1, recordedSentContents.size)
        val batchMessage = recordedSentContents.single()
        assertEquals("user", batchMessage.role)
        val responseParts = batchMessage.parts.filterIsInstance<FunctionResponsePart>()
        assertEquals(2, responseParts.size)
        assertEquals("good_tool", responseParts[0].name)
        assertEquals("crashing_tool", responseParts[1].name)
        assertEquals(
            "Database temporarily busy",
            responseParts[1].response["error"]?.jsonPrimitive?.content,
        )
    }

    @Test
    fun stopsAfterFiveToolRoundsWithFriendlyMessage() = runTest {
        val registry = ToolRegistry().apply {
            register(
                ToolDefinition(
                    name = "loop_tool",
                    description = "Loops",
                    parameters = emptyList(),
                    handler = { ToolResult.Success(mapOf("step" to "next")) },
                ),
            )
        }

        var roundsObserved = 0
        val fakeModel = FakeAssistantChatModel { _, _ ->
            roundsObserved++
            AssistantModelResponse(
                text = null,
                functionCalls = listOf(AssistantFunctionCall(name = "loop_tool", args = emptyMap())),
            )
        }

        val client = GeminiAssistantClient(
            toolRegistry = registry,
            primaryModelOverride = fakeModel,
            fallbackModelOverride = fakeModel,
        )

        val result = client.sendMessage("Keep looping")
        assertTrue(result.replyText.contains("maximum number of steps (5)"))
        // 1 initial prompt + 5 tool rounds = 6 model turns
        assertEquals(6, roundsObserved)
    }

    private class FakeAssistantChatModel(
        private val responder: (callNumber: Int, history: List<Content>) -> AssistantModelResponse,
    ) : AssistantChatModel {
        var recordedContents: MutableList<Content> = mutableListOf()

        override fun startSession(history: List<Content>): AssistantModelSession {
            return object : AssistantModelSession {
                private val sessionHistory = history.toMutableList()
                private var calls = 0

                override val history: List<Content>
                    get() = sessionHistory.toList()

                override suspend fun sendMessage(text: String): AssistantModelResponse {
                    sessionHistory.add(content(role = "user") { text(text) })
                    return nextResponse()
                }

                override suspend fun sendMessage(content: Content): AssistantModelResponse {
                    recordedContents.add(content)
                    sessionHistory.add(content)
                    return nextResponse()
                }

                private fun nextResponse(): AssistantModelResponse {
                    calls += 1
                    val resp = responder(calls, sessionHistory)
                    val modelParts = buildList {
                        resp.functionCalls.forEach { call ->
                            add(FunctionCallPart(name = call.name, args = call.args))
                        }
                        if (!resp.text.isNullOrBlank()) {
                            add(TextPart(resp.text))
                        }
                    }
                    sessionHistory.add(Content(role = "model", parts = modelParts))
                    return resp
                }
            }
        }
    }
}
