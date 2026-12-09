package com.example.streaming

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GroupOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle
import java.util.Locale

@Composable
fun ConnectingToPeersScreen(
    viewModel: ConnectingToPeersViewModel,
    onReadyToPlay: (vodSessionId: String) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tvModeState = LocalTvModeState.current
    val cancelFocusRequester = remember { FocusRequester() }
    val retryFocusRequester = remember { FocusRequester() }
    var showErrorDetails by rememberSaveable { mutableStateOf(false) }

    val handleCancel: () -> Unit = {
        viewModel.cancelAndCleanup()
        onCancel()
    }

    BackHandler(onBack = handleCancel)

    LaunchedEffect(viewModel) {
        viewModel.readySessionEvents.collect { vodSessionId ->
            onReadyToPlay(vodSessionId)
        }
    }

    val isError = uiState.stage == ConnectingStage.ERROR
    RegisterTvInitialFocus(
        key = if (isError) "torrent_connect_error" else "torrent_connect",
        focusRequester = if (isError) retryFocusRequester else cancelFocusRequester,
        label = if (isError) "torrent_connect_retry" else "torrent_connect_cancel",
        enabled = tvModeState.isTvMode,
    )

    LaunchedEffect(tvModeState.isTvMode, isError) {
        if (!tvModeState.isTvMode) return@LaunchedEffect
        if (isError) {
            retryFocusRequester.requestFocusSafely()
        } else {
            cancelFocusRequester.requestFocusSafely()
        }
    }

    LaunchedEffect(uiState.errorRawDetails) {
        if (uiState.errorRawDetails == null) {
            showErrorDetails = false
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("connecting_to_peers_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 560.dp),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (isError) {
                        val icon = when (uiState.errorCategory) {
                            ConnectingErrorCategory.NO_PEERS -> Icons.Outlined.GroupOff
                            ConnectingErrorCategory.SERVER_UNREACHABLE -> Icons.Outlined.CloudOff
                            ConnectingErrorCategory.UNSUPPORTED_FILES -> Icons.Outlined.VideoFile
                            else -> Icons.Outlined.ErrorOutline
                        }
                        val heading = when (uiState.errorCategory) {
                            ConnectingErrorCategory.NO_PEERS -> stringResource(R.string.torrent_error_no_peers_title)
                            ConnectingErrorCategory.SERVER_UNREACHABLE -> stringResource(R.string.torrent_error_unreachable_title)
                            ConnectingErrorCategory.UNSUPPORTED_FILES -> stringResource(R.string.torrent_error_unsupported_title)
                            ConnectingErrorCategory.TIMEOUT -> stringResource(R.string.torrent_error_timeout_title)
                            else -> stringResource(R.string.torrent_error_rejected_title)
                        }

                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(48.dp),
                        )

                        Text(
                            text = heading,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("torrent_connect_error_title"),
                        )

                        Text(
                            text = uiState.errorMessage ?: stringResource(R.string.torrent_error_generic),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.testTag("torrent_connect_error_message"),
                        )

                        val rawDetails = uiState.errorRawDetails
                        if (!rawDetails.isNullOrBlank()) {
                            TextButton(
                                onClick = { showErrorDetails = !showErrorDetails },
                                modifier = Modifier
                                    .tvFocusStyle(RoundedCornerShape(8.dp))
                                    .testTag("torrent_connect_show_details_toggle"),
                            ) {
                                Icon(
                                    imageVector = if (showErrorDetails) {
                                        Icons.Outlined.ExpandLess
                                    } else {
                                        Icons.Outlined.ExpandMore
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(
                                        if (showErrorDetails) {
                                            R.string.assistant_error_hide_details
                                        } else {
                                            R.string.assistant_error_show_details
                                        },
                                    ),
                                )
                            }
                            if (showErrorDetails) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("torrent_connect_error_details"),
                                ) {
                                    Text(
                                        text = rawDetails,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedButton(
                                onClick = handleCancel,
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("torrent_connect_cancel_button"),
                            ) {
                                Text(stringResource(R.string.action_cancel))
                            }
                            Button(
                                onClick = {
                                    showErrorDetails = false
                                    viewModel.retry()
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .focusRequester(retryFocusRequester)
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("torrent_connect_retry_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.player_retry))
                            }
                        }
                    } else {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp),
                        )

                        Text(
                            text = stringResource(R.string.torrent_connecting_title),
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                        )

                        if (uiState.title.isNotBlank()) {
                            Text(
                                text = uiState.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }

                        val stageLabel = when (uiState.stage) {
                            ConnectingStage.CREATING_TORRENT ->
                                stringResource(
                                    R.string.torrent_stage_creating,
                                    uiState.hostOnly.ifBlank { stringResource(R.string.streaming_server_host_fallback) },
                                )
                            ConnectingStage.WAITING_FOR_PEERS ->
                                stringResource(R.string.torrent_stage_waiting_peers, uiState.elapsedSeconds)
                            ConnectingStage.BUFFERING ->
                                stringResource(R.string.torrent_stage_buffering)
                            ConnectingStage.READY ->
                                stringResource(R.string.torrent_stage_starting_player)
                            ConnectingStage.ERROR -> ""
                        }
                        Text(
                            text = stageLabel,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )

                        if (uiState.selectedFilename.isNotBlank()) {
                            Text(
                                text = uiState.selectedFilename,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }

                        LinearProgressIndicator(
                            progress = { (uiState.bufferedPercent / 100f).coerceIn(0f, 1f) },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            StatPill(
                                label = stringResource(R.string.torrent_stat_peers),
                                value = if (uiState.swarmSize > uiState.peers) {
                                    "${uiState.peers}/${uiState.swarmSize}"
                                } else {
                                    uiState.peers.toString()
                                },
                                testTag = "torrent_stat_peers",
                            )
                            StatPill(
                                label = stringResource(R.string.torrent_stat_speed),
                                value = formatSpeed(uiState.downloadSpeedBytesPerSec),
                                testTag = "torrent_stat_speed",
                            )
                            StatPill(
                                label = stringResource(R.string.torrent_stat_buffered),
                                value = "${uiState.bufferedPercent}%",
                                testTag = "torrent_stat_buffered",
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = handleCancel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .focusRequester(cancelFocusRequester)
                                .tvFocusStyle(RoundedCornerShape(50))
                                .testTag("torrent_connect_cancel_button"),
                        ) {
                            Text(stringResource(R.string.action_cancel))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatPill(
    label: String,
    value: String,
    testTag: String,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.testTag(testTag),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

internal fun formatSpeed(bytesPerSec: Long): String {
    val safe = bytesPerSec.coerceAtLeast(0L)
    return when {
        safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB/s", safe / (1024.0 * 1024.0))
        safe >= 1024L -> String.format(Locale.US, "%.0f KB/s", safe / 1024.0)
        else -> "$safe B/s"
    }
}
