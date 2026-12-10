package com.example.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.example.ui.components.PureStreamTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.core.database.ChannelEntity
import com.example.core.database.ChannelGroupSummary
import com.example.guide.ChannelMatchDialog
import com.example.guide.data.ChannelNowNext
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.live.data.FAVORITES_GROUP_KEY
import com.example.live.data.RECENTS_GROUP_KEY
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalTvFocusMemory
import com.example.ui.theme.LocalTvFocusRegistry
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.onTvLongPressOrMenu
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun LiveScreen(
    viewModel: LiveViewModel,
    onChannelClick: (channelId: Long, groupKey: String) -> Unit,
    onNavigateToPlaylists: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val tvModeState = LocalTvModeState.current
    val focusMemory = LocalTvFocusMemory.current
    var actionMenuChannel by remember { mutableStateOf<ChannelEntity?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("live_screen"),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (uiState.importStatus.isImporting) {
                LinearProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("live_loading_indicator"),
                )
            }

            val errorMessage = uiState.importStatus.lastErrorMessage
            if (errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("live_error_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { viewModel.clearError() }) {
                            Text(
                                text = stringResource(R.string.action_dismiss),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            if (uiState.totalChannelCount == 0 && uiState.allGroups.isEmpty()) {
                LiveEmptyState(
                    isImporting = uiState.importStatus.isImporting,
                    isTvMode = tvModeState.isTvMode,
                    onNavigateToPlaylists = onNavigateToPlaylists,
                    modifier = Modifier.weight(1f),
                )
            } else {
                val isTwoPane = tvModeState.isTvMode || adaptiveInfo.isWideScreen

                if (isTwoPane) {
                    LaunchedEffect(uiState.totalChannelCount, uiState.pageState.selectedGroupKey) {
                        if (uiState.pageState.selectedGroupKey == null && uiState.totalChannelCount > 0) {
                            viewModel.selectGroup(ALL_CHANNELS_GROUP_KEY)
                        }
                    }

                    val leftColumnWidth = when {
                        tvModeState.isTvMode -> 288.dp
                        adaptiveInfo.isExpandedWidth -> 268.dp
                        else -> 224.dp
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        GroupListPane(
                            groups = uiState.filteredGroups,
                            totalChannelCount = uiState.totalChannelCount,
                            favoriteCount = uiState.favoriteCount,
                            recentCount = uiState.recentCount,
                            selectedGroupKey = uiState.pageState.selectedGroupKey,
                            searchQuery = uiState.groupSearchQuery,
                            initialScrollIndex = viewModel.savedGroupScrollIndex,
                            initialScrollOffset = viewModel.savedGroupScrollOffset,
                            isTvMode = tvModeState.isTvMode,
                            onSaveScrollPosition = viewModel::saveGroupScrollPosition,
                            onSearchQueryChange = viewModel::onGroupSearchChanged,
                            onSelectGroup = viewModel::selectGroup,
                            modifier = Modifier
                                .width(leftColumnWidth)
                                .fillMaxHeight(),
                        )

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        )

                        val activeGroupKey = uiState.pageState.selectedGroupKey
                        if (activeGroupKey != null) {
                            ChannelListPane(
                                pageState = uiState.pageState,
                                nowNextByChannelId = uiState.nowNextByChannelId,
                                currentTimeMs = uiState.currentTimeMs,
                                showBackButton = false,
                                isTvMode = tvModeState.isTvMode,
                                initialScrollIndex = viewModel.savedChannelScrollIndex,
                                initialScrollOffset = viewModel.savedChannelScrollOffset,
                                restoredFocusChannelKey = focusMemory.getLastFocused("live_channel"),
                                onChannelFocused = { key -> focusMemory.recordFocus("live_channel", key) },
                                onSaveScrollPosition = viewModel::saveChannelScrollPosition,
                                onBackClick = {},
                                onSearchQueryChange = viewModel::onChannelSearchChanged,
                                onChannelClick = { channelId ->
                                    onChannelClick(channelId, activeGroupKey)
                                },
                                onOpenActionMenu = { channel -> actionMenuChannel = channel },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onHideChannel = viewModel::hideChannel,
                                onFixGuideMatch = viewModel::openMatchPicker,
                                onLoadMore = viewModel::loadNextPage,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.live_select_group_prompt),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        val selectedGroupKey = uiState.pageState.selectedGroupKey
                        if (selectedGroupKey == null) {
                            GroupListPane(
                                groups = uiState.filteredGroups,
                                totalChannelCount = uiState.totalChannelCount,
                                favoriteCount = uiState.favoriteCount,
                                recentCount = uiState.recentCount,
                                selectedGroupKey = null,
                                searchQuery = uiState.groupSearchQuery,
                                initialScrollIndex = viewModel.savedGroupScrollIndex,
                                initialScrollOffset = viewModel.savedGroupScrollOffset,
                                isTvMode = tvModeState.isTvMode,
                                onSaveScrollPosition = viewModel::saveGroupScrollPosition,
                                onSearchQueryChange = viewModel::onGroupSearchChanged,
                                onSelectGroup = viewModel::selectGroup,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            BackHandler {
                                viewModel.clearSelectedGroup()
                            }
                            ChannelListPane(
                                pageState = uiState.pageState,
                                nowNextByChannelId = uiState.nowNextByChannelId,
                                currentTimeMs = uiState.currentTimeMs,
                                showBackButton = true,
                                isTvMode = tvModeState.isTvMode,
                                initialScrollIndex = viewModel.savedChannelScrollIndex,
                                initialScrollOffset = viewModel.savedChannelScrollOffset,
                                restoredFocusChannelKey = focusMemory.getLastFocused("live_channel"),
                                onChannelFocused = { key -> focusMemory.recordFocus("live_channel", key) },
                                onSaveScrollPosition = viewModel::saveChannelScrollPosition,
                                onBackClick = viewModel::clearSelectedGroup,
                                onSearchQueryChange = viewModel::onChannelSearchChanged,
                                onChannelClick = { channelId ->
                                    onChannelClick(channelId, selectedGroupKey)
                                },
                                onOpenActionMenu = { channel -> actionMenuChannel = channel },
                                onToggleFavorite = viewModel::toggleFavorite,
                                onHideChannel = viewModel::hideChannel,
                                onFixGuideMatch = viewModel::openMatchPicker,
                                onLoadMore = viewModel::loadNextPage,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }

        val menuTarget = actionMenuChannel
        if (menuTarget != null) {
            LiveChannelActionOverlay(
                channel = menuTarget,
                onPlay = {
                    val groupKey = uiState.pageState.selectedGroupKey ?: ALL_CHANNELS_GROUP_KEY
                    actionMenuChannel = null
                    onChannelClick(menuTarget.id, groupKey)
                },
                onToggleFavorite = {
                    actionMenuChannel = null
                    viewModel.toggleFavorite(menuTarget.id)
                },
                onHideChannel = {
                    actionMenuChannel = null
                    viewModel.hideChannel(menuTarget.id)
                },
                onFixGuideMatch = {
                    actionMenuChannel = null
                    viewModel.openMatchPicker(menuTarget)
                },
                onDismiss = { actionMenuChannel = null },
            )
        }
    }

    val matchTarget = uiState.matchTargetChannel
    if (matchTarget != null) {
        ChannelMatchDialog(
            channel = matchTarget,
            candidates = uiState.matchCandidates,
            onSearchQueryChange = viewModel::searchGuideChannels,
            onSelectGuideChannel = { guideChannel ->
                viewModel.selectManualGuideMatch(matchTarget.id, guideChannel)
            },
            onResetToAuto = {
                viewModel.selectManualGuideMatch(matchTarget.id, null)
            },
            onDismiss = viewModel::dismissMatchPicker,
        )
    }
}

@Composable
private fun LiveEmptyState(
    isImporting: Boolean,
    isTvMode: Boolean,
    onNavigateToPlaylists: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val buttonFocusRequester = remember { FocusRequester() }
    RegisterTvInitialFocus(
        key = "live_empty_state",
        focusRequester = buttonFocusRequester,
        label = "live_go_to_playlists_button",
        enabled = isTvMode && !isImporting,
    )
    LaunchedEffect(isTvMode, isImporting) {
        if (isTvMode && !isImporting) {
            buttonFocusRequester.requestFocusSafely()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 540.dp),
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(brush = PureStreamThemeTokens.colors.cardAccentGradient),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LiveTv,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(34.dp),
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = if (isImporting) {
                        stringResource(R.string.playlists_importing)
                    } else {
                        stringResource(R.string.live_empty_title)
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
                if (isImporting) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.live_empty_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(22.dp))
                    Button(
                        onClick = onNavigateToPlaylists,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .focusRequester(buttonFocusRequester)
                            .tvFocusStyle(
                                shape = RoundedCornerShape(50),
                                focusLabel = "live_go_to_playlists_button",
                            )
                            .testTag("live_go_to_playlists_button"),
                    ) {
                        Text(text = stringResource(R.string.live_open_playlists))
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupListPane(
    groups: List<ChannelGroupSummary>,
    totalChannelCount: Int,
    favoriteCount: Int,
    recentCount: Int,
    selectedGroupKey: String?,
    searchQuery: String,
    initialScrollIndex: Int,
    initialScrollOffset: Int,
    isTvMode: Boolean,
    onSaveScrollPosition: (Int, Int) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectGroup: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val favoritesLabel = stringResource(R.string.live_favorites_group)
    val recentsLabel = stringResource(R.string.live_recents_group)
    val allLabel = stringResource(R.string.live_all_channels)

    val showFavorites = searchQuery.isBlank() ||
        favoritesLabel.contains(searchQuery.trim(), ignoreCase = true)
    val showRecents = searchQuery.isBlank() ||
        recentsLabel.contains(searchQuery.trim(), ignoreCase = true)
    val showAllChannels = searchQuery.isBlank() && totalChannelCount > 0

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = initialScrollIndex,
        initialFirstVisibleItemScrollOffset = initialScrollOffset,
    )

    val allChannelsFocusRequester = remember { FocusRequester() }
    val firstGroupFocusRequester = remember { FocusRequester() }
    val favoritesFocusRequester = remember { FocusRequester() }
    val selectedGroupFocusRequester = remember { FocusRequester() }

    val activeSelectedOrInitialRequester = when {
        selectedGroupKey == ALL_CHANNELS_GROUP_KEY && showAllChannels -> allChannelsFocusRequester
        selectedGroupKey == FAVORITES_GROUP_KEY && showFavorites -> favoritesFocusRequester
        selectedGroupKey != null && groups.any { it.groupTitle == selectedGroupKey } -> selectedGroupFocusRequester
        showAllChannels -> allChannelsFocusRequester
        groups.isNotEmpty() -> firstGroupFocusRequester
        showFavorites -> favoritesFocusRequester
        else -> null
    }
    val activeInitialLabel = when {
        selectedGroupKey == ALL_CHANNELS_GROUP_KEY -> "group_row_all"
        selectedGroupKey == FAVORITES_GROUP_KEY -> "group_row_favorites"
        selectedGroupKey != null -> "group_row_$selectedGroupKey"
        showAllChannels -> "group_row_all"
        groups.isNotEmpty() -> "group_row_${groups.first().groupTitle}"
        showFavorites -> "group_row_favorites"
        else -> "live_groups"
    }

    val tvFocusRegistry = LocalTvFocusRegistry.current
    var initialFocusApplied by remember { mutableStateOf(false) }

    DisposableEffect(activeSelectedOrInitialRequester) {
        tvFocusRegistry.contentEntryFocusRequester = activeSelectedOrInitialRequester
        onDispose {
            if (tvFocusRegistry.contentEntryFocusRequester === activeSelectedOrInitialRequester) {
                tvFocusRegistry.contentEntryFocusRequester = null
            }
        }
    }

    if (activeSelectedOrInitialRequester != null) {
        RegisterTvInitialFocus(
            key = "live_group_pane",
            focusRequester = activeSelectedOrInitialRequester,
            label = activeInitialLabel,
            enabled = isTvMode,
        )
    }

    LaunchedEffect(isTvMode, activeSelectedOrInitialRequester) {
        if (!isTvMode || initialFocusApplied) return@LaunchedEffect
        if (tvFocusRegistry.userMovedFocus || tvFocusRegistry.focusedItemName != null) {
            initialFocusApplied = true
            return@LaunchedEffect
        }
        val requester = activeSelectedOrInitialRequester ?: return@LaunchedEffect
        if (requester.requestFocusSafely()) {
            initialFocusApplied = true
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collect { (index, offset) ->
                onSaveScrollPosition(index, offset)
            }
    }

    val railFocusRequester = tvFocusRegistry.activeRailFocusRequester
    Column(
        modifier = modifier.focusProperties {
            if (railFocusRequester != null) {
                left = railFocusRequester
            }
        },
    ) {
        SearchBox(
            query = searchQuery,
            placeholder = stringResource(R.string.live_search_groups_hint),
            onQueryChange = onSearchQueryChange,
            testTag = "live_group_search_input",
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
        )

        if (!showFavorites && !showRecents && !showAllChannels && groups.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.live_no_matching_groups),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, top = 6.dp, end = 12.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showFavorites) {
                    item(key = FAVORITES_GROUP_KEY) {
                        GroupRow(
                            title = favoritesLabel,
                            channelCount = favoriteCount,
                            icon = Icons.Filled.Favorite,
                            iconTint = MaterialTheme.colorScheme.primary,
                            isSelected = selectedGroupKey == FAVORITES_GROUP_KEY,
                            onClick = { onSelectGroup(FAVORITES_GROUP_KEY) },
                            testTag = "group_row_favorites",
                            modifier = if (!showAllChannels && groups.isEmpty()) {
                                Modifier.focusRequester(favoritesFocusRequester)
                            } else {
                                Modifier
                            },
                        )
                    }
                }

                if (showRecents) {
                    item(key = RECENTS_GROUP_KEY) {
                        GroupRow(
                            title = recentsLabel,
                            channelCount = recentCount,
                            icon = Icons.Outlined.History,
                            iconTint = MaterialTheme.colorScheme.tertiary,
                            isSelected = selectedGroupKey == RECENTS_GROUP_KEY,
                            onClick = { onSelectGroup(RECENTS_GROUP_KEY) },
                            testTag = "group_row_recents",
                        )
                    }
                }

                if (showAllChannels) {
                    item(key = ALL_CHANNELS_GROUP_KEY) {
                        GroupRow(
                            title = allLabel,
                            channelCount = totalChannelCount,
                            icon = Icons.Outlined.LiveTv,
                            iconTint = MaterialTheme.colorScheme.tertiary,
                            isSelected = selectedGroupKey == ALL_CHANNELS_GROUP_KEY,
                            onClick = { onSelectGroup(ALL_CHANNELS_GROUP_KEY) },
                            testTag = "group_row_all",
                            modifier = Modifier.focusRequester(allChannelsFocusRequester),
                        )
                    }
                }

                items(
                    items = groups,
                    key = { it.groupTitle },
                ) { group ->
                    val isSelected = selectedGroupKey == group.groupTitle
                    val isFirstGroup = !showAllChannels && groups.firstOrNull()?.groupTitle == group.groupTitle
                    GroupRow(
                        title = group.groupTitle,
                        channelCount = group.channelCount,
                        icon = Icons.Outlined.Folder,
                        iconTint = MaterialTheme.colorScheme.tertiary,
                        isSelected = isSelected,
                        onClick = { onSelectGroup(group.groupTitle) },
                        testTag = "group_row_${group.groupTitle}",
                        modifier = when {
                            isSelected -> Modifier.focusRequester(selectedGroupFocusRequester)
                            isFirstGroup -> Modifier.focusRequester(firstGroupFocusRequester)
                            else -> Modifier
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupRow(
    title: String,
    channelCount: Int,
    icon: ImageVector,
    iconTint: Color,
    isSelected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(16.dp)
    val tvFocusRegistry = LocalTvFocusRegistry.current
    val railFocusRequester = tvFocusRegistry.activeRailFocusRequester
    Surface(
        onClick = onClick,
        shape = cardShape,
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = if (isSelected) {
            null
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        },
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .focusProperties {
                if (railFocusRequester != null) {
                    left = railFocusRequester
                }
            }
            .tvFocusStyle(shape = cardShape, focusLabel = testTag)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    iconTint
                },
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.live_channels_count, channelCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
private fun ChannelListPane(
    pageState: LiveChannelsPageState,
    nowNextByChannelId: Map<Long, ChannelNowNext>,
    currentTimeMs: Long,
    showBackButton: Boolean,
    isTvMode: Boolean,
    initialScrollIndex: Int,
    initialScrollOffset: Int,
    restoredFocusChannelKey: String?,
    onChannelFocused: (String) -> Unit,
    onSaveScrollPosition: (Int, Int) -> Unit,
    onBackClick: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onChannelClick: (Long) -> Unit,
    onOpenActionMenu: (ChannelEntity) -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onHideChannel: (Long) -> Unit,
    onFixGuideMatch: (ChannelEntity) -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState(
        initialFirstVisibleItemIndex = initialScrollIndex,
        initialFirstVisibleItemScrollOffset = initialScrollOffset,
    )
    val restoredFocusRequester = remember { FocusRequester() }
    val firstChannelFocusRequester = remember { FocusRequester() }
    val hasRestoredChannel = restoredFocusChannelKey != null &&
        pageState.channels.any { it.id.toString() == restoredFocusChannelKey }
    val firstChannel = pageState.channels.firstOrNull()

    if (hasRestoredChannel) {
        RegisterTvInitialFocus(
            key = "live_channel_pane_restored",
            focusRequester = restoredFocusRequester,
            label = "channel_$restoredFocusChannelKey",
            enabled = isTvMode,
        )
    } else if (showBackButton && firstChannel != null) {
        RegisterTvInitialFocus(
            key = "live_channel_pane_first",
            focusRequester = firstChannelFocusRequester,
            label = firstChannel.name,
            enabled = isTvMode,
        )
    }

    var initialFocusApplied by remember { mutableStateOf(false) }
    val tvFocusRegistry = LocalTvFocusRegistry.current

    LaunchedEffect(isTvMode, hasRestoredChannel, firstChannel?.id) {
        if (!isTvMode || initialFocusApplied) return@LaunchedEffect
        if (tvFocusRegistry.userMovedFocus || tvFocusRegistry.focusedItemName != null) {
            initialFocusApplied = true
            return@LaunchedEffect
        }
        if (hasRestoredChannel) {
            if (restoredFocusRequester.requestFocusSafely()) {
                initialFocusApplied = true
            }
        } else if (showBackButton && firstChannel != null) {
            if (firstChannelFocusRequester.requestFocusSafely()) {
                initialFocusApplied = true
            }
        }
    }

    LaunchedEffect(gridState, pageState.channels.isNotEmpty()) {
        if (pageState.channels.isNotEmpty()) {
            snapshotFlow { gridState.firstVisibleItemIndex to gridState.firstVisibleItemScrollOffset }
                .distinctUntilChanged()
                .collect { (index, offset) ->
                    onSaveScrollPosition(index, offset)
                }
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val totalLoaded = gridState.layoutInfo.totalItemsCount
            totalLoaded > 0 && lastVisible >= totalLoaded - 25
        }
    }

    LaunchedEffect(shouldLoadMore, pageState.hasMore, pageState.isLoadingPage) {
        if (shouldLoadMore && pageState.hasMore && !pageState.isLoadingPage) {
            onLoadMore()
        }
    }

    val groupTitleText = when (pageState.selectedGroupKey) {
        FAVORITES_GROUP_KEY -> stringResource(R.string.live_favorites_group)
        RECENTS_GROUP_KEY -> stringResource(R.string.live_recents_group)
        ALL_CHANNELS_GROUP_KEY -> stringResource(R.string.live_all_channels)
        else -> pageState.selectedGroupKey.orEmpty()
    }

    val showGroupSubtitle = pageState.selectedGroupKey == ALL_CHANNELS_GROUP_KEY ||
        pageState.selectedGroupKey == FAVORITES_GROUP_KEY ||
        pageState.selectedGroupKey == RECENTS_GROUP_KEY

    BoxWithConstraints(modifier = modifier) {
        val paneWidth = maxWidth
        val useInlineTopSearch = !showBackButton && paneWidth >= 520.dp
        val useGridColumns = paneWidth >= 520.dp

        Column(modifier = Modifier.fillMaxSize()) {
            if (useInlineTopSearch) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(brush = PureStreamThemeTokens.colors.paneHeaderGradient)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = groupTitleText,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.live_channels_count, pageState.matchingCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    SearchBox(
                        query = pageState.channelSearchQuery,
                        placeholder = stringResource(R.string.live_search_channels_hint),
                        onQueryChange = onSearchQueryChange,
                        testTag = "live_channel_search_input",
                        modifier = Modifier.widthIn(min = 220.dp, max = 340.dp),
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(brush = PureStreamThemeTokens.colors.paneHeaderGradient)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showBackButton) {
                        IconButton(
                            onClick = onBackClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(shape = CircleShape, focusLabel = "live_channels_back_button")
                                .testTag("live_channels_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = groupTitleText,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.live_channels_count, pageState.matchingCount),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }

                SearchBox(
                    query = pageState.channelSearchQuery,
                    placeholder = stringResource(R.string.live_search_channels_hint),
                    onQueryChange = onSearchQueryChange,
                    testTag = "live_channel_search_input",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            if (pageState.isLoadingPage && pageState.channels.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (pageState.channels.isEmpty()) {
                val emptyMessage = when {
                    pageState.channelSearchQuery.isNotBlank() ->
                        stringResource(R.string.live_no_matching_channels)
                    pageState.selectedGroupKey == FAVORITES_GROUP_KEY ->
                        stringResource(R.string.live_no_favorites_yet)
                    pageState.selectedGroupKey == RECENTS_GROUP_KEY ->
                        stringResource(R.string.live_no_recents_yet)
                    else -> stringResource(R.string.live_no_matching_channels)
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = emptyMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = if (useGridColumns) {
                        GridCells.Adaptive(minSize = if (isTvMode) 310.dp else 270.dp)
                    } else {
                        GridCells.Fixed(1)
                    },
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 84.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isTvMode) 14.dp else 10.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isTvMode) 14.dp else 10.dp),
                ) {
                    items(
                        items = pageState.channels,
                        key = { it.id },
                    ) { channel ->
                        val nowNext = nowNextByChannelId[channel.id]
                        val cardFocusModifier = when {
                            restoredFocusChannelKey == channel.id.toString() ->
                                Modifier.focusRequester(restoredFocusRequester)
                            firstChannel?.id == channel.id ->
                                Modifier.focusRequester(firstChannelFocusRequester)
                            else -> Modifier
                        }
                        if (useGridColumns) {
                            ChannelGridCard(
                                channel = channel,
                                nowNext = nowNext,
                                currentTimeMs = currentTimeMs,
                                showGroupLabel = showGroupSubtitle,
                                isTvMode = isTvMode,
                                focusModifier = cardFocusModifier,
                                onFocused = { onChannelFocused(channel.id.toString()) },
                                onClick = { onChannelClick(channel.id) },
                                onLongPress = { onOpenActionMenu(channel) },
                                onToggleFavorite = { onToggleFavorite(channel.id) },
                                onHideChannel = { onHideChannel(channel.id) },
                                onFixGuideMatch = { onFixGuideMatch(channel) },
                            )
                        } else {
                            ChannelRow(
                                channel = channel,
                                nowNext = nowNext,
                                currentTimeMs = currentTimeMs,
                                showGroupLabel = showGroupSubtitle,
                                isTvMode = isTvMode,
                                focusModifier = cardFocusModifier,
                                onFocused = { onChannelFocused(channel.id.toString()) },
                                onClick = { onChannelClick(channel.id) },
                                onLongPress = { onOpenActionMenu(channel) },
                                onToggleFavorite = { onToggleFavorite(channel.id) },
                                onHideChannel = { onHideChannel(channel.id) },
                                onFixGuideMatch = { onFixGuideMatch(channel) },
                            )
                        }
                    }

                    if (pageState.isLoadingPage) {
                        item(
                            key = "loading_more",
                            span = { GridItemSpan(maxLineSpan) },
                        ) {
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
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelRow(
    channel: ChannelEntity,
    nowNext: ChannelNowNext?,
    currentTimeMs: Long,
    showGroupLabel: Boolean,
    isTvMode: Boolean,
    focusModifier: Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggleFavorite: () -> Unit,
    onHideChannel: () -> Unit,
    onFixGuideMatch: () -> Unit,
) {
    val cardShape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = cardShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = focusModifier
                .weight(1f)
                .minimumInteractiveComponentSize()
                .onTvLongPressOrMenu(onTrigger = onLongPress)
                .tvFocusStyle(
                    shape = cardShape,
                    focusLabel = "channel_${channel.name}",
                    onFocused = onFocused,
                )
                .clip(cardShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongPress,
                )
                .testTag("channel_row_${channel.id}"),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChannelLogo(
                    logoUrl = channel.logoUrl,
                    channelName = channel.name,
                    modifier = Modifier.size(if (isTvMode) 56.dp else 48.dp),
                )
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = channel.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (showGroupLabel) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = channel.groupTitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    ChannelNowNextSnippet(
                        nowNext = nowNext,
                        currentTimeMs = currentTimeMs,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                )
            }
        }

        Spacer(modifier = Modifier.width(2.dp))

        FavoriteToggleButton(
            isFavorite = channel.isFavorite,
            onToggleFavorite = onToggleFavorite,
            testTag = "channel_favorite_${channel.id}",
        )

        ChannelOverflowMenuButton(
            channelId = channel.id,
            isFavorite = channel.isFavorite,
            onToggleFavorite = onToggleFavorite,
            onHideChannel = onHideChannel,
            onFixGuideMatch = onFixGuideMatch,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelGridCard(
    channel: ChannelEntity,
    nowNext: ChannelNowNext?,
    currentTimeMs: Long,
    showGroupLabel: Boolean,
    isTvMode: Boolean,
    focusModifier: Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggleFavorite: () -> Unit,
    onHideChannel: () -> Unit,
    onFixGuideMatch: () -> Unit,
) {
    val cardShape = RoundedCornerShape(18.dp)
    val innerShape = RoundedCornerShape(14.dp)
    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = innerShape,
                color = Color.Transparent,
                modifier = focusModifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .onTvLongPressOrMenu(onTrigger = onLongPress)
                    .tvFocusStyle(
                        shape = innerShape,
                        focusLabel = "channel_${channel.name}",
                        onFocused = onFocused,
                    )
                    .clip(innerShape)
                    .combinedClickable(
                        onClick = onClick,
                        onLongClick = onLongPress,
                    )
                    .testTag("channel_row_${channel.id}"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = if (isTvMode) 14.dp else 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChannelLogo(
                        logoUrl = channel.logoUrl,
                        channelName = channel.name,
                        modifier = Modifier.size(if (isTvMode) 56.dp else 46.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = channel.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (showGroupLabel) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = channel.groupTitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        ChannelNowNextSnippet(
                            nowNext = nowNext,
                            currentTimeMs = currentTimeMs,
                        )
                    }
                }
            }

            FavoriteToggleButton(
                isFavorite = channel.isFavorite,
                onToggleFavorite = onToggleFavorite,
                testTag = "channel_favorite_${channel.id}",
            )

            ChannelOverflowMenuButton(
                channelId = channel.id,
                isFavorite = channel.isFavorite,
                onToggleFavorite = onToggleFavorite,
                onHideChannel = onHideChannel,
                onFixGuideMatch = onFixGuideMatch,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LiveChannelActionOverlay(
    channel: ChannelEntity,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    onHideChannel: () -> Unit,
    onFixGuideMatch: () -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val initialActionFocusRequester = remember { FocusRequester() }
    RegisterTvInitialFocus(
        key = "live_action_overlay",
        focusRequester = initialActionFocusRequester,
        label = "live_action_play",
    )

    LaunchedEffect(channel.id) {
        initialActionFocusRequester.requestFocusSafely()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f))
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .testTag("live_channel_action_overlay"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
            shadowElevation = 12.dp,
            modifier = Modifier
                .padding(24.dp)
                .widthIn(min = 300.dp, max = 440.dp)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ChannelLogo(
                        logoUrl = channel.logoUrl,
                        channelName = channel.name,
                        modifier = Modifier.size(48.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.live_channel_actions_title),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = channel.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                ChannelActionModalRow(
                    icon = Icons.Outlined.PlayArrow,
                    label = stringResource(R.string.live_play_channel),
                    onClick = onPlay,
                    modifier = Modifier
                        .focusRequester(initialActionFocusRequester)
                        .testTag("live_action_play"),
                )
                ChannelActionModalRow(
                    icon = if (channel.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    label = stringResource(
                        if (channel.isFavorite) R.string.live_remove_favorite else R.string.live_add_favorite,
                    ),
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("live_action_favorite"),
                )
                ChannelActionModalRow(
                    icon = Icons.Outlined.VisibilityOff,
                    label = stringResource(R.string.live_hide_channel),
                    onClick = onHideChannel,
                    modifier = Modifier.testTag("live_action_hide"),
                )
                ChannelActionModalRow(
                    icon = Icons.Outlined.Build,
                    label = stringResource(R.string.guide_fix_match),
                    onClick = onFixGuideMatch,
                    modifier = Modifier.testTag("live_action_fix_match"),
                )

                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(50))
                        .testTag("live_action_cancel"),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    }
}

@Composable
private fun ChannelActionModalRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape, focusLabel = label),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun ChannelNowNextSnippet(
    nowNext: ChannelNowNext?,
    currentTimeMs: Long,
) {
    val now = nowNext?.now
    val next = nowNext?.next
    if (now == null && next == null) return

    Spacer(modifier = Modifier.height(4.dp))
    if (now != null) {
        Text(
            text = stringResource(R.string.live_now_prefix, now.title),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(3.dp))
        LinearProgressIndicator(
            progress = { now.progressFraction(currentTimeMs) },
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(50)),
        )
    }
    if (next != null) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.live_next_prefix, next.title),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ChannelOverflowMenuButton(
    channelId: Long,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onHideChannel: () -> Unit,
    onFixGuideMatch: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .tvFocusStyle(shape = CircleShape, focusLabel = "channel_menu_$channelId")
                .testTag("channel_menu_$channelId"),
        ) {
            Icon(
                imageVector = Icons.Outlined.MoreVert,
                contentDescription = stringResource(R.string.live_channel_menu),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.guide_fix_match)) },
                onClick = {
                    expanded = false
                    onFixGuideMatch()
                },
                modifier = Modifier.testTag("channel_menu_fix_match_$channelId"),
            )
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(
                            if (isFavorite) {
                                R.string.live_remove_favorite
                            } else {
                                R.string.live_add_favorite
                            },
                        ),
                    )
                },
                onClick = {
                    expanded = false
                    onToggleFavorite()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.live_hide_channel)) },
                onClick = {
                    expanded = false
                    onHideChannel()
                },
                modifier = Modifier.testTag("channel_menu_hide_$channelId"),
            )
        }
    }
}

@Composable
private fun FavoriteToggleButton(
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    testTag: String,
) {
    IconButton(
        onClick = onToggleFavorite,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape = CircleShape, focusLabel = testTag)
            .testTag(testTag),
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
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}

@Composable
fun ChannelLogo(
    logoUrl: String,
    channelName: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Outlined.Tv,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(24.dp),
        )
        if (logoUrl.isNotBlank()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = channelName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp),
            )
        }
    }
}

@Composable
private fun SearchBox(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val fieldShape = RoundedCornerShape(16.dp)
    PureStreamTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = {
            Text(
                text = placeholder,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
            )
        },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.tvFocusStyle(shape = CircleShape),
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
        shape = fieldShape,
        colors = pureStreamTextFieldColors(),
        focusLabel = testTag,
        modifier = modifier
            .testTag(testTag),
    )
}
