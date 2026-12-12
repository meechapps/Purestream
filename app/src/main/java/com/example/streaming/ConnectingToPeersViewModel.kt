package com.example.streaming

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.database.VodLibraryEntity
import com.example.vod.data.VodRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

const val TORRENT_CONNECT_TIMEOUT_MS = 60_000L
private const val TORRENT_STATS_POLL_INTERVAL_MS = 1_000L
private const val TORRENT_READY_BUFFER_BYTES = 256L * 1024L

enum class ConnectingStage {
    CREATING_TORRENT,
    WAITING_FOR_PEERS,
    BUFFERING,
    READY,
    ERROR,
}

enum class ConnectingErrorCategory {
    NO_PEERS,
    SERVER_UNREACHABLE,
    UNSUPPORTED_FILES,
    TIMEOUT,
    SERVER_REJECTED,
}

data class ConnectingToPeersUiState(
    val stage: ConnectingStage = ConnectingStage.CREATING_TORRENT,
    val title: String = "",
    val hostOnly: String = "",
    val selectedFilename: String = "",
    val peers: Int = 0,
    val swarmSize: Int = 0,
    val downloadSpeedBytesPerSec: Long = 0L,
    val bufferedPercent: Int = 0,
    val elapsedSeconds: Int = 0,
    val errorCategory: ConnectingErrorCategory? = null,
    val errorMessage: String? = null,
    val errorRawDetails: String? = null,
)

