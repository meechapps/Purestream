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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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

import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.text.TextOutput
import com.example.R
import com.example.addons.data.StremioUrlUtils
import com.example.settings.data.BufferSizePreset
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

private const val OVERLAY_AUTO_HIDE_MS = 4500L
private const val PANEL_AUTO_CLOSE_MS = 10_000L
private const val GROUP_SWITCH_DEBOUNCE_MS = 250L
private const val NOW_NEXT_VISIBLE_CACHE_TTL_MS = 60_000L
private const val MAX_NETWORK_RETRIES = 3
private const val CHANNEL_LIST_PAGE_SIZE = 100
private const val MAX_INITIAL_TARGET_PAGES = 40
private const val STREAM_STARTUP_TIMEOUT_MS = 20_000L
private const val STATUS_NOTICE_DURATION_MS = 4_500L
private const val MAX_SUBTITLE_DELAY_MS = 30_000L

private val HTTP_RETRY_CODES = setOf(429, 500, 502, 503, 504)

internal fun buildPlayerOkHttpClient(
    baseClient: OkHttpClient,
    headersProvider: () -> Map<String, String>,
    userAgentProvider: () -> String,
    retryDelayMs: Long = 500L,
): OkHttpClient {
    return baseClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .apply {
            interceptors().add(
                0,
                okhttp3.Interceptor { chain ->
                    val originalReq = chain.request()
                    val headers = headersProvider()
                    val reqBuilder = originalReq.newBuilder()
                    for ((k, v) in headers) {
                        if (!k.equals("Range", ignoreCase = true) && !k.equals("User-Agent", ignoreCase = true)) {
                            reqBuilder.header(k, v)
                        } else if (k.equals("User-Agent", ignoreCase = true) && v.isNotBlank()) {
                            reqBuilder.header("User-Agent", v)
                        }
                    }
                    val customUa = userAgentProvider()
                    val hasCustomHeaderUa = headers.keys.any { it.equals("User-Agent", ignoreCase = true) && !headers[it].isNullOrBlank() }
                    if (originalReq.header("User-Agent") == null && !hasCustomHeaderUa && customUa.isNotBlank()) {
                        reqBuilder.header("User-Agent", customUa)
                    }
                    val req = reqBuilder.build()

                    var attempt = 0
                    var response: okhttp3.Response? = null
                    var lastError: IOException? = null
                    while (attempt < 3) {
                        try {
                            response = chain.proceed(req)
                            if (response.code in HTTP_RETRY_CODES && attempt < 2) {
                                response.close()
                                attempt++
                                if (retryDelayMs > 0L) {
                                    try { Thread.sleep(retryDelayMs) } catch (_: InterruptedException) {}
                                }
                                continue
                            }
                            return@Interceptor response
                        } catch (e: IOException) {
                            lastError = e
                            attempt++
                            if (attempt < 3 && retryDelayMs > 0L) {
                                try { Thread.sleep(retryDelayMs) } catch (_: InterruptedException) {}
                            }
                        }
                    }
                    throw lastError ?: IOException("Network request failed after retries")
                },
            )
        }
        .build()
}

