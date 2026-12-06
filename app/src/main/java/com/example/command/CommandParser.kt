package com.example.command

import android.content.Intent
import android.net.Uri

const val DEEP_LINK_SCHEME = "iptvplayer"
const val EXTRA_COMMAND_URI = "com.example.command.EXTRA_COMMAND_URI"

sealed interface ParseOutcome {
    data class Parsed(val command: AppCommand) : ParseOutcome
    data class Rejected(val reason: String) : ParseOutcome
    data class Unsupported(val reason: String) : ParseOutcome
}

/**
 * Parses deep links (`iptvplayer://...`) and exported intents into typed [AppCommand]s.
 * Rejects any URI or intent containing credential-like parameters and fails safely on unknown inputs.
 */
class CommandParser {

    private val forbiddenCredentialKeys = setOf(
        "username",
        "user",
        "password",
        "pass",
        "pwd",
        "token",
        "access_token",
        "auth",
        "secret",
        "api_key",
        "apikey",
        "playlist_url",
        "server_url",
    )

    fun parseIntent(intent: Intent?): ParseOutcome? {
        if (intent == null) return null

        val extras = intent.extras
        if (extras != null) {
            for (key in extras.keySet()) {
                if (key.lowercase() in forbiddenCredentialKeys) {
                    return ParseOutcome.Rejected("Credentials are not permitted in external intents.")
                }
            }
        }

        val uriFromData = intent.data
        if (uriFromData != null) {
            return parseUri(uriFromData)
        }

        val rawCommandUri = intent.getStringExtra(EXTRA_COMMAND_URI)
        if (!rawCommandUri.isNullOrBlank()) {
            return parseUriString(rawCommandUri)
        }

        return null
    }

    fun parseUriString(rawUri: String): ParseOutcome {
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty()) {
            return ParseOutcome.Unsupported("Empty command URI.")
        }
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull()
            ?: return ParseOutcome.Unsupported("Malformed command URI.")
        return parseUri(uri)
    }

    fun parseUri(uri: Uri): ParseOutcome {
        if (!DEEP_LINK_SCHEME.equals(uri.scheme, ignoreCase = true)) {
            return ParseOutcome.Unsupported("Unsupported URI scheme: ${uri.scheme.orEmpty()}")
        }

        if (!uri.userInfo.isNullOrBlank()) {
            return ParseOutcome.Rejected("Credentials are not permitted in deep links.")
        }

        for (paramName in uri.queryParameterNames) {
            if (paramName.lowercase() in forbiddenCredentialKeys) {
                return ParseOutcome.Rejected("Credentials are not permitted in deep link parameters.")
            }
        }

        val host = uri.host?.lowercase().orEmpty()
        val segments = uri.pathSegments.map { it.lowercase() }

        return when (host) {
            "play" -> parsePlayCommand(uri, segments)
            "search" -> parseSearchCommand(uri)
            "open" -> parseOpenCommand(segments)
            "favorites" -> ParseOutcome.Parsed(AppCommand.OpenScreen(AppScreenTarget.FAVORITES))
            else -> ParseOutcome.Unsupported("Unknown command host: $host")
        }
    }

    private fun parsePlayCommand(uri: Uri, segments: List<String>): ParseOutcome {
        val targetType = segments.firstOrNull()
        if (targetType != null && targetType != "channel") {
            return ParseOutcome.Unsupported("Unsupported play target: $targetType")
        }

        val idParam = uri.getQueryParameter("id")?.trim()
        val channelId = if (!idParam.isNullOrEmpty()) {
            idParam.toLongOrNull()
                ?: return ParseOutcome.Unsupported("Invalid channel id.")
        } else {
            null
        }
        val channelName = uri.getQueryParameter("name")?.trim()?.ifEmpty { null }

        if (channelId == null && channelName == null) {
            return ParseOutcome.Unsupported("Missing channel name or id.")
        }

        return ParseOutcome.Parsed(
            AppCommand.PlayChannel(
                channelId = channelId,
                channelName = channelName,
            ),
        )
    }

    private fun parseSearchCommand(uri: Uri): ParseOutcome {
        val query = uri.getQueryParameter("q")?.trim().orEmpty()
        if (query.isEmpty()) {
            return ParseOutcome.Unsupported("Missing search query parameter 'q'.")
        }
        return ParseOutcome.Parsed(AppCommand.Search(query = query))
    }

    private fun parseOpenCommand(segments: List<String>): ParseOutcome {
        val target = segments.firstOrNull()
            ?: return ParseOutcome.Unsupported("Missing screen target in open command.")

        val screen = when (target) {
            "live", "livetv" -> AppScreenTarget.LIVE
            "guide", "epg" -> AppScreenTarget.GUIDE
            "vod", "movies", "series" -> AppScreenTarget.VOD
            "favorites", "favourites" -> AppScreenTarget.FAVORITES
            "settings" -> AppScreenTarget.SETTINGS
            "playlists" -> AppScreenTarget.PLAYLISTS
            else -> return ParseOutcome.Unsupported("Unknown screen target: $target")
        }
        return ParseOutcome.Parsed(AppCommand.OpenScreen(screen))
    }
}
