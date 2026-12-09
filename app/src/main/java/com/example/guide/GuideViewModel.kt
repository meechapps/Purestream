package com.example.guide

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import com.example.core.database.ChannelEntity
import com.example.core.database.ChannelGroupSummary
import com.example.core.database.GuideChannelEntity
import com.example.core.database.PlaylistType
import com.example.guide.data.DisplayProgramme
import com.example.guide.data.GuideRepository
import com.example.guide.data.GuideSyncStatus
import com.example.guide.data.GuideWorkScheduler
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.live.data.ChannelRepository
import com.example.live.data.FAVORITES_GROUP_KEY
import com.example.settings.data.GuideSettingsRepository
import com.example.settings.data.PlaybackSettings
import com.example.settings.data.PlaybackSettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

private const val GUIDE_CHANNELS_PAGE_SIZE = 50
private const val GUIDE_INITIAL_MAX_PAGES = 4
private const val HOUR_MS = 3_600_000L
private const val HALF_HOUR_MS = 1_800_000L
private const val TIMELINE_DURATION_HOURS = 12L
private const val PREVIEW_DEBOUNCE_MS = 400L

enum class GuideSelectionTarget {
    CHANNEL_CELL,
    PROGRAMME_CELL,
    EMPTY_CELL,
}

data class GuideUiState(
    val searchQuery: String = "",
    val matchedOnly: Boolean = false,
    val selectedGroupKey: String = ALL_CHANNELS_GROUP_KEY,
    val availableGroups: List<ChannelGroupSummary> = emptyList(),
    val channels: List<ChannelEntity> = emptyList(),
    val totalChannelCount: Int = 0,
    val favoriteCount: Int = 0,
    val recentCount: Int = 0,
    val initialFocusChannelId: Long? = null,
    val matchingCount: Int = 0,
    val isLoadingChannels: Boolean = false,
    val hasMoreChannels: Boolean = false,
    val timelineStartMs: Long = 0L,
    val timelineDurationHours: Long = TIMELINE_DURATION_HOURS,
    val programmesByChannelId: Map<Long, List<DisplayProgramme>> = emptyMap(),
    val currentTimeMs: Long = System.currentTimeMillis(),
    val jumpToNowTrigger: Long = 0L,
    val focusedChannelId: Long? = null,
    val focusedProgramme: DisplayProgramme? = null,
    val focusedSelectionTarget: GuideSelectionTarget = GuideSelectionTarget.PROGRAMME_CELL,
    val selectedProgrammeChannel: ChannelEntity? = null,
    val selectedProgramme: DisplayProgramme? = null,
    val matchTargetChannel: ChannelEntity? = null,
    val matchCandidates: List<GuideChannelEntity> = emptyList(),
    val syncStatus: GuideSyncStatus = GuideSyncStatus(),
    val timeShiftHours: Int = 0,
    val rowSize: com.example.settings.data.GuideRowSize = com.example.settings.data.GuideRowSize.COMPACT,
    val previewChannelId: Long? = null,
    val isPreviewBuffering: Boolean = false,
    val isPreviewPlaying: Boolean = false,
    val previewError: String? = null,
)

