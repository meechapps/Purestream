package com.example.assistant

/**
 * Supported parameter types for assistant function-calling tools.
 */
enum class ToolParamType {
    STRING,
    INTEGER,
    NUMBER,
    BOOLEAN,
    ENUM,
}

/**
 * Typed parameter definition for an assistant tool.
 */
data class ToolParameter(
    val name: String,
    val description: String,
    val type: ToolParamType,
    val required: Boolean = true,
    val enumValues: List<String> = emptyList(),
)

/**
 * Validated arguments passed to a tool handler at runtime.
 */
class ToolArguments(
    private val values: Map<String, Any?> = emptyMap(),
) {
    fun string(key: String): String? = values[key] as? String

    fun int(key: String): Int? = (values[key] as? Number)?.toInt()

    fun long(key: String): Long? = (values[key] as? Number)?.toLong()

    fun double(key: String): Double? = (values[key] as? Number)?.toDouble()

    fun boolean(key: String): Boolean? = values[key] as? Boolean

    fun rawMap(): Map<String, Any?> = values
}

/**
 * Structured outcome returned by a tool handler to the assistant orchestrator.
 */
sealed interface ToolResult {
    data class Success(
        val data: Map<String, Any?>,
    ) : ToolResult

    data class RequiresConfirmation(
        val actionTitle: String,
        val actionDescription: String,
        val confirmAction: suspend () -> ToolResult,
    ) : ToolResult

    data class Error(
        val message: String,
    ) : ToolResult
}

/**
 * Metadata and handler contract for a single assistant tool.
 *
 * Privacy rule: Handlers must only accept/return safe search terms and result metadata
 * (titles, groups, times, descriptions) and must NEVER expose playlist URLs, stream URLs,
 * usernames, passwords, tokens, or addon URLs.
 */
data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: List<ToolParameter> = emptyList(),
    val requiresConfirmation: Boolean = false,
    val handler: suspend (ToolArguments) -> ToolResult,
)