class ConnectingToPeersViewModel(
    private val sessionId: String,
    private val torrentSessionStore: TorrentLaunchSessionStore,
    private val streamingServerRepository: StreamingServerRepository,
    private val vodRepository: VodRepository,
    private val timeoutMs: Long = TORRENT_CONNECT_TIMEOUT_MS,
    private val pollIntervalMs: Long = TORRENT_STATS_POLL_INTERVAL_MS,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ConnectingToPeersUiState(
            hostOnly = streamingServerRepository.connectionState.value.hostOnly,
        ),
    )
    val uiState: StateFlow<ConnectingToPeersUiState> = _uiState.asStateFlow()

    private val _readySessionEvents = Channel<String>(capacity = Channel.BUFFERED)
    val readySessionEvents = _readySessionEvents.receiveAsFlow()

    private var connectJob: Job? = null
    private var activeSpec: TorrentLaunchSpec? = null
    private var handedOffToPlayer: Boolean = false
    private var isCancelledByUser: Boolean = false

    init {
        startConnection()
    }

    fun startConnection() {
        connectJob?.cancel()
        isCancelledByUser = false
        handedOffToPlayer = false

        val spec = torrentSessionStore.getSession(sessionId)
        if (spec == null) {
            _uiState.update {
                it.copy(
                    stage = ConnectingStage.ERROR,
                    errorCategory = ConnectingErrorCategory.SERVER_REJECTED,
                    errorMessage = "Torrent launch session expired. Go back and select the stream again.",
                    errorRawDetails = null,
                )
            }
            return
        }
        activeSpec = spec

        val hostOnly = streamingServerRepository.connectionState.value.hostOnly
        _uiState.value = ConnectingToPeersUiState(
            stage = ConnectingStage.CREATING_TORRENT,
            title = spec.title,
            hostOnly = hostOnly,
            selectedFilename = spec.filenameHint.orEmpty(),
        )

        connectJob = viewModelScope.launch {
            runConnectLoop(spec)
        }
    }

    fun retry() {
        startConnection()
    }

    fun cancelAndCleanup() {
        if (isCancelledByUser) return
        isCancelledByUser = true
        connectJob?.cancel()
        val infoHash = activeSpec?.infoHash
        if (!infoHash.isNullOrBlank() && !handedOffToPlayer) {
            streamingServerRepository.removeTorrentAsync(infoHash)
        }
    }

    private suspend fun runConnectLoop(spec: TorrentLaunchSpec) {
        val createResult = try {
            streamingServerRepository.createTorrent(
                infoHash = spec.infoHash,
                sources = spec.sources,
                title = spec.title,
            )
        } catch (err: StreamingServerRequestException) {
            _uiState.update {
                it.copy(
                    stage = ConnectingStage.ERROR,
                    errorCategory = if (err.isUnreachable) {
                        ConnectingErrorCategory.SERVER_UNREACHABLE
                    } else {
                        ConnectingErrorCategory.SERVER_REJECTED
                    },
                    errorMessage = com.example.addons.data.StremioUrlUtils.maskSensitiveText(err.summary),
                    errorRawDetails = com.example.addons.data.StremioUrlUtils.maskSensitiveText(err.rawDetails),
                )
            }
            return
        } catch (t: Throwable) {
            _uiState.update {
                it.copy(
                    stage = ConnectingStage.ERROR,
                    errorCategory = ConnectingErrorCategory.SERVER_UNREACHABLE,
                    errorMessage = com.example.addons.data.StremioUrlUtils.maskSensitiveText(
                        t.message ?: "Unable to connect to streaming server.",
                    ),
                    errorRawDetails = t.message?.let { msg ->
                        com.example.addons.data.StremioUrlUtils.maskSensitiveText(msg)
                    },
                )
            }
            return
        }

        val chosenFile = try {
            TorrentFileSelector.pickFile(
                files = createResult.files,
                explicitFileIdx = spec.explicitFileIdx,
                filenameHint = spec.filenameHint,
                season = spec.season,
                episode = spec.episodeNumber,
                useExactFileIndex = spec.useExactFileIndex,
                isOneBasedFileIds = streamingServerRepository.isUsingTorrServer(),
            )
        } catch (err: UnsupportedTorrentFilesException) {
            streamingServerRepository.removeTorrentAsync(spec.infoHash)
            _uiState.update {
                it.copy(
                    stage = ConnectingStage.ERROR,
                    errorCategory = ConnectingErrorCategory.UNSUPPORTED_FILES,
                    errorMessage = com.example.addons.data.StremioUrlUtils.maskSensitiveText(
                        err.message ?: "No playable video files found in this torrent.",
                    ),
                    errorRawDetails = err.rawDetails?.let { raw ->
                        com.example.addons.data.StremioUrlUtils.maskSensitiveText(raw)
                    },
                )
            }
            return
        }

        val resolvedHost = streamingServerRepository.connectionState.value.hostOnly
        _uiState.update {
            it.copy(
                stage = ConnectingStage.WAITING_FOR_PEERS,
                hostOnly = resolvedHost,
                selectedFilename = chosenFile.displayName,
            )
        }

        val dbResumeMs = runCatching {
            vodRepository.getTorrentResumePositionMs(spec.infoHash, chosenFile.index)
        }.getOrDefault(0L)
        val effectiveResumeMs = dbResumeMs.takeIf { it > 0L } ?: spec.resumePositionMs

        val startMs = System.currentTimeMillis()
        var everHadPeers = false

        val preloadJob = viewModelScope.launch {
            streamingServerRepository.triggerPreloadIfSupported(spec.infoHash, chosenFile.index)
        }

        try {
        while (viewModelScope.coroutineContext[Job]?.isActive == true && !isCancelledByUser) {
            val stats = try {
                streamingServerRepository.fetchStats(spec.infoHash, chosenFile.index)
            } catch (err: StreamingServerRequestException) {
                if (!isCancelledByUser) {
                    streamingServerRepository.removeTorrentAsync(spec.infoHash)
                    _uiState.update {
                        it.copy(
                            stage = ConnectingStage.ERROR,
                            errorCategory = if (err.isUnreachable) {
                                ConnectingErrorCategory.SERVER_UNREACHABLE
                            } else {
                                ConnectingErrorCategory.SERVER_REJECTED
                            },
                            errorMessage = com.example.addons.data.StremioUrlUtils.maskSensitiveText(err.summary),
                            errorRawDetails = com.example.addons.data.StremioUrlUtils.maskSensitiveText(err.rawDetails),
                        )
                    }
                }
                return
            }

            if (stats.peers > 0) {
                everHadPeers = true
            }

            val elapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            val elapsedSec = (elapsedMs / 1000L).toInt()
            val isReady = stats.warmedUp ||
                (stats.peers > 0 && (stats.downloadedBytes >= TORRENT_READY_BUFFER_BYTES || (stats.streamProgress ?: 0.0) >= 0.05))

            _uiState.update {
                it.copy(
                    stage = when {
                        isReady -> ConnectingStage.READY
                        stats.peers > 0 -> ConnectingStage.BUFFERING
                        else -> ConnectingStage.WAITING_FOR_PEERS
                    },
                    peers = stats.peers,
                    swarmSize = stats.swarmSize,
                    downloadSpeedBytesPerSec = stats.downloadSpeedBytesPerSec,
                    bufferedPercent = stats.bufferedPercent,
                    elapsedSeconds = elapsedSec,
                )
            }

            if (isReady) {
                val playbackUrl = try {
                    streamingServerRepository.buildPlaybackUrl(spec.infoHash, chosenFile.index)
                } catch (err: StreamingServerRequestException) {
                    _uiState.update {
                        it.copy(
                            stage = ConnectingStage.ERROR,
                            errorCategory = ConnectingErrorCategory.SERVER_UNREACHABLE,
                            errorMessage = com.example.addons.data.StremioUrlUtils.maskSensitiveText(err.summary),
                            errorRawDetails = com.example.addons.data.StremioUrlUtils.maskSensitiveText(err.rawDetails),
                        )
                    }
                    return
                }

                val resolvedMetaId = spec.metaId.ifBlank {
                    VodLibraryEntity.buildMagnetMetaId(spec.infoHash, chosenFile.index)
                }
                val resolvedMetaType = spec.metaType.ifBlank { VodLibraryEntity.TYPE_TORRENT }
                val vodSpec = vodRepository.createTorrentPlaybackSession(
                    streamUrl = playbackUrl,
                    infoHash = spec.infoHash,
                    fileIdx = chosenFile.index,
                    sources = spec.sources,
                    filename = chosenFile.displayName,
                    title = spec.title.ifBlank { chosenFile.displayName },
                    subtitle = spec.subtitle.ifBlank { chosenFile.displayName },
                    metaId = resolvedMetaId,
                    metaType = resolvedMetaType,
                    episodeId = spec.episodeId.ifBlank { resolvedMetaId },
                    episodeTitle = spec.episodeTitle,
                    season = spec.season,
                    episodeNumber = spec.episodeNumber,
                    posterUrl = spec.posterUrl,
                    streamName = spec.streamName.ifBlank { chosenFile.displayName },
                    resumePositionMs = effectiveResumeMs,
                    sourceAddonId = spec.sourceAddonId,
                    sourceAddonManifestId = spec.sourceAddonManifestId,
                    sourceAddonName = spec.sourceAddonName,
                    streamKey = spec.streamKey,
                )
                handedOffToPlayer = true
                _readySessionEvents.trySend(vodSpec.sessionId)
                return
            }

            if (elapsedMs >= timeoutMs) {
                streamingServerRepository.removeTorrentAsync(spec.infoHash)
                if (!everHadPeers || stats.peers == 0) {
                    _uiState.update {
                        it.copy(
                            stage = ConnectingStage.ERROR,
                            errorCategory = ConnectingErrorCategory.NO_PEERS,
                            errorMessage = "No peers found for this torrent after ${(timeoutMs / 1000L).toInt()}s.",
                            errorRawDetails = "peers=${stats.peers}, swarmSize=${stats.swarmSize}, downloaded=${stats.downloadedBytes}",
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            stage = ConnectingStage.ERROR,
                            errorCategory = ConnectingErrorCategory.TIMEOUT,
                            errorMessage = "Timed out waiting for stream data from peers after ${(timeoutMs / 1000L).toInt()}s.",
                            errorRawDetails = "peers=${stats.peers}, downloadSpeed=${stats.downloadSpeedBytesPerSec} B/s, downloaded=${stats.downloadedBytes}",
                        )
                    }
                }
                return
            }

            delay(pollIntervalMs)
        }
        } finally {
            preloadJob.cancel()
        }
    }

    override fun onCleared() {
        connectJob?.cancel()
        val infoHash = activeSpec?.infoHash
        if (!handedOffToPlayer && !isCancelledByUser && !infoHash.isNullOrBlank()) {
            streamingServerRepository.removeTorrentAsync(infoHash)
        }
        super.onCleared()
    }

    companion object {
        fun provideFactory(
            sessionId: String,
            torrentSessionStore: TorrentLaunchSessionStore,
            streamingServerRepository: StreamingServerRepository,
            vodRepository: VodRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    ConnectingToPeersViewModel(
                        sessionId = sessionId,
                        torrentSessionStore = torrentSessionStore,
                        streamingServerRepository = streamingServerRepository,
                        vodRepository = vodRepository,
                    )
                }
            }
        }
    }
}
