package com.example.streaming

import com.example.addons.data.MagnetUriParser
import com.example.addons.data.TorrentStreamSpec
import com.example.settings.data.PlaybackSettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class StreamingServerRepository(
    private val settingsRepository: StreamingServerSettingsRepository,
    private val client: StreamingServerClient,
    private val torrServerClient: TorrServerClient? = null,
    private val embeddedTorrServerManager: EmbeddedTorrServerManager? = null,
    private val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val playbackSettingsRepository: PlaybackSettingsRepository? = null,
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
        playbackSettingsRepository?.let { playbackRepo ->
            appScope.launch {
                playbackRepo.settings
                    .map { it.showTorrentStreams }
                    .distinctUntilChanged()
                    .collect { showTorrents ->
                        if (!showTorrents) {
                            embeddedTorrServerManager?.stopAll()
                        }
                    }
            }
        }
    }

    private fun resolveEffectiveMode(mode: StreamingServerBackendMode): StreamingServerBackendMode {
        if (mode == StreamingServerBackendMode.BUILTIN_TORRSERVER &&
            (embeddedTorrServerManager == null || torrServerClient == null)
        ) {
            return StreamingServerBackendMode.EXTERNAL_STREMIO
        }
        if (mode == StreamingServerBackendMode.EXTERNAL_TORRSERVER && torrServerClient == null) {
            return StreamingServerBackendMode.EXTERNAL_STREMIO
        }
        return mode
    }

    fun isUsingTorrServer(): Boolean = _connectionState.value.usesTorrServerProtocol

    private suspend fun onSettingsChanged(settings: StreamingServerSettings) {
        val effectiveMode = resolveEffectiveMode(settings.backendMode)
        val normalized = when (effectiveMode) {
            StreamingServerBackendMode.BUILTIN_TORRSERVER -> LOCAL_BUILTIN_TORRSERVER_URL
            else -> runCatching {
                if (settings.serverUrl.isBlank()) "" else StreamingServerUrlUtils.normalizeServerUrl(settings.serverUrl, effectiveMode.defaultPort)
            }.getOrDefault("")
        }
        val hostOnly = when (effectiveMode) {
            StreamingServerBackendMode.BUILTIN_TORRSERVER -> "Built-in TorrServer"
            else -> StreamingServerUrlUtils.extractHostOnly(normalized.ifBlank { settings.serverUrl })
        }

        if (!settings.isEnabled) {
            embeddedTorrServerManager?.stopAll()
            _connectionState.value = StreamingServerConnectionState(
                isEnabled = false,
                backendMode = effectiveMode,
                rawServerUrl = settings.serverUrl,
                normalizedServerUrl = normalized,
                hostOnly = hostOnly,
                status = StreamingServerStatus.DISABLED,
                serverInfo = null,
                error = null,
                builtinCacheSizeMb = settings.builtinCacheSizeMb,
            )
            return
        }

        if (effectiveMode == StreamingServerBackendMode.BUILTIN_TORRSERVER) {
            embeddedTorrServerManager?.updateCacheSizeIfRunning(settings.builtinCacheSizeMb)
            val version = embeddedTorrServerManager?.getLastKnownVersion() ?: "On-demand (port $DEFAULT_BUILTIN_TORRSERVER_PORT)"
            _connectionState.value = StreamingServerConnectionState(
                isEnabled = true,
                backendMode = effectiveMode,
                rawServerUrl = LOCAL_BUILTIN_TORRSERVER_URL,
                normalizedServerUrl = LOCAL_BUILTIN_TORRSERVER_URL,
                hostOnly = hostOnly,
                status = StreamingServerStatus.CONNECTED,
                serverInfo = StreamingServerInfo(
                    serverVersion = version,
                    networkInterfaces = listOf("127.0.0.1"),
                ),
                error = null,
                lastCheckedAtMs = System.currentTimeMillis(),
                builtinCacheSizeMb = settings.builtinCacheSizeMb,
            )
            return
        }

        embeddedTorrServerManager?.stopAll()

        if (settings.serverUrl.isBlank()) {
            _connectionState.value = StreamingServerConnectionState(
                isEnabled = true,
                backendMode = effectiveMode,
                rawServerUrl = settings.serverUrl,
                normalizedServerUrl = "",
                hostOnly = "",
                status = StreamingServerStatus.NOT_CONFIGURED,
                serverInfo = null,
                error = StreamingServerFailure("Enter a streaming server address."),
                builtinCacheSizeMb = settings.builtinCacheSizeMb,
            )
            return
        }

        if (normalized.isBlank()) {
            _connectionState.value = StreamingServerConnectionState(
                isEnabled = true,
                backendMode = effectiveMode,
                rawServerUrl = settings.serverUrl,
                normalizedServerUrl = "",
                hostOnly = hostOnly,
                status = StreamingServerStatus.ERROR,
                serverInfo = null,
                error = StreamingServerFailure("Invalid streaming server address."),
                builtinCacheSizeMb = settings.builtinCacheSizeMb,
            )
            return
        }

        testConnectionInternal(
            isEnabled = settings.isEnabled,
            backendMode = effectiveMode,
            rawServerUrl = settings.serverUrl,
            normalizedUrl = normalized,
            hostOnly = hostOnly,
            cacheSizeMb = settings.builtinCacheSizeMb,
        )
    }

    suspend fun setEnabled(enabled: Boolean) {
        settingsRepository.setEnabled(enabled)
    }

    suspend fun setBackendMode(mode: StreamingServerBackendMode) {
        settingsRepository.setBackendMode(resolveEffectiveMode(mode))
    }

    suspend fun setBuiltinCacheSizeMb(cacheSizeMb: Int) {
        settingsRepository.setBuiltinCacheSizeMb(cacheSizeMb)
    }

    suspend fun saveServerUrl(rawUrl: String): Result<String> {
        val settings = settingsRepository.getSettings()
        val effectiveMode = resolveEffectiveMode(settings.backendMode)
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            settingsRepository.setServerUrl("", effectiveMode.defaultPort)
            return Result.success("")
        }
        return try {
            val normalized = StreamingServerUrlUtils.normalizeServerUrl(trimmed, effectiveMode.defaultPort)
            settingsRepository.setServerUrl(normalized, effectiveMode.defaultPort)
            Result.success(normalized)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun testConnection(rawUrlOverride: String? = null): Result<StreamingServerInfo> {
        val current = settingsRepository.getSettings()
        val effectiveMode = resolveEffectiveMode(current.backendMode)

        if (playbackSettingsRepository?.getSettings()?.showTorrentStreams == false) {
            embeddedTorrServerManager?.stopAll()
            return Result.failure(
                StreamingServerRequestException(
                    summary = "Torrent streams are hidden in Playback settings.",
                    rawDetails = "Set Torrent streams to Show in Settings > Playback to start the torrent engine.",
                    isUnreachable = true,
                ),
            )
        }

        if (effectiveMode == StreamingServerBackendMode.BUILTIN_TORRSERVER) {
            return testConnectionInternal(
                isEnabled = current.isEnabled,
                backendMode = effectiveMode,
                rawServerUrl = LOCAL_BUILTIN_TORRSERVER_URL,
                normalizedUrl = LOCAL_BUILTIN_TORRSERVER_URL,
                hostOnly = "Built-in TorrServer",
                cacheSizeMb = current.builtinCacheSizeMb,
            )
        }

        val inputUrl = (rawUrlOverride ?: current.serverUrl).trim()
        val normalized = try {
            StreamingServerUrlUtils.normalizeServerUrl(inputUrl, effectiveMode.defaultPort)
        } catch (t: Throwable) {
            val failure = StreamingServerFailure(
                message = t.message ?: "Invalid streaming server address.",
                isUnreachable = false,
            )
            _connectionState.update {
                it.copy(
                    isEnabled = current.isEnabled,
                    backendMode = effectiveMode,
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
            settingsRepository.setServerUrl(normalized, effectiveMode.defaultPort)
        }

        val hostOnly = StreamingServerUrlUtils.extractHostOnly(normalized)
        return testConnectionInternal(
            isEnabled = current.isEnabled,
            backendMode = effectiveMode,
            rawServerUrl = normalized,
            normalizedUrl = normalized,
            hostOnly = hostOnly,
            cacheSizeMb = current.builtinCacheSizeMb,
        )
    }

    private suspend fun testConnectionInternal(
        isEnabled: Boolean,
        backendMode: StreamingServerBackendMode,
        rawServerUrl: String,
        normalizedUrl: String,
        hostOnly: String,
        cacheSizeMb: Int,
    ): Result<StreamingServerInfo> {
        _connectionState.update {
            it.copy(
                isEnabled = isEnabled,
                backendMode = backendMode,
                rawServerUrl = rawServerUrl,
                normalizedServerUrl = normalizedUrl,
                hostOnly = hostOnly,
                status = StreamingServerStatus.CHECKING,
                error = null,
                builtinCacheSizeMb = cacheSizeMb,
            )
        }

        return try {
            val info = when (backendMode) {
                StreamingServerBackendMode.BUILTIN_TORRSERVER -> {
                    val manager = embeddedTorrServerManager
                        ?: throw StreamingServerRequestException(
                            summary = "Built-in TorrServer engine is unavailable.",
                            rawDetails = "EmbeddedTorrServerManager was not initialized.",
                            isUnreachable = true,
                        )
                    manager.ensureRunning(cacheSizeMb)
                }
                StreamingServerBackendMode.EXTERNAL_TORRSERVER -> {
                    val torr = torrServerClient ?: throw StreamingServerRequestException(
                        summary = "TorrServer client is unavailable.",
                        rawDetails = "TorrServerClient was not initialized.",
                        isUnreachable = true,
                    )
                    torr.fetchServerInfo(normalizedUrl)
                }
                StreamingServerBackendMode.EXTERNAL_STREMIO -> client.fetchServerInfo(normalizedUrl)
            }
            _connectionState.value = StreamingServerConnectionState(
                isEnabled = isEnabled,
                backendMode = backendMode,
                rawServerUrl = rawServerUrl,
                normalizedServerUrl = normalizedUrl,
                hostOnly = hostOnly,
                status = if (isEnabled) StreamingServerStatus.CONNECTED else StreamingServerStatus.DISABLED,
                serverInfo = info,
                error = null,
                lastCheckedAtMs = System.currentTimeMillis(),
                builtinCacheSizeMb = cacheSizeMb,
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
                backendMode = backendMode,
                rawServerUrl = rawServerUrl,
                normalizedServerUrl = normalizedUrl,
                hostOnly = hostOnly,
                status = StreamingServerStatus.ERROR,
                serverInfo = null,
                error = failure,
                lastCheckedAtMs = System.currentTimeMillis(),
                builtinCacheSizeMb = cacheSizeMb,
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
                backendMode = backendMode,
                rawServerUrl = rawServerUrl,
                normalizedServerUrl = normalizedUrl,
                hostOnly = hostOnly,
                status = StreamingServerStatus.ERROR,
                serverInfo = null,
                error = failure,
                lastCheckedAtMs = System.currentTimeMillis(),
                builtinCacheSizeMb = cacheSizeMb,
            )
            Result.failure(t)
        }
    }

    private data class ResolvedBackend(
        val mode: StreamingServerBackendMode,
        val baseUrl: String,
    )

    private suspend fun requireConnectedBackend(ensureEmbeddedStarted: Boolean): ResolvedBackend {
        if (playbackSettingsRepository?.getSettings()?.showTorrentStreams == false) {
            embeddedTorrServerManager?.stopAll()
            throw StreamingServerRequestException(
                summary = "Torrent streams are hidden in Playback settings.",
                rawDetails = "Set Torrent streams to Show in Settings > Playback to stream torrents.",
                isUnreachable = true,
            )
        }
        val settings = settingsRepository.getSettings()
        val effectiveMode = resolveEffectiveMode(settings.backendMode)
        if (!settings.isEnabled) {
            throw StreamingServerRequestException(
                summary = "Torrent streaming is turned off in Settings.",
                rawDetails = "Enable Settings > Streaming server first.",
                isUnreachable = true,
            )
        }

        if (effectiveMode == StreamingServerBackendMode.BUILTIN_TORRSERVER) {
            if (ensureEmbeddedStarted) {
                val manager = embeddedTorrServerManager
                    ?: throw StreamingServerRequestException(
                        summary = "Built-in TorrServer engine is unavailable.",
                        rawDetails = "EmbeddedTorrServerManager is missing.",
                        isUnreachable = true,
                    )
                val info = manager.ensureRunning(settings.builtinCacheSizeMb)
                _connectionState.update { current ->
                    current.copy(
                        serverInfo = info,
                        error = null,
                        status = StreamingServerStatus.CONNECTED,
                    )
                }
            }
            return ResolvedBackend(effectiveMode, LOCAL_BUILTIN_TORRSERVER_URL)
        }

        val state = _connectionState.value
        val baseUrl = if (state.isConnected && state.normalizedServerUrl.isNotBlank()) {
            state.normalizedServerUrl
        } else {
            val normalized = StreamingServerUrlUtils.normalizeOrEmpty(settings.serverUrl, effectiveMode.defaultPort)
            if (normalized.isBlank()) {
                throw StreamingServerRequestException(
                    summary = "Streaming server address is not configured.",
                    rawDetails = "Enter a valid streaming server address in Settings > Streaming server.",
                    isUnreachable = true,
                )
            }
            normalized
        }
        return ResolvedBackend(effectiveMode, baseUrl)
    }

    suspend fun requireConnectedBaseUrl(): String =
        requireConnectedBackend(ensureEmbeddedStarted = true).baseUrl

    suspend fun createTorrent(
        infoHash: String,
        sources: List<String>,
        title: String = "",
    ): TorrentCreateResult {
        val backend = requireConnectedBackend(ensureEmbeddedStarted = true)
        val cleanHash = infoHash.trim().lowercase()
        return when (backend.mode) {
            StreamingServerBackendMode.BUILTIN_TORRSERVER -> {
                embeddedTorrServerManager?.acquireSessionHold(cleanHash)
                val torr = torrServerClient ?: error("TorrServerClient missing")
                torr.createTorrent(backend.baseUrl, cleanHash, sources, title)
            }
            StreamingServerBackendMode.EXTERNAL_TORRSERVER -> {
                val torr = torrServerClient ?: error("TorrServerClient missing")
                torr.createTorrent(backend.baseUrl, cleanHash, sources, title)
            }
            StreamingServerBackendMode.EXTERNAL_STREMIO -> {
                client.createTorrent(backend.baseUrl, cleanHash, sources)
            }
        }
    }

    suspend fun inspectMagnetForVideoFiles(magnetUri: String): Pair<TorrentStreamSpec, List<TorrentFileEntry>> {
        val spec = MagnetUriParser.parseMagnet(magnetUri)
            ?: throw IllegalArgumentException("Invalid magnet link. Paste a magnet:?xt=urn:btih:... URI.")
        val backend = requireConnectedBackend(ensureEmbeddedStarted = true)
        if (backend.mode == StreamingServerBackendMode.BUILTIN_TORRSERVER) {
            embeddedTorrServerManager?.acquireSessionHold(spec.infoHash)
        }
        val createResult = when (backend.mode) {
            StreamingServerBackendMode.BUILTIN_TORRSERVER,
            StreamingServerBackendMode.EXTERNAL_TORRSERVER -> {
                val torr = torrServerClient ?: error("TorrServerClient missing")
                torr.createTorrent(backend.baseUrl, spec.infoHash, spec.sources, spec.displayName.orEmpty())
            }
            StreamingServerBackendMode.EXTERNAL_STREMIO -> {
                client.createTorrent(backend.baseUrl, spec.infoHash, spec.sources)
            }
        }
        val videos = TorrentFileSelector.listVideoFiles(createResult.files)
        if (videos.isEmpty()) {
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

    suspend fun triggerPreloadIfSupported(infoHash: String, fileIdx: Int) {
        val backend = requireConnectedBackend(ensureEmbeddedStarted = false)
        if (backend.mode == StreamingServerBackendMode.BUILTIN_TORRSERVER ||
            backend.mode == StreamingServerBackendMode.EXTERNAL_TORRSERVER
        ) {
            torrServerClient?.triggerPreload(backend.baseUrl, infoHash, fileIdx)
        }
    }

    suspend fun fetchStats(infoHash: String, fileIdx: Int): TorrentStatsSnapshot {
        val backend = requireConnectedBackend(ensureEmbeddedStarted = false)
        return when (backend.mode) {
            StreamingServerBackendMode.BUILTIN_TORRSERVER,
            StreamingServerBackendMode.EXTERNAL_TORRSERVER -> {
                val torr = torrServerClient ?: error("TorrServerClient missing")
                torr.fetchStats(backend.baseUrl, infoHash)
            }
            StreamingServerBackendMode.EXTERNAL_STREMIO -> {
                client.fetchStats(backend.baseUrl, infoHash, fileIdx)
            }
        }
    }

    suspend fun buildPlaybackUrl(infoHash: String, fileIdx: Int): String {
        val backend = requireConnectedBackend(ensureEmbeddedStarted = false)
        return when (backend.mode) {
            StreamingServerBackendMode.BUILTIN_TORRSERVER,
            StreamingServerBackendMode.EXTERNAL_TORRSERVER -> {
                val torr = torrServerClient ?: error("TorrServerClient missing")
                torr.buildStreamPlaybackUrl(backend.baseUrl, infoHash, fileIdx)
            }
            StreamingServerBackendMode.EXTERNAL_STREMIO -> {
                client.buildStreamPlaybackUrl(backend.baseUrl, infoHash, fileIdx)
            }
        }
    }

    fun removeTorrentAsync(infoHash: String) {
        val cleanHash = infoHash.trim().lowercase()
        if (cleanHash.isEmpty()) return
        appScope.launch {
            val settings = settingsRepository.getSettings()
            val effectiveMode = resolveEffectiveMode(settings.backendMode)
            when (effectiveMode) {
                StreamingServerBackendMode.BUILTIN_TORRSERVER -> {
                    torrServerClient?.removeTorrent(LOCAL_BUILTIN_TORRSERVER_URL, cleanHash)
                    embeddedTorrServerManager?.releaseSessionHold(cleanHash)
                }
                StreamingServerBackendMode.EXTERNAL_TORRSERVER -> {
                    val baseUrl = StreamingServerUrlUtils.normalizeOrEmpty(settings.serverUrl, effectiveMode.defaultPort)
                    if (baseUrl.isNotEmpty()) {
                        torrServerClient?.removeTorrent(baseUrl, cleanHash)
                    }
                }
                StreamingServerBackendMode.EXTERNAL_STREMIO -> {
                    val baseUrl = StreamingServerUrlUtils.normalizeOrEmpty(settings.serverUrl, effectiveMode.defaultPort)
                    if (baseUrl.isNotEmpty()) {
                        client.removeTorrent(baseUrl, cleanHash)
                    }
                }
            }
        }
    }
}
