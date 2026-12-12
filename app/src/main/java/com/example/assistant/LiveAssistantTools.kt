package com.example.assistant

import com.example.command.AppCommand
import com.example.command.AppScreenTarget
import com.example.command.CommandResult
import com.example.command.CommandRouter
import com.example.live.data.ChannelMetadata
import com.example.live.data.ChannelRepository

import com.example.guide.data.GuideRepository
import com.example.history.PlaybackHistoryItem
import com.example.history.PlaybackHistoryKind
import com.example.history.PlaybackHistoryRepository
import com.example.streaming.StreamingServerRepository
import com.example.streaming.TorrentLaunchSessionStore
import com.example.vod.data.VodHistoryResumeOutcome
import com.example.vod.data.VodRepository
import com.example.vod.formatHistoryWhenLabel
import kotlinx.coroutines.flow.first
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
    const val SEARCH_TITLES = "search_titles"
    const val GET_TITLE_DETAILS = "get_title_details"
    const val LIST_STREAMS = "list_streams"
    const val PLAY_STREAM = "play_stream"
    const val GET_RECENT_HISTORY = "get_recent_history"
    const val PLAY_LAST_WATCHED = "play_last_watched"
}

internal fun sanitizeMetadataText(value: String): String {
    return com.example.addons.data.StremioUrlUtils.maskSensitiveText(value).trim()
}

private fun ChannelMetadata.toPrivacySafeMap(): Map<String, Any?> = mapOf(
    "id" to id,
    "name" to sanitizeMetadataText(name),
    "group" to sanitizeMetadataText(groupTitle),
)

/**
 * Registers Stage 3, 4, 5 & 6 (Live TV, TV Guide, Movies & Series, Provider VOD) tools in [ToolRegistry].
 *
 * Strictly enforces the privacy boundary: outputs contain only ids, names, titles, ratings, cast,
 * stream index, addon/source name, and quality text. Never includes stream URLs, playlist URLs,
 * XMLTV URLs, addon URLs, addon domains, usernames, or passwords.
 */
