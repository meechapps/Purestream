package com.example.vod

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.addons.data.AddonStatusItem
import com.example.addons.data.StremioMetaItem
import com.example.core.database.ProviderVodIdUtils
import com.example.core.database.VodLibraryEntity
import com.example.history.PlaybackHistoryItem
import com.example.history.PlaybackHistoryKind
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalTvFocusMemory
import com.example.ui.theme.LocalTvFocusRegistry
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle
import com.example.vod.data.PROVIDER_SOURCE_LABEL
import com.example.vod.data.VodSourceFilter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VodScreen(
    viewModel: VodViewModel,
    onOpenDetails: (type: String, metaId: String) -> Unit,
    onNavigateToAddons: () -> Unit,
    onNavigateToStreamingServer: () -> Unit = {},
    onLaunchTorrentConnect: (torrentSessionId: String) -> Unit = {},
    onPlayVodSession: (sessionId: String) -> Unit = {},
    onPlayChannel: (channelId: Long) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val tvModeState = LocalTvModeState.current
    val focusMemory = LocalTvFocusMemory.current
    val isWide = adaptiveInfo.isWideScreen || tvModeState.isTvMode
    val emptyFocusRequester = remember { FocusRequester() }
    val modeHomeFocusRequester = remember { FocusRequester() }
    val restoredPosterFocusRequester = remember { FocusRequester() }
    val restoredPosterKey = focusMemory.getLastFocused("vod_poster")
    var isVodMenuExpanded by remember { mutableStateOf(false) }

    val isEmptyRoot = !uiState.hasEnabledAddons &&
        !uiState.hasXtreamPlaylists &&
        uiState.totalProviderVodCount == 0 &&
        uiState.historyEntries.isEmpty() &&
        uiState.recentPlaybackHistory.isEmpty() &&
        uiState.continueWatching.isEmpty() &&
        uiState.myList.isEmpty()

    if (tvModeState.isTvMode) {
        if (isEmptyRoot && !uiState.isSettingUpBuiltInAddon) {
            RegisterTvInitialFocus(
                key = "vod_empty",
                focusRequester = emptyFocusRequester,
                label = "vod_go_to_addons",
            )
        } else if (!isEmptyRoot && !uiState.isLoadingHome) {
            RegisterTvInitialFocus(
                key = "vod_home",
                focusRequester = modeHomeFocusRequester,
                label = "vod_mode_home",
            )
        }
    }
    var initialFocusApplied by remember { mutableStateOf(false) }
    val tvFocusRegistry = LocalTvFocusRegistry.current

    DisposableEffect(modeHomeFocusRequester) {
        tvFocusRegistry.contentEntryFocusRequester = modeHomeFocusRequester
        onDispose {
            if (tvFocusRegistry.contentEntryFocusRequester === modeHomeFocusRequester) {
                tvFocusRegistry.contentEntryFocusRequester = null
            }
        }
    }

    LaunchedEffect(tvModeState.isTvMode, isEmptyRoot, uiState.isSettingUpBuiltInAddon, uiState.isLoadingHome) {
        if (!tvModeState.isTvMode || initialFocusApplied) return@LaunchedEffect
        if (tvFocusRegistry.userMovedFocus || tvFocusRegistry.focusedItemName != null) {
            initialFocusApplied = true
            return@LaunchedEffect
        }
        if (isEmptyRoot && !uiState.isSettingUpBuiltInAddon) {
            if (emptyFocusRequester.requestFocusSafely()) {
                initialFocusApplied = true
            }
        } else if (!isEmptyRoot && !uiState.isLoadingHome) {
            if (restoredPosterKey != null) {
                if (restoredPosterFocusRequester.requestFocusSafely()) {
                    initialFocusApplied = true
                } else if (modeHomeFocusRequester.requestFocusSafely()) {
                    initialFocusApplied = true
                }
            } else {
                if (modeHomeFocusRequester.requestFocusSafely()) {
                    initialFocusApplied = true
                }
            }
        }
    }

    if (uiState.magnetDialog.isOpen) {
        PlayMagnetDialog(
            state = uiState.magnetDialog,
            isServerConnected = uiState.streamingServerState.isConnected,
            serverHost = uiState.streamingServerState.hostOnly,
            onInputChanged = viewModel::onMagnetInputChanged,
            onInspect = viewModel::inspectMagnetLink,
            onSelectFile = { file ->
                viewModel.selectMagnetVideoFile(file, onLaunchTorrentConnect)
            },
            onOpenStreamingSettings = {
                viewModel.dismissMagnetDialog()
                onNavigateToStreamingServer()
            },
            onDismiss = { viewModel.dismissMagnetDialog() },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("vod_screen"),
    ) {
        if (isEmptyRoot) {
            VodEmptyNoAddons(
                isSettingUpBuiltIn = uiState.isSettingUpBuiltInAddon,
                builtInError = uiState.builtInSetupError,
                addonsButtonFocusRequester = emptyFocusRequester,
                onRetryBuiltInSetup = viewModel::retryBuiltInAddonSetup,
                onNavigateToAddons = onNavigateToAddons,
                onOpenPlayMagnet = viewModel::openMagnetDialog,
                modifier = Modifier.fillMaxSize(),
            )
            return@Column
        }

        // Top search bar + mode & source filters
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PureStreamTextField(
                    value = uiState.searchQuery,
                    onValueChange = viewModel::onSearchQueryChanged,
                    singleLine = true,
                    placeholder = { Text(stringResource(R.string.vod_search_hint)) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = null,
                        )
                    },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotBlank()) {
                            IconButton(
                                onClick = viewModel::clearSearch,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(CircleShape)
                                    .testTag("vod_search_clear"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = stringResource(R.string.action_clear),
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.submitSearch() }),
                    shape = RoundedCornerShape(16.dp),
                    colors = pureStreamTextFieldColors(),
                    focusLabel = "vod_search_input",
                    modifier = Modifier
                        .weight(1f)
                        .testTag("vod_search_input"),
                )
                Button(
                    onClick = viewModel::submitSearch,
                    enabled = uiState.searchQuery.isNotBlank(),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(14.dp))
                        .testTag("vod_search_button"),
                ) {
                    Text(stringResource(R.string.vod_search_action))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VodModeChip(
                    label = stringResource(R.string.vod_tab_home),
                    selected = uiState.mode == VodBrowseMode.HOME,
                    onClick = { viewModel.selectMode(VodBrowseMode.HOME) },
                    modifier = Modifier.focusRequester(modeHomeFocusRequester),
                    testTag = "vod_mode_home",
                )
                VodModeChip(
                    label = stringResource(R.string.vod_tab_discover),
                    selected = uiState.mode == VodBrowseMode.DISCOVER,
                    onClick = { viewModel.selectMode(VodBrowseMode.DISCOVER) },
                    testTag = "vod_mode_discover",
                )
                if (uiState.mode == VodBrowseMode.SEARCH || uiState.hasExecutedSearch) {
                    VodModeChip(
                        label = stringResource(R.string.vod_tab_search),
                        selected = uiState.mode == VodBrowseMode.SEARCH,
                        onClick = { viewModel.selectMode(VodBrowseMode.SEARCH) },
                        testTag = "vod_mode_search",
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(
                    onClick = viewModel::refreshHome,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(CircleShape)
                        .testTag("vod_refresh_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.vod_refresh),
                    )
                }
                Box {
                    IconButton(
                        onClick = { isVodMenuExpanded = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(CircleShape)
                            .testTag("vod_menu_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.vod_menu_description),
                        )
                    }
                    DropdownMenu(
                        expanded = isVodMenuExpanded,
                        onDismissRequest = { isVodMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.vod_play_magnet_link)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Link,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                isVodMenuExpanded = false
                                viewModel.openMagnetDialog()
                            },
                            modifier = Modifier
                                .tvFocusStyle(RoundedCornerShape(8.dp))
                                .testTag("vod_menu_play_magnet"),
                        )
                    }
                }
            }

            // Source filter row (All, Addons, My Provider)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "src_all") {
                    VodModeChip(
                        label = stringResource(R.string.vod_source_all),
                        selected = uiState.sourceFilter == VodSourceFilter.ALL,
                        onClick = { viewModel.selectSourceFilter(VodSourceFilter.ALL) },
                        testTag = "vod_source_all",
                    )
                }
                item(key = "src_addons") {
                    VodModeChip(
                        label = stringResource(R.string.vod_source_addons),
                        selected = uiState.sourceFilter == VodSourceFilter.ADDONS,
                        onClick = { viewModel.selectSourceFilter(VodSourceFilter.ADDONS) },
                        testTag = "vod_source_addons",
                    )
                }
                item(key = "src_provider") {
                    VodModeChip(
                        label = stringResource(R.string.vod_source_provider),
                        selected = uiState.sourceFilter == VodSourceFilter.PROVIDER,
                        onClick = { viewModel.selectSourceFilter(VodSourceFilter.PROVIDER) },
                        testTag = "vod_source_provider",
                    )
                }
            }
        }

        if (uiState.providerSyncStatus.isSyncing) {
            ProviderSyncProgressBanner(
                moviesCount = uiState.providerSyncStatus.moviesImported,
                seriesCount = uiState.providerSyncStatus.seriesImported,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        } else if (uiState.providerSyncStatus.lastErrorMessage != null &&
            uiState.sourceFilter == VodSourceFilter.PROVIDER
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("vod_provider_error_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = uiState.providerSyncStatus.lastErrorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = viewModel::dismissProviderSyncError) {
                        Text(stringResource(R.string.action_dismiss))
                    }
                }
            }
        }

        when (uiState.mode) {
            VodBrowseMode.HOME -> VodHomeContent(
                uiState = uiState,
                isWide = isWide,
                isTvMode = tvModeState.isTvMode,
                restoredPosterKey = restoredPosterKey,
                restoredPosterFocusRequester = restoredPosterFocusRequester,
                onPosterFocused = { key -> focusMemory.recordFocus("vod_poster", key) },
                onHistoryEntryClick = { item ->
                    viewModel.onHistoryEntryClick(
                        item = item,
                        onPlayChannel = onPlayChannel,
                        onPlayVodSession = onPlayVodSession,
                        onOpenDetails = onOpenDetails,
                        onLaunchTorrentConnect = onLaunchTorrentConnect,
                    )
                },
                onOpenDetails = onOpenDetails,
                onRemoveHistoryEntry = viewModel::removeHistoryEntry,
                onClearPlaybackHistory = viewModel::clearPlaybackHistory,
                onNavigateToAddons = onNavigateToAddons,
                onRefresh = viewModel::refreshHome,
            )
            VodBrowseMode.DISCOVER -> VodDiscoverContent(
                uiState = uiState,
                isWide = isWide,
                isTvMode = tvModeState.isTvMode,
                restoredPosterKey = restoredPosterKey,
                restoredPosterFocusRequester = restoredPosterFocusRequester,
                onPosterFocused = { key -> focusMemory.recordFocus("vod_poster", key) },
                onSelectType = viewModel::selectDiscoverType,
                onSelectCatalog = viewModel::selectDiscoverCatalog,
                onSelectGenre = viewModel::selectDiscoverGenre,
                onLoadMore = viewModel::loadMoreDiscover,
                onOpenDetails = onOpenDetails,
            )
            VodBrowseMode.SEARCH -> VodSearchContent(
                uiState = uiState,
                isWide = isWide,
                isTvMode = tvModeState.isTvMode,
                restoredPosterKey = restoredPosterKey,
                restoredPosterFocusRequester = restoredPosterFocusRequester,
                onPosterFocused = { key -> focusMemory.recordFocus("vod_poster", key) },
                onOpenDetails = onOpenDetails,
            )
        }
    }
}

