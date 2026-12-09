package com.example.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.AspectRatioFrameLayout
import com.example.core.database.ChannelEntity
import com.example.core.database.ChannelGroupSummary
import com.example.core.database.PlaylistType
import com.example.guide.data.ChannelNowNext
import com.example.guide.data.GuideRepository
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.live.data.ChannelRepository
import com.example.settings.data.GuideRowSize
import com.example.settings.data.GuideSettingsRepository
import com.example.settings.data.PlaybackSettings
import com.example.settings.data.PlaybackSettingsRepository
import com.example.streaming.StreamingServerRepository
import com.example.vod.data.VodPlaybackLaunchSpec
import com.example.vod.data.VodPlaybackSessionStore
import com.example.vod.data.VodRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.jvm.Volatile

private const val OVERLAY_AUTO_HIDE_MS = 4500L
private const val PANEL_AUTO_CLOSE_MS = 10_000L
private const val GROUP_SWITCH_DEBOUNCE_MS = 250L
private const val NOW_NEXT_VISIBLE_CACHE_TTL_MS = 60_000L
private const val MAX_NETWORK_RETRIES = 3
private const val CHANNEL_LIST_PAGE_SIZE = 100
private const val MAX_INITIAL_TARGET_PAGES = 40

enum class VideoAspectMode(val resizeMode: Int) {
    FIT(AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL(AspectRatioFrameLayout.RESIZE_MODE_FILL),
    ZOOM(AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
}

enum class PlayerDialogType {
    NONE,
    CHANNEL_LIST,
    AUDIO_TRACKS,
    SUBTITLE_TRACKS,
    ASPECT_RATIO,
}

data class TrackOption(
    val id: String,
    val label: String,
    val mediaTrackGroup: TrackGroup,
    val trackIndex: Int,
    val isSelected: Boolean,
    val isSupported: Boolean,
)

data class PlayerUiState(
    val isVod: Boolean = false,
    val vodTitle: String = "",
    val vodSubtitle: String = "",
    val isPlaying: Boolean = true,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val channel: ChannelEntity? = null,
    val groupKey: String = "",
    val isBuffering: Boolean = true,
    val statusNotice: String? = null,
    val errorMessage: String? = null,
    val isOverlayVisible: Boolean = true,
    val activeDialog: PlayerDialogType = PlayerDialogType.NONE,
    val aspectMode: VideoAspectMode = VideoAspectMode.FIT,
    val audioTracks: List<TrackOption> = emptyList(),
    val subtitleTracks: List<TrackOption> = emptyList(),
    val subtitlesDisabled: Boolean = true,
    val groupChannels: List<ChannelEntity> = emptyList(),
    val channelListNowNext: Map<Long, ChannelNowNext> = emptyMap(),
    val isLoadingChannelList: Boolean = false,
    val hasMoreGroupChannels: Boolean = false,
    val nowNext: ChannelNowNext? = null,
    val channelNumberInput: String = "",
    val currentTimeMs: Long = System.currentTimeMillis(),
    val rowSize: GuideRowSize = GuideRowSize.COMPACT,
    val availableGroups: List<ChannelGroupSummary> = emptyList(),
    val totalChannelCount: Int = 0,
    val favoriteCount: Int = 0,
    val recentCount: Int = 0,
    val browsedGroupKey: String = "",
    val highlightedGroupKey: String = "",
)

@OptIn(UnstableApi::class)
class PlayerViewModel(
    initialChannelId: Long?,
    initialGroupKey: String,
    initialVodSessionId: String?,
    appContext: Context,
    okHttpClient: OkHttpClient,
    private val channelRepository: ChannelRepository,
    private val playbackSettingsRepository: PlaybackSettingsRepository,
    private val guideRepository: GuideRepository,
    private val guideSettingsRepository: GuideSettingsRepository,
    private val vodPlaybackSessionStore: VodPlaybackSessionStore? = null,
    private val vodRepository: VodRepository? = null,
    private val streamingServerRepository: StreamingServerRepository? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            isVod = !initialVodSessionId.isNullOrBlank(),
            groupKey = initialGroupKey.ifBlank { ALL_CHANNELS_GROUP_KEY },
            browsedGroupKey = initialGroupKey.ifBlank { ALL_CHANNELS_GROUP_KEY },
            highlightedGroupKey = initialGroupKey.ifBlank { ALL_CHANNELS_GROUP_KEY },
        ),
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    val player: ExoPlayer

    @Volatile
    private var activeVodHeaders: Map<String, String> = emptyMap()

    private var currentChannelId: Long = initialChannelId ?: -1L
    private var currentVodSpec: VodPlaybackLaunchSpec? = null
    private var lastRemovedTorrentSessionKey: String? = null
    private var hasAppliedInitialVodSeek: Boolean = false
    private var currentPlaylistType: String = PlaylistType.M3U.name
    private var currentStreamUrl: String = ""
    private var hasTriedTsFallback: Boolean = false
    private var autoRetryCount: Int = 0
    private var autoHideJob: Job? = null
    private var panelAutoCloseJob: Job? = null
    private var groupDebounceJob: Job? = null
    private var visibleNowNextJob: Job? = null
    private var retryJob: Job? = null
    private var channelObserverJob: Job? = null
    private var channelListJob: Job? = null
    private var vodProgressJob: Job? = null
    private var digitJumpJob: Job? = null
    private val nowNextFetchedAtMs = HashMap<Long, Long>()

    init {
        val settings: PlaybackSettings = kotlinx.coroutines.runBlocking {
            playbackSettingsRepository.getSettings()
        }
        val userAgent = settings.customUserAgent.ifBlank {
            Util.getUserAgent(appContext, "PureStream")
        }

        val headerAwareClient = okHttpClient.newBuilder()
            .addInterceptor { chain ->
                val headers = activeVodHeaders
                if (headers.isEmpty()) {
                    chain.proceed(chain.request())
                } else {
                    val reqBuilder = chain.request().newBuilder()
                    for ((k, v) in headers) {
                        reqBuilder.header(k, v)
                    }
                    chain.proceed(reqBuilder.build())
                }
            }
            .build()

        val dataSourceFactory = OkHttpDataSource.Factory(headerAwareClient)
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

        player = ExoPlayer.Builder(appContext)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()

        player.playWhenReady = true
        player.addListener(
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _uiState.update { it.copy(isPlaying = isPlaying) }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_BUFFERING -> {
                            _uiState.update { it.copy(isBuffering = true) }
                        }
                        Player.STATE_READY -> {
                            autoRetryCount = 0
                            val vodSpec = currentVodSpec
                            if (vodSpec != null && !hasAppliedInitialVodSeek && vodSpec.resumePositionMs > 2_000L) {
                                hasAppliedInitialVodSeek = true
                                player.seekTo(vodSpec.resumePositionMs)
                            }
                            _uiState.update {
                                it.copy(
                                    isBuffering = false,
                                    statusNotice = null,
                                    errorMessage = null,
                                    durationMs = player.duration.coerceAtLeast(0L),
                                    positionMs = player.currentPosition.coerceAtLeast(0L),
                                )
                            }
                        }
                        Player.STATE_ENDED -> {
                            if (_uiState.value.isVod) {
                                _uiState.update {
                                    it.copy(
                                        isBuffering = false,
                                        isPlaying = false,
                                        isOverlayVisible = true,
                                    )
                                }
                                persistCurrentVodProgress()
                            } else {
                                scheduleNetworkRecovery("Stream ended unexpectedly. Reconnecting…")
                            }
                        }
                        Player.STATE_IDLE -> Unit
                    }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    updateTrackOptions(tracks)
                }

                override fun onPlayerError(error: PlaybackException) {
                    handlePlaybackError(error)
                }
            },
        )

        if (!initialVodSessionId.isNullOrBlank()) {
            loadVodSession(initialVodSessionId)
        } else if (initialChannelId != null) {
            loadChannel(initialChannelId)
        }

        viewModelScope.launch {
            _uiState
                .map { it.channel }
                .distinctUntilChanged()
                .collectLatest { channel ->
                    while (isActive) {
                        if (channel != null && !_uiState.value.isVod) {
                            val nowMs = System.currentTimeMillis()
                            val shift = guideSettingsRepository.getSettings().timeShiftHours
                            val nowNext = guideRepository.getNowNextForChannel(
                                channel = channel,
                                nowMs = nowMs,
                                timeShiftHours = shift,
                            )
                            _uiState.update { it.copy(nowNext = nowNext, currentTimeMs = nowMs) }
                        }
                        delay(30_000L)
                    }
                }
        }

        viewModelScope.launch {
            combine(
                channelRepository.groups,
                channelRepository.totalChannelCount,
                channelRepository.favoriteCount,
                channelRepository.recentCount,
                guideSettingsRepository.settings.map { it.rowSize }.distinctUntilChanged(),
            ) { groups, totalCount, favCount, recentCount, rowSize ->
                GroupMetaSnapshot(
                    groups = groups,
                    totalChannelCount = totalCount,
                    favoriteCount = favCount,
                    recentCount = recentCount,
                    rowSize = rowSize,
                )
            }.collect { snap ->
                _uiState.update {
                    it.copy(
                        availableGroups = snap.groups,
                        totalChannelCount = snap.totalChannelCount,
                        favoriteCount = snap.favoriteCount,
                        recentCount = snap.recentCount,
                        rowSize = snap.rowSize,
                    )
                }
            }
        }
    }

    private data class GroupMetaSnapshot(
        val groups: List<ChannelGroupSummary>,
        val totalChannelCount: Int,
        val favoriteCount: Int,
        val recentCount: Int,
        val rowSize: GuideRowSize,
    )

    fun loadVodSession(sessionId: String) {
        retryJob?.cancel()
        channelObserverJob?.cancel()
        digitJumpJob?.cancel()
        removeActiveTorrentIfNeeded()
        val spec = vodPlaybackSessionStore?.getSession(sessionId)
        if (spec == null) {
            _uiState.update {
                it.copy(
                    isVod = true,
                    isBuffering = false,
                    errorMessage = "Playback session expired. Go back and select a stream again.",
                )
            }
            return
        }

        currentVodSpec = spec
        hasAppliedInitialVodSeek = false
        currentStreamUrl = spec.streamUrl
        activeVodHeaders = spec.requestHeaders
        _uiState.update {
            it.copy(
                isVod = true,
                vodTitle = spec.title,
                vodSubtitle = spec.subtitle,
                channel = null,
                nowNext = null,
                positionMs = spec.resumePositionMs,
                isBuffering = true,
                errorMessage = null,
            )
        }
        startVodStream(spec)
        startVodProgressTicker()
        showOverlayTemporarily()
    }

    fun loadChannel(channelId: Long) {
        retryJob?.cancel()
        vodProgressJob?.cancel()
        digitJumpJob?.cancel()
        removeActiveTorrentIfNeeded()
        currentVodSpec = null
        activeVodHeaders = emptyMap()
        currentChannelId = channelId
        hasTriedTsFallback = false
        autoRetryCount = 0

        channelObserverJob?.cancel()
        channelObserverJob = viewModelScope.launch {
            channelRepository.observePlaybackInfo(channelId).collect { info ->
                if (info != null) {
                    val isNewStream = currentStreamUrl != info.channel.streamUrl ||
                        _uiState.value.channel?.id != info.channel.id
                    currentPlaylistType = info.playlistType
                    currentStreamUrl = info.channel.streamUrl
                    _uiState.update {
                        it.copy(
                            isVod = false,
                            vodTitle = "",
                            vodSubtitle = "",
                            channel = info.channel,
                        )
                    }

                    if (isNewStream) {
                        channelRepository.recordWatched(channelId)
                        startLiveStream(url = info.channel.streamUrl, forceTsMime = false)
                        showOverlayTemporarily()
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            isBuffering = false,
                            errorMessage = "Channel not found.",
                        )
                    }
                }
            }
        }
    }

    fun retryCurrentStream() {
        retryJob?.cancel()
        hasTriedTsFallback = false
        autoRetryCount = 0
        val vodSpec = currentVodSpec
        if (vodSpec != null) {
            startVodStream(vodSpec)
            return
        }
        val url = currentStreamUrl
        if (url.isNotBlank()) {
            startLiveStream(url = url, forceTsMime = false)
        } else if (currentChannelId > 0L) {
            loadChannel(currentChannelId)
        }
    }

    fun play() {
        player.play()
        showOverlayTemporarily()
    }

    fun pause() {
        player.pause()
        showOverlayTemporarily()
    }

    fun togglePlayPause() {
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
        showOverlayTemporarily()
    }

    fun seekTo(positionMs: Long) {
        if (!_uiState.value.isVod) return
        val maxDur = player.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val clamped = positionMs.coerceIn(0L, maxDur)
        player.seekTo(clamped)
        _uiState.update { it.copy(positionMs = clamped) }
        showOverlayTemporarily()
    }

    fun seekRelative(deltaMs: Long) {
        if (!_uiState.value.isVod) return
        val target = player.currentPosition.coerceAtLeast(0L) + deltaMs
        seekTo(target)
    }

    fun onDigitPressed(digit: Char) {
        if (_uiState.value.isVod || !digit.isDigit()) return
        val updated = (_uiState.value.channelNumberInput + digit).takeLast(4)
        _uiState.update { it.copy(channelNumberInput = updated) }
        digitJumpJob?.cancel()
        digitJumpJob = viewModelScope.launch {
            delay(1500L)
            confirmChannelNumberJump()
        }
    }

    fun confirmChannelNumberJump() {
        digitJumpJob?.cancel()
        val raw = _uiState.value.channelNumberInput
        _uiState.update { it.copy(channelNumberInput = "") }
        val num = raw.toIntOrNull() ?: return
        if (_uiState.value.isVod || num <= 0) return
        val groupKey = _uiState.value.groupKey
        viewModelScope.launch {
            val targetId = channelRepository.getChannelIdAtNumber(
                groupKey = groupKey,
                oneBasedNumber = num,
            )
            if (targetId != null && targetId != currentChannelId) {
                loadChannel(targetId)
            } else {
                showOverlayTemporarily()
            }
        }
    }

    fun zapChannel(next: Boolean) {
        if (_uiState.value.isVod) return
        val groupKey = _uiState.value.groupKey
        viewModelScope.launch {
            val targetId = channelRepository.getAdjacentChannelId(
                groupKey = groupKey,
                currentChannelId = currentChannelId,
                next = next,
            )
            if (targetId != null && targetId != currentChannelId) {
                loadChannel(targetId)
            } else {
                showOverlayTemporarily()
            }
        }
    }

    fun toggleFavorite() {
        if (_uiState.value.isVod) return
        viewModelScope.launch {
            channelRepository.toggleFavorite(currentChannelId)
            resetAutoHideTimer()
        }
    }

    fun toggleOverlay() {
        val currentlyVisible = _uiState.value.isOverlayVisible
        if (currentlyVisible && _uiState.value.activeDialog == PlayerDialogType.NONE) {
            autoHideJob?.cancel()
            _uiState.update { it.copy(isOverlayVisible = false) }
        } else {
            showOverlayTemporarily()
        }
    }

    fun showOverlayTemporarily() {
        _uiState.update { it.copy(isOverlayVisible = true) }
        resetAutoHideTimer()
    }

    fun openDialog(type: PlayerDialogType) {
        autoHideJob?.cancel()
        if (type == PlayerDialogType.CHANNEL_LIST) {
            val activeGroup = _uiState.value.groupKey.ifBlank { ALL_CHANNELS_GROUP_KEY }
            _uiState.update {
                it.copy(
                    isOverlayVisible = true,
                    activeDialog = type,
                    browsedGroupKey = activeGroup,
                    highlightedGroupKey = activeGroup,
                )
            }
            loadChannelsForGroupKey(groupKey = activeGroup, ensureChannelId = currentChannelId, preloadNowNext = false)
            resetPanelAutoCloseTimer()
        } else {
            panelAutoCloseJob?.cancel()
            _uiState.update {
                it.copy(
                    isOverlayVisible = true,
                    activeDialog = type,
                )
            }
        }
    }

    fun closeDialog(hideOverlay: Boolean = false) {
        panelAutoCloseJob?.cancel()
        groupDebounceJob?.cancel()
        visibleNowNextJob?.cancel()
        _uiState.update {
            it.copy(
                activeDialog = PlayerDialogType.NONE,
                isOverlayVisible = if (hideOverlay) false else it.isOverlayVisible,
            )
        }
        if (!hideOverlay) {
            resetAutoHideTimer()
        }
    }

    fun resetPanelAutoCloseTimer() {
        panelAutoCloseJob?.cancel()
        if (_uiState.value.activeDialog != PlayerDialogType.CHANNEL_LIST) return
        panelAutoCloseJob = viewModelScope.launch {
            delay(PANEL_AUTO_CLOSE_MS)
            if (_uiState.value.activeDialog == PlayerDialogType.CHANNEL_LIST) {
                closeDialog(hideOverlay = true)
            }
        }
    }

    fun onTvPanelGroupFocused(groupKey: String) {
        resetPanelAutoCloseTimer()
        _uiState.update { it.copy(highlightedGroupKey = groupKey) }
        if (groupKey == _uiState.value.browsedGroupKey) {
            groupDebounceJob?.cancel()
            return
        }
        groupDebounceJob?.cancel()
        groupDebounceJob = viewModelScope.launch {
            delay(GROUP_SWITCH_DEBOUNCE_MS)
            switchBrowsedGroup(groupKey)
        }
    }

    fun onTvPanelGroupSelected(groupKey: String) {
        resetPanelAutoCloseTimer()
        groupDebounceJob?.cancel()
        _uiState.update { it.copy(highlightedGroupKey = groupKey) }
        if (_uiState.value.browsedGroupKey != groupKey) {
            switchBrowsedGroup(groupKey)
        }
    }

    private fun switchBrowsedGroup(groupKey: String) {
        _uiState.update {
            it.copy(
                browsedGroupKey = groupKey,
                highlightedGroupKey = groupKey,
            )
        }
        loadChannelsForGroupKey(
            groupKey = groupKey,
            ensureChannelId = if (groupKey == _uiState.value.groupKey) currentChannelId else null,
            preloadNowNext = false,
        )
    }

    fun selectChannelFromPanel(channelId: Long) {
        val chosenGroupKey = _uiState.value.browsedGroupKey.ifBlank { _uiState.value.groupKey }
        _uiState.update { it.copy(groupKey = chosenGroupKey) }
        closeDialog(hideOverlay = true)
        if (channelId != currentChannelId) {
            loadChannel(channelId)
        }
    }

    fun loadVisibleChannelNowNext(visibleChannelIds: List<Long>) {
        if (visibleChannelIds.isEmpty()) return
        val nowMs = System.currentTimeMillis()
        val loadedById = _uiState.value.groupChannels.associateBy { it.id }
        val toFetch = visibleChannelIds
            .distinct()
            .mapNotNull { id -> loadedById[id] }
            .filter { ch ->
                val lastFetched = nowNextFetchedAtMs[ch.id] ?: 0L
                nowMs - lastFetched >= NOW_NEXT_VISIBLE_CACHE_TTL_MS
            }
        if (toFetch.isEmpty()) return

        visibleNowNextJob?.cancel()
        visibleNowNextJob = viewModelScope.launch {
            val shiftHours = guideSettingsRepository.getSettings().timeShiftHours
            val fetched = runCatching {
                guideRepository.getNowNextForChannels(
                    channels = toFetch,
                    nowMs = nowMs,
                    timeShiftHours = shiftHours,
                )
            }.getOrDefault(emptyMap())
            toFetch.forEach { ch -> nowNextFetchedAtMs[ch.id] = nowMs }
            if (fetched.isNotEmpty()) {
                _uiState.update { current ->
                    current.copy(
                        channelListNowNext = current.channelListNowNext + fetched,
                        currentTimeMs = nowMs,
                    )
                }
            }
        }
    }

    fun selectAspectMode(mode: VideoAspectMode) {
        _uiState.update { it.copy(aspectMode = mode) }
        closeDialog()
    }

    fun selectAudioTrack(option: TrackOption?) {
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        if (option != null) {
            builder.setOverrideForType(
                TrackSelectionOverride(option.mediaTrackGroup, option.trackIndex),
            )
        }
        player.trackSelectionParameters = builder.build()
        closeDialog()
    }

    fun selectSubtitleTrack(option: TrackOption?) {
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (option == null) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setOverrideForType(
                TrackSelectionOverride(option.mediaTrackGroup, option.trackIndex),
            )
        }
        player.trackSelectionParameters = builder.build()
        closeDialog()
    }

    fun loadMoreGroupChannels() {
        val state = _uiState.value
        if (state.isLoadingChannelList || !state.hasMoreGroupChannels) return
        val targetGroupKey = state.browsedGroupKey.ifBlank { state.groupKey }
        val offset = state.groupChannels.size
        _uiState.update { it.copy(isLoadingChannelList = true) }
        channelListJob = viewModelScope.launch {
            val nextPage = channelRepository.getChannelsPageForGroupKey(
                groupKey = targetGroupKey,
                query = "",
                limit = CHANNEL_LIST_PAGE_SIZE,
                offset = offset,
            )
            _uiState.update { current ->
                if (current.browsedGroupKey.ifBlank { current.groupKey } != targetGroupKey) {
                    current
                } else {
                    current.copy(
                        groupChannels = current.groupChannels + nextPage,
                        isLoadingChannelList = false,
                        hasMoreGroupChannels = nextPage.size == CHANNEL_LIST_PAGE_SIZE,
                    )
                }
            }
        }
    }

    fun onHostStarted() {
        player.playWhenReady = true
    }

    fun onHostStopped() {
        persistCurrentVodProgress()
        player.playWhenReady = false
    }

    private fun startVodProgressTicker() {
        vodProgressJob?.cancel()
        vodProgressJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                val pos = player.currentPosition.coerceAtLeast(0L)
                val dur = player.duration.coerceAtLeast(0L)
                _uiState.update {
                    it.copy(
                        positionMs = pos,
                        durationMs = dur,
                        isPlaying = player.isPlaying,
                    )
                }
                tick++
                if (tick % 5 == 0) {
                    persistCurrentVodProgress()
                }
                delay(1000L)
            }
        }
    }

    private fun persistCurrentVodProgress() {
        val spec = currentVodSpec ?: return
        val repo = vodRepository ?: return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.coerceAtLeast(0L)
        if (pos <= 0L) return
        viewModelScope.launch {
            repo.savePlaybackProgress(
                spec = spec,
                positionMs = pos,
                durationMs = dur,
            )
        }
    }

    private fun loadChannelsForGroupKey(
        groupKey: String,
        ensureChannelId: Long?,
        preloadNowNext: Boolean = false,
    ) {
        channelListJob?.cancel()
        visibleNowNextJob?.cancel()
        _uiState.update { it.copy(isLoadingChannelList = true) }
        channelListJob = viewModelScope.launch {
            val accumulated = mutableListOf<ChannelEntity>()
            var offset = 0
            var pageCount = 0
            var hasMore = false
            do {
                val page = channelRepository.getChannelsPageForGroupKey(
                    groupKey = groupKey,
                    query = "",
                    limit = CHANNEL_LIST_PAGE_SIZE,
                    offset = offset,
                )
                accumulated.addAll(page)
                hasMore = page.size == CHANNEL_LIST_PAGE_SIZE
                offset += page.size
                pageCount++
                val foundTarget = ensureChannelId != null &&
                    ensureChannelId > 0L &&
                    accumulated.any { it.id == ensureChannelId }
            } while (hasMore && ensureChannelId != null && ensureChannelId > 0L && !foundTarget && pageCount < MAX_INITIAL_TARGET_PAGES)

            val nowNext = if (preloadNowNext && accumulated.isNotEmpty()) {
                val shiftHours = guideSettingsRepository.getSettings().timeShiftHours
                runCatching {
                    guideRepository.getNowNextForChannels(
                        channels = accumulated.take(30),
                        timeShiftHours = shiftHours,
                    )
                }.getOrDefault(emptyMap())
            } else {
                emptyMap()
            }

            _uiState.update {
                if (it.browsedGroupKey.ifBlank { it.groupKey } != groupKey) {
                    it
                } else {
                    it.copy(
                        groupChannels = accumulated,
                        channelListNowNext = if (nowNext.isNotEmpty()) it.channelListNowNext + nowNext else it.channelListNowNext,
                        isLoadingChannelList = false,
                        hasMoreGroupChannels = hasMore,
                    )
                }
            }
        }
    }

    private fun startVodStream(spec: VodPlaybackLaunchSpec) {
        val subtitleConfigs = spec.subtitles.mapNotNull { sub ->
            val url = sub.url.trim()
            if (url.isEmpty()) return@mapNotNull null
            val cleanSubPath = url.substringBefore('?')
            val mimeType = when {
                cleanSubPath.endsWith(".srt", ignoreCase = true) -> MimeTypes.APPLICATION_SUBRIP
                cleanSubPath.endsWith(".ass", ignoreCase = true) ||
                    cleanSubPath.endsWith(".ssa", ignoreCase = true) -> MimeTypes.TEXT_SSA
                cleanSubPath.endsWith(".ttml", ignoreCase = true) ||
                    cleanSubPath.endsWith(".dfxp", ignoreCase = true) -> MimeTypes.APPLICATION_TTML
                else -> MimeTypes.TEXT_VTT
            }
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
                .setMimeType(mimeType)
                .setLanguage(sub.lang.ifBlank { null })
                .setLabel(sub.label.ifBlank { sub.lang }.ifBlank { "Subtitles" })
                .build()
        }

        val cleanPath = spec.streamUrl.substringBefore('?')
        val builder = MediaItem.Builder()
            .setUri(Uri.parse(spec.streamUrl))
            .setSubtitleConfigurations(subtitleConfigs)

        if (cleanPath.endsWith(".m3u8", ignoreCase = true)) {
            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        } else if (cleanPath.endsWith(".mpd", ignoreCase = true)) {
            builder.setMimeType(MimeTypes.APPLICATION_MPD)
        }

        _uiState.update {
            it.copy(
                isBuffering = true,
                errorMessage = null,
                statusNotice = null,
            )
        }
        player.setMediaItem(builder.build())
        player.prepare()
        player.play()
    }

    private fun startLiveStream(url: String, forceTsMime: Boolean) {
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
                isBuffering = true,
                errorMessage = null,
                statusNotice = if (forceTsMime) "Switching to MPEG-TS stream…" else null,
            )
        }
        player.setMediaItem(builder.build())
        player.prepare()
        player.play()
    }

    private fun handlePlaybackError(error: PlaybackException) {
        val isXtream = !_uiState.value.isVod && currentPlaylistType == PlaylistType.XTREAM.name
        val tsCandidate = if (!_uiState.value.isVod) buildXtreamTsFallbackUrl(currentStreamUrl) else null

        if (isXtream && !hasTriedTsFallback && tsCandidate != null) {
            hasTriedTsFallback = true
            autoRetryCount = 0
            startLiveStream(url = tsCandidate, forceTsMime = true)
            return
        }

        if (isRecoverableNetworkError(error) && autoRetryCount < MAX_NETWORK_RETRIES) {
            scheduleNetworkRecovery("Connection interrupted. Reconnecting…")
            return
        }

        _uiState.update {
            it.copy(
                isBuffering = false,
                statusNotice = null,
                errorMessage = toFriendlyPlaybackError(error),
            )
        }
    }

    private fun scheduleNetworkRecovery(notice: String) {
        if (autoRetryCount >= MAX_NETWORK_RETRIES) {
            _uiState.update {
                it.copy(
                    isBuffering = false,
                    statusNotice = null,
                    errorMessage = "Connection lost. Tap Retry to reconnect.",
                )
            }
            return
        }
        autoRetryCount++
        val delayMs = autoRetryCount * 1500L
        _uiState.update {
            it.copy(
                isBuffering = true,
                statusNotice = notice,
                errorMessage = null,
            )
        }
        retryJob?.cancel()
        retryJob = viewModelScope.launch {
            delay(delayMs)
            player.prepare()
            player.play()
        }
    }

    private fun buildXtreamTsFallbackUrl(url: String): String? {
        val queryPart = if ('?' in url) "?" + url.substringAfter('?') else ""
        val pathPart = url.substringBefore('?')
        if (!pathPart.endsWith(".m3u8", ignoreCase = true)) return null
        return pathPart.dropLast(5) + ".ts" + queryPart
    }

    private fun isRecoverableNetworkError(error: PlaybackException): Boolean {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> true
            else -> false
        }
    }

    private fun toFriendlyPlaybackError(error: PlaybackException): String {
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                "Unable to connect to stream. Check your internet connection or tap Retry."
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ->
                "Stream server refused playback (HTTP error). Tap Retry to try again."
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED ->
                "Unsupported or unreadable stream format."
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED ->
                "Video or audio decoder failed on this stream."
            else -> error.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Playback failed. Tap Retry to try again."
        }
    }

    private fun updateTrackOptions(tracks: Tracks) {
        val audioList = mutableListOf<TrackOption>()
        val subtitleList = mutableListOf<TrackOption>()

        for ((groupIdx, group) in tracks.groups.withIndex()) {
            for (trackIdx in 0 until group.length) {
                val format = group.getTrackFormat(trackIdx)
                val selected = group.isTrackSelected(trackIdx)
                val supported = group.isTrackSupported(trackIdx)
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> {
                        val langName = format.language?.let {
                            java.util.Locale.forLanguageTag(it).displayLanguage.ifBlank { it }
                        }
                        val baseLabel = format.label?.takeIf { it.isNotBlank() }
                            ?: langName
                            ?: "Audio ${audioList.size + 1}"
                        val channelTag = when (format.channelCount) {
                            1 -> "Mono"
                            2 -> "Stereo"
                            6 -> "5.1"
                            8 -> "7.1"
                            else -> null
                        }
                        val fullLabel = if (channelTag != null && !baseLabel.contains(channelTag)) {
                            "$baseLabel ($channelTag)"
                        } else {
                            baseLabel
                        }
                        audioList.add(
                            TrackOption(
                                id = "a_${groupIdx}_$trackIdx",
                                label = fullLabel,
                                mediaTrackGroup = group.mediaTrackGroup,
                                trackIndex = trackIdx,
                                isSelected = selected,
                                isSupported = supported,
                            ),
                        )
                    }
                    C.TRACK_TYPE_TEXT -> {
                        val langName = format.language?.let {
                            java.util.Locale.forLanguageTag(it).displayLanguage.ifBlank { it }
                        }
                        val fullLabel = format.label?.takeIf { it.isNotBlank() }
                            ?: langName
                            ?: "Subtitles ${subtitleList.size + 1}"
                        subtitleList.add(
                            TrackOption(
                                id = "s_${groupIdx}_$trackIdx",
                                label = fullLabel,
                                mediaTrackGroup = group.mediaTrackGroup,
                                trackIndex = trackIdx,
                                isSelected = selected,
                                isSupported = supported,
                            ),
                        )
                    }
                }
            }
        }

        val textDisabled = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT) ||
            subtitleList.none { it.isSelected }

        _uiState.update {
            it.copy(
                audioTracks = audioList,
                subtitleTracks = subtitleList,
                subtitlesDisabled = textDisabled,
            )
        }
    }

    private fun resetAutoHideTimer() {
        autoHideJob?.cancel()
        if (_uiState.value.activeDialog != PlayerDialogType.NONE) return
        autoHideJob = viewModelScope.launch {
            delay(OVERLAY_AUTO_HIDE_MS)
            if (_uiState.value.activeDialog == PlayerDialogType.NONE &&
                _uiState.value.errorMessage == null
            ) {
                _uiState.update { it.copy(isOverlayVisible = false) }
            }
        }
    }

    private fun removeActiveTorrentIfNeeded() {
        val spec = currentVodSpec ?: return
        val hash = spec.torrentInfoHash?.trim()?.lowercase()?.ifBlank { null } ?: return
        val removalKey = "${hash}_${spec.sessionId}"
        if (lastRemovedTorrentSessionKey == removalKey) return
        lastRemovedTorrentSessionKey = removalKey
        streamingServerRepository?.removeTorrentAsync(hash)
    }

    override fun onCleared() {
        persistCurrentVodProgress()
        removeActiveTorrentIfNeeded()
        autoHideJob?.cancel()
        panelAutoCloseJob?.cancel()
        groupDebounceJob?.cancel()
        visibleNowNextJob?.cancel()
        retryJob?.cancel()
        channelObserverJob?.cancel()
        channelListJob?.cancel()
        vodProgressJob?.cancel()
        digitJumpJob?.cancel()
        player.release()
        super.onCleared()
    }

    companion object {
        fun provideFactory(
            channelId: Long? = null,
            groupKey: String = "",
            vodSessionId: String? = null,
            appContext: Context,
            okHttpClient: OkHttpClient,
            channelRepository: ChannelRepository,
            playbackSettingsRepository: PlaybackSettingsRepository,
            guideRepository: GuideRepository,
            guideSettingsRepository: GuideSettingsRepository,
            vodPlaybackSessionStore: VodPlaybackSessionStore? = null,
            vodRepository: VodRepository? = null,
            streamingServerRepository: StreamingServerRepository? = null,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    PlayerViewModel(
                        initialChannelId = channelId,
                        initialGroupKey = groupKey,
                        initialVodSessionId = vodSessionId,
                        appContext = appContext.applicationContext,
                        okHttpClient = okHttpClient,
                        channelRepository = channelRepository,
                        playbackSettingsRepository = playbackSettingsRepository,
                        guideRepository = guideRepository,
                        guideSettingsRepository = guideSettingsRepository,
                        vodPlaybackSessionStore = vodPlaybackSessionStore,
                        vodRepository = vodRepository,
                        streamingServerRepository = streamingServerRepository,
                    )
                }
            }
        }
    }
}
