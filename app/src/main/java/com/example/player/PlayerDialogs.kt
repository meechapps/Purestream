package com.example.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.database.ChannelEntity
import com.example.guide.data.ChannelNowNext
import com.example.live.ChannelLogo
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle

@Composable
fun AudioTrackPickerDialog(
    tracks: List<TrackOption>,
    onSelectTrack: (TrackOption?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_audio_tracks)) },
        text = {
            if (tracks.isEmpty()) {
                Text(
                    text = stringResource(R.string.player_no_audio_tracks),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                val anyExplicitlySelected = tracks.any { it.isSelected }
                Column(
                    modifier = Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .selectableGroup(),
                ) {
                    TrackRadioRow(
                        label = stringResource(R.string.player_track_auto),
                        selected = !anyExplicitlySelected,
                        enabled = true,
                        onClick = { onSelectTrack(null) },
                        testTag = "audio_track_auto",
                    )
                    tracks.forEach { option ->
                        val detailParts = buildList {
                            option.language.takeIf { it.isNotBlank() }?.let(::add)
                            option.codec.takeIf { it.isNotBlank() }?.let(::add)
                            option.channelCountText.takeIf { it.isNotBlank() }?.let(::add)
                        }.joinToString(" • ")
                        TrackRadioRow(
                            label = option.label,
                            subtitle = detailParts.ifBlank { null },
                            unsupportedTag = if (!option.isSupported) {
                                stringResource(R.string.player_track_unsupported_tag)
                            } else {
                                null
                            },
                            selected = option.isSelected,
                            enabled = option.isSupported,
                            onClick = { onSelectTrack(option) },
                            testTag = "audio_track_${option.id}",
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvFocusStyle(RoundedCornerShape(50)),
            ) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
fun SubtitleTrackPickerDialog(
    tracks: List<TrackOption>,
    subtitlesDisabled: Boolean,
    subtitleDelayMs: Long,
    onSelectTrack: (TrackOption?) -> Unit,
    onAdjustDelayMs: (Long) -> Unit,
    onResetDelay: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_subtitle_tracks)) },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Column(modifier = Modifier.selectableGroup()) {
                    TrackRadioRow(
                        label = stringResource(R.string.player_track_off),
                        selected = subtitlesDisabled,
                        enabled = true,
                        onClick = { onSelectTrack(null) },
                        testTag = "subtitle_track_off",
                    )
                    if (tracks.isEmpty()) {
                        Text(
                            text = stringResource(R.string.player_no_subtitle_tracks),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    } else {
                        tracks.forEach { option ->
                            TrackRadioRow(
                                label = option.label,
                                subtitle = option.language.takeIf { it.isNotBlank() && !option.label.contains(it, ignoreCase = true) },
                                selected = !subtitlesDisabled && option.isSelected,
                                enabled = option.isSupported,
                                onClick = { onSelectTrack(option) },
                                testTag = "subtitle_track_${option.id}",
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                )
                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.player_subtitle_delay),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onAdjustDelayMs(-250L) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(RoundedCornerShape(50))
                            .testTag("subtitle_delay_minus_button"),
                    ) {
                        Text("-250 ms")
                    }
                    Text(
                        text = stringResource(R.string.player_subtitle_delay_value, subtitleDelayMs),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("subtitle_delay_value_text"),
                    )
                    OutlinedButton(
                        onClick = { onAdjustDelayMs(250L) },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(RoundedCornerShape(50))
                            .testTag("subtitle_delay_plus_button"),
                    ) {
                        Text("+250 ms")
                    }
                }
                if (subtitleDelayMs != 0L) {
                    TextButton(
                        onClick = onResetDelay,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .tvFocusStyle(RoundedCornerShape(50))
                            .testTag("subtitle_delay_reset_button"),
                    ) {
                        Text(stringResource(R.string.player_subtitle_delay_reset))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvFocusStyle(RoundedCornerShape(50)),
            ) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
fun AspectRatioPickerDialog(
    currentMode: VideoAspectMode,
    onSelectMode: (VideoAspectMode) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_aspect_ratio)) },
        text = {
            Column(modifier = Modifier.selectableGroup()) {
                VideoAspectMode.entries.forEach { mode ->
                    val labelRes = when (mode) {
                        VideoAspectMode.FIT -> R.string.player_aspect_fit
                        VideoAspectMode.FILL -> R.string.player_aspect_fill
                        VideoAspectMode.ZOOM -> R.string.player_aspect_zoom
                    }
                    TrackRadioRow(
                        label = stringResource(labelRes),
                        selected = currentMode == mode,
                        enabled = true,
                        onClick = { onSelectMode(mode) },
                        testTag = "aspect_mode_${mode.name.lowercase()}",
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvFocusStyle(RoundedCornerShape(50)),
            ) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

/**
 * Adaptive channel list overlay for the player:
 * - Compact screens: ModalBottomSheet
 * - Medium / Expanded wide screens: Side panel floating over the fullscreen video
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerChannelListOverlay(
    channels: List<ChannelEntity>,
    currentChannelId: Long,
    isLoading: Boolean,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    onSelectChannel: (Long) -> Unit,
    onDismiss: () -> Unit,
    nowNextByChannelId: Map<Long, ChannelNowNext> = emptyMap(),
    onVisibleChannelIdsChanged: (List<Long>) -> Unit = {},
) {
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val isSidePanel = adaptiveInfo.isWideScreen
    val listState = rememberLazyListState()
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 15
        }
    }
    LaunchedEffect(shouldLoadMore, hasMore, isLoading) {
        if (shouldLoadMore && hasMore && !isLoading) {
            onLoadMore()
        }
    }
    LaunchedEffect(listState, channels) {
        snapshotFlow {
            listState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                channels.getOrNull(info.index)?.id
            }
        }
            .distinctUntilChanged()
            .collect { visibleIds ->
                if (visibleIds.isNotEmpty()) {
                    onVisibleChannelIdsChanged(visibleIds)
                }
            }
    }

    if (isSidePanel) {
        val sidePanelWidth = (adaptiveInfo.availableWidth * 0.38f).coerceIn(280.dp, 400.dp)
        val panelShape = RoundedCornerShape(
            topStart = 24.dp,
            bottomStart = 24.dp,
            topEnd = 0.dp,
            bottomEnd = 0.dp,
        )
        val closeFocusRequester = remember { FocusRequester() }
        val currentChannelFocusRequester = remember { FocusRequester() }
        val currentIndex = remember(channels, currentChannelId) {
            channels.indexOfFirst { it.id == currentChannelId }
        }

        if (currentIndex >= 0) {
            LaunchedEffect(channels.isNotEmpty(), currentIndex) {
                runCatching { listState.scrollToItem(currentIndex) }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag("player_channel_side_panel_container"),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )

            Surface(
                shape = panelShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(sidePanelWidth)
                    .fillMaxHeight()
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(
                            WindowInsetsSides.Vertical + WindowInsetsSides.End,
                        ),
                    )
                    .testTag("player_channel_side_panel"),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(brush = PureStreamThemeTokens.colors.paneHeaderGradient)
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.player_channel_list),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .focusRequester(closeFocusRequester)
                                .tvFocusStyle(CircleShape)
                                .testTag("player_channel_panel_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.action_close),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    )

                    PlayerChannelListItems(
                        listState = listState,
                        channels = channels,
                        currentChannelId = currentChannelId,
                        nowNextByChannelId = nowNextByChannelId,
                        currentChannelFocusRequester = currentChannelFocusRequester,
                        isLoading = isLoading,
                        onSelectChannel = onSelectChannel,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    )
                }
            }
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f),
            modifier = Modifier.testTag("player_channel_bottom_sheet"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(brush = PureStreamThemeTokens.colors.paneHeaderGradient)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.player_channel_list),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                )

                PlayerChannelListItems(
                    listState = listState,
                    channels = channels,
                    currentChannelId = currentChannelId,
                    nowNextByChannelId = nowNextByChannelId,
                    currentChannelFocusRequester = null,
                    isLoading = isLoading,
                    onSelectChannel = onSelectChannel,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                )
            }
        }
    }
}

@Composable
private fun PlayerChannelListItems(
    listState: LazyListState,
    channels: List<ChannelEntity>,
    currentChannelId: Long,
    nowNextByChannelId: Map<Long, ChannelNowNext>,
    currentChannelFocusRequester: FocusRequester?,
    isLoading: Boolean,
    onSelectChannel: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = listState,
        modifier = modifier.testTag("player_channel_list"),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(
            items = channels,
            key = { it.id },
        ) { channel ->
            val isCurrent = channel.id == currentChannelId
            val nowProgramme = nowNextByChannelId[channel.id]?.now
            val rowShape = RoundedCornerShape(14.dp)
            Surface(
                onClick = { onSelectChannel(channel.id) },
                shape = rowShape,
                color = if (isCurrent) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                border = if (isCurrent) {
                    null
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .then(
                        if (isCurrent && currentChannelFocusRequester != null) {
                            Modifier.focusRequester(currentChannelFocusRequester)
                        } else {
                            Modifier
                        },
                    )
                    .tvFocusStyle(shape = rowShape, focusLabel = "player_channel_${channel.name}")
                    .testTag("player_channel_item_${channel.id}"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChannelLogo(
                        logoUrl = channel.logoUrl,
                        channelName = channel.name,
                        modifier = Modifier.size(38.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (nowProgramme != null) {
                            Text(
                                text = nowProgramme.title,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isCurrent) {
                                    MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        if (isLoading) {
            item(key = "loading_channels") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackRadioRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
    subtitle: String? = null,
    unsupportedTag: String? = null,
) {
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .tvFocusStyle(shape = rowShape)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            colors = RadioButtonDefaults.colors(
                selectedColor = MaterialTheme.colorScheme.primary,
                unselectedColor = MaterialTheme.colorScheme.tertiary,
            ),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                },
            )
            if (!subtitle.isNullOrBlank() || !unsupportedTag.isNullOrBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                alpha = if (enabled) 1f else 0.6f,
                            ),
                        )
                    }
                    if (!unsupportedTag.isNullOrBlank()) {
                        Text(
                            text = unsupportedTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}
