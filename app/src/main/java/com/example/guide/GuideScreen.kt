package com.example.guide

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.components.SidePanelGroupEntry
import com.example.ui.components.SidePanelGroupList
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.core.database.ChannelEntity
import com.example.core.database.ChannelGroupSummary
import com.example.guide.data.DisplayProgramme
import com.example.live.ChannelLogo
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.live.data.FAVORITES_GROUP_KEY
import com.example.live.data.RECENTS_GROUP_KEY
import com.example.settings.data.GuideRowSize
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalTvFocusMemory
import com.example.ui.theme.LocalTvFocusRegistry
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.onTvLongPressOrMenu
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private const val MINUTE_MS = 60_000L
private const val HALF_HOUR_MS = 1_800_000L

@Composable
fun GuideScreen(
    viewModel: GuideViewModel,
    onChannelClick: (Long) -> Unit,
    onNavigateToPlaylists: () -> Unit,
    onRequestOpenSidebar: () -> Unit = {},
    isSidebarRevealed: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val previewPlayer by viewModel.previewPlayer.collectAsStateWithLifecycle()
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val tvModeState = LocalTvModeState.current
    val focusMemory = LocalTvFocusMemory.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val sharedHorizontalScrollState = rememberScrollState()
    val verticalListState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    val emptyPlaylistsFocusRequester = remember { FocusRequester() }
    val initialCellFocusRequester = remember { FocusRequester() }
    val restoredCellFocusRequester = remember { FocusRequester() }
    val restoredFocusKey = focusMemory.getLastFocused("guide_item")

    var isOptionsPanelOpen by remember { mutableStateOf(false) }
    var optionsTargetChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    var timelineViewportWidthPx by remember { mutableIntStateOf(0) }
    var isGroupPanelOpen by remember { mutableStateOf(false) }

    val isSidebarRevealed = isSidebarRevealed
    LaunchedEffect(isSidebarRevealed) {
        if (isSidebarRevealed) {
            isGroupPanelOpen = false
        }
    }

    BackHandler(enabled = tvModeState.isTvMode && isGroupPanelOpen) {
        isGroupPanelOpen = false
        onRequestOpenSidebar()
    }

    BackHandler(enabled = tvModeState.isTvMode && !isGroupPanelOpen && !isSidebarRevealed) {
        isGroupPanelOpen = true
    }

    var hasAppliedInitialFocus by remember {
        mutableStateOf(false)
    }
    val tvFocusRegistry = LocalTvFocusRegistry.current

    DisposableEffect(initialCellFocusRequester) {
        tvFocusRegistry.contentEntryFocusRequester = initialCellFocusRequester
        onDispose {
            if (tvFocusRegistry.contentEntryFocusRequester === initialCellFocusRequester) {
                tvFocusRegistry.contentEntryFocusRequester = null
            }
        }
    }

    // Release preview player when host stops or leaves the Guide screen
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.onHostStopped()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.releasePreviewPlayer()
        }
    }

    // Resolve live focused channel & programme (with clean fallbacks before first focus arrives)
    val effectiveFocusedChannel = remember(uiState.channels, uiState.focusedChannelId, uiState.initialFocusChannelId) {
        uiState.channels.firstOrNull { it.id == uiState.focusedChannelId }
            ?: uiState.channels.firstOrNull { it.id == uiState.initialFocusChannelId }
            ?: uiState.channels.firstOrNull()
    }
    val effectiveFocusedProgramme = remember(
        uiState.focusedProgramme,
        uiState.focusedChannelId,
        effectiveFocusedChannel,
        uiState.programmesByChannelId,
        uiState.currentTimeMs,
    ) {
        if (uiState.focusedChannelId != null && uiState.focusedChannelId == effectiveFocusedChannel?.id) {
            uiState.focusedProgramme
        } else {
            val ch = effectiveFocusedChannel
            if (ch != null) {
                val list = uiState.programmesByChannelId[ch.id].orEmpty()
                list.firstOrNull { uiState.currentTimeMs in it.startTimeMs until it.endTimeMs }
                    ?: list.firstOrNull()
            } else {
                null
            }
        }
    }

    // Initial focus registration
    if (tvModeState.isTvMode) {
        if (uiState.channels.isEmpty() && !uiState.isLoadingChannels) {
            RegisterTvInitialFocus(
                key = "guide_empty",
                focusRequester = emptyPlaylistsFocusRequester,
                label = "guide_open_playlists_button",
            )
        } else if (uiState.channels.isNotEmpty() && !uiState.isLoadingChannels) {
            RegisterTvInitialFocus(
                key = "guide_grid",
                focusRequester = initialCellFocusRequester,
                label = "guide_initial_cell",
            )
        }
    }

    // Request initial focus on last-watched channel's current program (or first channel), or restored focus
    LaunchedEffect(
        tvModeState.isTvMode,
        uiState.channels,
        uiState.programmesByChannelId,
        uiState.isLoadingChannels,
        uiState.initialFocusChannelId,
        uiState.matchedOnly,
        uiState.totalChannelCount,
    ) {
        if (!tvModeState.isTvMode || uiState.isLoadingChannels || hasAppliedInitialFocus) return@LaunchedEffect
        if (tvFocusRegistry.userMovedFocus || tvFocusRegistry.focusedItemName != null) {
            hasAppliedInitialFocus = true
            return@LaunchedEffect
        }
        if (uiState.channels.isEmpty()) {
            if (emptyPlaylistsFocusRequester.requestFocusSafely()) {
                hasAppliedInitialFocus = true
            }
            return@LaunchedEffect
        }

        val targetChannel = uiState.channels.firstOrNull { it.id == uiState.initialFocusChannelId }
            ?: uiState.channels.firstOrNull()
        // Wait for programmes map if target channel is matched and programmes haven't arrived yet
        if (targetChannel != null &&
            targetChannel.matchedGuideChannelId.isNotBlank() &&
            !uiState.programmesByChannelId.containsKey(targetChannel.id)
        ) {
            return@LaunchedEffect
        }

        // Scroll vertically so initial channel row is visible if it's further down
        val targetIndex = uiState.channels.indexOfFirst { it.id == targetChannel?.id }.coerceAtLeast(0)
        if (targetIndex > 0) {
            verticalListState.scrollToItem(targetIndex)
        }

        val focused = if (restoredFocusKey != null) {
            restoredCellFocusRequester.requestFocusSafely() || initialCellFocusRequester.requestFocusSafely()
        } else {
            initialCellFocusRequester.requestFocusSafely()
        }
        if (focused) {
            hasAppliedInitialFocus = true
        }
    }

    // Reset horizontal scroll to start (30-min mark before now) on Jump to now
    LaunchedEffect(uiState.jumpToNowTrigger) {
        if (uiState.jumpToNowTrigger > 0L) {
            sharedHorizontalScrollState.animateScrollTo(0)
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

    val openOptionsForChannel: (ChannelEntity?) -> Unit = { ch ->
        optionsTargetChannel = ch ?: effectiveFocusedChannel
        isOptionsPanelOpen = true
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown || isOptionsPanelOpen || uiState.matchTargetChannel != null) {
                    return@onPreviewKeyEvent false
                }
                when (event.key) {
                    Key.MediaFastForward -> {
                        viewModel.shiftTimeline(2L)
                        true
                    }
                    Key.MediaRewind -> {
                        viewModel.shiftTimeline(-2L)
                        true
                    }
                    Key.Menu -> {
                        openOptionsForChannel(effectiveFocusedChannel)
                        true
                    }
                    else -> false
                }
            }
            .testTag("guide_screen"),
    ) {
        val totalWidth = maxWidth
        val totalHeight = maxHeight
        val isWideOrTv = tvModeState.isTvMode || adaptiveInfo.isWideScreen

        // Layout proportions matching the TV Guide specification
        val topSectionHeight = if (isWideOrTv) {
            (totalHeight * 0.30f).coerceAtLeast(132.dp)
        } else {
            156.dp
        }
        val channelColumnWidth = if (isWideOrTv) {
            totalWidth * 0.28f
        } else {
            (totalWidth * 0.34f).coerceAtLeast(116.dp)
        }
        val halfHourWidthDp = if (isWideOrTv) {
            totalWidth * 0.15f
        } else {
            110.dp
        }
        val dpPerMinute = halfHourWidthDp.value / 30f
        val totalTimelineMinutes = uiState.timelineDurationHours * 60
        val totalTimelineWidthDp = (totalTimelineMinutes * dpPerMinute).dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            if (uiState.syncStatus.isSyncing) {
                LinearProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .testTag("guide_sync_progress"),
                )
            }

            val syncError = uiState.syncStatus.lastErrorMessage
            if (syncError != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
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
                            maxLines = 1,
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

            if (uiState.channels.isEmpty() && !uiState.isLoadingChannels) {
                GuideEmptyState(
                    hasAnyChannels = uiState.totalChannelCount > 0,
                    matchedOnly = uiState.matchedOnly,
                    selectedGroupKey = uiState.selectedGroupKey,
                    showTouchOptions = !tvModeState.isTvMode,
                    emptyFocusRequester = emptyPlaylistsFocusRequester,
                    onTurnOffMatchedOnly = viewModel::turnOffMatchedOnly,
                    onResetFiltersToAll = viewModel::resetFiltersToAll,
                    onOpenOptions = { openOptionsForChannel(null) },
                    onNavigateToPlaylists = onNavigateToPlaylists,
                )
            } else {
                // 1. TOP SECTION (~30% screen height): 16:9 preview + Focused program info
                GuideTopHeroSection(
                    height = topSectionHeight,
                    previewWidth = if (isWideOrTv) totalWidth * 0.30f else 148.dp,
                    focusedChannel = effectiveFocusedChannel,
                    focusedProgramme = effectiveFocusedProgramme,
                    currentTimeMs = uiState.currentTimeMs,
                    previewChannelId = uiState.previewChannelId,
                    previewPlayer = previewPlayer,
                    isPreviewBuffering = uiState.isPreviewBuffering,
                    isPreviewPlaying = uiState.isPreviewPlaying,
                    previewError = uiState.previewError,
                    showTouchOptionsButton = !tvModeState.isTvMode,
                    onOpenOptions = { openOptionsForChannel(effectiveFocusedChannel) },
                )

                Spacer(modifier = Modifier.height(6.dp))

                // 2. TIME HEADER ROW: Focused date/time on left + 30-min ticks across top
                val focusedHeaderTimestamp = remember(effectiveFocusedProgramme, uiState.currentTimeMs) {
                    val prog = effectiveFocusedProgramme
                    when {
                        prog == null -> uiState.currentTimeMs
                        uiState.currentTimeMs in prog.startTimeMs until prog.endTimeMs -> uiState.currentTimeMs
                        else -> prog.startTimeMs
                    }
                }
                val formattedFocusedDateTime = remember(focusedHeaderTimestamp) {
                    SimpleDateFormat("EEE, MMM d, h:mm a", Locale.getDefault())
                        .format(Date(focusedHeaderTimestamp))
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(MaterialTheme.colorScheme.background),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(channelColumnWidth)
                            .fillMaxHeight()
                            .padding(end = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = formattedFocusedDateTime,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .testTag("guide_focused_datetime"),
                            )

                            val currentGroupDisplayName = when (uiState.selectedGroupKey) {
                                ALL_CHANNELS_GROUP_KEY -> stringResource(R.string.guide_group_all_channels)
                                FAVORITES_GROUP_KEY -> stringResource(R.string.guide_group_favorites)
                                RECENTS_GROUP_KEY -> stringResource(R.string.guide_group_recents)
                                else -> uiState.selectedGroupKey
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                                modifier = Modifier.testTag("guide_current_group_chip"),
                            ) {
                                Text(
                                    text = currentGroupDisplayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .onSizeChanged { timelineViewportWidthPx = it.width }
                            .horizontalScroll(sharedHorizontalScrollState),
                    ) {
                        TimelineTimeHeaderRow(
                            timelineStartMs = uiState.timelineStartMs,
                            durationHours = uiState.timelineDurationHours,
                            totalWidthDp = totalTimelineWidthDp,
                            halfHourWidthDp = halfHourWidthDp,
                            dpPerMinute = dpPerMinute,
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

                Spacer(modifier = Modifier.height(4.dp))

                // 3. MAIN TIMELINE GRID + CONTINUOUS VERTICAL CHARTREUSE "NOW" LINE
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    val initialTargetChannelId = uiState.initialFocusChannelId
                    val initialChannelProgrammes = initialTargetChannelId?.let {
                        uiState.programmesByChannelId[it].orEmpty()
                    }.orEmpty()
                    val initialTargetProgrammeId = remember(
                        initialTargetChannelId,
                        initialChannelProgrammes,
                        uiState.timelineStartMs,
                        uiState.currentTimeMs,
                    ) {
                        initialChannelProgrammes.firstOrNull {
                            uiState.currentTimeMs in it.startTimeMs until it.endTimeMs
                        }?.id ?: initialChannelProgrammes.firstOrNull()?.id
                    }

                    LazyColumn(
                        state = verticalListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("guide_timeline_list"),
                        contentPadding = PaddingValues(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.channels,
                            key = { _, ch -> ch.id },
                        ) { index, channel ->
                            val programmes = uiState.programmesByChannelId[channel.id].orEmpty()
                            val isRowFocused = effectiveFocusedChannel?.id == channel.id
                            val isPreviewingChannel = uiState.previewChannelId == channel.id
                            val hasExplicitSelection = uiState.focusedChannelId != null
                            val selectedChannelTarget = if (uiState.focusedChannelId == channel.id) {
                                uiState.focusedSelectionTarget
                            } else {
                                null
                            }
                            val selectedProgrammeId = if (
                                uiState.focusedChannelId == channel.id &&
                                uiState.focusedSelectionTarget == GuideSelectionTarget.PROGRAMME_CELL
                            ) {
                                uiState.focusedProgramme?.id
                            } else {
                                null
                            }
                            val isInitialRow = channel.id == initialTargetChannelId

                            GuideChannelRow(
                                rowNumber = index + 1,
                                channel = channel,
                                programmes = programmes,
                                rowSize = uiState.rowSize,
                                timelineStartMs = uiState.timelineStartMs,
                                timelineDurationHours = uiState.timelineDurationHours,
                                totalWidthDp = totalTimelineWidthDp,
                                dpPerMinute = dpPerMinute,
                                currentTimeMs = uiState.currentTimeMs,
                                channelColumnWidth = channelColumnWidth,
                                isRowFocused = isRowFocused,
                                isPreviewingChannel = isPreviewingChannel,
                                hasExplicitSelection = hasExplicitSelection,
                                selectedChannelTarget = selectedChannelTarget,
                                selectedProgrammeId = selectedProgrammeId,
                                isInitialTargetRow = isInitialRow,
                                initialTargetProgrammeId = if (isInitialRow) initialTargetProgrammeId else null,
                                initialFocusRequester = initialCellFocusRequester,
                                sharedHorizontalScrollState = sharedHorizontalScrollState,
                                restoredFocusKey = restoredFocusKey,
                                restoredFocusRequester = restoredCellFocusRequester,
                                onProgrammeFocused = { prog, cellStartDp, cellEndDp ->
                                    val target = if (prog != null) {
                                        GuideSelectionTarget.PROGRAMME_CELL
                                    } else {
                                        GuideSelectionTarget.EMPTY_CELL
                                    }
                                    viewModel.onCellFocused(channel.id, prog, target)
                                    val focusKey = if (prog != null) "prog_${prog.id}" else "ch_${channel.id}"
                                    focusMemory.recordFocus("guide_item", focusKey)

                                    // Scroll horizontally only when focused cell extends outside the viewport
                                    if (timelineViewportWidthPx > 0 && cellEndDp > cellStartDp) {
                                        val startPx = with(density) { cellStartDp.dp.toPx() }
                                        val endPx = with(density) { cellEndDp.dp.toPx() }
                                        val scrollX = sharedHorizontalScrollState.value.toFloat()
                                        val viewRight = scrollX + timelineViewportWidthPx
                                        val spansViewport = startPx <= scrollX && endPx >= viewRight
                                        if (!spansViewport) {
                                            val targetScroll: Int? = when {
                                                startPx < scrollX -> startPx.roundToInt()
                                                endPx > viewRight -> {
                                                    val cellWidth = endPx - startPx
                                                    if (cellWidth <= timelineViewportWidthPx) {
                                                        (endPx - timelineViewportWidthPx).roundToInt()
                                                    } else {
                                                        startPx.roundToInt()
                                                    }
                                                }
                                                else -> null
                                            }
                                            if (targetScroll != null) {
                                                coroutineScope.launch {
                                                    sharedHorizontalScrollState.animateScrollTo(targetScroll.coerceAtLeast(0))
                                                }
                                            }
                                        }
                                    }
                                },
                                onChannelCellFocused = {
                                    val fallbackProg = programmes.firstOrNull {
                                        uiState.currentTimeMs in it.startTimeMs until it.endTimeMs
                                    }
                                    viewModel.onCellFocused(channel.id, fallbackProg, GuideSelectionTarget.CHANNEL_CELL)
                                    focusMemory.recordFocus("guide_item", "ch_${channel.id}")
                                },
                                onActivateCell = { target ->
                                    viewModel.onChannelActivated(
                                        channel = channel,
                                        onOpenFullScreen = onChannelClick,
                                        selectionTarget = target,
                                    )
                                },
                                onLongPressOrMenu = {
                                    openOptionsForChannel(channel)
                                },
                            )
                        }

                        if (uiState.isLoadingChannels) {
                            item(key = "loading_more_channels") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Continuous thin vertical chartreuse "now" line crossing all rows
                    val timelineEndMs = uiState.timelineStartMs + uiState.timelineDurationHours * 3_600_000L
                    if (uiState.currentTimeMs in uiState.timelineStartMs..timelineEndMs) {
                        val minutesFromStart = (uiState.currentTimeMs - uiState.timelineStartMs).toFloat() / MINUTE_MS
                        val nowXPx = with(density) { (minutesFromStart * dpPerMinute).dp.toPx() }
                        val viewportXPx = nowXPx - sharedHorizontalScrollState.value

                        Row(modifier = Modifier.fillMaxSize()) {
                            Spacer(modifier = Modifier.width(channelColumnWidth))
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clipToBounds(),
                            ) {
                                if (viewportXPx >= 0f) {
                                    Box(
                                        modifier = Modifier
                                            .offset { IntOffset(viewportXPx.roundToInt(), 0) }
                                            .width(2.dp)
                                            .fillMaxHeight()
                                            .background(MaterialTheme.colorScheme.primary)
                                            .testTag("guide_now_line"),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Options panel overlay (opened via long-press OK or Menu key, or mobile Options button)
        if (isOptionsPanelOpen) {
            val activeTarget = uiState.channels.firstOrNull { it.id == optionsTargetChannel?.id }
                ?: effectiveFocusedChannel
            GuideOptionsPanel(
                targetChannel = activeTarget,
                selectedGroupKey = uiState.selectedGroupKey,
                availableGroups = uiState.availableGroups,
                matchedOnly = uiState.matchedOnly,
                isSyncing = uiState.syncStatus.isSyncing,
                onJumpToNow = viewModel::jumpToNow,
                onRefreshGuide = viewModel::refreshGuide,
                onSelectGroup = viewModel::selectGroup,
                onToggleMatchedOnly = viewModel::onToggleMatchedOnly,
                onToggleFavorite = viewModel::toggleFavorite,
                onFixMatch = viewModel::openMatchPicker,
                onDismiss = { isOptionsPanelOpen = false },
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

        if (tvModeState.isTvMode) {
            AnimatedVisibility(
                visible = isGroupPanelOpen,
                enter = slideInHorizontally(initialOffsetX = { -it }) + fadeIn(),
                exit = slideOutHorizontally(targetOffsetX = { -it }) + fadeOut(),
                modifier = Modifier
                    .fillMaxHeight()
                    .zIndex(20f),
            ) {
                GuideTvGroupPanel(
                    selectedGroupKey = uiState.selectedGroupKey,
                    totalChannelCount = uiState.totalChannelCount,
                    favoriteCount = uiState.favoriteCount,
                    recentCount = uiState.recentCount,
                    availableGroups = uiState.availableGroups,
                    onSelectGroup = { groupKey ->
                        viewModel.selectGroup(groupKey)
                        isGroupPanelOpen = false
                        coroutineScope.launch {
                            initialCellFocusRequester.requestFocusSafely()
                        }
                    },
                    onClose = {
                        isGroupPanelOpen = false
                        coroutineScope.launch {
                            initialCellFocusRequester.requestFocusSafely()
                        }
                    },
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun GuideTopHeroSection(
    height: Dp,
    previewWidth: Dp,
    focusedChannel: ChannelEntity?,
    focusedProgramme: DisplayProgramme?,
    currentTimeMs: Long,
    previewChannelId: Long?,
    previewPlayer: ExoPlayer?,
    isPreviewBuffering: Boolean,
    isPreviewPlaying: Boolean,
    previewError: String?,
    showTouchOptionsButton: Boolean,
    onOpenOptions: () -> Unit,
) {
    val previewShape = RoundedCornerShape(12.dp)
    val isPreviewActive = previewChannelId != null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .padding(bottom = 6.dp)
            .testTag("guide_top_section"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: 16:9 preview window (~30% of screen width)
        Box(
            modifier = Modifier
                .width(previewWidth)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = previewShape,
                color = PureStreamThemeTokens.colors.guidePreviewBackdrop,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(previewShape)
                    .testTag("guide_preview_window"),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPreviewActive && previewPlayer != null) {
                        AndroidView(
                            factory = { context ->
                                PlayerView(context).apply {
                                    useController = false
                                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    player = previewPlayer
                                }
                            },
                            update = { view ->
                                if (view.player !== previewPlayer) {
                                    view.player = previewPlayer
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    // Show channel logo card before preview is playing (or while buffering)
                    if (!isPreviewActive || (!isPreviewPlaying && previewError == null)) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    if (isPreviewActive) {
                                        PureStreamThemeTokens.colors.guidePreviewBackdrop.copy(alpha = 0.75f)
                                    } else {
                                        PureStreamThemeTokens.colors.guidePreviewBackdrop
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (focusedChannel != null) {
                                ChannelLogo(
                                    logoUrl = focusedChannel.logoUrl,
                                    channelName = focusedChannel.name,
                                    modifier = Modifier.size(64.dp),
                                )
                            }
                            if (isPreviewActive && isPreviewBuffering) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                        .size(18.dp),
                                )
                            }
                        }
                    }

                    if (previewError != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f),
                            modifier = Modifier.padding(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.guide_preview_error),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(18.dp))

        // Right: Focused program info panel
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(vertical = 2.dp)
                .testTag("guide_focused_info_panel"),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    val titleText = focusedProgramme?.title
                        ?: focusedChannel?.name
                        ?: stringResource(R.string.guide_no_program_info)
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("guide_info_title"),
                    )

                    if (focusedProgramme != null) {
                        val timeRangeText = remember(focusedProgramme.startTimeMs, focusedProgramme.endTimeMs) {
                            val df = DateFormat.getTimeInstance(DateFormat.SHORT)
                            "${df.format(Date(focusedProgramme.startTimeMs))} – ${df.format(Date(focusedProgramme.endTimeMs))}"
                        }
                        Text(
                            text = timeRangeText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("guide_info_time"),
                        )

                        val isAiringNow = currentTimeMs in focusedProgramme.startTimeMs until focusedProgramme.endTimeMs
                        if (isAiringNow) {
                            val remainingMins = ((focusedProgramme.endTimeMs - currentTimeMs) / MINUTE_MS)
                                .coerceAtLeast(1L)
                                .toInt()
                            val progress = focusedProgramme.progressFraction(currentTimeMs)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                            ) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    color = MaterialTheme.colorScheme.primary,
                                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    modifier = Modifier
                                        .widthIn(max = 220.dp)
                                        .weight(1f, fill = false)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(50))
                                        .testTag("guide_info_progress"),
                                )
                                Text(
                                    text = stringResource(R.string.guide_remaining_minutes, remainingMins),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    modifier = Modifier.testTag("guide_info_remaining"),
                                )
                            }
                        }
                    } else if (focusedChannel != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)),
                            modifier = Modifier.testTag("guide_info_live_label"),
                        ) {
                            Text(
                                text = stringResource(R.string.guide_info_live_label),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                // Top-right: favorite star + group name right underneath
                if (focusedChannel != null) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        modifier = Modifier.padding(start = 12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (showTouchOptionsButton) {
                                IconButton(
                                    onClick = onOpenOptions,
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("guide_touch_options_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Tune,
                                        contentDescription = stringResource(R.string.guide_options_button),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (focusedChannel.isFavorite) {
                                    Icons.Filled.Star
                                } else {
                                    Icons.Outlined.StarOutline
                                },
                                contentDescription = stringResource(
                                    if (focusedChannel.isFavorite) {
                                        R.string.live_remove_favorite
                                    } else {
                                        R.string.live_add_favorite
                                    },
                                ),
                                tint = if (focusedChannel.isFavorite) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier
                                    .size(24.dp)
                                    .testTag("guide_info_favorite_star"),
                            )
                        }
                        if (focusedChannel.groupTitle.isNotBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = focusedChannel.groupTitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("guide_info_group_name"),
                            )
                        }
                    }
                }
            }

            val descriptionText = when {
                focusedProgramme != null -> {
                    focusedProgramme.description.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.guide_no_program_description)
                }
                focusedChannel != null -> {
                    stringResource(R.string.guide_no_program_channel_hint)
                }
                else -> ""
            }
            if (descriptionText.isNotEmpty()) {
                Text(
                    text = descriptionText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("guide_info_description"),
                )
            }
        }
    }
}

@Composable
private fun TimelineTimeHeaderRow(
    timelineStartMs: Long,
    durationHours: Long,
    totalWidthDp: Dp,
    halfHourWidthDp: Dp,
    dpPerMinute: Float,
    currentTimeMs: Long,
) {
    val totalHalfHours = (durationHours * 2).toInt()

    Box(
        modifier = Modifier
            .width(totalWidthDp)
            .fillMaxHeight(),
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
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }

        val timelineEndMs = timelineStartMs + durationHours * 3_600_000L
        if (currentTimeMs in timelineStartMs..timelineEndMs) {
            val minutesFromStart = (currentTimeMs - timelineStartMs).toFloat() / MINUTE_MS
            val xOffsetDp = (minutesFromStart * dpPerMinute).dp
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

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GuideChannelRow(
    rowNumber: Int,
    channel: ChannelEntity,
    programmes: List<DisplayProgramme>,
    rowSize: GuideRowSize,
    timelineStartMs: Long,
    timelineDurationHours: Long,
    totalWidthDp: Dp,
    dpPerMinute: Float,
    currentTimeMs: Long,
    channelColumnWidth: Dp,
    isRowFocused: Boolean,
    isPreviewingChannel: Boolean,
    hasExplicitSelection: Boolean,
    selectedChannelTarget: GuideSelectionTarget?,
    selectedProgrammeId: Long?,
    isInitialTargetRow: Boolean,
    initialTargetProgrammeId: Long?,
    initialFocusRequester: FocusRequester,
    sharedHorizontalScrollState: ScrollState,
    restoredFocusKey: String?,
    restoredFocusRequester: FocusRequester,
    onProgrammeFocused: (programme: DisplayProgramme?, cellStartDp: Float, cellEndDp: Float) -> Unit,
    onChannelCellFocused: () -> Unit,
    onActivateCell: (GuideSelectionTarget) -> Unit,
    onLongPressOrMenu: () -> Unit,
) {
    val timelineEndMs = timelineStartMs + timelineDurationHours * 3_600_000L
    val channelShape = RoundedCornerShape(8.dp)
    val channelFocusKey = "ch_${channel.id}"
    var isChannelCellFocused by remember { mutableStateOf(false) }
    val isChannelHighlighted = (selectedChannelTarget == GuideSelectionTarget.CHANNEL_CELL) ||
        (!hasExplicitSelection && isChannelCellFocused)

    val rowHeight = rowSize.heightDp.dp
    val logoSize = when (rowSize) {
        GuideRowSize.COMPACT -> 18.dp
        GuideRowSize.MEDIUM -> 24.dp
        GuideRowSize.COMFORTABLE -> 30.dp
    }
    val channelNumberTextSize = when (rowSize) {
        GuideRowSize.COMPACT -> 10.sp
        GuideRowSize.MEDIUM -> 11.sp
        GuideRowSize.COMFORTABLE -> MaterialTheme.typography.labelMedium.fontSize
    }
    val channelNameTextSize = when (rowSize) {
        GuideRowSize.COMPACT -> 11.sp
        GuideRowSize.MEDIUM -> 12.sp
        GuideRowSize.COMFORTABLE -> MaterialTheme.typography.bodyMedium.fontSize
    }

    val channelCellRequestsInitial = isInitialTargetRow && initialTargetProgrammeId == null && programmes.isEmpty()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(rowHeight)
            .testTag("guide_channel_row_${channel.id}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Channel Column (~28% width)
        Box(
            modifier = Modifier
                .width(channelColumnWidth)
                .fillMaxHeight()
                .padding(end = 6.dp),
        ) {
            val channelContainerColor = when {
                isChannelHighlighted -> MaterialTheme.colorScheme.primary
                isRowFocused -> PureStreamThemeTokens.colors.guideAiringSurface
                else -> MaterialTheme.colorScheme.surface
            }
            val channelTextColor = when {
                isChannelHighlighted -> MaterialTheme.colorScheme.onPrimary
                isPreviewingChannel -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurface
            }
            val channelNumberColor = if (isChannelHighlighted) {
                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
            val channelBorderColor = when {
                isChannelHighlighted -> MaterialTheme.colorScheme.primary
                isRowFocused -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.65f)
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
            }
            val nowPlayingAccentColor = if (isChannelHighlighted) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.primary
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(channelShape)
                    .background(channelContainerColor)
                    .drawBehind {
                        val strokeWidth = if (isChannelHighlighted) 2.dp.toPx() else 1.dp.toPx()
                        drawOutline(
                            outline = channelShape.createOutline(size, layoutDirection, this),
                            color = channelBorderColor,
                            style = Stroke(width = strokeWidth)
                        )
                    }
                    .then(
                        if (restoredFocusKey == channelFocusKey) {
                            Modifier.focusRequester(restoredFocusRequester)
                        } else if (channelCellRequestsInitial) {
                            Modifier.focusRequester(initialFocusRequester)
                        } else {
                            Modifier
                        },
                    )
                    .onTvLongPressOrMenu(onLongPressOrMenu)
                    .onFocusChanged { state ->
                        isChannelCellFocused = state.isFocused
                        if (state.isFocused) {
                            onChannelCellFocused()
                        }
                    }
                    .tvFocusStyle(
                        shape = channelShape,
                        focusedScale = 1.02f,
                        focusLabel = "guide_ch_${channel.name}",
                    )
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onActivateCell(GuideSelectionTarget.CHANNEL_CELL) },
                        onLongClick = onLongPressOrMenu,
                    )
                    .testTag("guide_channel_cell_${channel.id}"),
            ) {
                if (isPreviewingChannel) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(4.dp)
                            .fillMaxHeight()
                            .background(nowPlayingAccentColor)
                            .testTag("guide_now_playing_bar_${channel.id}"),
                    )
                }

                val horizontalPad = if (rowSize == GuideRowSize.COMPACT) 6.dp else 8.dp
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = if (isPreviewingChannel) 8.dp else horizontalPad,
                            end = if (isRowFocused) 12.dp else horizontalPad,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = rowNumber.toString(),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = channelNumberTextSize),
                        color = channelNumberColor,
                        maxLines = 1,
                        modifier = Modifier.widthIn(min = if (rowSize == GuideRowSize.COMPACT) 20.dp else 24.dp),
                    )
                    Spacer(modifier = Modifier.width(if (rowSize == GuideRowSize.COMPACT) 4.dp else 6.dp))
                    ChannelLogo(
                        logoUrl = channel.logoUrl,
                        channelName = channel.name,
                        modifier = Modifier.size(logoSize),
                    )
                    Spacer(modifier = Modifier.width(if (rowSize == GuideRowSize.COMPACT) 6.dp else 8.dp))
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = channel.name,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = channelNameTextSize),
                            fontWeight = if (isPreviewingChannel || isRowFocused) FontWeight.Bold else FontWeight.Medium,
                            color = channelTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isPreviewingChannel) {
                            AnimatedEqualizerIcon(
                                color = nowPlayingAccentColor,
                                modifier = Modifier.testTag("guide_now_playing_equalizer_${channel.id}"),
                            )
                        }
                    }
                }

                // Small chartreuse arrow marker on the right edge of the focused channel row
                if (isRowFocused) {
                    val markerColor = if (isChannelHighlighted) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 3.dp)
                            .size(width = 7.dp, height = 10.dp)
                            .testTag("guide_focused_row_marker_${channel.id}"),
                    ) {
                        val path = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(size.width, size.height / 2f)
                            lineTo(0f, size.height)
                            close()
                        }
                        drawPath(path = path, color = markerColor)
                    }
                }
            }
        }

        // Horizontal Programmes Timeline Row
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
                ProgrammesTimelineTrack(
                    channel = channel,
                    programmes = programmes,
                    rowSize = rowSize,
                    timelineStartMs = timelineStartMs,
                    timelineEndMs = timelineEndMs,
                    dpPerMinute = dpPerMinute,
                    currentTimeMs = currentTimeMs,
                    hasExplicitSelection = hasExplicitSelection,
                    isEmptyCellSelected = selectedChannelTarget == GuideSelectionTarget.EMPTY_CELL,
                    selectedProgrammeId = selectedProgrammeId,
                    isInitialTargetRow = isInitialTargetRow,
                    initialTargetProgrammeId = initialTargetProgrammeId,
                    initialFocusRequester = initialFocusRequester,
                    restoredFocusKey = restoredFocusKey,
                    restoredFocusRequester = restoredFocusRequester,
                    onProgrammeFocused = onProgrammeFocused,
                    onActivateCell = onActivateCell,
                    onLongPressOrMenu = onLongPressOrMenu,
                )
            }
        }
    }
}