fun registerLiveTvTools(
    toolRegistry: ToolRegistry,
    channelRepository: ChannelRepository,
    commandRouter: CommandRouter,
    guideRepository: GuideRepository,
    vodRepository: VodRepository? = null,
    playbackHistoryRepository: PlaybackHistoryRepository? = null,
    streamingServerRepository: StreamingServerRepository? = null,
    torrentSessionStore: TorrentLaunchSessionStore? = null,
) {
    val resolvedHistoryRepository: PlaybackHistoryRepository? = playbackHistoryRepository
        ?: vodRepository?.let { vod ->
            PlaybackHistoryRepository(
                channelRepository = channelRepository,
                vodRepository = vod,
            )
        }

    suspend fun loadRecentHistoryItems(limit: Int): List<PlaybackHistoryItem> {
        val capped = limit.coerceIn(1, 10)
        return if (resolvedHistoryRepository != null) {
            resolvedHistoryRepository.getRecentHistory(limit = capped)
        } else {
            channelRepository.observeRecentWatchedChannels(capped)
                .first()
                .map { PlaybackHistoryRepository.mapChannelToItem(it) }
                .take(capped)
        }
    }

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
            description = "Open one of the supported app screens: live, guide, vod, favorites, settings, or playlists.",
            parameters = listOf(
                ToolParameter(
                    name = "screen",
                    description = "Target screen name.",
                    type = ToolParamType.ENUM,
                    required = true,
                    enumValues = listOf("live", "guide", "vod", "favorites", "settings", "playlists"),
                ),
            ),
            handler = { args ->
                val screenName = args.string("screen")?.trim()?.lowercase()
                val target = when (screenName) {
                    "live" -> AppScreenTarget.LIVE
                    "guide" -> AppScreenTarget.GUIDE
                    "vod" -> AppScreenTarget.VOD
                    "favorites" -> AppScreenTarget.FAVORITES
                    "settings" -> AppScreenTarget.SETTINGS
                    "playlists" -> AppScreenTarget.PLAYLISTS
                    else -> return@ToolDefinition ToolResult.Error(
                        "Unsupported screen. Choose live, guide, vod, favorites, settings, or playlists.",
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

    if (vodRepository != null) {
        toolRegistry.register(
            ToolDefinition(
                name = LiveAssistantToolNames.SEARCH_TITLES,
                description = "Search movies and series across enabled Stremio addon catalogs and your IPTV provider on-demand library. Returns up to 10 results with id, type, name, year, and source.",
                parameters = listOf(
                    ToolParameter(
                        name = "query",
                        description = "Movie or series title to search for.",
                        type = ToolParamType.STRING,
                        required = true,
                    ),
                    ToolParameter(
                        name = "type",
                        description = "Optional content type filter (for example: movie, series).",
                        type = ToolParamType.STRING,
                        required = false,
                    ),
                ),
                handler = { args ->
                    val rawQuery = args.string("query")?.trim().orEmpty()
                    if (rawQuery.isBlank()) {
                        return@ToolDefinition ToolResult.Error("Please provide a movie or series title to search.")
                    }
                    val typeFilter = args.string("type")?.trim()?.ifBlank { null }
                    val titles = vodRepository.searchTitlesForAssistant(
                        query = rawQuery,
                        type = typeFilter,
                        limit = 10,
                    )
                    ToolResult.Success(
                        data = mapOf(
                            "query" to sanitizeMetadataText(rawQuery),
                            "count" to titles.size,
                            "titles" to titles.map { item ->
                                mapOf(
                                    "id" to sanitizeMetadataText(item.id),
                                    "type" to sanitizeMetadataText(item.type),
                                    "name" to sanitizeMetadataText(item.name),
                                    "year" to sanitizeMetadataText(item.year),
                                    "source" to sanitizeMetadataText(item.source),
                                )
                            },
                        ),
                    )
                },
            ),
        )

        toolRegistry.register(
            ToolDefinition(
                name = LiveAssistantToolNames.GET_TITLE_DETAILS,
                description = "Get metadata details (year, rating, description, cast, seasons) for a movie or series by id.",
                parameters = listOf(
                    ToolParameter(
                        name = "id",
                        description = "The title id returned by search_titles (e.g. tt1234567).",
                        type = ToolParamType.STRING,
                        required = true,
                    ),
                ),
                handler = { args ->
                    val rawId = args.string("id")?.trim().orEmpty()
                    if (rawId.isBlank()) {
                        return@ToolDefinition ToolResult.Error("Missing required parameter: id.")
                    }
                    val details = vodRepository.getTitleDetailsForAssistant(rawId)
                        ?: return@ToolDefinition ToolResult.Error("Title details not found.")
                    val seasonsSummary = details.videos
                        .groupBy { it.season }
                        .entries
                        .sortedBy { it.key }
                        .map { (seasonNum, eps) ->
                            mapOf(
                                "season" to seasonNum,
                                "episodes" to eps.map { ep ->
                                    mapOf(
                                        "episode" to ep.episode,
                                        "title" to sanitizeMetadataText(ep.title),
                                    )
                                },
                            )
                        }
                    ToolResult.Success(
                        data = mapOf(
                            "id" to sanitizeMetadataText(details.id),
                            "type" to sanitizeMetadataText(details.type),
                            "name" to sanitizeMetadataText(details.name),
                            "year" to sanitizeMetadataText(details.year),
                            "rating" to sanitizeMetadataText(details.rating),
                            "description" to sanitizeMetadataText(details.description),
                            "cast" to details.cast.take(10).map(::sanitizeMetadataText),
                            "genres" to details.genres.map(::sanitizeMetadataText),
                            "seasons" to seasonsSummary,
                        ),
                    )
                },
            ),
        )

        toolRegistry.register(
            ToolDefinition(
                name = LiveAssistantToolNames.LIST_STREAMS,
                description = "List available playable streams for a movie or series episode from your provider and enabled addons. Returns only stream index, addon_name, and quality_text.",
                parameters = listOf(
                    ToolParameter(
                        name = "id",
                        description = "The title id returned by search_titles.",
                        type = ToolParamType.STRING,
                        required = true,
                    ),
                    ToolParameter(
                        name = "season",
                        description = "Season number (required for series episodes).",
                        type = ToolParamType.INTEGER,
                        required = false,
                    ),
                    ToolParameter(
                        name = "episode",
                        description = "Episode number (required for series episodes).",
                        type = ToolParamType.INTEGER,
                        required = false,
                    ),
                ),
                handler = { args ->
                    val rawId = args.string("id")?.trim().orEmpty()
                    if (rawId.isBlank()) {
                        return@ToolDefinition ToolResult.Error("Missing required parameter: id.")
                    }
                    val season = args.long("season")?.toInt()
                    val episode = args.long("episode")?.toInt()
                    val streams = vodRepository.listStreamsForAssistant(
                        id = rawId,
                        season = season,
                        episode = episode,
                    )
                    ToolResult.Success(
                        data = mapOf(
                            "count" to streams.size,
                            "streams" to streams.map { stream ->
                                mapOf(
                                    "index" to stream.index,
                                    "addon_name" to sanitizeMetadataText(stream.addonName),
                                    "quality_text" to sanitizeMetadataText(stream.qualityText),
                                )
                            },
                        ),
                    )
                },
            ),
        )

        toolRegistry.register(
            ToolDefinition(
                name = LiveAssistantToolNames.PLAY_STREAM,
                description = "Play one of the streams previously listed by list_streams using its numeric index.",
                parameters = listOf(
                    ToolParameter(
                        name = "index",
                        description = "The numeric stream index from list_streams.",
                        type = ToolParamType.INTEGER,
                        required = true,
                    ),
                ),
                handler = { args ->
                    val idx = args.long("index")?.toInt()
                        ?: return@ToolDefinition ToolResult.Error("Missing required parameter: index.")
                    val session = vodRepository.createPlaybackSessionFromAssistantIndex(idx)
                        ?: return@ToolDefinition ToolResult.Error("Stream index $idx was not found. Call list_streams first.")
                    commandRouter.openVodSession(session.sessionId)
                    ToolResult.Success(
                        data = mapOf(
                            "status" to "playing",
                            "index" to idx,
                            "title" to sanitizeMetadataText(session.title),
                            "subtitle" to sanitizeMetadataText(session.subtitle),
                        ),
                    )
                },
            ),
        )
    }

    toolRegistry.register(
        ToolDefinition(
            name = LiveAssistantToolNames.GET_RECENT_HISTORY,
            description = "Get recently watched Live TV channels, movies, and episodes (up to 10 entries). Returns only ids, titles, channel or group names, kind, and timestamps.",
            parameters = listOf(
                ToolParameter(
                    name = "limit",
                    description = "Maximum number of recent history entries to return (1 to 10, default 10).",
                    type = ToolParamType.INTEGER,
                    required = false,
                ),
            ),
            handler = { args ->
                val limit = (args.long("limit")?.toInt() ?: 10).coerceIn(1, 10)
                val items = loadRecentHistoryItems(limit)
                ToolResult.Success(
                    data = mapOf(
                        "count" to items.size,
                        "history" to items.map { item ->
                            mapOf(
                                "id" to sanitizeMetadataText(item.idForAssistant),
                                "kind" to when (item.kind) {
                                    PlaybackHistoryKind.LIVE -> "live"
                                    PlaybackHistoryKind.MOVIE -> "movie"
                                    PlaybackHistoryKind.EPISODE -> "episode"
                                },
                                "title" to sanitizeMetadataText(item.title),
                                "channel_or_group" to sanitizeMetadataText(item.channelOrGroup),
                                "watched_at" to formatHistoryWhenLabel(item.watchedAtMs),
                                "timestamp_ms" to item.watchedAtMs,
                            )
                        },
                    ),
                )
            },
        ),
    )

    toolRegistry.register(
        ToolDefinition(
            name = LiveAssistantToolNames.PLAY_LAST_WATCHED,
            description = "Resume playback of the most recently watched Live TV channel, movie, or episode from playback history.",
            parameters = emptyList(),
            handler = {
                val mostRecent = loadRecentHistoryItems(10).firstOrNull()
                    ?: return@ToolDefinition ToolResult.Error("No recent playback history found.")

                if (mostRecent.isUnavailable) {
                    return@ToolDefinition ToolResult.Error(
                        "Cannot resume '${sanitizeMetadataText(mostRecent.title)}' because its addon was removed.",
                    )
                }

                val kindLabel = when (mostRecent.kind) {
                    PlaybackHistoryKind.LIVE -> "live"
                    PlaybackHistoryKind.MOVIE -> "movie"
                    PlaybackHistoryKind.EPISODE -> "episode"
                }

                if (mostRecent.isLive && mostRecent.channelId != null) {
                    when (val result = commandRouter.execute(AppCommand.PlayChannel(channelId = mostRecent.channelId))) {
                        is CommandResult.Executed -> ToolResult.Success(
                            data = mapOf(
                                "status" to "playing",
                                "kind" to kindLabel,
                                "id" to mostRecent.channelId.toString(),
                                "title" to sanitizeMetadataText(mostRecent.title),
                                "channel_or_group" to sanitizeMetadataText(mostRecent.channelOrGroup),
                                "timestamp_ms" to mostRecent.watchedAtMs,
                            ),
                        )
                        is CommandResult.NotFound -> ToolResult.Error(sanitizeMetadataText(result.reason))
                        is CommandResult.Unavailable -> ToolResult.Error(sanitizeMetadataText(result.reason))
                        is CommandResult.Rejected -> ToolResult.Error(sanitizeMetadataText(result.reason))
                        is CommandResult.Unsupported -> ToolResult.Error(sanitizeMetadataText(result.reason))
                        is CommandResult.SearchResults -> ToolResult.Error("Unexpected command result.")
                    }
                } else {
                    val vodEntity = mostRecent.vodEntity
                        ?: return@ToolDefinition ToolResult.Error(
                            "Could not resume '${sanitizeMetadataText(mostRecent.title)}'.",
                        )
                    val repo = vodRepository
                        ?: return@ToolDefinition ToolResult.Error(
                            "On-demand playback is unavailable right now.",
                        )
                    val serverConnected = streamingServerRepository?.connectionState?.value?.isConnected == true
                    when (
                        val outcome = repo.resumeFromHistoryEntity(
                            entry = vodEntity,
                            streamingServerConnected = serverConnected,
                            torrentSessionStore = torrentSessionStore,
                        )
                    ) {
                        is VodHistoryResumeOutcome.VodSession -> {
                            commandRouter.openVodSession(outcome.sessionId)
                            ToolResult.Success(
                                data = mapOf(
                                    "status" to "playing",
                                    "kind" to kindLabel,
                                    "id" to sanitizeMetadataText(mostRecent.idForAssistant),
                                    "title" to sanitizeMetadataText(mostRecent.title),
                                    "channel_or_group" to sanitizeMetadataText(mostRecent.channelOrGroup),
                                    "timestamp_ms" to mostRecent.watchedAtMs,
                                ),
                            )
                        }
                        is VodHistoryResumeOutcome.TorrentSession -> {
                            commandRouter.openTorrentConnect(outcome.torrentSessionId)
                            ToolResult.Success(
                                data = mapOf(
                                    "status" to "playing",
                                    "kind" to kindLabel,
                                    "id" to sanitizeMetadataText(mostRecent.idForAssistant),
                                    "title" to sanitizeMetadataText(mostRecent.title),
                                    "channel_or_group" to sanitizeMetadataText(mostRecent.channelOrGroup),
                                    "timestamp_ms" to mostRecent.watchedAtMs,
                                ),
                            )
                        }
                        VodHistoryResumeOutcome.NotFound -> {
                            ToolResult.Error(
                                "Could not resume '${sanitizeMetadataText(mostRecent.title)}'. No playable stream was found.",
                            )
                        }
                    }
                }
            },
        ),
    )
}
