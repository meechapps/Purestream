package com.example.player

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.live.ChannelLogo
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.tvFocusStyle

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val rootFocusRequester = remember { FocusRequester() }
    val overlayInitialFocusRequester = remember { FocusRequester() }

    // Immersive fullscreen system bar handling
    DisposableEffect(context) {
        val activity = context.findActivity()
        val window = activity?.window
        val controller = if (window != null) {
            WindowCompat.getInsetsController(window, window.decorView)
        } else {
            null
        }
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())

        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Lifecycle pause/resume handling
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onHostStarted()
                Lifecycle.Event.ON_STOP -> viewModel.onHostStopped()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Keep D-pad focus anchored properly when overlay opens or closes
    LaunchedEffect(uiState.isOverlayVisible, uiState.activeDialog) {
        if (uiState.activeDialog == PlayerDialogType.NONE) {
            if (uiState.isOverlayVisible) {
                runCatching { overlayInitialFocusRequester.requestFocus() }
            } else {
                runCatching { rootFocusRequester.requestFocus() }
            }
        }
    }

    BackHandler {
        if (uiState.activeDialog != PlayerDialogType.NONE) {
            viewModel.closeDialog()
        } else {
            onNavigateBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PureStreamThemeTokens.colors.playerBackdrop)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                when (keyEvent.key) {
                    Key.Back, Key.Escape -> {
                        if (uiState.activeDialog != PlayerDialogType.NONE) {
                            viewModel.closeDialog()
                        } else {
                            onNavigateBack()
                        }
                        true
                    }
                    Key.ChannelUp -> {
                        if (!uiState.isVod) {
                            viewModel.zapChannel(next = true)
                            true
                        } else {
                            false
                        }
                    }
                    Key.ChannelDown -> {
                        if (!uiState.isVod) {
                            viewModel.zapChannel(next = false)
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionUp -> {
                        if (!uiState.isVod && !uiState.isOverlayVisible && uiState.activeDialog == PlayerDialogType.NONE) {
                            viewModel.zapChannel(next = true)
                            true
                        } else {
                            viewModel.showOverlayTemporarily()
                            false
                        }
                    }
                    Key.DirectionDown -> {
                        if (!uiState.isVod && !uiState.isOverlayVisible && uiState.activeDialog == PlayerDialogType.NONE) {
                            viewModel.zapChannel(next = false)
                            true
                        } else {
                            viewModel.showOverlayTemporarily()
                            false
                        }
                    }
                    Key.Spacebar, Key.MediaPlayPause -> {
                        if (uiState.isVod) {
                            viewModel.togglePlayPause()
                            true
                        } else {
                            viewModel.showOverlayTemporarily()
                            false
                        }
                    }
                    else -> {
                        if (!uiState.isOverlayVisible && uiState.activeDialog == PlayerDialogType.NONE) {
                            viewModel.showOverlayTemporarily()
                            true
                        } else {
                            viewModel.showOverlayTemporarily()
                            false
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { viewModel.toggleOverlay() },
                )
            }
            .pointerInput(uiState.isVod) {
                var cumulativeDrag = 0f
                var zappedThisGesture = false
                detectVerticalDragGestures(
                    onDragStart = {
                        cumulativeDrag = 0f
                        zappedThisGesture = false
                    },
                    onVerticalDrag = { _, dragAmount ->
                        if (uiState.isVod || zappedThisGesture) return@detectVerticalDragGestures
                        cumulativeDrag += dragAmount
                        if (cumulativeDrag <= -110f) {
                            zappedThisGesture = true
                            viewModel.zapChannel(next = true)
                        } else if (cumulativeDrag >= 110f) {
                            zappedThisGesture = true
                            viewModel.zapChannel(next = false)
                        }
                    },
                )
            }
            .testTag("player_screen"),
    ) {
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    useController = false
                    keepScreenOn = true
                    player = viewModel.player
                    resizeMode = uiState.aspectMode.resizeMode
                }
            },
            update = { playerView ->
                if (playerView.player !== viewModel.player) {
                    playerView.player = viewModel.player
                }
                if (playerView.resizeMode != uiState.aspectMode.resizeMode) {
                    playerView.resizeMode = uiState.aspectMode.resizeMode
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Buffering / reconnecting spinner
        if (uiState.isBuffering && uiState.errorMessage == null) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("player_buffering_spinner"),
                )
                val notice = uiState.statusNotice
                if (notice != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = PureStreamThemeTokens.colors.playerChipBackground,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
                    ) {
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        // Playback error card with Retry button
        val error = uiState.errorMessage
        if (error != null) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 460.dp)
                    .testTag("player_error_card"),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FilledTonalButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .tvFocusStyle(RoundedCornerShape(50))
                                .testTag("player_error_back_button"),
                        ) {
                            Text(stringResource(R.string.action_back))
                        }
                        Button(
                            onClick = viewModel::retryCurrentStream,
                            modifier = Modifier
                                .tvFocusStyle(RoundedCornerShape(50))
                                .testTag("player_retry_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.player_retry))
                        }
                    }
                }
            }
        }

        // Auto-hiding controls overlay
        AnimatedVisibility(
            visible = uiState.isOverlayVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            PlayerControlsOverlay(
                uiState = uiState,
                initialFocusRequester = overlayInitialFocusRequester,
                onBackClick = onNavigateBack,
                onToggleFavorite = viewModel::toggleFavorite,
                onTogglePlayPause = viewModel::togglePlayPause,
                onSeekTo = viewModel::seekTo,
                onOpenChannelList = { viewModel.openDialog(PlayerDialogType.CHANNEL_LIST) },
                onOpenAudioPicker = { viewModel.openDialog(PlayerDialogType.AUDIO_TRACKS) },
                onOpenSubtitlePicker = { viewModel.openDialog(PlayerDialogType.SUBTITLE_TRACKS) },
                onOpenAspectRatio = { viewModel.openDialog(PlayerDialogType.ASPECT_RATIO) },
            )
        }

        if (uiState.activeDialog == PlayerDialogType.CHANNEL_LIST) {
            PlayerChannelListOverlay(
                channels = uiState.groupChannels,
                currentChannelId = uiState.channel?.id ?: -1L,
                isLoading = uiState.isLoadingChannelList,
                hasMore = uiState.hasMoreGroupChannels,
                onLoadMore = viewModel::loadMoreGroupChannels,
                onSelectChannel = { selectedId ->
                    viewModel.closeDialog()
                    viewModel.loadChannel(selectedId)
                },
                onDismiss = viewModel::closeDialog,
            )
        }
    }

    // Modal track & aspect ratio pickers
    when (uiState.activeDialog) {
        PlayerDialogType.AUDIO_TRACKS -> {
            AudioTrackPickerDialog(
                tracks = uiState.audioTracks,
                onSelectTrack = viewModel::selectAudioTrack,
                onDismiss = viewModel::closeDialog,
            )
        }
        PlayerDialogType.SUBTITLE_TRACKS -> {
            SubtitleTrackPickerDialog(
                tracks = uiState.subtitleTracks,
                subtitlesDisabled = uiState.subtitlesDisabled,
                onSelectTrack = viewModel::selectSubtitleTrack,
                onDismiss = viewModel::closeDialog,
            )
        }
        PlayerDialogType.ASPECT_RATIO -> {
            AspectRatioPickerDialog(
                currentMode = uiState.aspectMode,
                onSelectMode = viewModel::selectAspectMode,
                onDismiss = viewModel::closeDialog,
            )
        }
        PlayerDialogType.CHANNEL_LIST,
        PlayerDialogType.NONE -> Unit
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerControlsOverlay(
    uiState: PlayerUiState,
    initialFocusRequester: FocusRequester,
    onBackClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onOpenChannelList: () -> Unit,
    onOpenAudioPicker: () -> Unit,
    onOpenSubtitlePicker: () -> Unit,
    onOpenAspectRatio: () -> Unit,
) {
    val channel = uiState.channel
    val isFavorite = channel?.isFavorite == true

    Box(modifier = Modifier.fillMaxSize()) {
        // Top scrim + channel/VOD header (subtle purple gradient)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(brush = PureStreamThemeTokens.colors.playerTopOverlayGradient)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(shape = CircleShape)
                        .testTag("player_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                if (!uiState.isVod) {
                    ChannelLogo(
                        logoUrl = channel?.logoUrl.orEmpty(),
                        channelName = channel?.name.orEmpty(),
                        modifier = Modifier.size(44.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (uiState.isVod) uiState.vodTitle else channel?.name.orEmpty(),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("player_channel_name"),
                    )
                    val subtitleText = if (uiState.isVod) {
                        uiState.vodSubtitle
                    } else {
                        channel?.groupTitle.orEmpty()
                    }
                    if (subtitleText.isNotBlank()) {
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (!uiState.isVod) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(shape = CircleShape)
                            .testTag("player_favorite_button"),
                    ) {
                        Icon(
                            imageVector = if (isFavorite) {
                                Icons.Filled.Favorite
                            } else {
                                Icons.Outlined.FavoriteBorder
                            },
                            contentDescription = stringResource(
                                if (isFavorite) {
                                    R.string.live_remove_favorite
                                } else {
                                    R.string.live_add_favorite
                                },
                            ),
                            tint = if (isFavorite) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }
        }

        // Bottom scrim + control actions (subtle purple gradient)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(brush = PureStreamThemeTokens.colors.playerBottomOverlayGradient)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (uiState.isVod && uiState.durationMs > 0L) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 620.dp)
                        .padding(bottom = 10.dp),
                ) {
                    Slider(
                        value = uiState.positionMs.coerceIn(0L, uiState.durationMs).toFloat(),
                        onValueChange = { newPos -> onSeekTo(newPos.toLong()) },
                        valueRange = 0f..uiState.durationMs.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("player_seek_slider"),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatDurationMs(uiState.positionMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = formatDurationMs(uiState.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else if (!uiState.isVod) {
                val now = uiState.nowNext?.now
                val next = uiState.nowNext?.next
                if (now != null || next != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = PureStreamThemeTokens.colors.playerChipBackground,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .padding(bottom = 12.dp)
                            .widthIn(max = 540.dp)
                            .testTag("player_now_next_card"),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            if (now != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.live_now_prefix, now.title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    val timeText = remember(now.startTimeMs, now.endTimeMs) {
                                        val df = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
                                        "${df.format(java.util.Date(now.startTimeMs))} - ${df.format(java.util.Date(now.endTimeMs))}"
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = timeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                LinearProgressIndicator(
                                    progress = { now.progressFraction(uiState.currentTimeMs) },
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .clip(RoundedCornerShape(50)),
                                )
                            }
                            if (next != null) {
                                if (now != null) Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = stringResource(R.string.live_next_prefix, next.title),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (uiState.isVod) {
                    OverlayActionButton(
                        icon = if (uiState.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        label = stringResource(
                            if (uiState.isPlaying) R.string.player_pause else R.string.player_play,
                        ),
                        onClick = onTogglePlayPause,
                        modifier = Modifier
                            .focusRequester(initialFocusRequester)
                            .testTag("player_play_pause_button"),
                    )
                } else {
                    OverlayActionButton(
                        icon = Icons.AutoMirrored.Outlined.List,
                        label = stringResource(R.string.player_channel_list),
                        onClick = onOpenChannelList,
                        modifier = Modifier
                            .focusRequester(initialFocusRequester)
                            .testTag("player_channels_button"),
                    )
                }
                OverlayActionButton(
                    icon = Icons.Outlined.Audiotrack,
                    label = stringResource(R.string.player_audio_tracks),
                    onClick = onOpenAudioPicker,
                    modifier = Modifier.testTag("player_audio_button"),
                )
                OverlayActionButton(
                    icon = Icons.Outlined.Subtitles,
                    label = stringResource(R.string.player_subtitle_tracks),
                    onClick = onOpenSubtitlePicker,
                    modifier = Modifier.testTag("player_subtitles_button"),
                )
                val aspectLabel = when (uiState.aspectMode) {
                    VideoAspectMode.FIT -> stringResource(R.string.player_aspect_fit)
                    VideoAspectMode.FILL -> stringResource(R.string.player_aspect_fill)
                    VideoAspectMode.ZOOM -> stringResource(R.string.player_aspect_zoom)
                }
                OverlayActionButton(
                    icon = Icons.Outlined.AspectRatio,
                    label = aspectLabel,
                    onClick = onOpenAspectRatio,
                    modifier = Modifier.testTag("player_aspect_button"),
                )
            }

            if (!uiState.isVod) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.player_zap_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

private fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }
}

@Composable
private fun OverlayActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val buttonShape = RoundedCornerShape(16.dp)
    Surface(
        onClick = onClick,
        shape = buttonShape,
        color = PureStreamThemeTokens.colors.playerChipBackground,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape = buttonShape),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? {
    return when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
