package com.example.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.settings.data.BufferSizePreset
import com.example.settings.data.HistoryRetention
import com.example.streaming.StreamingServerStatus
import com.example.vpn.WarpRoutingMode
import com.example.vpn.WarpTunnelStatus
import com.example.ui.theme.LocalTvFocusRegistry
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateToPlaylists: () -> Unit,
    onNavigateToGroups: () -> Unit = {},
    onNavigateToAddons: () -> Unit,
    onNavigateToStreamingServer: () -> Unit = {},
    onNavigateToWarpSettings: () -> Unit = {},
    onNavigateToPlaybackSettings: () -> Unit,
    onNavigateToGuideSettings: () -> Unit,
    onNavigateToAppearanceSettings: () -> Unit = {},
    onNavigateToHistorySettings: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tvModeState = LocalTvModeState.current
    val tvFocusRegistry = LocalTvFocusRegistry.current
    val initialFocusRequester = remember { FocusRequester() }
    var initialFocusApplied by rememberSaveable { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(18.dp)
    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

    RegisterTvInitialFocus(
        key = "settings_screen",
        focusRequester = initialFocusRequester,
        label = "settings_playlists_item",
        enabled = tvModeState.isTvMode,
    )

    DisposableEffect(tvFocusRegistry) {
        tvFocusRegistry.contentEntryFocusRequester = initialFocusRequester
        onDispose {
            if (tvFocusRegistry.contentEntryFocusRequester === initialFocusRequester) {
                tvFocusRegistry.contentEntryFocusRequester = null
            }
        }
    }

    LaunchedEffect(tvModeState.isTvMode) {
        if (!tvModeState.isTvMode || initialFocusApplied) return@LaunchedEffect
        if (tvFocusRegistry.userMovedFocus || tvFocusRegistry.focusedItemName != null) {
            initialFocusApplied = true
            return@LaunchedEffect
        }
        val requested = initialFocusRequester.requestFocusSafely()
        if (requested) {
            initialFocusApplied = true
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp)
            .testTag("settings_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val playlistSubtitle = when (uiState.playlistCount) {
                0 -> stringResource(R.string.settings_playlists_empty)
                1 -> stringResource(R.string.settings_playlists_count_one)
                else -> stringResource(R.string.settings_playlists_count_many, uiState.playlistCount)
            }

            Surface(
                onClick = onNavigateToPlaylists,
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .focusRequester(initialFocusRequester)
                    .tvFocusStyle(shape = cardShape, focusLabel = "settings_playlists_item")
                    .testTag("settings_playlists_item"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.PlaylistPlay,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_playlists_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = playlistSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            Surface(
                onClick = onNavigateToGroups,
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(shape = cardShape, focusLabel = "settings_groups_item")
                    .testTag("settings_groups_item"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_groups_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(R.string.settings_groups_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            val addonsSubtitle = when (uiState.addonCount) {
                0 -> stringResource(R.string.settings_addons_empty)
                1 -> stringResource(R.string.settings_addons_count_one)
                else -> stringResource(R.string.settings_addons_count_many, uiState.addonCount)
            }

            Surface(
                onClick = onNavigateToAddons,
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(shape = cardShape, focusLabel = "settings_addons_item")
                    .testTag("settings_addons_item"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_addons_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = addonsSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            val streamingState = uiState.streamingServerState
            val hostLabel = streamingState.hostOnly.ifBlank {
                stringResource(R.string.streaming_server_host_fallback)
            }
            val streamingSummary = when (streamingState.status) {
                StreamingServerStatus.DISABLED -> stringResource(R.string.settings_streaming_server_off)
                StreamingServerStatus.NOT_CONFIGURED -> stringResource(R.string.settings_streaming_server_not_configured)
                StreamingServerStatus.CHECKING -> stringResource(R.string.streaming_server_checking_host, hostLabel)
                StreamingServerStatus.CONNECTED -> if (streamingState.isBuiltIn) {
                    stringResource(R.string.settings_streaming_server_builtin_ready)
                } else {
                    stringResource(R.string.streaming_server_connected_host, hostLabel)
                }
                StreamingServerStatus.ERROR -> if (streamingState.hostOnly.isNotBlank()) {
                    stringResource(R.string.settings_streaming_server_error_host, streamingState.hostOnly)
                } else {
                    stringResource(R.string.settings_streaming_server_error)
                }
            }

            Surface(
                onClick = onNavigateToStreamingServer,
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(shape = cardShape, focusLabel = "settings_streaming_server_item")
                    .testTag("settings_streaming_server_item"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Dns,
                        contentDescription = null,
                        tint = if (streamingState.isConnected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.streaming_server_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = streamingSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (streamingState.isConnected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            val warpState = uiState.warpVpnState
            val warpScopeLabel = if (warpState.routingMode == WarpRoutingMode.APP_ONLY) {
                stringResource(R.string.warp_scope_app_only)
            } else {
                stringResource(R.string.warp_scope_entire_device)
            }
            val warpSummary = when (warpState.status) {
                WarpTunnelStatus.CONNECTED -> stringResource(
                    R.string.settings_warp_connected_summary,
                    warpScopeLabel,
                )
                WarpTunnelStatus.REGISTERING,
                WarpTunnelStatus.CONNECTING,
                -> stringResource(R.string.settings_warp_connecting_summary)
                WarpTunnelStatus.ERROR -> stringResource(R.string.settings_warp_error_summary)
                WarpTunnelStatus.DISCONNECTED -> stringResource(R.string.settings_warp_disconnected_summary)
            }

            Surface(
                onClick = onNavigateToWarpSettings,
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(shape = cardShape, focusLabel = "settings_warp_item")
                    .testTag("settings_warp_item"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = if (warpState.isConnected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_warp_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = warpSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (warpState.isConnected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            val bufferLabel = when (uiState.playbackSettings.bufferSize) {
                BufferSizePreset.SMALL -> stringResource(R.string.playback_buffer_small)
                BufferSizePreset.MEDIUM -> stringResource(R.string.playback_buffer_medium)
                BufferSizePreset.LARGE -> stringResource(R.string.playback_buffer_large)
                BufferSizePreset.LARGE_HIGH_BITRATE -> stringResource(R.string.playback_buffer_large_high_bitrate)
            }
            val userAgentSummary = if (uiState.playbackSettings.customUserAgent.isBlank()) {
                stringResource(R.string.settings_playback_default_ua)
            } else {
                uiState.playbackSettings.customUserAgent
            }

            Surface(
                onClick = onNavigateToPlaybackSettings,
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(shape = cardShape, focusLabel = "settings_playback_item")
                    .testTag("settings_playback_item"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_playback_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(
                                R.string.settings_playback_summary,
                                bufferLabel,
                                userAgentSummary,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            val shiftHours = uiState.guideSettings.timeShiftHours
            val shiftSummary = when {
                shiftHours > 0 -> stringResource(R.string.guide_shift_positive, shiftHours)
                shiftHours < 0 -> stringResource(R.string.guide_shift_negative, shiftHours)
                else -> "0h"
            }
            val programsSummary = stringResource(
                R.string.settings_guide_programs_count,
                uiState.guideProgrammeCount,
            )

            Surface(
                onClick = onNavigateToGuideSettings,
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(shape = cardShape, focusLabel = "settings_guide_item")
                    .testTag("settings_guide_item"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_guide_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(
                                R.string.settings_guide_summary,
                                shiftSummary,
                                programsSummary,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            Surface(
                onClick = onNavigateToAppearanceSettings,
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(shape = cardShape, focusLabel = "settings_appearance_item")
                    .testTag("settings_appearance_item"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Layers,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_appearance_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = stringResource(
                                R.string.settings_appearance_summary,
                                uiState.appearanceSettings.sidePanelOpacityPercent,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            val retentionLabel = when (uiState.historySettings.retention) {
                HistoryRetention.THIRTY_DAYS -> stringResource(R.string.history_retention_30_days)
                HistoryRetention.NINETY_DAYS -> stringResource(R.string.history_retention_90_days)
                HistoryRetention.FOREVER -> stringResource(R.string.history_retention_forever)
            }
            val historySummary = if (uiState.historySettings.isPaused) {
                stringResource(R.string.settings_history_summary_paused, retentionLabel)
            } else {
                stringResource(R.string.settings_history_summary_active, retentionLabel)
            }

            Surface(
                onClick = onNavigateToHistorySettings,
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(shape = cardShape, focusLabel = "settings_history_item")
                    .testTag("settings_history_item"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_history_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = historySummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                    )
                }
            }

            val isAssistantConfigured = uiState.isAssistantConfigured
            val assistantEnabled = isAssistantConfigured && uiState.assistantSettings.isEnabled
            val assistantSummary = if (!isAssistantConfigured) {
                stringResource(R.string.settings_assistant_not_configured)
            } else if (assistantEnabled) {
                stringResource(R.string.settings_assistant_enabled_summary)
            } else {
                stringResource(R.string.settings_assistant_disabled_summary)
            }

            Surface(
                onClick = {
                    if (isAssistantConfigured) {
                        viewModel.setAssistantEnabled(!assistantEnabled)
                    }
                },
                enabled = isAssistantConfigured,
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(shape = cardShape, focusLabel = "settings_assistant_item")
                    .testTag("settings_assistant_item"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        tint = if (assistantEnabled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_assistant_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = assistantSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (isAssistantConfigured) {
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = assistantEnabled,
                            onCheckedChange = viewModel::setAssistantEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary,
                                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                            ),
                            modifier = Modifier
                                .focusProperties { canFocus = false }
                                .testTag("settings_assistant_switch"),
                        )
                    }
                }
            }

            val forceTvMode = uiState.developerSettings.forceTvMode
            Surface(
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("settings_developer_card"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_developer_title),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Surface(
                        onClick = { viewModel.setForceTvMode(!forceTvMode) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(RoundedCornerShape(14.dp), focusLabel = "settings_force_tv_mode_item")
                            .testTag("settings_force_tv_mode_item"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeveloperMode,
                                contentDescription = null,
                                tint = if (forceTvMode) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                },
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_force_tv_mode_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = stringResource(R.string.settings_force_tv_mode_summary),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = forceTvMode,
                                onCheckedChange = viewModel::setForceTvMode,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                                ),
                                modifier = Modifier
                                    .focusProperties { canFocus = false }
                                    .testTag("settings_force_tv_mode_switch"),
                            )
                        }
                    }

                    val showFocusDebug = uiState.developerSettings.showFocusDebug
                    Surface(
                        onClick = { viewModel.setShowFocusDebug(!showFocusDebug) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(RoundedCornerShape(14.dp), focusLabel = "settings_show_focus_debug_item")
                            .testTag("settings_show_focus_debug_item"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = if (showFocusDebug) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.tertiary
                                },
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.settings_show_focus_debug_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                Text(
                                    text = stringResource(R.string.settings_show_focus_debug_summary),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = showFocusDebug,
                                onCheckedChange = viewModel::setShowFocusDebug,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                                ),
                                modifier = Modifier
                                    .focusProperties { canFocus = false }
                                    .testTag("settings_show_focus_debug_switch"),
                            )
                        }
                    }

                    if (uiState.hiddenChannelCount > 0) {
                        OutlinedButton(
                            onClick = viewModel::unhideAllChannels,
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(RoundedCornerShape(50), focusLabel = "settings_restore_hidden_channels")
                                .testTag("settings_restore_hidden_channels_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    R.string.settings_restore_hidden_channels,
                                    uiState.hiddenChannelCount,
                                ),
                            )
                        }
                    }
                }
            }

            Surface(
                shape = cardShape,
                color = MaterialTheme.colorScheme.surface,
                border = cardBorder,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(24.dp),
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_about_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.settings_about_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(72.dp))
        }
    }
}
