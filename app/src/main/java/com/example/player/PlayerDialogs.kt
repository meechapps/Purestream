package com.example.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.database.ChannelEntity
import com.example.live.ChannelLogo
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
                Column(modifier = Modifier.selectableGroup()) {
                    TrackRadioRow(
                        label = stringResource(R.string.player_track_auto),
                        selected = !anyExplicitlySelected,
                        enabled = true,
                        onClick = { onSelectTrack(null) },
                        testTag = "audio_track_auto",
                    )
                    tracks.forEach { option ->
                        TrackRadioRow(
                            label = option.label,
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
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
fun SubtitleTrackPickerDialog(
    tracks: List<TrackOption>,
    subtitlesDisabled: Boolean,
    onSelectTrack: (TrackOption?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_subtitle_tracks)) },
        text = {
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
                            selected = !subtitlesDisabled && option.isSelected,
                            enabled = option.isSupported,
                            onClick = { onSelectTrack(option) },
                            testTag = "subtitle_track_${option.id}",
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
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
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
fun PlayerChannelListDialog(
    channels: List<ChannelEntity>,
    currentChannelId: Long,
    isLoading: Boolean,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    onSelectChannel: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.player_channel_list)) },
        text = {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .testTag("player_channel_list"),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(
                    items = channels,
                    key = { it.id },
                ) { channel ->
                    val isCurrent = channel.id == currentChannelId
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
                            .tvFocusStyle(shape = rowShape)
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
                                modifier = Modifier.size(36.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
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
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
private fun TrackRadioRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String,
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
            .padding(horizontal = 8.dp)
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
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            },
        )
    }
}