@Composable
private fun ProgrammesTimelineTrack(
    channel: ChannelEntity,
    programmes: List<DisplayProgramme>,
    rowSize: GuideRowSize,
    timelineStartMs: Long,
    timelineEndMs: Long,
    dpPerMinute: Float,
    currentTimeMs: Long,
    hasExplicitSelection: Boolean,
    isEmptyCellSelected: Boolean,
    selectedProgrammeId: Long?,
    isInitialTargetRow: Boolean,
    initialTargetProgrammeId: Long?,
    initialFocusRequester: FocusRequester,
    restoredFocusKey: String?,
    restoredFocusRequester: FocusRequester,
    onProgrammeFocused: (programme: DisplayProgramme?, cellStartDp: Float, cellEndDp: Float) -> Unit,
    onActivateCell: (GuideSelectionTarget) -> Unit,
    onLongPressOrMenu: () -> Unit,
) {
    val totalMinutes = (timelineEndMs - timelineStartMs).toFloat() / MINUTE_MS
    val fullWidthDp = (totalMinutes * dpPerMinute).dp

    val sorted = remember(programmes, timelineStartMs, timelineEndMs) {
        programmes
            .filter { it.endTimeMs > timelineStartMs && it.startTimeMs < timelineEndMs }
            .sortedBy { it.startTimeMs }
    }

    if (sorted.isEmpty()) {
        val emptyFocusKey = "empty_${channel.id}"
        val wantsInitial = isInitialTargetRow && initialTargetProgrammeId == null
        EmptyProgramCell(
            widthDp = fullWidthDp,
            label = stringResource(R.string.guide_no_program_info),
            focusable = true,
            isSelected = isEmptyCellSelected,
            hasExplicitSelection = hasExplicitSelection,
            rowSize = rowSize,
            modifier = when {
                restoredFocusKey == emptyFocusKey -> Modifier.focusRequester(restoredFocusRequester)
                wantsInitial -> Modifier.focusRequester(initialFocusRequester)
                else -> Modifier
            }.testTag("guide_empty_program_cell_${channel.id}"),
            onFocused = { onProgrammeFocused(null, 0f, totalMinutes * dpPerMinute) },
            onClick = { onActivateCell(GuideSelectionTarget.EMPTY_CELL) },
            onLongPressOrMenu = onLongPressOrMenu,
        )
        return
    }

    Row(modifier = Modifier.fillMaxHeight()) {
        var cursorMs = timelineStartMs

        for (prog in sorted) {
            val clampedStart = max(cursorMs, prog.startTimeMs)
            val clampedEnd = minOf(timelineEndMs, prog.endTimeMs)

            if (clampedStart > cursorMs) {
                val gapMinutes = (clampedStart - cursorMs).toFloat() / MINUTE_MS
                if (gapMinutes > 0.5f) {
                    EmptyProgramCell(
                        widthDp = (gapMinutes * dpPerMinute).dp,
                        label = stringResource(R.string.guide_no_program_info),
                        focusable = false,
                        isSelected = false,
                        hasExplicitSelection = hasExplicitSelection,
                        rowSize = rowSize,
                    )
                }
            }

            val durationMinutes = (clampedEnd - clampedStart).toFloat() / MINUTE_MS
            if (durationMinutes > 0.5f) {
                val startDp = ((clampedStart - timelineStartMs).toFloat() / MINUTE_MS) * dpPerMinute
                val cellWidthDp = (durationMinutes * dpPerMinute).dp
                val endDp = startDp + cellWidthDp.value
                val isAiringNow = currentTimeMs in prog.startTimeMs until prog.endTimeMs
                val isPast = prog.endTimeMs <= currentTimeMs
                val progKey = "prog_${prog.id}"
                val wantsInitial = isInitialTargetRow && initialTargetProgrammeId == prog.id

                ProgrammeCell(
                    programme = prog,
                    widthDp = cellWidthDp,
                    isAiringNow = isAiringNow,
                    isPast = isPast,
                    isSelected = selectedProgrammeId == prog.id,
                    hasExplicitSelection = hasExplicitSelection,
                    rowSize = rowSize,
                    modifier = when {
                        restoredFocusKey == progKey -> Modifier.focusRequester(restoredFocusRequester)
                        wantsInitial -> Modifier.focusRequester(initialFocusRequester)
                        else -> Modifier
                    },
                    onFocused = { onProgrammeFocused(prog, startDp, endDp) },
                    onClick = { onActivateCell(GuideSelectionTarget.PROGRAMME_CELL) },
                    onLongPressOrMenu = onLongPressOrMenu,
                )
            }
            cursorMs = max(cursorMs, clampedEnd)
            if (cursorMs >= timelineEndMs) break
        }

        if (cursorMs < timelineEndMs) {
            val trailingMinutes = (timelineEndMs - cursorMs).toFloat() / MINUTE_MS
            if (trailingMinutes > 0.5f) {
                EmptyProgramCell(
                    widthDp = (trailingMinutes * dpPerMinute).dp,
                    label = stringResource(R.string.guide_no_program_info),
                    focusable = false,
                    isSelected = false,
                    hasExplicitSelection = hasExplicitSelection,
                    rowSize = rowSize,
                )
            }
        }
    }
}

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProgrammeCell(
    programme: DisplayProgramme,
    widthDp: Dp,
    isAiringNow: Boolean,
    isPast: Boolean,
    isSelected: Boolean,
    hasExplicitSelection: Boolean,
    rowSize: GuideRowSize,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPressOrMenu: () -> Unit,
) {
    val cellShape = RoundedCornerShape(8.dp)
    val tvFocusRegistry = LocalTvFocusRegistry.current
    val token = remember { Any() }
    var isFocused by remember { mutableStateOf(false) }
    val isHighlighted = isSelected || (!hasExplicitSelection && isFocused)

    DisposableEffect(tvFocusRegistry, token) {
        onDispose { tvFocusRegistry.onItemBlurred(token) }
    }

    val backgroundColor = when {
        isHighlighted -> MaterialTheme.colorScheme.primary
        isAiringNow -> PureStreamThemeTokens.colors.guideAiringSurface
        else -> MaterialTheme.colorScheme.surface
    }
    val borderColor = when {
        isHighlighted -> MaterialTheme.colorScheme.primary
        isAiringNow -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
        isPast -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    }

    val titleColor = when {
        isHighlighted -> MaterialTheme.colorScheme.onPrimary
        isPast -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.onSurface
    }

    val titleTextSize = when (rowSize) {
        GuideRowSize.COMPACT -> 11.sp
        GuideRowSize.MEDIUM -> 12.sp
        GuideRowSize.COMFORTABLE -> MaterialTheme.typography.bodySmall.fontSize
    }
    val maxLines = if (rowSize == GuideRowSize.COMFORTABLE) 2 else 1
    val paddingVertical = if (rowSize == GuideRowSize.COMFORTABLE) 4.dp else 2.dp
    val paddingHorizontal = if (rowSize == GuideRowSize.COMPACT) 6.dp else 8.dp

    Box(
        modifier = modifier
            .width(widthDp)
            .fillMaxHeight()
            .padding(end = 2.dp)
            .zIndex(if (isHighlighted || isFocused) 1f else 0f)
            .clip(cellShape)
            .background(backgroundColor)
            .drawBehind {
                val strokeWidth = if (isHighlighted || isFocused) 2.dp.toPx() else 1.dp.toPx()
                drawOutline(
                    outline = cellShape.createOutline(size, layoutDirection, this),
                    color = borderColor,
                    style = Stroke(width = strokeWidth)
                )
            }
            .onTvLongPressOrMenu(onLongPressOrMenu)
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) {
                    tvFocusRegistry.onItemFocused(token, "guide_prog_${programme.title}")
                    onFocused()
                } else {
                    tvFocusRegistry.onItemBlurred(token)
                }
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongPressOrMenu,
            )
            .testTag("guide_program_cell_${programme.id}"),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = programme.title,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = titleTextSize),
            fontWeight = when {
                isHighlighted -> FontWeight.Bold
                isAiringNow -> FontWeight.SemiBold
                else -> FontWeight.Medium
            },
            color = titleColor,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = paddingHorizontal, vertical = paddingVertical),
        )
    }
}