@OptIn(UnstableApi::class)
class GuideViewModel(
    private val appContext: Context,
    private val channelRepository: ChannelRepository,
    private val guideRepository: GuideRepository,
    private val guideSettingsRepository: GuideSettingsRepository,
    private val okHttpClient: OkHttpClient? = null,
    private val playbackSettingsRepository: PlaybackSettingsRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        GuideUiState(
            timelineStartMs = calculateInitialTimelineStart(System.currentTimeMillis()),
        ),
    )
    val uiState: StateFlow<GuideUiState> = _uiState.asStateFlow()

    private val _previewPlayer = MutableStateFlow<ExoPlayer?>(null)
    val previewPlayer: StateFlow<ExoPlayer?> = _previewPlayer.asStateFlow()

    private var channelLoadJob: Job? = null
    private var programmeLoadJob: Job? = null
    private var matchSearchJob: Job? = null
    private var previewJob: Job? = null

    private var activePreviewPlaylistType: String = PlaylistType.M3U.name
    private var activePreviewStreamUrl: String = ""
    private var hasTriedPreviewTsFallback: Boolean = false

    init {
        // Observe sync status
        viewModelScope.launch {
            guideRepository.syncStatus.collect { status ->
                _uiState.update { it.copy(syncStatus = status) }
            }
        }

        // Observe groups for the Guide Options group picker and reset stale custom group selection
        viewModelScope.launch {
            channelRepository.groups.collect { groups ->
                val currentGroup = _uiState.value.selectedGroupKey
                val resetToAll = currentGroup != ALL_CHANNELS_GROUP_KEY &&
                    currentGroup != FAVORITES_GROUP_KEY &&
                    groups.none { it.groupTitle == currentGroup }
                _uiState.update {
                    it.copy(
                        availableGroups = groups,
                        selectedGroupKey = if (resetToAll) ALL_CHANNELS_GROUP_KEY else it.selectedGroupKey,
                    )
                }
                if (resetToAll) {
                    reloadChannels(resetScroll = true)
                }
            }
        }

        viewModelScope.launch {
            combine(
                channelRepository.favoriteCount,
                channelRepository.recentCount,
            ) { fav, rec -> fav to rec }.collect { (fav, rec) ->
                _uiState.update { it.copy(favoriteCount = fav, recentCount = rec) }
            }
        }

        // Reload Guide channels whenever playlist channels are imported, hidden/unhidden, or matched
        viewModelScope.launch {
            combine(
                channelRepository.totalChannelCount,
                channelRepository.matchedChannelCount,
                channelRepository.groups,
            ) { total, matched, groups ->
                Triple(total, matched, groups)
            }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    reloadChannels(resetScroll = _uiState.value.channels.isEmpty())
                }
        }

        // Observe guide settings and refresh programmes when shift changes
        viewModelScope.launch {
            guideSettingsRepository.settings.collect { settings ->
                _uiState.update { it.copy(timeShiftHours = settings.timeShiftHours, rowSize = settings.rowSize) }
                reloadProgrammesForCurrentChannels()
            }
        }

        // Observe when new programmes are imported to reload programmes
        viewModelScope.launch {
            guideRepository.totalProgrammeCount.collect {
                reloadProgrammesForCurrentChannels()
            }
        }

        // 30s ticker to update currentTimeMs
        viewModelScope.launch {
            while (isActive) {
                delay(30_000L)
                _uiState.update { it.copy(currentTimeMs = System.currentTimeMillis()) }
            }
        }

        reloadChannels(resetScroll = true)
    }

    fun onSearchQueryChange(query: String) {
        if (_uiState.value.searchQuery == query) return
        _uiState.update { it.copy(searchQuery = query) }
        reloadChannels(resetScroll = true)
    }

    fun onToggleMatchedOnly() {
        _uiState.update { it.copy(matchedOnly = !it.matchedOnly) }
        reloadChannels(resetScroll = true)
    }

    fun turnOffMatchedOnly() {
        if (!_uiState.value.matchedOnly) return
        _uiState.update { it.copy(matchedOnly = false) }
        reloadChannels(resetScroll = true)
    }

    fun resetFiltersToAll() {
        val state = _uiState.value
        if (!state.matchedOnly &&
            state.selectedGroupKey == ALL_CHANNELS_GROUP_KEY &&
            state.searchQuery.isEmpty()
        ) {
            return
        }
        _uiState.update {
            it.copy(
                matchedOnly = false,
                selectedGroupKey = ALL_CHANNELS_GROUP_KEY,
                searchQuery = "",
            )
        }
        reloadChannels(resetScroll = true)
    }

    fun selectGroup(groupKey: String) {
        if (_uiState.value.selectedGroupKey == groupKey) return
        _uiState.update { it.copy(selectedGroupKey = groupKey) }
        reloadChannels(resetScroll = true)
    }

    fun toggleFavorite(channelId: Long) {
        viewModelScope.launch {
            val nowFavorite = channelRepository.toggleFavorite(channelId)
            val currentGroup = _uiState.value.selectedGroupKey
            if (currentGroup == FAVORITES_GROUP_KEY && !nowFavorite) {
                if (_uiState.value.previewChannelId == channelId) {
                    releasePreviewPlayer()
                }
                reloadChannels(resetScroll = false)
            } else {
                _uiState.update { state ->
                    state.copy(
                        channels = state.channels.map { ch ->
                            if (ch.id == channelId) ch.copy(isFavorite = nowFavorite) else ch
                        },
                        selectedProgrammeChannel = state.selectedProgrammeChannel?.let { ch ->
                            if (ch.id == channelId) ch.copy(isFavorite = nowFavorite) else ch
                        },
                    )
                }
            }
        }
    }

    fun onCellFocused(
        channelId: Long,
        programme: DisplayProgramme?,
        target: GuideSelectionTarget,
    ) {
        _uiState.update { state ->
            if (state.focusedChannelId == channelId &&
                state.focusedProgramme == programme &&
                state.focusedSelectionTarget == target
            ) {
                state
            } else {
                state.copy(
                    focusedChannelId = channelId,
                    focusedProgramme = programme,
                    focusedSelectionTarget = target,
                )
            }
        }
    }

    fun onChannelActivated(
        channel: ChannelEntity,
        onOpenFullScreen: (Long) -> Unit,
        selectionTarget: GuideSelectionTarget = GuideSelectionTarget.CHANNEL_CELL,
    ) {
        val state = _uiState.value
        if (state.previewChannelId == channel.id) {
            releasePreviewPlayer()
            onOpenFullScreen(channel.id)
        } else {
            val nowMs = maxOf(state.currentTimeMs, System.currentTimeMillis())
            val channelProgrammes = state.programmesByChannelId[channel.id].orEmpty()
            val airingNow = channelProgrammes.firstOrNull {
                nowMs in it.startTimeMs until it.endTimeMs
            }
            val resolvedTarget = when (selectionTarget) {
                GuideSelectionTarget.CHANNEL_CELL -> GuideSelectionTarget.CHANNEL_CELL
                GuideSelectionTarget.PROGRAMME_CELL -> if (airingNow != null) {
                    GuideSelectionTarget.PROGRAMME_CELL
                } else {
                    GuideSelectionTarget.CHANNEL_CELL
                }
                GuideSelectionTarget.EMPTY_CELL -> GuideSelectionTarget.EMPTY_CELL
            }
            _uiState.update { current ->
                current.copy(
                    focusedChannelId = channel.id,
                    focusedProgramme = airingNow,
                    focusedSelectionTarget = resolvedTarget,
                )
            }
            startPreviewWithDebounce(channel.id)
        }
    }

    fun startPreviewWithDebounce(channelId: Long) {
        previewJob?.cancel()
        _previewPlayer.value?.let { player ->
            player.stop()
            player.clearMediaItems()
        }
        hasTriedPreviewTsFallback = false
        activePreviewStreamUrl = ""
        _uiState.update {
            it.copy(
                previewChannelId = channelId,
                isPreviewBuffering = true,
                isPreviewPlaying = false,
                previewError = null,
            )
        }

        previewJob = viewModelScope.launch {
            delay(PREVIEW_DEBOUNCE_MS)
            val playbackInfo = channelRepository.getPlaybackInfo(channelId)
            if (playbackInfo == null || playbackInfo.channel.streamUrl.isBlank()) {
                _uiState.update {
                    it.copy(
                        isPreviewBuffering = false,
                        isPreviewPlaying = false,
                        previewError = "Channel unavailable",
                    )
                }
                return@launch
            }

            activePreviewPlaylistType = playbackInfo.playlistType
            activePreviewStreamUrl = playbackInfo.channel.streamUrl
            val player = getOrCreatePreviewPlayer()
            startPreviewStream(
                player = player,
                url = playbackInfo.channel.streamUrl,
                forceTsMime = false,
            )
        }
    }

    fun releasePreviewPlayer() {
        previewJob?.cancel()
        previewJob = null
        hasTriedPreviewTsFallback = false
        activePreviewStreamUrl = ""
        _previewPlayer.value?.release()
        _previewPlayer.value = null
        _uiState.update {
            it.copy(
                previewChannelId = null,
                isPreviewBuffering = false,
                isPreviewPlaying = false,
                previewError = null,
            )
        }
    }

    fun onHostStopped() {
        releasePreviewPlayer()
    }

    fun loadMoreChannels() {
        val state = _uiState.value
        if (state.isLoadingChannels || !state.hasMoreChannels) return
        val offset = state.channels.size
        _uiState.update { it.copy(isLoadingChannels = true) }

        channelLoadJob?.cancel()
        channelLoadJob = viewModelScope.launch {
            val nextPage = guideRepository.getGuideOrderedChannelsPage(
                query = state.searchQuery,
                matchedOnly = state.matchedOnly,
                limit = GUIDE_CHANNELS_PAGE_SIZE,
                offset = offset,
                groupKey = state.selectedGroupKey,
            )
            val updatedChannels = state.channels + nextPage
            _uiState.update { current ->
                current.copy(
                    channels = updatedChannels,
                    isLoadingChannels = false,
                    hasMoreChannels = nextPage.size == GUIDE_CHANNELS_PAGE_SIZE,
                )
            }
            loadProgrammesForChannels(updatedChannels)
        }
    }

    fun jumpToNow() {
        val nowMs = System.currentTimeMillis()
        val newStart = calculateInitialTimelineStart(nowMs)
        _uiState.update {
            it.copy(
                timelineStartMs = newStart,
                currentTimeMs = nowMs,
                jumpToNowTrigger = it.jumpToNowTrigger + 1,
            )
        }
        reloadProgrammesForCurrentChannels()
    }

    fun shiftTimeline(deltaHours: Long) {
        val currentStart = _uiState.value.timelineStartMs
        val nowMs = System.currentTimeMillis()
        val minAllowed = nowMs - 12L * HOUR_MS
        val maxAllowed = nowMs + 6L * 24L * HOUR_MS
        val target = (currentStart + deltaHours * HOUR_MS).coerceIn(minAllowed, maxAllowed)

        _uiState.update { it.copy(timelineStartMs = target) }
        reloadProgrammesForCurrentChannels()
    }

    fun refreshGuide() {
        GuideWorkScheduler.enqueueImmediateSync(appContext)
    }

    fun clearSyncError() {
        guideRepository.clearSyncError()
    }

    fun selectProgramme(channel: ChannelEntity, programme: DisplayProgramme) {
        _uiState.update {
            it.copy(
                selectedProgrammeChannel = channel,
                selectedProgramme = programme,
            )
        }
    }

    fun dismissProgrammeDetails() {
        _uiState.update {
            it.copy(
                selectedProgrammeChannel = null,
                selectedProgramme = null,
            )
        }
    }

    fun openMatchPicker(channel: ChannelEntity) {
        _uiState.update {
            it.copy(
                matchTargetChannel = channel,
                matchCandidates = emptyList(),
            )
        }
        searchGuideChannels("")
    }

    fun dismissMatchPicker() {
        matchSearchJob?.cancel()
        _uiState.update {
            it.copy(
                matchTargetChannel = null,
                matchCandidates = emptyList(),
            )
        }
    }

    fun searchGuideChannels(query: String) {
        val target = _uiState.value.matchTargetChannel ?: return
        matchSearchJob?.cancel()
        matchSearchJob = viewModelScope.launch {
            val candidates = guideRepository.searchGuideChannelsForPicker(
                preferredPlaylistId = target.playlistId,
                query = query,
                limit = 60,
            )
            _uiState.update { it.copy(matchCandidates = candidates) }
        }
    }

    fun selectManualGuideMatch(guideChannel: GuideChannelEntity) {
        val target = _uiState.value.matchTargetChannel ?: return
        viewModelScope.launch {
            guideRepository.setManualChannelMatch(
                channelId = target.id,
                guideChannel = guideChannel,
            )
            dismissMatchPicker()
            reloadChannels(resetScroll = false)
        }
    }

    fun resetMatchToAuto() {
        val target = _uiState.value.matchTargetChannel ?: return
        viewModelScope.launch {
            guideRepository.setManualChannelMatch(
                channelId = target.id,
                guideChannel = null,
            )
            dismissMatchPicker()
            reloadChannels(resetScroll = false)
        }
    }

    private fun reloadChannels(resetScroll: Boolean) {
        channelLoadJob?.cancel()
        val query = _uiState.value.searchQuery
        val matchedOnly = _uiState.value.matchedOnly
        val groupKey = _uiState.value.selectedGroupKey

        _uiState.update {
            it.copy(
                isLoadingChannels = true,
                channels = if (resetScroll) emptyList() else it.channels,
            )
        }

        channelLoadJob = viewModelScope.launch {
            val allVisibleCount = guideRepository.countGuideOrderedChannels(
                query = "",
                matchedOnly = false,
                groupKey = ALL_CHANNELS_GROUP_KEY,
            )
            val total = guideRepository.countGuideOrderedChannels(
                query = query,
                matchedOnly = matchedOnly,
                groupKey = groupKey,
            )
            val lastWatched = channelRepository.getLastWatchedChannel()
            val accumulated = mutableListOf<ChannelEntity>()
            var hasMore = false

            for (pageIndex in 0 until GUIDE_INITIAL_MAX_PAGES) {
                val page = guideRepository.getGuideOrderedChannelsPage(
                    query = query,
                    matchedOnly = matchedOnly,
                    limit = GUIDE_CHANNELS_PAGE_SIZE,
                    offset = pageIndex * GUIDE_CHANNELS_PAGE_SIZE,
                    groupKey = groupKey,
                )
                accumulated.addAll(page)
                hasMore = page.size == GUIDE_CHANNELS_PAGE_SIZE
                val foundLastWatched = lastWatched != null && accumulated.any { it.id == lastWatched.id }
                if (lastWatched == null || foundLastWatched || !hasMore) {
                    break
                }
            }

            val initialFocusId = lastWatched?.id
                ?.takeIf { id -> accumulated.any { it.id == id } }
                ?: accumulated.firstOrNull()?.id

            _uiState.update { state ->
                val keepFocus = state.focusedChannelId != null &&
                    accumulated.any { it.id == state.focusedChannelId }
                state.copy(
                    channels = accumulated,
                    totalChannelCount = allVisibleCount,
                    initialFocusChannelId = initialFocusId,
                    matchingCount = total,
                    isLoadingChannels = false,
                    hasMoreChannels = hasMore,
                    focusedChannelId = if (keepFocus) state.focusedChannelId else null,
                    focusedProgramme = if (keepFocus) state.focusedProgramme else null,
                )
            }
            loadProgrammesForChannels(accumulated)
        }
    }

    private fun reloadProgrammesForCurrentChannels() {
        loadProgrammesForChannels(_uiState.value.channels)
    }

    private fun loadProgrammesForChannels(channels: List<ChannelEntity>) {
        if (channels.isEmpty()) {
            _uiState.update { it.copy(programmesByChannelId = emptyMap()) }
            return
        }

        programmeLoadJob?.cancel()
        val startMs = _uiState.value.timelineStartMs
        val endMs = startMs + _uiState.value.timelineDurationHours * HOUR_MS
        val timeShift = _uiState.value.timeShiftHours

        programmeLoadJob = viewModelScope.launch {
            val programmeMap = guideRepository.getProgrammesForChannelsInWindow(
                channels = channels,
                windowStartMs = startMs,
                windowEndMs = endMs,
                timeShiftHours = timeShift,
            )
            _uiState.update { it.copy(programmesByChannelId = programmeMap) }
        }
    }

    private suspend fun getOrCreatePreviewPlayer(): ExoPlayer {
        _previewPlayer.value?.let { return it }

        val settings = playbackSettingsRepository?.getSettings() ?: PlaybackSettings()
        val userAgent = settings.customUserAgent.ifBlank {
            Util.getUserAgent(appContext, "PureStream")
        }
        val client = okHttpClient ?: OkHttpClient()
        val dataSourceFactory = OkHttpDataSource.Factory(client)
            .setUserAgent(userAgent)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                settings.bufferSize.minBufferMs,
                settings.bufferSize.maxBufferMs,
                settings.bufferSize.bufferForPlaybackMs,
                settings.bufferSize.bufferForPlaybackAfterRebufferMs,
            )
            .build()
        val extractorsFactory = DefaultExtractorsFactory()
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        val player = ExoPlayer.Builder(appContext)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()

        player.playWhenReady = true
        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _uiState.update { it.copy(isPreviewPlaying = isPlaying) }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_BUFFERING -> {
                            _uiState.update { it.copy(isPreviewBuffering = true) }
                        }
                        Player.STATE_READY -> {
                            _uiState.update {
                                it.copy(
                                    isPreviewBuffering = false,
                                    previewError = null,
                                )
                            }
                        }
                        else -> Unit
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    val isXtream = activePreviewPlaylistType == PlaylistType.XTREAM.name
                    val tsCandidate = buildXtreamTsFallbackUrl(activePreviewStreamUrl)
                    if (isXtream && !hasTriedPreviewTsFallback && tsCandidate != null) {
                        hasTriedPreviewTsFallback = true
                        startPreviewStream(
                            player = player,
                            url = tsCandidate,
                            forceTsMime = true,
                        )
                        return
                    }
                    _uiState.update {
                        it.copy(
                            isPreviewBuffering = false,
                            isPreviewPlaying = false,
                            previewError = "Preview unavailable",
                        )
                    }
                }
            },
        )
        _previewPlayer.value = player
        return player
    }

    private fun startPreviewStream(
        player: ExoPlayer,
        url: String,
        forceTsMime: Boolean,
    ) {
        val cleanPath = url.substringBefore('?')
        val builder = MediaItem.Builder().setUri(Uri.parse(url))
        when {
            forceTsMime || cleanPath.endsWith(".ts", ignoreCase = true) -> {
                builder.setMimeType(MimeTypes.VIDEO_MP2T)
            }
            cleanPath.endsWith(".m3u8", ignoreCase = true) -> {
                builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }
        }
        _uiState.update {
            it.copy(
                isPreviewBuffering = true,
                previewError = null,
            )
        }
        player.setMediaItem(builder.build())
        player.prepare()
        player.play()
    }

    private fun buildXtreamTsFallbackUrl(url: String): String? {
        val queryPart = if ('?' in url) "?" + url.substringAfter('?') else ""
        val pathPart = url.substringBefore('?')
        if (!pathPart.endsWith(".m3u8", ignoreCase = true)) return null
        return pathPart.dropLast(5) + ".ts" + queryPart
    }

    override fun onCleared() {
        releasePreviewPlayer()
        super.onCleared()
    }

    companion object {
        fun calculateInitialTimelineStart(nowMs: Long): Long {
            // Anchor to current half hour minus 30 minutes so recent past of current show is visible
            val halfHourChunk = nowMs / HALF_HOUR_MS * HALF_HOUR_MS
            return halfHourChunk - HALF_HOUR_MS
        }

        fun provideFactory(
            appContext: Context,
            channelRepository: ChannelRepository,
            guideRepository: GuideRepository,
            guideSettingsRepository: GuideSettingsRepository,
            okHttpClient: OkHttpClient? = null,
            playbackSettingsRepository: PlaybackSettingsRepository? = null,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    GuideViewModel(
                        appContext = appContext.applicationContext,
                        channelRepository = channelRepository,
                        guideRepository = guideRepository,
                        guideSettingsRepository = guideSettingsRepository,
                        okHttpClient = okHttpClient,
                        playbackSettingsRepository = playbackSettingsRepository,
                    )
                }
            }
        }
    }
}
