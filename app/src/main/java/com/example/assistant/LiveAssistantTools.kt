package com.example.assistant

import com.example.command.AppCommand
import com.example.command.AppScreenTarget
import com.example.command.CommandResult
import com.example.command.CommandRouter
import com.example.live.data.ChannelMetadata
import com.example.live.data.ChannelRepository

import com.example.guide.data.GuideRepository
import java.text.DateFormat
import java.util.Date

object LiveAssistantToolNames {
    const val SEARCH_CHANNELS = "search_channels"
    const val PLAY_CHANNEL = "play_channel"
    const val ADD_FAVORITE = "add_favorite"
    const val REMOVE_FAVORITE = "remove_favorite"
    const val OPEN_SCREEN = "open_screen"
    const val SEARCH_GUIDE = "search_guide"
    const val WHATS_ON_NOW = "whats_on_now"
}

private val URL_IN_TEXT_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)

internal fun sanitizeMetadataText(value: String): String {
    return value.replace(URL_IN_TEXT_REGEX, "[redacted]").trim()
}

private fun ChannelMetadata.toPrivacySafeMap(): Map<String, Any?> = mapOf(
    "id" to id,
    "name" to sanitizeMetadataText(name),
    "group" to sanitizeMetadataText(groupTitle),
)

/**
 * Registers Stage 3 & 4 (Live TV and TV Guide) tools in [ToolRegistry].
 *
 * Strictly enforces the privacy boundary: outputs contain only channel ids, names, titles, and time strings.
 * Never includes stream URLs, playlist URLs, XMLTV URLs, usernames, or passwords.
 */