@kotlin.OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EmptyProgramCell(
    widthDp: Dp,
    label: String,
    focusable: Boolean,
    isSelected: Boolean,
    hasExplicitSelection: Boolean,
    rowSize: GuideRowSize,
    modifier: Modifier = Modifier,
    onFocused: (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onLongPressOrMenu: (() -> Unit)? = null,
) {
    val cellShape = RoundedCornerShape(8.dp)
    val tvFocusRegistry = LocalTvFocusRegistry.current
    val token = remember { Any() }
    var isFocused by remember { mutableStateOf(false) }
    val isHighlighted = isSelected || (!hasExplicitSelection && isFocused)

    DisposableEffect(tvFocusRegistry, token) {
        onDispose { tvFocusRegistry.onItemBlurred(token) }
    }

    val backgroundColor = if (isHighlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
    }
    val borderColor = if (isHighlighted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
    }

    val textColor = if (isHighlighted) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
    }

    val labelTextSize = when (rowSize) {
        GuideRowSize.COMPACT -> 11.sp
        GuideRowSize.MEDIUM -> 12.sp
        GuideRowSize.COMFORTABLE -> MaterialTheme.typography.bodySmall.fontSize
    }
    val paddingVertical = if (rowSize == GuideRowSize.COMFORTABLE) 4.dp else 2.dp
    val paddingHorizontal = if (rowSize == GuideRowSize.COMPACT) 6.dp else 8.dp

    val interactiveModifier = if (focusable && onClick != null) {
        Modifier
            .then(if (onLongPressOrMenu != null) Modifier.onTvLongPressOrMenu(onLongPressOrMenu) else Modifier)
            .onFocusChanged { state ->
                isFocused = state.isFocused
                if (state.isFocused) {
                    tvFocusRegistry.onItemFocused(token, "guide_empty_cell")
                    onFocused?.invoke()
                } else {
                    tvFocusRegistry.onItemBlurred(token)
                }
            }
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongPressOrMenu,
            )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .width(widthDp)
            .fillMaxHeight()
            .padding(end = 2.dp)
            .clip(cellShape)
            .background(backgroundColor)
            .drawBehind {
                val strokeWidth = if (isHighlighted || isFocused) 2.dp.toPx() else 1.dp.toPx()
                drawOutline(
                    outline = cellShape.createOutline(size, layoutDirection, this),
                    color = borderColor,
                    style = Stroke(width = strokeWidth)
                )
            }
            .then(interactiveModifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = labelTextSize),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = paddingHorizontal, vertical = paddingVertical),
        )
    }
}

