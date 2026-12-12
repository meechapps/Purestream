package com.example.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.addons.data.AddonStatusItem
import com.example.addons.data.StremioMetaDetails
import com.example.addons.data.StremioMetaVideo
import com.example.addons.data.StremioStream
import com.example.addons.data.StremioSubtitleTrack
import com.example.core.database.ProviderVodIdUtils
import com.example.settings.data.PlaybackSettings
import com.example.settings.data.PlaybackSettingsRepository
import com.example.settings.data.StreamOrderPreference
import com.example.streaming.StreamingServerConnectionState
import com.example.streaming.StreamingServerRepository
import com.example.streaming.TorrentLaunchSessionStore
import com.example.streaming.TorrentLaunchSpec
import com.example.vod.data.AddonStreamsGroup
import com.example.vod.data.PlaybackHistorySanitizer
import com.example.vod.data.VodRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VodDetailsUiState(
    val isLoadingDetails: Boolean = true,
    val isProviderTitle: Boolean = false,
    val isLaunchingProviderPlayback: Boolean = false,
    val playbackErrorMessage: String? = null,
    val details: StremioMetaDetails? = null,
    val inMyList: Boolean = false,
    val resumePositionMs: Long = 0L,
    val resumeDurationMs: Long = 0L,
    val resumeEpisodeId: String = "",
    val seasons: List<Int> = emptyList(),
    val selectedSeason: Int? = null,
    val seasonEpisodes: List<StremioMetaVideo> = emptyList(),
    val selectedEpisode: StremioMetaVideo? = null,
    val isStreamSheetOpen: Boolean = false,
    val isLoadingStreams: Boolean = false,
    val streamGroups: List<AddonStreamsGroup> = emptyList(),
    val streamStatuses: List<AddonStatusItem> = emptyList(),
    val addonSubtitles: List<StremioSubtitleTrack> = emptyList(),
    val streamingServerState: StreamingServerConnectionState = StreamingServerConnectionState(),
    val streamOrderPreference: StreamOrderPreference = StreamOrderPreference.DIRECT_FIRST,
    val showTorrentStreams: Boolean = true,
)