fun registerLiveTvTools(
    toolRegistry: ToolRegistry,
    channelRepository: ChannelRepository,
    commandRouter: CommandRouter,
    guideRepository: GuideRepository,
) {
    toolRegistry.register(
        ToolDefinition(
            name = LiveAssistantToolNames.SEARCH_CHANNELS,
            description = "Search saved Live TV channels by name or keyword, with an optional group filter. Returns up to 10 matching channels with id, name, and group.",
            parameters = listOf(
                ToolParameter(
                    name = "query",
                    description = "Channel name or keyword to search for.",
                    type = ToolParamType.STRING,
                    required = true,
                ),
                ToolParameter(
                    name = "group",
                    description = "Optional group title to filter results (for example: Sports, News, Favorites).",
                    type = ToolParamType.STRING,
                    required = false,
                ),
            ),
            handler = { args ->
                val rawQuery = args.string("query")?.trim().orEmpty()
                val rawGroup = args.string("group")?.trim()?.ifBlank { null }

                if (rawQuery.isBlank() && rawGroup == null) {
                    return@ToolDefinition ToolResult.Error("Please provide a channel name or group to search.")
                }

                val matches: List<ChannelMetadata> = when {
                    rawGroup != null && rawGroup.equals("favorites", ignoreCase = true) -> {
                        channelRepository.searchFavorites(query = rawQuery, limit = 10)
                    }
                    rawGroup != null -> {
                        val exactGroupMatches = channelRepository.searchChannels(
                            query = rawQuery,
                            groupTitle = rawGroup,
                            limit = 10,
                        )
                        if (exactGroupMatches.isNotEmpty()) {
                            exactGroupMatches
                        } else {
                            val matchingGroups = channelRepository.searchGroups(query = rawGroup, limit = 5)
                            buildList {
                                for (groupSummary in matchingGroups) {
                                    if (size >= 10) break
                                    val remaining = 10 - size
                                    addAll(
                                        channelRepository.searchChannels(
                                            query = rawQuery,
                                            groupTitle = groupSummary.groupTitle,
                                            limit = remaining,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    else -> {
                        channelRepository.searchChannels(
                            query = rawQuery,
                            groupTitle = null,
                            limit = 10,
                        )
                    }
                }

                val capped = matches.take(10)
                ToolResult.Success(
                    data = mapOf(
                        "query" to sanitizeMetadataText(rawQuery),
                        "count" to capped.size,
                        "channels" to capped.map { it.toPrivacySafeMap() },
                    ),
                )
            },
        ),
    )

    toolRegistry.register(
        ToolDefinition(
            name = LiveAssistantToolNames.PLAY_CHANNEL,
            description = "Start playing a Live TV channel by its numeric channel_id.",
            parameters = listOf(
                ToolParameter(
                    name = "channel_id",
                    description = "The numeric id of the Live TV channel to play.",
                    type = ToolParamType.INTEGER,
                    required = true,
                ),
            ),
            handler = { args ->
                val channelId = args.long("channel_id")
                    ?: return@ToolDefinition ToolResult.Error("Missing required parameter: channel_id.")
                val channel = channelRepository.getChannelMetadata(channelId)
                    ?: return@ToolDefinition ToolResult.Error("Channel id $channelId was not found.")

                when (val result = commandRouter.execute(AppCommand.PlayChannel(channelId = channel.id))) {
                    is CommandResult.Executed -> ToolResult.Success(
                        data = mapOf(
                            "status" to "playing",
                            "id" to channel.id,
                            "name" to sanitizeMetadataText(channel.name),
                            "group" to sanitizeMetadataText(channel.groupTitle),
                        ),
                    )
                    is CommandResult.NotFound -> ToolResult.Error(sanitizeMetadataText(result.reason))
                    is CommandResult.Unavailable -> ToolResult.Error(sanitizeMetadataText(result.reason))
                    is CommandResult.Rejected -> ToolResult.Error(sanitizeMetadataText(result.reason))
                    is CommandResult.Unsupported -> ToolResult.Error(sanitizeMetadataText(result.reason))
                    is CommandResult.SearchResults -> ToolResult.Error("Unexpected command result.")
                }
            },
        ),
    )

    toolRegistry.register(
        ToolDefinition(
            name = LiveAssistantToolNames.ADD_FAVORITE,
            description = "Add a Live TV channel to Favorites by its numeric channel_id.",
            parameters = listOf(
                ToolParameter(
                    name = "channel_id",
                    description = "The numeric id of the channel to add to Favorites.",
                    type = ToolParamType.INTEGER,
                    required = true,
                ),
            ),
            handler = { args ->
                val channelId = args.long("channel_id")
                    ?: return@ToolDefinition ToolResult.Error("Missing required parameter: channel_id.")
                val channel = channelRepository.getChannelMetadata(channelId)
                    ?: return@ToolDefinition ToolResult.Error("Channel id $channelId was not found.")

                channelRepository.setFavorite(channel.id, true)
                ToolResult.Success(
                    data = mapOf(
                        "status" to "added_to_favorites",
                        "id" to channel.id,
                        "name" to sanitizeMetadataText(channel.name),
                        "group" to sanitizeMetadataText(channel.groupTitle),
                    ),
                )
            },
        ),
    )

    toolRegistry.register(
        ToolDefinition(
            name = LiveAssistantToolNames.REMOVE_FAVORITE,
            description = "Remove a Live TV channel from Favorites by its numeric channel_id.",
            parameters = listOf(
                ToolParameter(
                    name = "channel_id",
                    description = "The numeric id of the channel to remove from Favorites.",
                    type = ToolParamType.INTEGER,
                    required = true,
                ),
            ),
            handler = { args ->
                val channelId = args.long("channel_id")
                    ?: return@ToolDefinition ToolResult.Error("Missing required parameter: channel_id.")
                val channel = channelRepository.getChannelMetadata(channelId)
                    ?: return@ToolDefinition ToolResult.Error("Channel id $channelId was not found.")

                channelRepository.setFavorite(channel.id, false)
                ToolResult.Success(
                    data = mapOf(
                        "status" to "removed_from_favorites",
                        "id" to channel.id,
                        "name" to sanitizeMetadataText(channel.name),
                        "group" to sanitizeMetadataText(channel.groupTitle),
                    ),
                )
            },
        ),
    )

    toolRegistry.register(
        ToolDefinition(
            name = LiveAssistantToolNames.OPEN_SCREEN,
            description = "Open one of the supported app screens: live, guide, favorites, settings, or playlists.",
            parameters = listOf(
                ToolParameter(
                    name = "screen",
                    description = "Target screen name.",
                    type = ToolParamType.ENUM,
                    required = true,
                    enumValues = listOf("live", "guide", "favorites", "settings", "playlists"),
                ),
            ),
            handler = { args ->
                val screenName = args.string("screen")?.trim()?.lowercase()
                val target = when (screenName) {
                    "live" -> AppScreenTarget.LIVE
                    "guide" -> AppScreenTarget.GUIDE
                    "favorites" -> AppScreenTarget.FAVORITES
                    "settings" -> AppScreenTarget.SETTINGS
                    "playlists" -> AppScreenTarget.PLAYLISTS
                    else -> return@ToolDefinition ToolResult.Error(
                        "Unsupported screen. Choose live, guide, favorites, settings, or playlists.",
                    )
                }

                when (val result = commandRouter.execute(AppCommand.OpenScreen(target))) {
                    is CommandResult.Executed -> ToolResult.Success(
                        data = mapOf(
                            "status" to "opened",
                            "screen" to screenName,
                        ),
                    )
                    is CommandResult.Unavailable -> ToolResult.Error(sanitizeMetadataText(result.reason))
                    is CommandResult.Rejected -> ToolResult.Error(sanitizeMetadataText(result.reason))
                    is CommandResult.Unsupported -> ToolResult.Error(sanitizeMetadataText(result.reason))
                    is CommandResult.NotFound -> ToolResult.Error(sanitizeMetadataText(result.reason))
                    is CommandResult.SearchResults -> ToolResult.Error("Unexpected command result.")
                }
            },
        ),
    )

    toolRegistry.register(
        ToolDefinition(
            name = LiveAssistantToolNames.SEARCH_GUIDE,
            description = "Search TV Guide (EPG) programmes by keyword or title (e.g. hockey, news, movie, match). Returns up to 10 matching programmes with channel id, channel name, program title, start, end, and short description.",
            parameters = listOf(
                ToolParameter(
                    name = "query",
                    description = "Programme title or keyword to search in TV guide.",
                    type = ToolParamType.STRING,
                    required = true,
                ),
                ToolParameter(
                    name = "hours_ahead",
                    description = "Optional hours ahead from now to search (default: 24, max: 168).",
                    type = ToolParamType.INTEGER,
                    required = false,
                ),
            ),
            handler = { args ->
                val rawQuery = args.string("query")?.trim().orEmpty()
                if (rawQuery.isBlank()) {
                    return@ToolDefinition ToolResult.Error("Please provide a search keyword for the TV guide.")
                }
                val hoursAhead = args.long("hours_ahead")?.toInt() ?: 24
                val hits = guideRepository.searchGuide(
                    query = rawQuery,
                    hoursAhead = hoursAhead,
                    limit = 10,
                )
                val df = DateFormat.getTimeInstance(DateFormat.SHORT)
                ToolResult.Success(
                    data = mapOf(
                        "query" to sanitizeMetadataText(rawQuery),
                        "count" to hits.size,
                        "programmes" to hits.map { hit ->
                            mapOf(
                                "channel_id" to hit.channelId,
                                "channel_name" to sanitizeMetadataText(hit.channelName),
                                "title" to sanitizeMetadataText(hit.title),
                                "start" to df.format(Date(hit.startTimeMs)),
                                "end" to df.format(Date(hit.endTimeMs)),
                                "short_description" to sanitizeMetadataText(hit.description),
                            )
                        },
                    ),
                )
            },
        ),
    )

    toolRegistry.register(
        ToolDefinition(
            name = LiveAssistantToolNames.WHATS_ON_NOW,
            description = "Check what is currently playing and next on channels, optionally filtering by channel id or name.",
            parameters = listOf(
                ToolParameter(
                    name = "channel_id",
                    description = "Optional numeric channel id.",
                    type = ToolParamType.INTEGER,
                    required = false,
                ),
                ToolParameter(
                    name = "channel_name",
                    description = "Optional channel name to find what is on.",
                    type = ToolParamType.STRING,
                    required = false,
                ),
            ),
            handler = { args ->
                val channelId = args.long("channel_id")
                val channelName = args.string("channel_name")?.trim()?.ifBlank { null }
                val summaries = guideRepository.whatsOnNow(
                    channelId = channelId,
                    channelName = channelName,
                )
                val df = DateFormat.getTimeInstance(DateFormat.SHORT)
                ToolResult.Success(
                    data = mapOf(
                        "count" to summaries.size,
                        "channels" to summaries.map { summary ->
                            mapOf(
                                "channel_id" to summary.channelId,
                                "channel_name" to sanitizeMetadataText(summary.channelName),
                                "group" to sanitizeMetadataText(summary.groupTitle),
                                "now" to summary.now?.let { now ->
                                    mapOf(
                                        "title" to sanitizeMetadataText(now.title),
                                        "start" to df.format(Date(now.startTimeMs)),
                                        "end" to df.format(Date(now.endTimeMs)),
                                        "short_description" to sanitizeMetadataText(now.description),
                                    )
                                },
                                "next" to summary.next?.let { next ->
                                    mapOf(
                                        "title" to sanitizeMetadataText(next.title),
                                        "start" to df.format(Date(next.startTimeMs)),
                                        "end" to df.format(Date(next.endTimeMs)),
                                    )
                                },
                            )
                        },
                    ),
                )
            },
        ),
    )
}
