package com.example.command

import com.example.live.data.ChannelMetadata

enum class AppScreenTarget {
    LIVE,
    GUIDE,
    VOD,
    FAVORITES,
    SETTINGS,
    PLAYLISTS,
}

sealed interface AppCommand {
    data class PlayChannel(
        val channelId: Long? = null,
        val channelName: String? = null,
    ) : AppCommand

    data class Search(
        val query: String,
    ) : AppCommand

    data class OpenScreen(
        val screen: AppScreenTarget,
    ) : AppCommand
}

sealed interface CommandAction {
    data class OpenChannel(val channelId: Long) : CommandAction
    data class OpenVodSession(val sessionId: String) : CommandAction
    data class OpenTorrentConnect(val torrentSessionId: String) : CommandAction
    data class SearchChannels(val query: String) : CommandAction
    data class NavigateToScreen(val screen: AppScreenTarget) : CommandAction
}

sealed interface CommandResult {
    data class Executed(
        val action: CommandAction,
        val message: String? = null,
    ) : CommandResult

    data class SearchResults(
        val query: String,
        val channels: List<ChannelMetadata>,
    ) : CommandResult

    data class NotFound(val reason: String) : CommandResult

    data class Unavailable(val reason: String) : CommandResult

    data class Rejected(val reason: String) : CommandResult

    data class Unsupported(val reason: String) : CommandResult
}