class VodDetailsViewModel(
    private val type: String,
    private val metaId: String,
    private val vodRepository: VodRepository,
    private val streamingServerRepository: StreamingServerRepository? = null,
    private val torrentSessionStore: TorrentLaunchSessionStore? = null,
    private val playbackSettingsRepository: PlaybackSettingsRepository? = null,
) : ViewModel() {

    private val localState = MutableStateFlow(LocalDetailsState())
    private var streamsJob: Job? = null
    private val isProviderTitle: Boolean = ProviderVodIdUtils.isProviderMetaId(metaId)

    val uiState: StateFlow<VodDetailsUiState> = combine(
        localState,
        vodRepository.observeLibraryEntry(type = type, metaId = metaId),
        streamingServerRepository?.connectionState ?: flowOf(StreamingServerConnectionState()),
        playbackSettingsRepository?.settings ?: flowOf(PlaybackSettings()),
    ) { local, libraryEntry, streamingServerState, playbackSettings ->
        val details = local.details
        val allVideos = details?.videos.orEmpty()
        val seasons = allVideos.map { it.season }.distinct().sorted()
        val chosenSeason = local.selectedSeason ?: libraryEntry?.lastSeason ?: seasons.firstOrNull()
        val episodes = if (chosenSeason != null) {
            allVideos.filter { it.season == chosenSeason }
        } else {
            emptyList()
        }
        val chosenEpisode = episodes.firstOrNull { it.id == local.selectedEpisodeId }
            ?: episodes.firstOrNull { it.id == libraryEntry?.lastEpisodeId }
            ?: episodes.firstOrNull()
        val visibleStreamGroups = if (playbackSettings.showTorrentStreams) {
            local.streamGroups
        } else {
            local.streamGroups.map { grp ->
                grp.copy(streams = grp.streams.filterNot { it.isTorrentOnly })
            }
        }

        VodDetailsUiState(
            isLoadingDetails = local.isLoadingDetails,
            isProviderTitle = isProviderTitle,
            isLaunchingProviderPlayback = local.isLaunchingProviderPlayback,
            playbackErrorMessage = local.playbackErrorMessage,
            details = details,
            inMyList = libraryEntry?.inMyList == true,
            resumePositionMs = libraryEntry?.positionMs ?: 0L,
            resumeDurationMs = libraryEntry?.durationMs ?: 0L,
            resumeEpisodeId = libraryEntry?.lastEpisodeId.orEmpty(),
            seasons = seasons,
            selectedSeason = chosenSeason,
            seasonEpisodes = episodes,
            selectedEpisode = chosenEpisode,
            isStreamSheetOpen = local.isStreamSheetOpen,
            isLoadingStreams = local.isLoadingStreams,
            streamGroups = visibleStreamGroups,
            streamStatuses = local.streamStatuses,
            addonSubtitles = local.addonSubtitles,
            streamingServerState = streamingServerState,
            streamOrderPreference = playbackSettings.streamOrder,
            showTorrentStreams = playbackSettings.showTorrentStreams,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VodDetailsUiState(isProviderTitle = isProviderTitle),
    )

    init {
        loadDetails()
    }

    fun loadDetails() {
        localState.update { it.copy(isLoadingDetails = true) }
        viewModelScope.launch {
            val details = vodRepository.getMetaDetails(type = type, metaId = metaId)
            localState.update {
                it.copy(
                    isLoadingDetails = false,
                    details = details,
                )
            }
        }
    }

    fun selectSeason(season: Int) {
        localState.update {
            it.copy(
                selectedSeason = season,
                selectedEpisodeId = null,
            )
        }
    }

    fun selectEpisode(episode: StremioMetaVideo) {
        localState.update {
            it.copy(
                selectedSeason = episode.season,
                selectedEpisodeId = episode.id,
            )
        }
    }

    fun toggleMyList() {
        val currentDetails = uiState.value.details ?: return
        viewModelScope.launch {
            vodRepository.toggleMyList(currentDetails)
        }
    }

    fun clearPlaybackError() {
        localState.update { it.copy(playbackErrorMessage = null) }
    }

    fun onWatchClicked(onPlaySession: (sessionId: String) -> Unit) {
        if (isProviderTitle) {
            playProviderSelection(episode = uiState.value.selectedEpisode, onPlaySession = onPlaySession)
        } else {
            openStreamsForCurrentSelection()
        }
    }

    fun onEpisodeClicked(episode: StremioMetaVideo, onPlaySession: (sessionId: String) -> Unit) {
        if (isProviderTitle) {
            selectEpisode(episode)
            playProviderSelection(episode = episode, onPlaySession = onPlaySession)
        } else {
            openStreamsForEpisode(episode)
        }
    }

    fun openStreamsForCurrentSelection() {
        val state = uiState.value
        val details = state.details ?: return
        val selectedEpisode = state.selectedEpisode
        val targetId = selectedEpisode?.id ?: details.id
        openStreamsForTarget(targetId = targetId, metaType = details.type, details = details)
    }

    fun openStreamsForEpisode(episode: StremioMetaVideo) {
        selectEpisode(episode)
        val details = uiState.value.details ?: return
        openStreamsForTarget(targetId = episode.id, metaType = details.type, details = details)
    }

    fun dismissStreamSheet() {
        streamsJob?.cancel()
        localState.update {
            it.copy(
                isStreamSheetOpen = false,
                isLoadingStreams = false,
            )
        }
    }

    fun launchDirectStream(
        stream: StremioStream,
        onSessionCreated: (sessionId: String) -> Unit,
    ) {
        val state = uiState.value
        val details = state.details ?: return
        if (!stream.isDirectPlayable) return

        val selectedEpisode = state.selectedEpisode
        val targetEpisodeId = selectedEpisode?.id ?: details.id
        val resumeMs = if (state.resumeEpisodeId.isBlank() || state.resumeEpisodeId == targetEpisodeId) {
            state.resumePositionMs
        } else {
            0L
        }

        val allPlayableDirect = state.streamGroups.flatMap { it.streams }.filter { it.isDirectPlayable && it != stream }
        viewModelScope.launch {
            val spec = vodRepository.createPlaybackSession(
                details = details,
                stream = stream,
                selectedVideo = selectedEpisode,
                addonSubtitles = state.addonSubtitles,
                resumePositionMs = resumeMs,
                alternateStreams = allPlayableDirect,
            )
            dismissStreamSheet()
            onSessionCreated(spec.sessionId)
        }
    }

    fun launchTorrentStream(
        stream: StremioStream,
        onTorrentSessionCreated: (torrentSessionId: String) -> Unit,
    ) {
        val state = uiState.value
        val details = state.details ?: return
        val store = torrentSessionStore ?: return
        if (!state.showTorrentStreams || !state.streamingServerState.isConnected) return
        val torrentSpec = stream.torrentSpec ?: return

        val selectedEpisode = state.selectedEpisode
        val targetEpisodeId = selectedEpisode?.id ?: details.id
        val episodeTitle = selectedEpisode?.title.orEmpty()
        val subtitleLabel = buildString {
            if (selectedEpisode != null) {
                append("S${selectedEpisode.season} · E${selectedEpisode.episode}")
                if (selectedEpisode.title.isNotBlank()) {
                    append(" — ${selectedEpisode.title}")
                }
            } else if (details.year.isNotBlank()) {
                append(details.year)
            }
        }
        val titleFallbackResumeMs = if (state.resumeEpisodeId.isBlank() || state.resumeEpisodeId == targetEpisodeId) {
            state.resumePositionMs
        } else {
            0L
        }

        viewModelScope.launch {
            val torrentSpecificResumeMs = if (torrentSpec.fileIdx != null) {
                vodRepository.getTorrentResumePositionMs(
                    infoHash = torrentSpec.infoHash,
                    fileIdx = torrentSpec.fileIdx,
                )
            } else {
                0L
            }
            val resumeMs = torrentSpecificResumeMs.takeIf { it > 0L } ?: titleFallbackResumeMs
            val streamKey = PlaybackHistorySanitizer.buildTorrentKey(
                infoHash = torrentSpec.infoHash,
                fileIdx = torrentSpec.fileIdx,
            )
            val safeFilename = PlaybackHistorySanitizer.sanitizeFilename(
                stream.filename?.takeIf { it.isNotBlank() } ?: torrentSpec.displayName,
            )
            val safeStreamName = PlaybackHistorySanitizer.sanitizeText(stream.displayHeadline)
            val safeAddonName = PlaybackHistorySanitizer.sanitizeText(stream.addonName)
            val launchSpec = store.createSession { sessionId ->
                TorrentLaunchSpec(
                    sessionId = sessionId,
                    infoHash = torrentSpec.infoHash,
                    explicitFileIdx = torrentSpec.fileIdx,
                    sources = torrentSpec.sources,
                    filenameHint = safeFilename.ifBlank { null },
                    title = details.name,
                    subtitle = subtitleLabel,
                    metaId = details.id,
                    metaType = details.type,
                    episodeId = targetEpisodeId,
                    episodeTitle = episodeTitle,
                    season = selectedEpisode?.season,
                    episodeNumber = selectedEpisode?.episode,
                    posterUrl = details.posterUrl,
                    streamName = safeStreamName,
                    resumePositionMs = resumeMs,
                    sourceAddonId = stream.addonId,
                    sourceAddonManifestId = stream.addonManifestId,
                    sourceAddonName = safeAddonName,
                    streamKey = streamKey,
                )
            }
            dismissStreamSheet()
            onTorrentSessionCreated(launchSpec.sessionId)
        }
    }

    private fun playProviderSelection(
        episode: StremioMetaVideo?,
        onPlaySession: (sessionId: String) -> Unit,
    ) {
        val state = uiState.value
        val details = state.details ?: return
        val targetEpisodeId = episode?.id ?: details.id
        val resumeMs = if (state.resumeEpisodeId.isBlank() || state.resumeEpisodeId == targetEpisodeId) {
            state.resumePositionMs
        } else {
            0L
        }

        localState.update {
            it.copy(
                isLaunchingProviderPlayback = true,
                playbackErrorMessage = null,
            )
        }
        viewModelScope.launch {
            val spec = vodRepository.createDirectProviderPlaybackSession(
                details = details,
                selectedVideo = episode,
                resumePositionMs = resumeMs,
            )
            if (spec != null) {
                localState.update { it.copy(isLaunchingProviderPlayback = false) }
                onPlaySession(spec.sessionId)
            } else {
                localState.update {
                    it.copy(
                        isLaunchingProviderPlayback = false,
                        playbackErrorMessage = "No playable provider stream found for this selection.",
                    )
                }
            }
        }
    }

    private fun openStreamsForTarget(
        targetId: String,
        metaType: String,
        details: StremioMetaDetails,
    ) {
        streamsJob?.cancel()
        localState.update {
            it.copy(
                isStreamSheetOpen = true,
                isLoadingStreams = true,
                streamGroups = emptyList(),
                streamStatuses = emptyList(),
                addonSubtitles = emptyList(),
            )
        }
        streamsJob = viewModelScope.launch {
            val result = vodRepository.loadStreamsAndSubtitles(
                type = metaType,
                targetId = targetId,
                details = details,
            )
            localState.update {
                it.copy(
                    isLoadingStreams = false,
                    streamGroups = result.groups,
                    streamStatuses = result.statuses,
                    addonSubtitles = result.addonSubtitles,
                )
            }
        }
    }

    private data class LocalDetailsState(
        val isLoadingDetails: Boolean = true,
        val isLaunchingProviderPlayback: Boolean = false,
        val playbackErrorMessage: String? = null,
        val details: StremioMetaDetails? = null,
        val selectedSeason: Int? = null,
        val selectedEpisodeId: String? = null,
        val isStreamSheetOpen: Boolean = false,
        val isLoadingStreams: Boolean = false,
        val streamGroups: List<AddonStreamsGroup> = emptyList(),
        val streamStatuses: List<AddonStatusItem> = emptyList(),
        val addonSubtitles: List<StremioSubtitleTrack> = emptyList(),
    )

    companion object {
        fun provideFactory(
            type: String,
            metaId: String,
            vodRepository: VodRepository,
            streamingServerRepository: StreamingServerRepository? = null,
            torrentSessionStore: TorrentLaunchSessionStore? = null,
            playbackSettingsRepository: PlaybackSettingsRepository? = null,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    VodDetailsViewModel(
                        type = type,
                        metaId = metaId,
                        vodRepository = vodRepository,
                        streamingServerRepository = streamingServerRepository,
                        torrentSessionStore = torrentSessionStore,
                        playbackSettingsRepository = playbackSettingsRepository,
                    )
                }
            }
        }
    }
}