private class OffsetTextRenderer(
    private val delegate: Renderer,
    private val delayMsProvider: () -> Long,
) : Renderer by delegate {
    override fun render(positionUs: Long, elapsedRealtimeUs: Long) {
        val adjustedUs = (positionUs - delayMsProvider() * 1000L).coerceAtLeast(0L)
        delegate.render(adjustedUs, elapsedRealtimeUs)
    }
}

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
    val language: String = "",
    val codec: String = "",
    val channelCountText: String = "",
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
    val isStreamTimeout: Boolean = false,
    val canTryNextStream: Boolean = false,
    val subtitleDelayMs: Long = 0L,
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

    private val appContext: Context = appContext.applicationContext
    @Volatile
    private var activeVodHeaders: Map<String, String> = emptyMap()
    @Volatile
    private var currentCustomUserAgent: String = ""
    @Volatile
    private var currentSubtitleDelayMs: Long = 0L

    private var currentChannelId: Long = initialChannelId ?: -1L
    private var currentVodSpec: VodPlaybackLaunchSpec? = null
    private val remainingAlternateSessionIds = ArrayDeque<String>()
    private var lastRemovedTorrentSessionKey: String? = null
    private var hasAppliedInitialVodSeek: Boolean = false
    private var hasRecordedInitialVodHistory: Boolean = false
    private var currentPlaylistType: String = PlaylistType.M3U.name
    private var currentStreamUrl: String = ""
    private var hasTriedTsFallback: Boolean = false
    private var autoRetryCount: Int = 0
    private var hasPerformedAudioFallback: Boolean = false
    private var hasExplicitAudioOverride: Boolean = false
    private var hasAppliedInitialPreferredSubtitle: Boolean = false
    private var isStickyStatusNotice: Boolean = false
    private var autoHideJob: Job? = null
    private var panelAutoCloseJob: Job? = null
    private var groupDebounceJob: Job? = null
    private var visibleNowNextJob: Job? = null
    private var retryJob: Job? = null
    private var channelObserverJob: Job? = null
    private var channelListJob: Job? = null
    private var vodProgressJob: Job? = null
    private var digitJumpJob: Job? = null
    private var statusNoticeJob: Job? = null
    private val nowNextFetchedAtMs = HashMap<Long, Long>()

    private var startupTimeoutJob: Job? = null
    private var currentPreferredSubtitleLang: String = ""

    init {
        val settings: PlaybackSettings = kotlinx.coroutines.runBlocking {
            playbackSettingsRepository.getSettings()
        }
        currentPreferredSubtitleLang = settings.preferredSubtitleLanguage
        val defaultUa = Util.getUserAgent(this.appContext, "PureStream")
        currentCustomUserAgent = settings.customUserAgent.ifBlank { defaultUa }

        val retryClient = buildPlayerOkHttpClient(
            baseClient = okHttpClient,
            headersProvider = { activeVodHeaders },
            userAgentProvider = { currentCustomUserAgent },
        )

        val dataSourceFactory = OkHttpDataSource.Factory(retryClient)
            .setUserAgent(currentCustomUserAgent)

        val targetBufferBytes = if (settings.bufferSize == BufferSizePreset.LARGE_HIGH_BITRATE) {
            128 * 1024 * 1024
        } else {
            C.LENGTH_UNSET
        }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                settings.bufferSize.minBufferMs,
                settings.bufferSize.maxBufferMs,
                settings.bufferSize.bufferForPlaybackMs,
                settings.bufferSize.bufferForPlaybackAfterRebufferMs,
            )
            .apply {
                if (targetBufferBytes != C.LENGTH_UNSET) {
                    setTargetBufferBytes(targetBufferBytes)
                }
            }
            .build()

        val renderersFactory = object : DefaultRenderersFactory(this.appContext) {
            override fun buildTextRenderers(
                context: Context,
                output: TextOutput,
                outputLooper: Looper,
                extensionRendererMode: Int,
                out: ArrayList<Renderer>,
            ) {
                val rawRenderers = ArrayList<Renderer>()
                super.buildTextRenderers(context, output, outputLooper, extensionRendererMode, rawRenderers)
                for (renderer in rawRenderers) {
                    out.add(OffsetTextRenderer(renderer) { currentSubtitleDelayMs })
                }
            }
        }
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            .setEnableAudioTrackPlaybackParams(true)

        val trackSelectionParameters = TrackSelectionParameters.Builder(this.appContext)
            .setPreferredAudioMimeTypes(
                MimeTypes.AUDIO_TRUEHD,
                MimeTypes.AUDIO_E_AC3_JOC,
                MimeTypes.AUDIO_E_AC3,
                MimeTypes.AUDIO_AC3,
                MimeTypes.AUDIO_DTS_HD,
                MimeTypes.AUDIO_DTS,
                MimeTypes.AUDIO_OPUS,
                MimeTypes.AUDIO_AAC,
            )
            .apply {
                if (settings.preferredSubtitleLanguage.isNotBlank() && settings.preferredSubtitleLanguage != "none") {
                    setPreferredTextLanguage(settings.preferredSubtitleLanguage)
                }
            }
            .build()

        val extractorsFactory = DefaultExtractorsFactory()
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        player = ExoPlayer.Builder(this.appContext, renderersFactory)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
        player.trackSelectionParameters = trackSelectionParameters

        player.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true,
        )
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
                            startupTimeoutJob?.cancel()
                            autoRetryCount = 0
                            val vodSpec = currentVodSpec
                            if (vodSpec != null && !hasAppliedInitialVodSeek && vodSpec.resumePositionMs > 2_000L) {
                                hasAppliedInitialVodSeek = true
                                player.seekTo(vodSpec.resumePositionMs)
                            }
                            _uiState.update {
                                it.copy(
                                    isBuffering = false,
                                    statusNotice = if (isStickyStatusNotice) it.statusNotice else null,
                                    errorMessage = null,
                                    isStreamTimeout = false,
                                    durationMs = player.duration.coerceAtLeast(0L),
                                    positionMs = player.currentPosition.coerceAtLeast(0L),
                                )
                            }
                            if (vodSpec != null && !hasRecordedInitialVodHistory) {
                                hasRecordedInitialVodHistory = true
                                persistCurrentVodProgress(allowZeroPosition = true)
                            }
                        }
                        Player.STATE_ENDED -> {
                            startupTimeoutJob?.cancel()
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
                    startupTimeoutJob?.cancel()
                    handlePlaybackError(error)
                }
            },
        )

        viewModelScope.launch {
            playbackSettingsRepository.settings.collect { latest ->
                currentPreferredSubtitleLang = latest.preferredSubtitleLanguage
                currentCustomUserAgent = latest.customUserAgent.ifBlank { defaultUa }
            }
        }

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

    fun loadVodSession(sessionId: String, resetAlternates: Boolean = true) {
        retryJob?.cancel()
        startupTimeoutJob?.cancel()
        channelObserverJob?.cancel()
        digitJumpJob?.cancel()
        removeActiveTorrentIfNeeded()
        val spec = vodPlaybackSessionStore?.getSession(sessionId)
        if (spec == null) {
            _uiState.update {
                it.copy(
                    isVod = true,
                    isBuffering = false,
                    canTryNextStream = remainingAlternateSessionIds.isNotEmpty(),
                    errorMessage = "Playback session expired. Go back and select a stream again.",
                )
            }
            return
        }

        if (resetAlternates) {
            remainingAlternateSessionIds.clear()
            remainingAlternateSessionIds.addAll(spec.alternateStreamSessionIds.filter { it != sessionId })
        }

        currentVodSpec = spec
        hasAppliedInitialVodSeek = false
        hasRecordedInitialVodHistory = false
        hasPerformedAudioFallback = false
        hasExplicitAudioOverride = false
        hasAppliedInitialPreferredSubtitle = false
        currentSubtitleDelayMs = 0L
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
                isStreamTimeout = false,
                canTryNextStream = remainingAlternateSessionIds.isNotEmpty(),
                subtitleDelayMs = 0L,
            )
        }
        startVodStream(spec)
        startVodProgressTicker()
        showOverlayTemporarily()
    }

    fun loadChannel(channelId: Long) {
        retryJob?.cancel()
        startupTimeoutJob?.cancel()
        vodProgressJob?.cancel()
        digitJumpJob?.cancel()
        removeActiveTorrentIfNeeded()
        currentVodSpec = null
        remainingAlternateSessionIds.clear()
        activeVodHeaders = emptyMap()
        currentChannelId = channelId
        hasTriedTsFallback = false
        hasPerformedAudioFallback = false
        hasExplicitAudioOverride = false
        hasAppliedInitialPreferredSubtitle = false
        currentSubtitleDelayMs = 0L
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
                            canTryNextStream = false,
                            isStreamTimeout = false,
                            subtitleDelayMs = 0L,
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
        startupTimeoutJob?.cancel()
        hasTriedTsFallback = false
        hasPerformedAudioFallback = false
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

    fun tryNextStream() {
        startupTimeoutJob?.cancel()
        while (remainingAlternateSessionIds.isNotEmpty()) {
            val nextId = remainingAlternateSessionIds.removeFirst()
            if (vodPlaybackSessionStore?.getSession(nextId) != null) {
                loadVodSession(nextId, resetAlternates = false)
                return
            }
        }
        _uiState.update { it.copy(canTryNextStream = false) }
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
        hasExplicitAudioOverride = option != null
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
        hasAppliedInitialPreferredSubtitle = true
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

    fun adjustSubtitleDelayMs(deltaMs: Long) {
        val nextDelay = (currentSubtitleDelayMs + deltaMs).coerceIn(-MAX_SUBTITLE_DELAY_MS, MAX_SUBTITLE_DELAY_MS)
        currentSubtitleDelayMs = nextDelay
        _uiState.update { it.copy(subtitleDelayMs = nextDelay) }
    }

    fun resetSubtitleDelay() {
        currentSubtitleDelayMs = 0L
        _uiState.update { it.copy(subtitleDelayMs = 0L) }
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

    private fun persistCurrentVodProgress(
        allowZeroPosition: Boolean = false,
        useDetachedScope: Boolean = false,
    ) {
        val spec = currentVodSpec ?: return
        val repo = vodRepository ?: return
        val pos = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration.coerceAtLeast(0L)
        if (!allowZeroPosition && pos <= 0L) return
        val targetScope = if (useDetachedScope) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO)
        } else {
            viewModelScope
        }
        targetScope.launch {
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
        val preferred = currentPreferredSubtitleLang.trim().lowercase()
        val subtitleConfigs = spec.subtitles.mapNotNull { sub ->
            val url = sub.url.trim()
            if (url.isEmpty()) return@mapNotNull null
            val cleanSubPath = url.substringBefore('?').substringBefore('#')
            val lowerUrl = url.lowercase(Locale.ROOT)
            val mimeType = when {
                cleanSubPath.endsWith(".srt", ignoreCase = true) || lowerUrl.contains(".srt") -> MimeTypes.APPLICATION_SUBRIP
                cleanSubPath.endsWith(".ass", ignoreCase = true) ||
                    cleanSubPath.endsWith(".ssa", ignoreCase = true) ||
                    lowerUrl.contains(".ass") ||
                    lowerUrl.contains(".ssa") -> MimeTypes.TEXT_SSA
                cleanSubPath.endsWith(".ttml", ignoreCase = true) ||
                    cleanSubPath.endsWith(".dfxp", ignoreCase = true) -> MimeTypes.APPLICATION_TTML
                else -> MimeTypes.TEXT_VTT
            }
            val matchesPreferred = preferred.isNotEmpty() &&
                preferred != "none" &&
                (matchesLanguageCode(sub.lang, preferred) || matchesLanguageCode(sub.label, preferred))
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
                .setMimeType(mimeType)
                .setLanguage(sub.lang.ifBlank { null })
                .setLabel(sub.label.ifBlank { sub.lang }.ifBlank { "Subtitles" })
                .apply {
                    if (matchesPreferred) {
                        setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                    }
                }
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

        isStickyStatusNotice = false
        statusNoticeJob?.cancel()
        _uiState.update {
            it.copy(
                isBuffering = true,
                errorMessage = null,
                isStreamTimeout = false,
                statusNotice = null,
            )
        }
        player.setMediaItem(builder.build())
        player.prepare()
        player.play()
        startStartupTimeout()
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

        isStickyStatusNotice = false
        statusNoticeJob?.cancel()
        _uiState.update {
            it.copy(
                isBuffering = true,
                errorMessage = null,
                isStreamTimeout = false,
                statusNotice = if (forceTsMime) "Switching to MPEG-TS stream…" else null,
            )
        }
        player.setMediaItem(builder.build())
        player.prepare()
        player.play()
        startStartupTimeout()
    }

    private fun startStartupTimeout() {
        startupTimeoutJob?.cancel()
        startupTimeoutJob = viewModelScope.launch {
            delay(STREAM_STARTUP_TIMEOUT_MS)
            if (player.playbackState != Player.STATE_READY && _uiState.value.errorMessage == null) {
                player.stop()
                isStickyStatusNotice = false
                statusNoticeJob?.cancel()
                _uiState.update {
                    it.copy(
                        isBuffering = false,
                        statusNotice = null,
                        errorMessage = appContext.getString(R.string.player_stream_not_responding),
                        isStreamTimeout = true,
                        canTryNextStream = remainingAlternateSessionIds.isNotEmpty(),
                        isOverlayVisible = true,
                    )
                }
            }
        }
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

        isStickyStatusNotice = false
        statusNoticeJob?.cancel()
        _uiState.update {
            it.copy(
                isBuffering = false,
                statusNotice = null,
                isStreamTimeout = false,
                canTryNextStream = remainingAlternateSessionIds.isNotEmpty(),
                errorMessage = toFriendlyPlaybackError(error),
            )
        }
    }

    private fun scheduleNetworkRecovery(notice: String) {
        if (autoRetryCount >= MAX_NETWORK_RETRIES) {
            isStickyStatusNotice = false
            statusNoticeJob?.cancel()
            _uiState.update {
                it.copy(
                    isBuffering = false,
                    statusNotice = null,
                    canTryNextStream = remainingAlternateSessionIds.isNotEmpty(),
                    errorMessage = "Connection lost. Tap Retry to reconnect.",
                )
            }
            return
        }
        autoRetryCount++
        val delayMs = autoRetryCount * 1500L
        isStickyStatusNotice = false
        _uiState.update {
            it.copy(
                isBuffering = true,
                statusNotice = StremioUrlUtils.maskSensitiveText(notice),
                errorMessage = null,
            )
        }
        retryJob?.cancel()
        retryJob = viewModelScope.launch {
            delay(delayMs)
            player.prepare()
            player.play()
            startStartupTimeout()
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
            else -> {
                val safeMsg = error.localizedMessage?.let { StremioUrlUtils.maskSensitiveText(it) }
                    ?.takeIf { it.isNotBlank() }
                safeMsg ?: "Playback failed. Tap Retry to try again."
            }
        }
    }

    private fun showTimedStatusNotice(message: String) {
        val masked = StremioUrlUtils.maskSensitiveText(message)
        if (masked.isBlank()) return
        isStickyStatusNotice = true
        statusNoticeJob?.cancel()
        _uiState.update { it.copy(statusNotice = masked) }
        statusNoticeJob = viewModelScope.launch {
            delay(STATUS_NOTICE_DURATION_MS)
            isStickyStatusNotice = false
            _uiState.update { current ->
                if (current.statusNotice == masked) {
                    current.copy(statusNotice = null)
                } else {
                    current
                }
            }
        }
    }

    private fun updateTrackOptions(tracks: Tracks) {
        val audioList = mutableListOf<TrackOption>()
        val audioMimeById = mutableMapOf<String, String>()
        val subtitleList = mutableListOf<TrackOption>()
        val subtitleLangTagById = mutableMapOf<String, String>()

        for ((groupIdx, group) in tracks.groups.withIndex()) {
            for (trackIdx in 0 until group.length) {
                val format = group.getTrackFormat(trackIdx)
                val selected = group.isTrackSelected(trackIdx)
                val supported = group.isTrackSupported(trackIdx)
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> {
                        val langCode = format.language.orEmpty()
                        val langName = langCode.takeIf { it.isNotBlank() }?.let {
                            Locale.forLanguageTag(it).displayLanguage.ifBlank { it }
                        }.orEmpty().ifBlank { "Unknown" }
                        val codecName = formatAudioCodec(format.sampleMimeType, format.codecs)
                        val channelTag = formatChannelCount(format.channelCount)
                        val baseLabel = format.label?.let { StremioUrlUtils.maskSensitiveText(it) }
                            ?.takeIf { it.isNotBlank() }
                            ?: langName
                        val metaSummary = listOf(codecName, channelTag).filter { it.isNotBlank() }.joinToString(" • ")
                        val fullLabel = if (metaSummary.isNotBlank()) "$baseLabel ($metaSummary)" else baseLabel
                        val trackId = "a_${groupIdx}_$trackIdx"
                        audioMimeById[trackId] = format.sampleMimeType.orEmpty()
                        audioList.add(
                            TrackOption(
                                id = trackId,
                                label = fullLabel,
                                mediaTrackGroup = group.mediaTrackGroup,
                                trackIndex = trackIdx,
                                isSelected = selected,
                                isSupported = supported,
                                language = langName,
                                codec = codecName,
                                channelCountText = channelTag.ifBlank { "Unknown ch" },
                            ),
                        )
                    }
                    C.TRACK_TYPE_TEXT -> {
                        val langCode = format.language.orEmpty()
                        val langName = langCode.takeIf { it.isNotBlank() }?.let {
                            Locale.forLanguageTag(it).displayLanguage.ifBlank { it }
                        }.orEmpty()
                        val safeLabel = format.label?.let { StremioUrlUtils.maskSensitiveText(it) }
                            ?.takeIf { it.isNotBlank() }
                        val fullLabel = safeLabel
                            ?: langName.ifBlank { null }
                            ?: "Subtitles ${subtitleList.size + 1}"
                        val trackId = "s_${groupIdx}_$trackIdx"
                        subtitleLangTagById[trackId] = langCode
                        subtitleList.add(
                            TrackOption(
                                id = trackId,
                                label = fullLabel,
                                mediaTrackGroup = group.mediaTrackGroup,
                                trackIndex = trackIdx,
                                isSelected = selected,
                                isSupported = supported,
                                language = langName,
                            ),
                        )
                    }
                }
            }
        }

        // If default/selected audio track is unsupported (or none selected while supported tracks exist), switch to best supported track
        if (audioList.isNotEmpty() && !hasPerformedAudioFallback) {
            val selectedAudio = audioList.firstOrNull { it.isSelected }
            val needsFallback = (selectedAudio != null && !selectedAudio.isSupported) ||
                (selectedAudio == null && !hasExplicitAudioOverride && audioList.any { it.isSupported })
            if (needsFallback) {
                val bestSupported = audioList
                    .filter { it.isSupported }
                    .maxByOrNull { option -> audioCodecPriorityScore(audioMimeById[option.id].orEmpty()) }
                if (bestSupported != null && !bestSupported.isSelected) {
                    hasPerformedAudioFallback = true
                    val overrideParams = player.trackSelectionParameters.buildUpon()
                        .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                        .setOverrideForType(
                            TrackSelectionOverride(bestSupported.mediaTrackGroup, bestSupported.trackIndex),
                        )
                        .build()
                    player.trackSelectionParameters = overrideParams
                    showTimedStatusNotice(
                        appContext.getString(R.string.player_audio_fallback_notice, bestSupported.label),
                    )
                }
            }
        }

        // Apply preferred subtitle language once on initial tracks load if configured
        val preferredSub = currentPreferredSubtitleLang.trim().lowercase()
        if (!hasAppliedInitialPreferredSubtitle && subtitleList.isNotEmpty()) {
            hasAppliedInitialPreferredSubtitle = true
            if (preferredSub.isNotEmpty() && preferredSub != "none" && subtitleList.none { it.isSelected }) {
                val matchingSub = subtitleList.firstOrNull { option ->
                    val rawLang = subtitleLangTagById[option.id].orEmpty()
                    matchesLanguageCode(rawLang, preferredSub) ||
                        matchesLanguageCode(option.language, preferredSub) ||
                        matchesLanguageCode(option.label, preferredSub)
                }
                if (matchingSub != null) {
                    val overrideParams = player.trackSelectionParameters.buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setOverrideForType(
                            TrackSelectionOverride(matchingSub.mediaTrackGroup, matchingSub.trackIndex),
                        )
                        .build()
                    player.trackSelectionParameters = overrideParams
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

    private fun formatAudioCodec(mimeType: String?, codecs: String?): String {
        val normalized = mimeType?.lowercase().orEmpty()
        return when (normalized) {
            MimeTypes.AUDIO_TRUEHD -> "TrueHD"
            MimeTypes.AUDIO_E_AC3_JOC -> "E-AC3 JOC (Atmos)"
            MimeTypes.AUDIO_E_AC3 -> "E-AC3"
            MimeTypes.AUDIO_AC3 -> "AC3"
            MimeTypes.AUDIO_DTS_HD -> "DTS-HD"
            MimeTypes.AUDIO_DTS -> "DTS"
            MimeTypes.AUDIO_OPUS -> "Opus"
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_FLAC -> "FLAC"
            MimeTypes.AUDIO_MPEG -> "MP3"
            MimeTypes.AUDIO_RAW -> "PCM"
            else -> codecs?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT)
                ?: normalized.removePrefix("audio/").ifBlank { "Audio" }.uppercase(Locale.ROOT)
        }
    }

    private fun formatChannelCount(channelCount: Int): String = when {
        channelCount == 1 -> "Mono"
        channelCount == 2 -> "Stereo"
        channelCount == 6 -> "5.1"
        channelCount == 8 -> "7.1"
        channelCount > 0 -> "${channelCount}ch"
        else -> ""
    }

    private fun audioCodecPriorityScore(mimeType: String): Int = when (mimeType.lowercase()) {
        MimeTypes.AUDIO_TRUEHD -> 80
        MimeTypes.AUDIO_E_AC3_JOC -> 70
        MimeTypes.AUDIO_E_AC3 -> 60
        MimeTypes.AUDIO_AC3 -> 50
        MimeTypes.AUDIO_DTS_HD -> 45
        MimeTypes.AUDIO_DTS -> 40
        MimeTypes.AUDIO_OPUS -> 30
        MimeTypes.AUDIO_AAC -> 20
        else -> 10
    }

    private fun matchesLanguageCode(candidate: String, preferred: String): Boolean {
        val normCandidate = candidate.trim().lowercase(Locale.ROOT)
        if (normCandidate.isEmpty() || preferred.isEmpty()) return false
        if (normCandidate == preferred || normCandidate.startsWith("$preferred-")) return true
        val aliases = when (preferred) {
            "en" -> listOf("en", "eng", "english")
            "es" -> listOf("es", "spa", "spanish", "español")
            "fr" -> listOf("fr", "fra", "fre", "french", "français")
            "de" -> listOf("de", "deu", "ger", "german", "deutsch")
            "it" -> listOf("it", "ita", "italian", "italiano")
            "pt" -> listOf("pt", "por", "portuguese", "português")
            else -> listOf(preferred)
        }
        return aliases.any { alias ->
            normCandidate == alias ||
                normCandidate.startsWith("$alias ") ||
                normCandidate.contains("($alias)") ||
                normCandidate.startsWith("$alias-")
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
        persistCurrentVodProgress(useDetachedScope = true)
        removeActiveTorrentIfNeeded()
        autoHideJob?.cancel()
        panelAutoCloseJob?.cancel()
        groupDebounceJob?.cancel()
        visibleNowNextJob?.cancel()
        retryJob?.cancel()
        startupTimeoutJob?.cancel()
        statusNoticeJob?.cancel()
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