@Composable
private fun AnimatedEqualizerIcon(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "guide_now_playing_equalizer")
    val bar1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 420, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq_bar_1",
    )
    val bar2 by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 0.3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 340, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq_bar_2",
    )
    val bar3 by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "eq_bar_3",
    )

    val cd = stringResource(R.string.guide_info_live_label)
    Canvas(
        modifier = modifier
            .size(width = 12.dp, height = 11.dp)
            .semantics { contentDescription = cd },
    ) {
        val barWidth = 2.2.dp.toPx()
        val gap = (size.width - barWidth * 3f) / 2f
        val fractions = listOf(bar1, bar2, bar3)
        fractions.forEachIndexed { index, fraction ->
            val barHeight = (size.height * fraction).coerceAtLeast(2.dp.toPx())
            val left = index * (barWidth + gap)
            drawRoundRect(
                color = color,
                topLeft = Offset(left, size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@Composable
private fun GuideEmptyState(
    hasAnyChannels: Boolean,
    matchedOnly: Boolean,
    selectedGroupKey: String,
    showTouchOptions: Boolean,
    emptyFocusRequester: FocusRequester,
    onTurnOffMatchedOnly: () -> Unit,
    onResetFiltersToAll: () -> Unit,
    onOpenOptions: () -> Unit,
    onNavigateToPlaylists: () -> Unit,
) {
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
            when {
                hasAnyChannels && matchedOnly -> {
                    Text(
                        text = stringResource(R.string.guide_empty_matched_only_message),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .testTag("guide_empty_matched_only_text"),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = onTurnOffMatchedOnly,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .focusRequester(emptyFocusRequester)
                                .tvFocusStyle(RoundedCornerShape(50))
                                .testTag("guide_turn_off_matched_only_button"),
                        ) {
                            Text(stringResource(R.string.guide_turn_off_matched_only))
                        }
                        if (showTouchOptions) {
                            TextButton(
                                onClick = onOpenOptions,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("guide_empty_options_button"),
                            ) {
                                Text(stringResource(R.string.guide_options_button))
                            }
                        }
                    }
                }
                hasAnyChannels -> {
                    Text(
                        text = if (selectedGroupKey == com.example.live.data.FAVORITES_GROUP_KEY) {
                            stringResource(R.string.live_no_favorites_yet)
                        } else {
                            stringResource(R.string.guide_empty_group_message)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .widthIn(max = 460.dp)
                            .testTag("guide_empty_group_text"),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = onResetFiltersToAll,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .focusRequester(emptyFocusRequester)
                                .tvFocusStyle(RoundedCornerShape(50))
                                .testTag("guide_show_all_channels_button"),
                        ) {
                            Text(stringResource(R.string.guide_show_all_channels))
                        }
                        if (showTouchOptions) {
                            TextButton(
                                onClick = onOpenOptions,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("guide_empty_options_button"),
                            ) {
                                Text(stringResource(R.string.guide_options_button))
                            }
                        }
                    }
                }
                else -> {
                    Text(
                        text = stringResource(R.string.guide_empty_no_channels_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("guide_empty_no_channels_title"),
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
                            .minimumInteractiveComponentSize()
                            .focusRequester(emptyFocusRequester)
                            .tvFocusStyle(RoundedCornerShape(50))
                            .testTag("guide_open_playlists_button"),
                    ) {
                        Text(stringResource(R.string.live_open_playlists))
                    }
                }
            }
        }
    }
}

@kotlin.OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun GuideTvGroupPanel(
    selectedGroupKey: String,
    totalChannelCount: Int,
    favoriteCount: Int,
    recentCount: Int,
    availableGroups: List<ChannelGroupSummary>,
    onSelectGroup: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val allChannelsLabel = stringResource(R.string.guide_group_all_channels)
    val favoritesLabel = stringResource(R.string.guide_group_favorites)
    val recentsLabel = stringResource(R.string.guide_group_recents)

    val items = remember(
        selectedGroupKey,
        totalChannelCount,
        favoriteCount,
        recentCount,
        availableGroups,
        allChannelsLabel,
        favoritesLabel,
        recentsLabel,
    ) {
        buildList {
            add(
                SidePanelGroupEntry(
                    key = ALL_CHANNELS_GROUP_KEY,
                    title = allChannelsLabel,
                    count = totalChannelCount,
                    icon = Icons.Outlined.LiveTv,
                ),
            )
            add(
                SidePanelGroupEntry(
                    key = FAVORITES_GROUP_KEY,
                    title = favoritesLabel,
                    count = favoriteCount,
                    icon = Icons.Filled.Star,
                ),
            )
            add(
                SidePanelGroupEntry(
                    key = RECENTS_GROUP_KEY,
                    title = recentsLabel,
                    count = recentCount,
                    icon = Icons.Outlined.History,
                ),
            )
            availableGroups.forEach { g ->
                add(
                    SidePanelGroupEntry(
                        key = g.groupTitle,
                        title = g.groupTitle,
                        count = g.channelCount,
                        icon = Icons.Outlined.Folder,
                    ),
                )
            }
        }
    }

    val requesters = remember(items) {
        items.associate { it.key to FocusRequester() }
    }
    val inputModeManager = LocalInputModeManager.current
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        val targetIndex = items.indexOfFirst { it.key == selectedGroupKey }.coerceAtLeast(0)
        listState.scrollToItem(targetIndex)
        val requester = requesters[selectedGroupKey] ?: requesters.values.firstOrNull()
        if (requester != null) {
            inputModeManager.requestInputMode(InputMode.Keyboard)
            repeat(15) {
                withFrameNanos { }
                inputModeManager.requestInputMode(InputMode.Keyboard)
                if (requester.requestFocusSafely()) return@LaunchedEffect
            }
        }
    }

    SidePanelGroupList(
        groups = items,
        activeGroupKey = selectedGroupKey,
        rowSize = GuideRowSize.COMFORTABLE,
        listState = listState,
        focusRequesters = requesters,
        onSelectGroup = onSelectGroup,
        onDirectionRight = onClose,
        panelShape = RoundedCornerShape(22.dp),
        panelTestTag = "guide_group_panel",
        itemTestTagPrefix = "guide_group_item_",
        modifier = modifier
            .width(232.dp)
            .fillMaxHeight(),
    )
}

