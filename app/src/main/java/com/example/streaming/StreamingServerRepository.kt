package com.example.streaming

import com.example.addons.data.MagnetUriParser
import com.example.addons.data.TorrentStreamSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class StreamingServerRepository(
    private val settingsRepository: StreamingServerSettingsRepository,
    private val client: StreamingServerClient,
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _connectionState = MutableStateFlow(StreamingServerConnectionState())
    val connectionState: StateFlow<StreamingServerConnectionState> = _connectionState.asStateFlow()

    init {
        appScope.launch {
            settingsRepository.settings
                .distinctUntilChanged()
                .collect { settings ->
                    onSettingsChanged(settings)
                }
        }
    }

    private suspend fun onSettingsChanged(settings: StreamingServerSettings) {
        val normalized = runCatching {
            if (settings.serverUrl.isBlank()) "" else StreamingServerUrlUtils.normalizeServerUrl(settings.serverUrl)
        }.getOrDefault("")
        val hostOnly = StreamingServerUrlUtils.extractHostOnly(normalized.ifBlank { settings.serverUrl })

        if (!settings.isEnabled) {
            _connectionState.value = StreamingServerConnectionState(
                isEnabled = false,
                rawServerUrl = settings.serverUrl,
                normalizedServerUrl = normalized,
                hostOnly = hostOnly,
                status = StreamingServerStatus.DISABLED,
                serverInfo = null,
                error = null,
            )
            return
        }

        if (settings.serverUrl.isBlank()) {
            _connectionState.value = StreamingServerConnectionState(
                isEnabled = true,
                rawServerUrl = settings.serverUrl,
                normalizedServerUrl = "",
                hostOnly = "",
                status = StreamingServerStatus.NOT_CONFIGURED,
                serverInfo = null,
                error = StreamingServerFailure("Enter a streaming server address."),
            )
            return
        }

        if (normalized.isBlank()) {
            _connectionState.value = StreamingServerConnectionState(
                isEnabled = true,
                rawServerUrl = settings.serverUrl,
                normalizedServerUrl = "",
                hostOnly = hostOnly,
                status = StreamingServerStatus.ERROR,
                serverInfo = null,
                error = StreamingServerFailure("Invalid streaming server address."),
            )
            return
        }

        testConnectionInternal(settings.isEnabled, settings.serverUrl, normalized, hostOnly)
    }

    suspend fun setEnabled(enabled: Boolean) {
        settingsRepository.setEnabled(enabled)
    }

    suspend fun saveServerUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            settingsRepository.setServerUrl("")
            return Result.success("")
        }
        return try {
            val normalized = StreamingServerUrlUtils.normalizeServerUrl(trimmed)
            settingsRepository.setServerUrl(normalized)
            Result.success(normalized)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun testConnection(rawUrlOverride: String? = null): Result<StreamingServerInfo> {
        val current = settingsRepository.getSettings()
        val inputUrl = (rawUrlOverride ?: current.serverUrl).trim()
        val normalized = try {
            StreamingServerUrlUtils.normalizeServerUrl(inputUrl)
        } catch (t: Throwable) {
            val failure = StreamingServerFailure(
                message = t.message ?: "Invalid streaming server address.",
                isUnreachable = false,
            )
            _connectionState.update {
                it.copy(
                    isEnabled = current.isEnabled,
                    rawServerUrl = inputUrl,
                    normalizedServerUrl = "",
                    hostOnly = StreamingServerUrlUtils.extractHostOnly(inputUrl),
                    status = StreamingServerStatus.ERROR,
                    serverInfo = null,
                    error = failure,
                    lastCheckedAtMs = System.currentTimeMillis(),
                )
            }
            return Result.failure(IllegalArgumentException(failure.message))
        }

        if (rawUrlOverride != null && rawUrlOverride.trim() != current.serverUrl) {
            settingsRepository.setServerUrl(normalized)
        }

        val hostOnly = StreamingServerUrlUtils.extractHostOnly(normalized)
        return testConnectionInternal(
            isEnabled = current.isEnabled,
            rawServerUrl = normalized,
            normalizedUrl = normalized,
            hostOnly = hostOnly,
        )
    }

    private suspend fun testConnectionInternal(
        isEnabled: Boolean,
        rawServerUrl: String,
        normalizedUrl: String,
        hostOnly: String,
    ): Result<StreamingServerInfo> {
        _connectionState.update {
            it.copy(
                isEnabled = isEnabled,
                rawServerUrl = rawServerUrl,
                normalizedServerUrl = normalizedUrl,
                hostOnly = hostOnly,
                status = StreamingServerStatus.CHECKING,
                error = null,
            )
        }

        return try {
            val info = client.fetchServerInfo(normalizedUrl)
            _connectionState.value = StreamingServerConnectionState(
                isEnabled = isEnabled,
                rawServerUrl = rawServerUrl,
                normalizedServerUrl = normalizedUrl,
                hostOnly = hostOnly,
                status = if (isEnabled) StreamingServerStatus.CONNECTED else StreamingServerStatus.DISABLED,
                serverInfo = info,
                error = null,
                lastCheckedAtMs = System.currentTimeMillis(),
            )
            Result.success(info)
        } catch (err: StreamingServerRequestException) {
            val failure = StreamingServerFailure(
                message = err.summary,
                rawDetails = err.rawDetails,
                isUnreachable = err.isUnreachable,
            )
            _connectionState.value = StreamingServerConnectionState(
                isEnabled = isEnabled,
                rawServerUrl = rawServerUrl,
                normalizedServerUrl = normalizedUrl,
                hostOnly = hostOnly,
                status = StreamingServerStatus.ERROR,
                serverInfo = null,
                error = failure,
                lastCheckedAtMs = System.currentTimeMillis(),
            )
            Result.failure(err)
        } catch (t: Throwable) {
            val safeMsg = StreamingServerUrlUtils.redactUrls(
                t.message ?: "Unable to connect to streaming server.",
                normalizedUrl,
            )
            val failure = StreamingServerFailure(
                message = safeMsg,
                rawDetails = safeMsg,
                isUnreachable = true,
            )
            _connectionState.value = StreamingServerConnectionState(
                isEnabled = isEnabled,
                rawServerUrl = rawServerUrl,
                normalizedServerUrl = normalizedUrl,
                hostOnly = hostOnly,
                status = StreamingServerStatus.ERROR,
                serverInfo = null,
                error = failure,
                lastCheckedAtMs = System.currentTimeMillis(),
            )
            Result.failure(t)
        }
    }

    suspend fun requireConnectedBaseUrl(): String {
        val state = _connectionState.value
        if (state.isConnected && state.normalizedServerUrl.isNotBlank()) {
            return state.normalizedServerUrl
        }
        val settings = settingsRepository.getSettings()
        if (!settings.isEnabled) {
            throw StreamingServerRequestException(
                summary = "Streaming server is turned off in Settings.",
                rawDetails = "Enable Settings > Streaming server first.",
                isUnreachable = true,
            )
        }
        val normalized = StreamingServerUrlUtils.normalizeOrEmpty(settings.serverUrl)
        if (normalized.isBlank()) {
            throw StreamingServerRequestException(
                summary = "Streaming server address is not configured.",
                rawDetails = "Enter a valid streaming server address in Settings > Streaming server.",
                isUnreachable = true,
            )
        }
        return normalized
    }

    suspend fun createTorrent(
        infoHash: String,
        sources: List<String>,
    ): TorrentCreateResult {
        val baseUrl = requireConnectedBaseUrl()
        return client.createTorrent(baseUrl, infoHash, sources)
    }

    suspend fun inspectMagnetForVideoFiles(magnetUri: String): Pair<TorrentStreamSpec, List<TorrentFileEntry>> {
        val spec = MagnetUriParser.parseMagnet(magnetUri)
            ?: throw IllegalArgumentException("Invalid magnet link. Paste a magnet:?xt=urn:btih:... URI.")
        val baseUrl = requireConnectedBaseUrl()
        val createResult = client.createTorrent(baseUrl, spec.infoHash, spec.sources)
        val videos = TorrentFileSelector.listVideoFiles(createResult.files)
        if (videos.isEmpty()) {
            // Drop unused torrent if it contains no playable video files
            removeTorrentAsync(spec.infoHash)
            throw UnsupportedTorrentFilesException(
                message = "No playable video files found in this magnet link.",
                rawDetails = "Files returned (${createResult.files.size}): " +
                    createResult.files.take(6).joinToString { it.displayName },
            )
        }
        val resolvedName = spec.displayName?.takeIf { it.isNotBlank() }
            ?: createResult.name.takeIf { it.isNotBlank() }
        return spec.copy(displayName = resolvedName) to videos
    }

    suspend fun fetchStats(infoHash: String, fileIdx: Int): TorrentStatsSnapshot {
        val baseUrl = requireConnectedBaseUrl()
        return client.fetchStats(baseUrl, infoHash, fileIdx)
    }

    suspend fun buildPlaybackUrl(infoHash: String, fileIdx: Int): String {
        val baseUrl = requireConnectedBaseUrl()
        return client.buildStreamPlaybackUrl(baseUrl, infoHash, fileIdx)
    }

    fun removeTorrentAsync(infoHash: String) {
        val cleanHash = infoHash.trim().lowercase()
        if (cleanHash.isEmpty()) return
        appScope.launch {
            val settings = settingsRepository.getSettings()
            val baseUrl = StreamingServerUrlUtils.normalizeOrEmpty(settings.serverUrl)
            if (baseUrl.isNotEmpty()) {
                client.removeTorrent(baseUrl, cleanHash)
            }
        }
    }
}
