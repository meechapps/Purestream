package com.example.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.live.data.FAVORITES_GROUP_KEY
import com.example.live.data.RECENTS_GROUP_KEY
import com.example.ui.components.SidePanelChannelList
import com.example.ui.components.SidePanelGroupEntry
import com.example.ui.components.SidePanelGroupList
import com.example.ui.theme.LocalSidePanelAlpha
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.pureStreamPanelTextShadow
import com.example.ui.theme.requestFocusSafely

private enum class TvSidePanelFocus {
    CHANNELS,
    GROUPS,
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerTvDoubleSidePanel(
    uiState: PlayerUiState,
    onGroupFocused: (String) -> Unit,
    onGroupSelected: (String) -> Unit,
    onSelectChannel: (Long) -> Unit,
    onLoadMoreChannels: () -> Unit,
    onVisibleChannelIdsChanged: (List<Long>) -> Unit,
    onUserInteraction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tvModeState = LocalTvModeState.current
    val inputModeManager = LocalInputModeManager.current
    val currentChannelId = uiState.channel?.id ?: -1L

    val favoritesLabel = stringResource(R.string.guide_group_favorites)
    val recentsLabel = stringResource(R.string.guide_group_recents)
    val allChannelsLabel = stringResource(R.string.guide_group_all_channels)
    val groupsHeaderTitle = stringResource(R.string.player_panel_groups_title)

    val groupItems = remember(
        uiState.favoriteCount,
        uiState.recentCount,
        uiState.totalChannelCount,
        uiState.availableGroups,
        favoritesLabel,
        recentsLabel,
        allChannelsLabel,
    ) {
        buildList {
            add(
                SidePanelGroupEntry(
                    key = FAVORITES_GROUP_KEY,
                    title = favoritesLabel,
                    count = uiState.favoriteCount,
                    icon = Icons.Filled.Star,
                ),
            )
            add(
                SidePanelGroupEntry(
                    key = RECENTS_GROUP_KEY,
                    title = recentsLabel,
                    count = uiState.recentCount,
                    icon = Icons.Outlined.History,
                ),
            )
            add(
                SidePanelGroupEntry(
                    key = ALL_CHANNELS_GROUP_KEY,
                    title = allChannelsLabel,
                    count = uiState.totalChannelCount,
                    icon = Icons.Outlined.LiveTv,
                ),
            )
            uiState.availableGroups.forEach { group ->
                add(
                    SidePanelGroupEntry(
                        key = group.groupTitle,
                        title = group.groupTitle,
                        count = group.channelCount,
                        icon = Icons.Outlined.Folder,
                    ),
                )
            }
        }
    }

    val activeBrowsedGroup = uiState.browsedGroupKey.ifBlank {
        uiState.groupKey.ifBlank { ALL_CHANNELS_GROUP_KEY }
    }
    val activeHighlightedGroup = uiState.highlightedGroupKey.ifBlank { activeBrowsedGroup }

    val activeGroupEntry = remember(groupItems, activeBrowsedGroup) {
        groupItems.find { it.key == activeBrowsedGroup }
            ?: SidePanelGroupEntry(
                key = activeBrowsedGroup,
                title = allChannelsLabel,
                count = uiState.groupChannels.size,
                icon = Icons.Outlined.LiveTv,
            )
    }

    val groupListState = rememberLazyListState()
    val channelListState = rememberLazyListState()
    val groupFocusRequesters = remember(groupItems) {
        groupItems.associate { it.key to FocusRequester() }
    }
    val channelFocusRequesters = remember(uiState.groupChannels) {
        uiState.groupChannels.associate { it.id to FocusRequester() }
    }
    val emptyChannelsFocusRequester = remember { FocusRequester() }

    var focusSide by remember { mutableStateOf(TvSidePanelFocus.CHANNELS) }
    var focusChannelsRequestToken by remember { mutableIntStateOf(1) }
    var handledChannelsRequestToken by remember { mutableIntStateOf(0) }
    var focusGroupsRequestToken by remember { mutableIntStateOf(0) }

    // Ensure Panel 1 is scrolled to the current group on initial open
    LaunchedEffect(Unit) {
        val groupIndex = groupItems.indexOfFirst { it.key == activeHighlightedGroup }.coerceAtLeast(0)
        runCatching {
            groupListState.scrollToItem((groupIndex - 2).coerceAtLeast(0))
        }
    }

    // Focus Panel 2 (current channel if present, otherwise first channel) on open or explicit OK/Right from Panel 1
    LaunchedEffect(
        focusChannelsRequestToken,
        focusSide,
        uiState.isLoadingChannelList,
        uiState.browsedGroupKey,
        uiState.groupChannels,
    ) {
        if (focusSide != TvSidePanelFocus.CHANNELS ||
            uiState.isLoadingChannelList ||
            handledChannelsRequestToken == focusChannelsRequestToken
        ) {
            return@LaunchedEffect
        }

        if (uiState.groupChannels.isEmpty()) {
            handledChannelsRequestToken = focusChannelsRequestToken
            inputModeManager.requestInputMode(InputMode.Keyboard)
            emptyChannelsFocusRequester.requestFocusSafely()
            return@LaunchedEffect
        }

        val targetIndex = uiState.groupChannels.indexOfFirst { it.id == currentChannelId }
            .takeIf { it >= 0 } ?: 0
        val targetChannelId = uiState.groupChannels[targetIndex].id
        val requester = channelFocusRequesters[targetChannelId] ?: return@LaunchedEffect

        handledChannelsRequestToken = focusChannelsRequestToken
        runCatching {
            channelListState.scrollToItem((targetIndex - 3).coerceAtLeast(0))
        }
        inputModeManager.requestInputMode(InputMode.Keyboard)
        repeat(15) {
            withFrameNanos { }
            inputModeManager.requestInputMode(InputMode.Keyboard)
            if (requester.requestFocusSafely()) return@LaunchedEffect
        }
    }

    // Focus Panel 1 on the currently highlighted group when pressing Left from Panel 2
    LaunchedEffect(focusGroupsRequestToken) {
        if (focusGroupsRequestToken <= 0 || focusSide != TvSidePanelFocus.GROUPS) return@LaunchedEffect
        val targetIndex = groupItems.indexOfFirst { it.key == activeHighlightedGroup }.coerceAtLeast(0)
        val requester = groupFocusRequesters[activeHighlightedGroup] ?: groupFocusRequesters.values.firstOrNull()
        runCatching {
            groupListState.scrollToItem((targetIndex - 2).coerceAtLeast(0))
        }
        if (requester != null) {
            inputModeManager.requestInputMode(InputMode.Keyboard)
            repeat(15) {
                withFrameNanos { }
                inputModeManager.requestInputMode(InputMode.Keyboard)
                if (requester.requestFocusSafely()) return@LaunchedEffect
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("player_tv_double_side_panel_container"),
    ) {
        val screenWidth = maxWidth
        val panel1Width = (screenWidth * 0.20f).coerceAtLeast(164.dp)
        val panel2Width = (screenWidth * 0.32f).coerceAtLeast(240.dp)

        // Tap-anywhere-else scrim to close on mouse/touch without dimming the playing video heavily
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        )

        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(
                    start = tvModeState.safeHorizontalMargin,
                    top = tvModeState.safeVerticalMargin,
                    bottom = tvModeState.safeVerticalMargin,
                )
                .fillMaxHeight(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SidePanelGroupList(
                groups = groupItems,
                activeGroupKey = activeHighlightedGroup,
                rowSize = uiState.rowSize,
                listState = groupListState,
                focusRequesters = groupFocusRequesters,
                headerTitle = groupsHeaderTitle,
                onSelectGroup = { key ->
                    onGroupSelected(key)
                    focusSide = TvSidePanelFocus.CHANNELS
                    focusChannelsRequestToken++
                },
                onGroupFocused = { key ->
                    if (focusSide == TvSidePanelFocus.GROUPS) {
                        onGroupFocused(key)
                    }
                },
                onDirectionRight = {
                    onGroupSelected(activeHighlightedGroup)
                    focusSide = TvSidePanelFocus.CHANNELS
                    focusChannelsRequestToken++
                },
                onUserInteraction = onUserInteraction,
                panelTestTag = "player_groups_panel",
                itemTestTagPrefix = "player_group_item_",
                modifier = Modifier
                    .width(panel1Width)
                    .fillMaxHeight(),
            )

            if (uiState.groupChannels.isEmpty() && !uiState.isLoadingChannelList) {
                EmptyPlayerChannelSidePanel(
                    headerTitle = activeGroupEntry.title,
                    channelCount = activeGroupEntry.count,
                    focusRequester = emptyChannelsFocusRequester,
                    onDirectionLeft = {
                        focusSide = TvSidePanelFocus.GROUPS
                        focusGroupsRequestToken++
                    },
                    onDirectionRight = onDismiss,
                    onUserInteraction = onUserInteraction,
                    modifier = Modifier
                        .width(panel2Width)
                        .fillMaxHeight(),
                )
            } else {
                SidePanelChannelList(
                    headerTitle = activeGroupEntry.title,
                    channelCount = activeGroupEntry.count,
                    channels = uiState.groupChannels,
                    activeChannelId = currentChannelId,
                    nowNextByChannelId = uiState.channelListNowNext,
                    currentTimeMs = uiState.currentTimeMs,
                    rowSize = uiState.rowSize,
                    listState = channelListState,
                    focusRequesters = channelFocusRequesters,
                    isLoading = uiState.isLoadingChannelList,
                    hasMoreChannels = uiState.hasMoreGroupChannels,
                    onLoadMore = onLoadMoreChannels,
                    onVisibleChannelIdsChanged = onVisibleChannelIdsChanged,
                    onSelectChannel = onSelectChannel,
                    onDirectionLeft = {
                        focusSide = TvSidePanelFocus.GROUPS
                        focusGroupsRequestToken++
                    },
                    onDirectionRight = onDismiss,
                    onChannelFocused = { onUserInteraction() },
                    onUserInteraction = onUserInteraction,
                    panelTestTag = "player_channels_panel",
                    modifier = Modifier
                        .width(panel2Width)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun EmptyPlayerChannelSidePanel(
    headerTitle: String,
    channelCount: Int,
    focusRequester: FocusRequester,
    onDirectionLeft: () -> Unit,
    onDirectionRight: () -> Unit,
    onUserInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val panelAlpha = LocalSidePanelAlpha.current
    val textShadow = remember { pureStreamPanelTextShadow() }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = panelAlpha),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = modifier
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    onUserInteraction()
                    when (keyEvent.key) {
                        Key.DirectionLeft -> {
                            onDirectionLeft()
                            return@onPreviewKeyEvent true
                        }
                        Key.DirectionRight -> {
                            onDirectionRight()
                            return@onPreviewKeyEvent true
                        }
                        else -> Unit
                    }
                }
                false
            }
            .testTag("player_channels_panel"),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = headerTitle,
                    style = MaterialTheme.typography.titleSmall.copy(shadow = textShadow),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = channelCount.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(shadow = textShadow),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.guide_empty_group_message),
                    style = MaterialTheme.typography.bodySmall.copy(shadow = textShadow),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
