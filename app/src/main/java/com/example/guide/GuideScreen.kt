package com.example.guide

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.database.ChannelEntity
import com.example.guide.data.DisplayProgramme
import com.example.live.ChannelLogo
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalTvFocusMemory
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.math.max
import kotlin.math.roundToInt

private const val MINUTE_MS = 60_000L
private const val HALF_HOUR_MS = 1_800_000L
private const val DP_PER_MINUTE = 3f // 1 minute = 3dp -> 30 mins = 90dp, 1 hour = 180dp

@Composable
fun GuideScreen(
    viewModel: GuideViewModel,
    onChannelClick: (Long) -> Unit,
    onNavigateToPlaylists: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val tvModeState = LocalTvModeState.current
    val focusMemory = LocalTvFocusMemory.current
    val isWideScreen = adaptiveInfo.isWideScreen || tvModeState.isTvMode

    val sharedHorizontalScrollState = rememberScrollState()
    val verticalListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val emptyPlaylistsFocusRequester = remember { FocusRequester() }
    val toolbarFocusRequester = remember { FocusRequester() }
    val restoredItemFocusRequester = remember { FocusRequester() }
    val restoredFocusKey = focusMemory.getLastFocused("guide_item")

    val channelColumnWidth = when {
        tvModeState.isTvMode -> 256.dp
        isWideScreen -> 210.dp
        else -> 136.dp
    }
    val totalTimelineMinutes = uiState.timelineDurationHours * 60
    val totalTimelineWidthDp = (totalTimelineMinutes * DP_PER_MINUTE).dp

    if (tvModeState.isTvMode) {
        if (uiState.channels.isEmpty() && !uiState.isLoadingChannels) {
            RegisterTvInitialFocus(
                key = "guide_empty",
                focusRequester = emptyPlaylistsFocusRequester,
                label = "guide_open_playlists_button",
            )
        } else if (!uiState.isLoadingChannels) {
            RegisterTvInitialFocus(
                key = "guide_toolbar",
                focusRequester = toolbarFocusRequester,
                label = "guide_jump_to_now_button",
            )
        }
    }

    LaunchedEffect(tvModeState.isTvMode, uiState.channels.isEmpty(), uiState.isLoadingChannels) {
        if (!tvModeState.isTvMode || uiState.isLoadingChannels) return@LaunchedEffect
        if (uiState.channels.isEmpty()) {
            emptyPlaylistsFocusRequester.requestFocusSafely()
        } else if (restoredFocusKey != null) {
            if (!restoredItemFocusRequester.requestFocusSafely()) {
                toolbarFocusRequester.requestFocusSafely()
            }
        } else {
            toolbarFocusRequester.requestFocusSafely()
        }
    }

    // Auto-scroll horizontally when "Jump to now" or initial load happens
    LaunchedEffect(uiState.jumpToNowTrigger, uiState.timelineStartMs) {
        val nowMs = uiState.currentTimeMs
        val startMs = uiState.timelineStartMs
        val endMs = startMs + uiState.timelineDurationHours * 3_600_000L
        if (nowMs in startMs..endMs) {
            val minutesFromStart = (nowMs - startMs).toFloat() / MINUTE_MS
            // Position the "now" line approximately 120dp from the left edge of the grid
            val targetScrollDp = max(0f, minutesFromStart * DP_PER_MINUTE - 120f)
            val targetScrollPx = with(density) { targetScrollDp.dp.roundToPx() }
            sharedHorizontalScrollState.animateScrollTo(targetScrollPx)
        }
    }

    // Pagination for vertical channel list
    LaunchedEffect(verticalListState, uiState.channels.isNotEmpty()) {
        snapshotFlow {
            val layoutInfo = verticalListState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible to totalItems
        }.distinctUntilChanged().collect { (lastVisible, totalItems) ->
            if (totalItems > 0 && lastVisible >= totalItems - 10) {
                viewModel.loadMoreChannels()
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("guide_screen"),
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                // Top Sync indicator
                if (uiState.syncStatus.isSyncing) {
                    LinearProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("guide_sync_progress"),
                    )
                }

                // Error banner
                val syncError = uiState.syncStatus.lastErrorMessage
                if (syncError != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = syncError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            TextButton(onClick = viewModel::clearSyncError) {
                                Text(
                                    text = stringResource(R.string.action_dismiss),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }

                // Guide Toolbar
                GuideControlToolbar(
                    searchQuery = uiState.searchQuery,
                    matchedOnly = uiState.matchedOnly,
                    timeShiftHours = uiState.timeShiftHours,
                    isSyncing = uiState.syncStatus.isSyncing,
                    jumpToNowFocusRequester = toolbarFocusRequester,
                    onSearchQueryChange = viewModel::onSearchQueryChange,
                    onToggleMatchedOnly = viewModel::onToggleMatchedOnly,
                    onJumpToNow = viewModel::jumpToNow,
                    onEarlierClick = { viewModel.shiftTimeline(-6) },
                    onLaterClick = { viewModel.shiftTimeline(6) },
                    onRefreshGuide = viewModel::refreshGuide,
                )

                if (uiState.channels.isEmpty() && !uiState.isLoadingChannels) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AccessTime,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(54.dp),
                            )
                            Text(
                                text = if (uiState.searchQuery.isNotBlank() || uiState.matchedOnly) {
                                    stringResource(R.string.live_no_matching_channels)
                                } else {
                                    stringResource(R.string.guide_empty_no_channels_title)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(R.string.guide_empty_no_channels_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.widthIn(max = 420.dp),
                            )
                            Button(
                                onClick = onNavigateToPlaylists,
                                modifier = Modifier
                                    .focusRequester(emptyPlaylistsFocusRequester)
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("guide_open_playlists_button"),
                            ) {
                                Text(stringResource(R.string.live_open_playlists))
                            }
                        }
                    }
                } else {
                    // Sticky timeline header (Channels label + Horizontal Time Axis)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .width(channelColumnWidth)
                                .padding(start = 12.dp, end = 6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.live_title),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                                maxLines = 1,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(sharedHorizontalScrollState),
                        ) {
                            TimelineTimeHeaderRow(
                                timelineStartMs = uiState.timelineStartMs,
                                durationHours = uiState.timelineDurationHours,
                                totalWidthDp = totalTimelineWidthDp,
                                currentTimeMs = uiState.currentTimeMs,
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    )

                    // Channels LazyColumn with synchronized horizontal rows
                    LazyColumn(
                        state = verticalListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("guide_timeline_list"),
                        contentPadding = PaddingValues(bottom = 84.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(
                            items = uiState.channels,
                            key = { it.id },
                        ) { channel ->
                            val programmes = uiState.programmesByChannelId[channel.id].orEmpty()
                            GuideChannelRow(
                                channel = channel,
                                programmes = programmes,
                                timelineStartMs = uiState.timelineStartMs,
                                timelineDurationHours = uiState.timelineDurationHours,
                                totalWidthDp = totalTimelineWidthDp,
                                currentTimeMs = uiState.currentTimeMs,
                                channelColumnWidth = channelColumnWidth,
                                isTvMode = tvModeState.isTvMode,
                                sharedHorizontalScrollState = sharedHorizontalScrollState,
                                restoredFocusKey = restoredFocusKey,
                                restoredFocusRequester = restoredItemFocusRequester,
                                onFocusRecorded = { itemKey ->
                                    focusMemory.recordFocus("guide_item", itemKey)
                                },
                                onChannelClick = { onChannelClick(channel.id) },
                                onFixMatchClick = { viewModel.openMatchPicker(channel) },
                                onProgrammeClick = { programme ->
                                    viewModel.selectProgramme(channel, programme)
                                },
                            )
                        }

                        if (uiState.isLoadingChannels) {
                            item(key = "loading_more_channels") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(28.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Side details panel on wide screens (tablets / foldables)
            if (isWideScreen && uiState.selectedProgramme != null && uiState.selectedProgrammeChannel != null) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                )
                Box(
                    modifier = Modifier
                        .width(380.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.surface)
                        .testTag("guide_side_details_panel"),
                ) {
                    ProgrammeDetailsContent(
                        channel = uiState.selectedProgrammeChannel!!,
                        programme = uiState.selectedProgramme!!,
                        currentTimeMs = uiState.currentTimeMs,
                        onWatchClick = {
                            val id = uiState.selectedProgrammeChannel!!.id
                            viewModel.dismissProgrammeDetails()
                            onChannelClick(id)
                        },
                        onFixMatchClick = {
                            val ch = uiState.selectedProgrammeChannel!!
                            viewModel.dismissProgrammeDetails()
                            viewModel.openMatchPicker(ch)
                        },
                        onDismiss = viewModel::dismissProgrammeDetails,
                    )
                }
            }
        }

        // Bottom sheet details on compact screens (phones / fold cover)
        if (!isWideScreen && uiState.selectedProgramme != null && uiState.selectedProgrammeChannel != null) {
            ProgrammeDetailsBottomSheet(
                channel = uiState.selectedProgrammeChannel!!,
                programme = uiState.selectedProgramme!!,
                currentTimeMs = uiState.currentTimeMs,
                onWatchClick = {
                    val id = uiState.selectedProgrammeChannel!!.id
                    viewModel.dismissProgrammeDetails()
                    onChannelClick(id)
                },
                onFixMatchClick = {
                    val ch = uiState.selectedProgrammeChannel!!
                    viewModel.dismissProgrammeDetails()
                    viewModel.openMatchPicker(ch)
                },
                onDismiss = viewModel::dismissProgrammeDetails,
            )
        }

        // Manual channel match dialog
        val matchTarget = uiState.matchTargetChannel
        if (matchTarget != null) {
            ChannelMatchDialog(
                channel = matchTarget,
                candidates = uiState.matchCandidates,
                onSearchQueryChange = viewModel::searchGuideChannels,
                onSelectGuideChannel = viewModel::selectManualGuideMatch,
                onResetToAuto = viewModel::resetMatchToAuto,
                onDismiss = viewModel::dismissMatchPicker,
            )
        }
    }
}

@Composable
private fun GuideControlToolbar(
    searchQuery: String,
    matchedOnly: Boolean,
    timeShiftHours: Int,
    isSyncing: Boolean,
    jumpToNowFocusRequester: FocusRequester,
    onSearchQueryChange: (String) -> Unit,
    onToggleMatchedOnly: () -> Unit,
    onJumpToNow: () -> Unit,
    onEarlierClick: () -> Unit,
    onLaterClick: () -> Unit,
    onRefreshGuide: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.guide_search_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Outlined.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchQueryChange("") },
                                modifier = Modifier.tvFocusStyle(CircleShape),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Clear,
                                    contentDescription = stringResource(R.string.action_clear),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    shape = RoundedCornerShape(14.dp),
                    colors = pureStreamTextFieldColors(),
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusStyle(RoundedCornerShape(14.dp), focusedScale = 1.01f)
                        .testTag("guide_search_input"),
                )

                FilterChip(
                    selected = matchedOnly,
                    onClick = onToggleMatchedOnly,
                    label = { Text(stringResource(R.string.guide_filter_matched_only)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(8.dp))
                        .testTag("guide_filter_matched_chip"),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onEarlierClick,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(RoundedCornerShape(12.dp))
                            .testTag("guide_prev_window_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.guide_prev_window))
                    }

                    Button(
                        onClick = onJumpToNow,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .focusRequester(jumpToNowFocusRequester)
                            .tvFocusStyle(RoundedCornerShape(12.dp), focusLabel = "guide_jump_to_now_button")
                            .testTag("guide_jump_to_now_button"),
                    ) {
                        Text(stringResource(R.string.guide_jump_to_now))
                    }

                    OutlinedButton(
                        onClick = onLaterClick,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(RoundedCornerShape(12.dp))
                            .testTag("guide_next_window_button"),
                    ) {
                        Text(stringResource(R.string.guide_next_window))
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    if (timeShiftHours != 0) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                        ) {
                            Text(
                                text = if (timeShiftHours > 0) "+${timeShiftHours}h" else "${timeShiftHours}h",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onRefreshGuide,
                    enabled = !isSyncing,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(CircleShape)
                        .testTag("guide_refresh_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.guide_refresh_button),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineTimeHeaderRow(
    timelineStartMs: Long,
    durationHours: Long,
    totalWidthDp: Dp,
    currentTimeMs: Long,
) {
    val totalHalfHours = (durationHours * 2).toInt()
    val halfHourWidthDp = (30 * DP_PER_MINUTE).dp

    Box(
        modifier = Modifier
            .width(totalWidthDp)
            .height(34.dp),
    ) {
        Row(modifier = Modifier.fillMaxSize()) {
            for (i in 0 until totalHalfHours) {
                val blockStartMs = timelineStartMs + i * HALF_HOUR_MS
                val timeLabel = remember(blockStartMs) {
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(blockStartMs))
                }
                Box(
                    modifier = Modifier
                        .width(halfHourWidthDp)
                        .fillMaxHeight()
                        .padding(horizontal = 4.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }

        // Draw "Now" indicator line
        val timelineEndMs = timelineStartMs + durationHours * 3_600_000L
        if (currentTimeMs in timelineStartMs..timelineEndMs) {
            val minutesFromStart = (currentTimeMs - timelineStartMs).toFloat() / MINUTE_MS
            val xOffsetDp = (minutesFromStart * DP_PER_MINUTE).dp
            Box(
                modifier = Modifier
                    .offset(x = xOffsetDp)
                    .width(2.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary)
                    .testTag("guide_now_line_header"),
            )
        }
    }
}

@Composable
private fun GuideChannelRow(
    channel: ChannelEntity,
    programmes: List<DisplayProgramme>,
    timelineStartMs: Long,
    timelineDurationHours: Long,
    totalWidthDp: Dp,
    currentTimeMs: Long,
    channelColumnWidth: Dp,
    isTvMode: Boolean,
    sharedHorizontalScrollState: ScrollState,
    restoredFocusKey: String?,
    restoredFocusRequester: FocusRequester,
    onFocusRecorded: (String) -> Unit,
    onChannelClick: () -> Unit,
    onFixMatchClick: () -> Unit,
    onProgrammeClick: (DisplayProgramme) -> Unit,
) {
    val timelineEndMs = timelineStartMs + timelineDurationHours * 3_600_000L
    val rowShape = RoundedCornerShape(12.dp)
    val channelFocusKey = "ch_${channel.id}"
    val rowHeight = if (isTvMode) 80.dp else 68.dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
            .testTag("guide_channel_row_${channel.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Sticky Left Channel Header
        Surface(
            onClick = onChannelClick,
            shape = rowShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier
                .width(channelColumnWidth)
                .fillMaxHeight()
                .padding(start = 12.dp, end = 6.dp)
                .then(
                    if (restoredFocusKey == channelFocusKey) {
                        Modifier.focusRequester(restoredFocusRequester)
                    } else {
                        Modifier
                    },
                )
                .tvFocusStyle(
                    shape = rowShape,
                    focusLabel = "guide_ch_${channel.name}",
                    onFocused = { onFocusRecorded(channelFocusKey) },
                ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChannelLogo(
                    logoUrl = channel.logoUrl,
                    channelName = channel.name,
                    modifier = Modifier.size(34.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (channel.groupTitle.isNotBlank()) {
                        Text(
                            text = channel.groupTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = onFixMatchClick,
                    modifier = Modifier
                        .size(28.dp)
                        .tvFocusStyle(CircleShape)
                        .testTag("guide_channel_fix_match_${channel.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Build,
                        contentDescription = stringResource(R.string.guide_fix_match),
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        // Horizontal Programmes Timeline Row (Synchronized via sharedHorizontalScrollState)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .horizontalScroll(sharedHorizontalScrollState),
        ) {
            Box(
                modifier = Modifier
                    .width(totalWidthDp)
                    .fillMaxHeight(),
            ) {
                // Render continuous program blocks spanning timeline window
                ProgrammesTimelineTrack(
                    programmes = programmes,
                    timelineStartMs = timelineStartMs,
                    timelineEndMs = timelineEndMs,
                    currentTimeMs = currentTimeMs,
                    restoredFocusKey = restoredFocusKey,
                    restoredFocusRequester = restoredFocusRequester,
                    onFocusRecorded = onFocusRecorded,
                    onProgrammeClick = onProgrammeClick,
                )

                // Vertical "Now" line overlay for this row
                if (currentTimeMs in timelineStartMs..timelineEndMs) {
                    val minutesFromStart = (currentTimeMs - timelineStartMs).toFloat() / MINUTE_MS
                    val xOffsetDp = (minutesFromStart * DP_PER_MINUTE).dp
                    Box(
                        modifier = Modifier
                            .offset(x = xOffsetDp)
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.9f))
                            .testTag("guide_now_line_row"),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgrammesTimelineTrack(
    programmes: List<DisplayProgramme>,
    timelineStartMs: Long,
    timelineEndMs: Long,
    currentTimeMs: Long,
    restoredFocusKey: String?,
    restoredFocusRequester: FocusRequester,
    onFocusRecorded: (String) -> Unit,
    onProgrammeClick: (DisplayProgramme) -> Unit,
) {
    if (programmes.isEmpty()) {
        val totalMinutes = (timelineEndMs - timelineStartMs).toFloat() / MINUTE_MS
        val fullWidthDp = (totalMinutes * DP_PER_MINUTE).dp
        EmptyProgramCell(
            widthDp = fullWidthDp,
            label = stringResource(R.string.guide_no_program_info),
        )
        return
    }

    // Sort programmes chronologically and trim to [timelineStartMs, timelineEndMs]
    val sorted = remember(programmes, timelineStartMs, timelineEndMs) {
        programmes
            .filter { it.endTimeMs > timelineStartMs && it.startTimeMs < timelineEndMs }
            .sortedBy { it.startTimeMs }
    }

    if (sorted.isEmpty()) {
        val totalMinutes = (timelineEndMs - timelineStartMs).toFloat() / MINUTE_MS
        val fullWidthDp = (totalMinutes * DP_PER_MINUTE).dp
        EmptyProgramCell(
            widthDp = fullWidthDp,
            label = stringResource(R.string.guide_no_program_info),
        )
        return
    }

    Row(modifier = Modifier.fillMaxHeight()) {
        var cursorMs = timelineStartMs

        for (prog in sorted) {
            val clampedStart = max(cursorMs, prog.startTimeMs)
            val clampedEnd = minOf(timelineEndMs, prog.endTimeMs)

            // Fill gap before program if any
            if (clampedStart > cursorMs) {
                val gapMinutes = (clampedStart - cursorMs).toFloat() / MINUTE_MS
                if (gapMinutes > 0.5f) {
                    EmptyProgramCell(
                        widthDp = (gapMinutes * DP_PER_MINUTE).dp,
                        label = stringResource(R.string.guide_no_program_info),
                    )
                }
            }

            val durationMinutes = (clampedEnd - clampedStart).toFloat() / MINUTE_MS
            if (durationMinutes > 0.5f) {
                val cellWidthDp = (durationMinutes * DP_PER_MINUTE).dp
                val isAiringNow = currentTimeMs in prog.startTimeMs..prog.endTimeMs
                val progKey = "prog_${prog.id}"
                ProgrammeCell(
                    programme = prog,
                    widthDp = cellWidthDp,
                    isAiringNow = isAiringNow,
                    modifier = if (restoredFocusKey == progKey) {
                        Modifier.focusRequester(restoredFocusRequester)
                    } else {
                        Modifier
                    },
                    onFocused = { onFocusRecorded(progKey) },
                    onClick = { onProgrammeClick(prog) },
                )
            }
            cursorMs = max(cursorMs, clampedEnd)
            if (cursorMs >= timelineEndMs) break
        }

        // Fill remaining gap at end of timeline
        if (cursorMs < timelineEndMs) {
            val trailingMinutes = (timelineEndMs - cursorMs).toFloat() / MINUTE_MS
            if (trailingMinutes > 0.5f) {
                EmptyProgramCell(
                    widthDp = (trailingMinutes * DP_PER_MINUTE).dp,
                    label = stringResource(R.string.guide_no_program_info),
                )
            }
        }
    }
}

@Composable
private fun ProgrammeCell(
    programme: DisplayProgramme,
    widthDp: Dp,
    isAiringNow: Boolean,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
) {
    val cellShape = RoundedCornerShape(10.dp)
    val timeRangeText = remember(programme.startTimeMs, programme.endTimeMs) {
        val df = DateFormat.getTimeInstance(DateFormat.SHORT)
        "${df.format(Date(programme.startTimeMs))} - ${df.format(Date(programme.endTimeMs))}"
    }

    Surface(
        onClick = onClick,
        shape = cellShape,
        color = if (isAiringNow) {
            PureStreamThemeTokens.colors.playerChipBackground
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (isAiringNow) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
        },
        modifier = modifier
            .width(widthDp)
            .fillMaxHeight()
            .padding(end = 4.dp)
            .tvFocusStyle(
                shape = cellShape,
                focusLabel = "guide_prog_${programme.title}",
                onFocused = onFocused,
            )
            .testTag("guide_program_cell_${programme.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = programme.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isAiringNow) FontWeight.Bold else FontWeight.Medium,
                    color = if (isAiringNow) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (isAiringNow) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Text(
                            text = stringResource(R.string.guide_now_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = timeRangeText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EmptyProgramCell(
    widthDp: Dp,
    label: String,
) {
    val cellShape = RoundedCornerShape(10.dp)
    Surface(
        shape = cellShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        modifier = Modifier
            .width(widthDp)
            .fillMaxHeight()
            .padding(end = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProgrammeDetailsBottomSheet(
    channel: ChannelEntity,
    programme: DisplayProgramme,
    currentTimeMs: Long,
    onWatchClick: () -> Unit,
    onFixMatchClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("guide_details_bottom_sheet"),
    ) {
        ProgrammeDetailsContent(
            channel = channel,
            programme = programme,
            currentTimeMs = currentTimeMs,
            onWatchClick = onWatchClick,
            onFixMatchClick = onFixMatchClick,
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun ProgrammeDetailsContent(
    channel: ChannelEntity,
    programme: DisplayProgramme,
    currentTimeMs: Long,
    onWatchClick: () -> Unit,
    onFixMatchClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tvModeState = LocalTvModeState.current
    val watchFocusRequester = remember { FocusRequester() }
    val isAiringNow = currentTimeMs in programme.startTimeMs..programme.endTimeMs
    val formattedTime = remember(programme.startTimeMs, programme.endTimeMs) {
        val df = DateFormat.getTimeInstance(DateFormat.SHORT)
        val dateDf = DateFormat.getDateInstance(DateFormat.SHORT)
        "${dateDf.format(Date(programme.startTimeMs))} • ${df.format(Date(programme.startTimeMs))} - ${df.format(Date(programme.endTimeMs))}"
    }

    RegisterTvInitialFocus(
        key = "guide_program_details",
        focusRequester = watchFocusRequester,
        label = "guide_detail_watch_button",
        enabled = tvModeState.isTvMode,
    )

    LaunchedEffect(programme.id, tvModeState.isTvMode) {
        if (tvModeState.isTvMode) {
            watchFocusRequester.requestFocusSafely()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelLogo(
                logoUrl = channel.logoUrl,
                channelName = channel.name,
                modifier = Modifier.size(44.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (channel.groupTitle.isNotBlank()) {
                    Text(
                        text = channel.groupTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (isAiringNow) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                ) {
                    Text(
                        text = stringResource(R.string.guide_now_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = programme.title,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = formattedTime,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            if (programme.category.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Text(
                        text = programme.category,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }

        Text(
            text = programme.description.ifBlank {
                stringResource(R.string.guide_no_program_description)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = onWatchClick,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .focusRequester(watchFocusRequester)
                    .tvFocusStyle(RoundedCornerShape(50))
                    .testTag("guide_detail_watch_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.guide_watch_channel))
            }

            OutlinedButton(
                onClick = onFixMatchClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(RoundedCornerShape(50))
                    .testTag("guide_detail_fix_match_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Build,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.guide_fix_match))
            }
        }
    }
}