@Composable
private fun ProviderSyncProgressBanner(
    moviesCount: Int,
    seriesCount: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("vod_provider_sync_banner"),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(
                    R.string.vod_provider_sync_progress,
                    moviesCount,
                    seriesCount,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            LinearProgressIndicator(
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun VodEmptyNoAddons(
    isSettingUpBuiltIn: Boolean,
    builtInError: String?,
    addonsButtonFocusRequester: FocusRequester,
    onRetryBuiltInSetup: () -> Unit,
    onNavigateToAddons: () -> Unit,
    onOpenPlayMagnet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .padding(24.dp)
            .testTag("vod_empty_screen"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (isSettingUpBuiltIn) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.vod_seeding_cinemeta),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            return@Column
        }

        Icon(
            imageVector = Icons.Outlined.Movie,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.vod_empty_title),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = builtInError ?: stringResource(R.string.vod_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = if (builtInError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 440.dp),
        )
        Spacer(modifier = Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (builtInError != null) {
                OutlinedButton(
                    onClick = onRetryBuiltInSetup,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(50))
                        .testTag("vod_retry_setup_button"),
                ) {
                    Text(stringResource(R.string.player_retry))
                }
            }
            OutlinedButton(
                onClick = onOpenPlayMagnet,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(RoundedCornerShape(50))
                    .testTag("vod_empty_magnet_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Link,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.vod_play_magnet_link))
            }
            Button(
                onClick = onNavigateToAddons,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .focusRequester(addonsButtonFocusRequester)
                    .tvFocusStyle(RoundedCornerShape(50))
                    .testTag("vod_open_addons_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Extension,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.vod_go_to_addons))
            }
        }
    }
}

@Composable
private fun VodHomeContent(
    uiState: VodUiState,
    isWide: Boolean,
    isTvMode: Boolean,
    restoredPosterKey: String?,
    restoredPosterFocusRequester: FocusRequester,
    onPosterFocused: (String) -> Unit,
    onHistoryEntryClick: (PlaybackHistoryItem) -> Unit,
    onOpenDetails: (String, String) -> Unit,
    onRemoveHistoryEntry: (PlaybackHistoryItem) -> Unit,
    onClearPlaybackHistory: () -> Unit,
    onNavigateToAddons: () -> Unit,
    onRefresh: () -> Unit,
) {
    val cardWidth = when {
        isTvMode -> 184.dp
        isWide -> 156.dp
        else -> 128.dp
    }
    val historyCardWidth = when {
        isTvMode -> 276.dp
        isWide -> 244.dp
        else -> 220.dp
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 88.dp, top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (uiState.homeStatuses.any { !it.success }) {
            item(key = "home_statuses") {
                AddonStatusStrip(
                    statuses = uiState.homeStatuses,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        item(key = "recent_playback_history") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vod_history_section"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(R.string.vod_recent_history_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    if (uiState.historyEntries.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = uiState.historyEntries.size.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    if (uiState.historyEntries.isNotEmpty()) {
                        TextButton(
                            onClick = onClearPlaybackHistory,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(RoundedCornerShape(10.dp), focusLabel = "vod_history_clear")
                                .testTag("vod_history_clear_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.vod_recent_history_clear),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }

                if (uiState.historyEntries.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .testTag("vod_history_empty_card"),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(brush = PureStreamThemeTokens.colors.cardAccentGradient)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(20.dp),
                                )
                            }
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.vod_recent_history_empty_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.vod_recent_history_empty_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            items = uiState.historyEntries,
                            key = { "history_${it.key}" },
                        ) { item ->
                            val focusKey = "cw_${item.key}"
                            RecentPlaybackHistoryCard(
                                item = item,
                                width = historyCardWidth,
                                isTvMode = isTvMode,
                                modifier = if (restoredPosterKey == focusKey) {
                                    Modifier.focusRequester(restoredPosterFocusRequester)
                                } else {
                                    Modifier
                                },
                                onFocused = { onPosterFocused(focusKey) },
                                onClick = { onHistoryEntryClick(item) },
                                onRemove = { onRemoveHistoryEntry(item) },
                            )
                        }
                    }
                }
            }
        }

        if (uiState.myList.isNotEmpty()) {
            item(key = "my_list") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.vod_my_list),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            items = uiState.myList,
                            key = { "mylist_${it.metaKey}" },
                        ) { entry ->
                            val sourceBadge = if (ProviderVodIdUtils.isProviderMetaId(entry.metaId)) {
                                PROVIDER_SOURCE_LABEL
                            } else {
                                null
                            }
                            val focusKey = "ml_${entry.metaKey}"
                            PosterCard(
                                title = entry.name,
                                subtitle = entry.year.ifBlank { entry.type },
                                posterUrl = entry.posterUrl,
                                sourceBadge = sourceBadge,
                                width = cardWidth,
                                modifier = if (restoredPosterKey == focusKey) {
                                    Modifier.focusRequester(restoredPosterFocusRequester)
                                } else {
                                    Modifier
                                },
                                onFocused = { onPosterFocused(focusKey) },
                                onClick = { onOpenDetails(entry.type, entry.metaId) },
                                testTag = "vod_mylist_card_${entry.metaId}",
                            )
                        }
                    }
                }
            }
        }

        if (uiState.isLoadingHome && uiState.homeRows.isEmpty()) {
            item(key = "home_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (!uiState.isLoadingHome && uiState.homeRows.isEmpty()) {
            if (uiState.sourceFilter == VodSourceFilter.PROVIDER) {
                item(key = "home_empty_provider") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                            .testTag("vod_provider_empty_home"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (uiState.hasXtreamPlaylists) {
                                stringResource(R.string.vod_provider_empty_message)
                            } else {
                                stringResource(R.string.vod_provider_no_xtream)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.widthIn(max = 420.dp),
                        )
                        if (uiState.hasXtreamPlaylists) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onRefresh,
                                modifier = Modifier.tvFocusStyle(RoundedCornerShape(50)),
                            ) {
                                Text(stringResource(R.string.vod_refresh))
                            }
                        }
                    }
                }
            } else if (!uiState.hasEnabledAddons && uiState.sourceFilter == VodSourceFilter.ADDONS) {
                item(key = "home_enable_addons") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.vod_no_enabled_addons),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = onNavigateToAddons,
                            modifier = Modifier.tvFocusStyle(RoundedCornerShape(50)),
                        ) {
                            Text(stringResource(R.string.vod_go_to_addons))
                        }
                    }
                }
            }
        }

        items(
            items = uiState.homeRows,
            key = { it.key },
        ) { row ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = row.catalogName,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${row.addonName} • ${row.type}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (row.isProvider) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                    )
                }

                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = row.items,
                        key = { "${row.key}_${it.type}_${it.id}" },
                    ) { item ->
                        val focusKey = "home_${row.key}_${item.type}_${item.id}"
                        PosterCard(
                            title = item.name,
                            subtitle = item.year.ifBlank { item.type },
                            posterUrl = item.posterUrl,
                            sourceBadge = if (row.isProvider) null else null,
                            width = cardWidth,
                            modifier = if (restoredPosterKey == focusKey) {
                                Modifier.focusRequester(restoredPosterFocusRequester)
                            } else {
                                Modifier
                            },
                            onFocused = { onPosterFocused(focusKey) },
                            onClick = { onOpenDetails(item.type, item.id) },
                            testTag = "vod_poster_${row.key}_${item.id}",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VodDiscoverContent(
    uiState: VodUiState,
    isWide: Boolean,
    isTvMode: Boolean,
    restoredPosterKey: String?,
    restoredPosterFocusRequester: FocusRequester,
    onPosterFocused: (String) -> Unit,
    onSelectType: (String?) -> Unit,
    onSelectCatalog: (String) -> Unit,
    onSelectGenre: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onOpenDetails: (String, String) -> Unit,
) {
    val activeCatalog = uiState.discoverCatalogs.firstOrNull { it.key == uiState.selectedCatalogKey }

    Column(modifier = Modifier.fillMaxSize()) {
        if (uiState.availableTypes.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    VodModeChip(
                        label = stringResource(R.string.vod_filter_all_types),
                        selected = uiState.selectedType == null,
                        onClick = { onSelectType(null) },
                        testTag = "vod_type_all",
                    )
                }
                items(uiState.availableTypes) { type ->
                    VodModeChip(
                        label = type,
                        selected = uiState.selectedType.equals(type, ignoreCase = true),
                        onClick = { onSelectType(type) },
                        testTag = "vod_type_$type",
                    )
                }
            }
        }

        if (uiState.discoverCatalogs.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(uiState.discoverCatalogs, key = { it.key }) { catalog ->
                    val label = if (catalog.isProvider) {
                        catalog.catalogName
                    } else {
                        "${catalog.catalogName} (${catalog.addonName})"
                    }
                    VodModeChip(
                        label = label,
                        selected = catalog.key == uiState.selectedCatalogKey,
                        onClick = { onSelectCatalog(catalog.key) },
                        testTag = "vod_catalog_${catalog.key}",
                    )
                }
            }
        }

        val genres = activeCatalog?.genreOptions.orEmpty()
        if (genres.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    VodModeChip(
                        label = stringResource(
                            if (activeCatalog?.isProvider == true) {
                                R.string.vod_filter_all_categories
                            } else {
                                R.string.vod_filter_all_genres
                            },
                        ),
                        selected = uiState.selectedGenre == null,
                        onClick = { onSelectGenre(null) },
                        testTag = "vod_genre_all",
                    )
                }
                items(genres) { genre ->
                    VodModeChip(
                        label = genre,
                        selected = uiState.selectedGenre == genre,
                        onClick = { onSelectGenre(genre) },
                        testTag = "vod_genre_$genre",
                    )
                }
            }
        }

        if (uiState.discoverError != null && uiState.discoverItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = uiState.discoverError,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
            return@Column
        }

        if (!uiState.isLoadingDiscover && uiState.discoverItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (uiState.sourceFilter == VodSourceFilter.PROVIDER) {
                        if (uiState.hasXtreamPlaylists) {
                            stringResource(R.string.vod_provider_empty_message)
                        } else {
                            stringResource(R.string.vod_provider_no_xtream)
                        }
                    } else {
                        stringResource(R.string.vod_search_empty)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            return@Column
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(
                minSize = when {
                    isTvMode -> 180.dp
                    isWide -> 156.dp
                    else -> 124.dp
                },
            ),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(
                items = uiState.discoverItems,
                key = { "disc_${it.sourceLabel}_${it.type}_${it.id}" },
            ) { item ->
                val focusKey = "disc_${item.sourceLabel}_${item.type}_${item.id}"
                PosterCard(
                    title = item.name,
                    subtitle = item.year.ifBlank { item.type },
                    posterUrl = item.posterUrl,
                    sourceBadge = item.sourceLabel.takeIf { it.isNotBlank() },
                    width = null,
                    modifier = if (restoredPosterKey == focusKey) {
                        Modifier.focusRequester(restoredPosterFocusRequester)
                    } else {
                        Modifier
                    },
                    onFocused = { onPosterFocused(focusKey) },
                    onClick = { onOpenDetails(item.type, item.id) },
                    testTag = "vod_discover_${item.id}",
                )
            }

            if (uiState.isLoadingDiscover) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            } else if (uiState.canLoadMoreDiscover) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        OutlinedButton(
                            onClick = onLoadMore,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(RoundedCornerShape(50))
                                .testTag("vod_discover_load_more"),
                        ) {
                            Text(stringResource(R.string.vod_load_more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VodSearchContent(
    uiState: VodUiState,
    isWide: Boolean,
    isTvMode: Boolean,
    restoredPosterKey: String?,
    restoredPosterFocusRequester: FocusRequester,
    onPosterFocused: (String) -> Unit,
    onOpenDetails: (String, String) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        if (uiState.searchStatuses.isNotEmpty()) {
            AddonStatusStrip(
                statuses = uiState.searchStatuses,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        if (uiState.isSearching) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            return@Column
        }

        if (uiState.hasExecutedSearch && uiState.searchResults.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.vod_search_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            return@Column
        }

        LazyVerticalGrid(
            columns = GridCells.Adaptive(
                minSize = when {
                    isTvMode -> 180.dp
                    isWide -> 156.dp
                    else -> 124.dp
                },
            ),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(
                items = uiState.searchResults,
                key = { "search_${it.sourceLabel}_${it.type}_${it.id}" },
            ) { item ->
                val badge = item.sourceLabel.ifBlank {
                    if (ProviderVodIdUtils.isProviderMetaId(item.id)) PROVIDER_SOURCE_LABEL else null
                }
                val focusKey = "search_${item.sourceLabel}_${item.type}_${item.id}"
                PosterCard(
                    title = item.name,
                    subtitle = item.year.ifBlank { item.type },
                    posterUrl = item.posterUrl,
                    sourceBadge = badge,
                    width = null,
                    modifier = if (restoredPosterKey == focusKey) {
                        Modifier.focusRequester(restoredPosterFocusRequester)
                    } else {
                        Modifier
                    },
                    onFocused = { onPosterFocused(focusKey) },
                    onClick = { onOpenDetails(item.type, item.id) },
                    testTag = "vod_search_card_${item.id}",
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddonStatusStrip(
    statuses: List<AddonStatusItem>,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (status in statuses) {
            Surface(
                shape = RoundedCornerShape(50),
                color = if (status.success) {
                    MaterialTheme.colorScheme.surfaceVariant
                } else {
                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                },
                border = BorderStroke(
                    1.dp,
                    if (status.success) {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                    },
                ),
            ) {
                val text = if (status.success) {
                    "${status.addonName} (${status.resultCount})"
                } else {
                    status.errorMessage ?: "${status.addonName}: unavailable"
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (status.success) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun RecentPlaybackHistoryCard(
    item: PlaybackHistoryItem,
    width: androidx.compose.ui.unit.Dp,
    isTvMode: Boolean,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val progressInfo = remember(item.positionMs, item.durationMs, item.isCompleted, item.isLive) {
        if (item.isLive) {
            PlaybackHistoryProgressInfo(
                progressFraction = 0f,
                percentWatched = 0,
                isInProgress = false,
                isCompleted = false,
                remainingLabel = "",
                positionAndDurationLabel = "",
            )
        } else {
            buildPlaybackHistoryProgressInfo(
                positionMs = item.positionMs,
                durationMs = item.durationMs,
                isCompleted = item.isCompleted,
            )
        }
    }
    val whenLabel = remember(item.watchedAtMs) {
        formatHistoryWhenLabel(item.watchedAtMs)
    }
    val kindLabel = when (item.kind) {
        PlaybackHistoryKind.LIVE -> stringResource(R.string.history_type_live)
        PlaybackHistoryKind.MOVIE -> stringResource(R.string.history_type_movie)
        PlaybackHistoryKind.EPISODE -> stringResource(R.string.history_type_episode)
    }
    val tagId = item.tagId
    val shape = RoundedCornerShape(16.dp)
    val imageHeight = if (isTvMode) 136.dp else 118.dp
    val cardBorderColor = if (item.isUnavailable) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.48f)
    }

    val cardModifier = modifier
        .width(width)
        .minimumInteractiveComponentSize()
        .then(
            if (!item.isUnavailable) {
                Modifier.tvFocusStyle(shape, focusLabel = item.title, onFocused = onFocused)
            } else {
                Modifier
            },
        )
        .testTag("vod_history_card_$tagId")

    val cardContent: @Composable () -> Unit = {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(imageHeight)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (item.artworkUrl.isNotBlank()) {
                    AsyncImage(
                        model = item.artworkUrl,
                        contentDescription = item.title,
                        contentScale = if (item.isLive) ContentScale.Fit else ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (item.isLive) Modifier.padding(14.dp) else Modifier),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(brush = PureStreamThemeTokens.colors.cardAccentGradient),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (item.isLive) Icons.Outlined.LiveTv else Icons.Outlined.Movie,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.25f),
                                    Color.Transparent,
                                    Color.Black.copy(alpha = if (item.isUnavailable) 0.9f else 0.85f),
                                ),
                            ),
                        ),
                )

                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .semantics(mergeDescendants = true) {}
                            .testTag("vod_history_kind_badge_$tagId"),
                    ) {
                        Text(
                            text = kindLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }

                    val badgeModifier = Modifier
                        .semantics(mergeDescendants = true) {}
                        .testTag("vod_history_resume_badge_$tagId")
                    when {
                        item.isUnavailable -> {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = badgeModifier,
                            ) {
                                Text(
                                    text = stringResource(R.string.history_entry_unavailable),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                        item.isLive -> Unit
                        progressInfo.isInProgress -> {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = badgeModifier,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = if (progressInfo.percentWatched > 0) {
                                            stringResource(R.string.vod_resume_badge_percent, progressInfo.percentWatched)
                                        } else {
                                            stringResource(R.string.vod_resume_badge)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        progressInfo.isCompleted -> {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                                modifier = badgeModifier,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.vod_watched_badge),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        else -> {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                modifier = badgeModifier,
                            ) {
                                Text(
                                    text = stringResource(R.string.vod_recent_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }

                if (!item.isUnavailable && !isTvMode) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(CircleShape)
                            .testTag("vod_history_remove_$tagId"),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.55f),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.vod_remove_history),
                                tint = Color.White,
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(16.dp),
                            )
                        }
                    }
                }

                if (!item.isUnavailable && !item.isLive && progressInfo.remainingLabel.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                    ) {
                        Text(
                            text = progressInfo.remainingLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            if (!item.isUnavailable && !item.isLive && progressInfo.progressFraction > 0f) {
                LinearProgressIndicator(
                    progress = { progressInfo.progressFraction },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .testTag("vod_history_progress_$tagId"),
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.isUnavailable) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                val subtitleText = if (item.isUnavailable) {
                    if (item.unavailableAddonName.isNotBlank()) {
                        stringResource(R.string.history_entry_addon_removed, item.unavailableAddonName)
                    } else {
                        stringResource(R.string.history_entry_addon_removed_generic)
                    }
                } else {
                    item.channelOrGroup
                }

                if (subtitleText.isNotBlank()) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (item.isUnavailable) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (whenLabel.isNotBlank()) {
                        Text(
                            text = whenLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("vod_history_when_$tagId"),
                        )
                    }
                    if (!item.isUnavailable && !item.isLive && progressInfo.positionAndDurationLabel.isNotBlank()) {
                        Text(
                            text = progressInfo.positionAndDurationLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (progressInfo.isInProgress) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("vod_history_time_$tagId"),
                        )
                    }
                }

                if (item.isUnavailable) {
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = onRemove,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(
                                shape = RoundedCornerShape(10.dp),
                                focusLabel = "vod_history_remove_$tagId",
                                onFocused = onFocused,
                            )
                            .testTag("vod_history_remove_$tagId"),
                    ) {
                        Text(
                            text = stringResource(R.string.history_action_remove),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }

    if (item.isUnavailable) {
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, cardBorderColor),
            modifier = cardModifier,
            content = cardContent,
        )
    } else {
        Surface(
            onClick = onClick,
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, cardBorderColor),
            modifier = cardModifier,
            content = cardContent,
        )
    }
}

@Composable
private fun PosterCard(
    title: String,
    subtitle: String,
    posterUrl: String,
    sourceBadge: String? = null,
    width: androidx.compose.ui.unit.Dp?,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    testTag: String,
) {
    val shape = RoundedCornerShape(14.dp)
    val baseModifier = if (width != null) modifier.width(width) else modifier.fillMaxWidth()
    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = baseModifier
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape, focusLabel = title, onFocused = onFocused)
            .testTag(testTag),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = posterUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Movie,
                        contentDescription = title,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier
                            .size(36.dp)
                            .align(Alignment.Center),
                    )
                }

                if (!sourceBadge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (sourceBadge == PROVIDER_SOURCE_LABEL) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                        },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp),
                    ) {
                        Text(
                            text = sourceBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (sourceBadge == PROVIDER_SOURCE_LABEL) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun VodModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            containerColor = MaterialTheme.colorScheme.surface,
            labelColor = MaterialTheme.colorScheme.onSurface,
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .tvFocusStyle(RoundedCornerShape(12.dp), focusLabel = testTag)
            .testTag(testTag),
    )
}

@Composable
private fun PlayMagnetDialog(
    state: MagnetDialogState,
    isServerConnected: Boolean,
    serverHost: String,
    onInputChanged: (String) -> Unit,
    onInspect: () -> Unit,
    onSelectFile: (com.example.streaming.TorrentFileEntry) -> Unit,
    onOpenStreamingSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tvModeState = LocalTvModeState.current
    val inputFocusRequester = remember { FocusRequester() }
    var showErrorDetails by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(tvModeState.isTvMode, state.videoFiles.isEmpty()) {
        if (tvModeState.isTvMode && state.videoFiles.isEmpty()) {
            inputFocusRequester.requestFocusSafely()
        }
    }

    LaunchedEffect(state.errorRawDetails) {
        if (state.errorRawDetails == null) {
            showErrorDetails = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!state.isInspecting) onDismiss() },
        title = {
            Text(text = stringResource(R.string.vod_play_magnet_link))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!isServerConnected) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.vod_torrent_needs_setup),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                            OutlinedButton(
                                onClick = onOpenStreamingSettings,
                                modifier = Modifier
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("magnet_open_settings_button"),
                            ) {
                                Text(stringResource(R.string.streaming_server_open_settings))
                            }
                        }
                    }
                } else {
                    Text(
                        text = stringResource(
                            R.string.vod_magnet_dialog_subtitle,
                            serverHost.ifBlank { stringResource(R.string.streaming_server_host_fallback) },
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                PureStreamTextField(
                    value = state.magnetInput,
                    onValueChange = onInputChanged,
                    singleLine = true,
                    enabled = !state.isInspecting,
                    label = { Text(stringResource(R.string.vod_magnet_input_label)) },
                    placeholder = { Text(stringResource(R.string.vod_magnet_input_placeholder)) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onInspect() }),
                    shape = RoundedCornerShape(14.dp),
                    colors = pureStreamTextFieldColors(),
                    focusLabel = "magnet_uri_input",
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(inputFocusRequester)
                        .testTag("magnet_uri_input"),
                )

                if (state.isInspecting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = stringResource(R.string.vod_magnet_loading_files),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (!state.errorMessage.isNullOrBlank()) {
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (!state.errorRawDetails.isNullOrBlank()) {
                        TextButton(
                            onClick = { showErrorDetails = !showErrorDetails },
                            modifier = Modifier.testTag("magnet_show_details_toggle"),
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
                                    .testTag("magnet_error_details"),
                            ) {
                                Text(
                                    text = state.errorRawDetails,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                }

                if (state.videoFiles.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.vod_magnet_pick_file),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(
                            items = state.videoFiles,
                            key = { "magnet_file_${it.index}" },
                        ) { file ->
                            val shape = RoundedCornerShape(12.dp)
                            Surface(
                                onClick = { onSelectFile(file) },
                                shape = shape,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(shape, focusLabel = file.displayName)
                                    .testTag("magnet_file_row_${file.index}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.VideoFile,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = file.displayName,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = formatByteSize(file.length),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Outlined.PlayArrow,
                                        contentDescription = stringResource(R.string.vod_watch_button),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (state.videoFiles.isEmpty()) {
                Button(
                    onClick = onInspect,
                    enabled = !state.isInspecting && isServerConnected && state.magnetInput.isNotBlank(),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(50))
                        .testTag("magnet_inspect_button"),
                ) {
                    Text(stringResource(R.string.vod_magnet_load_files))
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !state.isInspecting,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(RoundedCornerShape(50))
                    .testTag("magnet_cancel_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

private fun formatByteSize(bytes: Long): String {
    val safe = bytes.coerceAtLeast(0L)
    return when {
        safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
        safe >= 1024L -> String.format(Locale.US, "%.0f KB", safe / 1024.0)
        else -> "$safe B"
    }
}
