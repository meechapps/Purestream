package com.example.assistant

/**
 * Central registry for Gemini function-calling tools exposed across feature repositories.
 *
 * Currently empty by blueprint design; tools will be registered incrementally as stages are built:
 * - search_channels
 * - search_guide
 * - search_vod
 * - search_addon_catalogs
 * - get_details
 * - play
 * - add_favorite
 * - remove_favorite
 * - open_screen
 * - set_reminder
 */
class ToolRegistry {
    private val tools = linkedMapOf<String, ToolDefinition>()

    fun register(tool: ToolDefinition) {
        tools[tool.name] = tool
    }

    fun unregister(name: String) {
        tools.remove(name)
    }

    fun getTool(name: String): ToolDefinition? = tools[name]

    fun allTools(): List<ToolDefinition> = tools.values.toList()

    fun isEmpty(): Boolean = tools.isEmpty()

    suspend fun execute(name: String, arguments: ToolArguments): ToolResult {
        val tool = tools[name]
            ?: return ToolResult.Error("Unknown tool: $name")
        return tool.handler(arguments)
    }
}
