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
import com.example.core.database.PlaylistType
import com.example.live.data.ChannelRepository
import com.example.settings.data.PlaybackSettings
import com.example.settings.data.PlaybackSettingsRepository
import com.example.guide.data.ChannelNowNext
import com.example.guide.data.GuideRepository
import com.example.settings.data.GuideSettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.Locale

private const val OVERLAY_AUTO_HIDE_MS = 4500L
private const val MAX_NETWORK_RETRIES = 3
private const val CHANNEL_LIST_PAGE_SIZE = 100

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
    val isLoadingChannelList: Boolean = false,
    val hasMoreGroupChannels: Boolean = false,
    val nowNext: com.example.guide.data.ChannelNowNext? = null,
    val currentTimeMs: Long = System.currentTimeMillis(),
)

@OptIn(UnstableApi::class)
class PlayerViewModel(
    initialChannelId: Long,
    initialGroupKey: String,
    appContext: Context,
    okHttpClient: OkHttpClient,
    private val channelRepository: ChannelRepository,
    private val playbackSettingsRepository: PlaybackSettingsRepository,
    private val guideRepository: com.example.guide.data.GuideRepository,
    private val guideSettingsRepository: com.example.settings.data.GuideSettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlayerUiState(groupKey = initialGroupKey))
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    val player: ExoPlayer

    private var currentChannelId: Long = initialChannelId
    private var currentPlaylistType: String = PlaylistType.M3U.name
    private var currentStreamUrl: String = ""
    private var hasTriedTsFallback: Boolean = false
    private var autoRetryCount: Int = 0
    private var autoHideJob: Job? = null
    private var retryJob: Job? = null
    private var channelObserverJob: Job? = null
    private var channelListJob: Job? = null

    init {
        val settings: PlaybackSettings = kotlinx.coroutines.runBlocking {
            playbackSettingsRepository.getSettings()
        }
        val userAgent = settings.customUserAgent.ifBlank {
            Util.getUserAgent(appContext, "PureStream")
        }
        val dataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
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
                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_BUFFERING -> {
                            _uiState.update { it.copy(isBuffering = true) }
                        }
                        Player.STATE_READY -> {
                            autoRetryCount = 0
                            _uiState.update {
                                it.copy(
                                    isBuffering = false,
                                    statusNotice = null,
                                    errorMessage = null,
                                )
                            }
                        }
                        Player.STATE_ENDED -> {
                            // Live streams shouldn't end; attempt soft recovery if they drop cleanly
                            scheduleNetworkRecovery("Stream ended unexpectedly. Reconnecting…")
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

        loadChannel(initialChannelId)

        viewModelScope.launch {
            _uiState
                .map { it.channel }
                .distinctUntilChanged()
                .collectLatest { channel ->
                    while (isActive) {
                        val nowMs = System.currentTimeMillis()
                        val shift = guideSettingsRepository.getSettings().timeShiftHours
                        val nowNext = if (channel != null) {
                            guideRepository.getNowNextForChannel(
                                channel = channel,
                                nowMs = nowMs,
                                timeShiftHours = shift,
                            )
                        } else {
                            null
                        }
                        _uiState.update { it.copy(nowNext = nowNext, currentTimeMs = nowMs) }
                        delay(30_000L)
                    }
                }
        }
    }

    fun loadChannel(channelId: Long) {
        retryJob?.cancel()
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
                    _uiState.update { it.copy(channel = info.channel) }

                    if (isNewStream) {
                        channelRepository.recordWatched(channelId)
                        startStream(url = info.channel.streamUrl, forceTsMime = false)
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

    fun retryCurrentChannel() {
        retryJob?.cancel()
        hasTriedTsFallback = false
        autoRetryCount = 0
        val url = currentStreamUrl
        if (url.isNotBlank()) {
            startStream(url = url, forceTsMime = false)
        } else {
            loadChannel(currentChannelId)
        }
    }

    fun zapChannel(next: Boolean) {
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
        _uiState.update {
            it.copy(
                isOverlayVisible = true,
                activeDialog = type,
            )
        }
        if (type == PlayerDialogType.CHANNEL_LIST && _uiState.value.groupChannels.isEmpty()) {
            loadInitialGroupChannels()
        }
    }

    fun closeDialog() {
        _uiState.update { it.copy(activeDialog = PlayerDialogType.NONE) }
        resetAutoHideTimer()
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
        val offset = state.groupChannels.size
        _uiState.update { it.copy(isLoadingChannelList = true) }
        channelListJob = viewModelScope.launch {
            val nextPage = channelRepository.getChannelsPageForGroupKey(
                groupKey = state.groupKey,
                query = "",
                limit = CHANNEL_LIST_PAGE_SIZE,
                offset = offset,
            )
            _uiState.update { current ->
                current.copy(
                    groupChannels = current.groupChannels + nextPage,
                    isLoadingChannelList = false,
                    hasMoreGroupChannels = nextPage.size == CHANNEL_LIST_PAGE_SIZE,
                )
            }
        }
    }

    fun onHostStarted() {
        player.playWhenReady = true
    }

    fun onHostStopped() {
        player.playWhenReady = false
    }

    private fun loadInitialGroupChannels() {
        val groupKey = _uiState.value.groupKey
        channelListJob?.cancel()
        _uiState.update { it.copy(isLoadingChannelList = true) }
        channelListJob = viewModelScope.launch {
            val page = channelRepository.getChannelsPageForGroupKey(
                groupKey = groupKey,
                query = "",
                limit = CHANNEL_LIST_PAGE_SIZE,
                offset = 0,
            )
            _uiState.update {
                it.copy(
                    groupChannels = page,
                    isLoadingChannelList = false,
                    hasMoreGroupChannels = page.size == CHANNEL_LIST_PAGE_SIZE,
                )
            }
        }
    }

    private fun startStream(url: String, forceTsMime: Boolean) {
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
        val isXtream = currentPlaylistType == PlaylistType.XTREAM.name
        val tsCandidate = buildXtreamTsFallbackUrl(currentStreamUrl)

        if (isXtream && !hasTriedTsFallback && tsCandidate != null) {
            hasTriedTsFallback = true
            autoRetryCount = 0
            startStream(url = tsCandidate, forceTsMime = true)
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
                            Locale.forLanguageTag(it).displayLanguage.ifBlank { it }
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
                            Locale.forLanguageTag(it).displayLanguage.ifBlank { it }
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

    override fun onCleared() {
        autoHideJob?.cancel()
        retryJob?.cancel()
        channelObserverJob?.cancel()
        channelListJob?.cancel()
        player.release()
        super.onCleared()
    }

    companion object {
        fun provideFactory(
            channelId: Long,
            groupKey: String,
            appContext: Context,
            okHttpClient: OkHttpClient,
            channelRepository: ChannelRepository,
            playbackSettingsRepository: PlaybackSettingsRepository,
            guideRepository: com.example.guide.data.GuideRepository,
            guideSettingsRepository: com.example.settings.data.GuideSettingsRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    PlayerViewModel(
                        initialChannelId = channelId,
                        initialGroupKey = groupKey,
                        appContext = appContext.applicationContext,
                        okHttpClient = okHttpClient,
                        channelRepository = channelRepository,
                        playbackSettingsRepository = playbackSettingsRepository,
                        guideRepository = guideRepository,
                        guideSettingsRepository = guideSettingsRepository,
                    )
                }
            }
        }
    }
}
