package com.example.command

import android.content.Intent
import android.net.Uri
import com.example.live.data.ChannelRepository
import com.example.live.data.FAVORITES_GROUP_KEY
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Central router handling commands from deep links, exported intents, and the future AI assistant.
 * Executes lookups through the same repository layer used by the UI and fails safely on unknown commands.
 */
class CommandRouter(
    private val channelRepository: ChannelRepository,
    private val parser: CommandParser = CommandParser(),
) {
    private val _pendingAction = MutableStateFlow<CommandAction?>(null)
    val pendingAction: StateFlow<CommandAction?> = _pendingAction.asStateFlow()

    private val _pendingSearchQuery = MutableStateFlow<String?>(null)
    val pendingSearchQuery: StateFlow<String?> = _pendingSearchQuery.asStateFlow()

    private val _pendingLiveGroupKey = MutableStateFlow<String?>(null)
    val pendingLiveGroupKey: StateFlow<String?> = _pendingLiveGroupKey.asStateFlow()

    fun consumePendingAction() {
        _pendingAction.value = null
    }

    fun openVodSession(sessionId: String) {
        _pendingAction.value = CommandAction.OpenVodSession(sessionId)
    }

    fun openTorrentConnect(torrentSessionId: String) {
        _pendingAction.value = CommandAction.OpenTorrentConnect(torrentSessionId)
    }

    fun consumePendingSearchQuery(): String? {
        val query = _pendingSearchQuery.value
        _pendingSearchQuery.value = null
        return query
    }

    fun consumePendingLiveGroupKey(): String? {
        val groupKey = _pendingLiveGroupKey.value
        _pendingLiveGroupKey.value = null
        return groupKey
    }

    suspend fun handleIntent(intent: Intent?): CommandResult? {
        return when (val outcome = parser.parseIntent(intent)) {
            null -> null
            is ParseOutcome.Parsed -> execute(outcome.command)
            is ParseOutcome.Rejected -> CommandResult.Rejected(outcome.reason)
            is ParseOutcome.Unsupported -> CommandResult.Unsupported(outcome.reason)
        }
    }

    suspend fun handleUri(uri: Uri): CommandResult {
        return when (val outcome = parser.parseUri(uri)) {
            is ParseOutcome.Parsed -> execute(outcome.command)
            is ParseOutcome.Rejected -> CommandResult.Rejected(outcome.reason)
            is ParseOutcome.Unsupported -> CommandResult.Unsupported(outcome.reason)
        }
    }

    suspend fun handleUriString(rawUri: String): CommandResult {
        return when (val outcome = parser.parseUriString(rawUri)) {
            is ParseOutcome.Parsed -> execute(outcome.command)
            is ParseOutcome.Rejected -> CommandResult.Rejected(outcome.reason)
            is ParseOutcome.Unsupported -> CommandResult.Unsupported(outcome.reason)
        }
    }

    suspend fun execute(command: AppCommand): CommandResult {
        return when (command) {
            is AppCommand.PlayChannel -> executePlayChannel(command)
            is AppCommand.Search -> executeSearch(command)
            is AppCommand.OpenScreen -> executeOpenScreen(command)
        }
    }

    private suspend fun executePlayChannel(command: AppCommand.PlayChannel): CommandResult {
        val target = when {
            command.channelId != null -> {
                channelRepository.getChannelMetadata(command.channelId)
            }
            !command.channelName.isNullOrBlank() -> {
                val matches = channelRepository.searchChannels(
                    query = command.channelName,
                    limit = 10,
                )
                matches.firstOrNull { it.name.equals(command.channelName, ignoreCase = true) }
                    ?: matches.firstOrNull()
            }
            else -> null
        }

        if (target == null) {
            return CommandResult.NotFound("No matching channel found.")
        }

        val action = CommandAction.OpenChannel(target.id)
        _pendingAction.value = action
        return CommandResult.Executed(action = action, message = target.name)
    }

    private suspend fun executeSearch(command: AppCommand.Search): CommandResult {
        val cleanQuery = command.query.trim()
        if (cleanQuery.isEmpty()) {
            return CommandResult.Unsupported("Search query cannot be empty.")
        }
        val matches = channelRepository.searchChannels(query = cleanQuery, limit = 25)
        val action = CommandAction.SearchChannels(cleanQuery)
        _pendingSearchQuery.value = cleanQuery
        _pendingAction.value = action
        return CommandResult.SearchResults(query = cleanQuery, channels = matches)
    }

    private fun executeOpenScreen(command: AppCommand.OpenScreen): CommandResult {
        return when (command.screen) {
            AppScreenTarget.LIVE,
            AppScreenTarget.GUIDE,
            AppScreenTarget.VOD,
            AppScreenTarget.SETTINGS,
            AppScreenTarget.PLAYLISTS -> {
                val action = CommandAction.NavigateToScreen(command.screen)
                _pendingAction.value = action
                CommandResult.Executed(action = action)
            }
            AppScreenTarget.FAVORITES -> {
                val action = CommandAction.NavigateToScreen(AppScreenTarget.FAVORITES)
                _pendingLiveGroupKey.value = FAVORITES_GROUP_KEY
                _pendingAction.value = action
                CommandResult.Executed(action = action)
            }
        }
    }
}
