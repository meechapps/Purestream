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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.addons.data.AddonStatusItem
import com.example.addons.data.StremioMetaItem
import com.example.core.database.ProviderVodIdUtils
import com.example.core.database.VodLibraryEntity
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalTvFocusMemory
import com.example.ui.theme.LocalTvModeState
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

    val isEmptyRoot = !uiState.hasEnabledAddons &&
        !uiState.hasXtreamPlaylists &&
        uiState.totalProviderVodCount == 0 &&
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

    LaunchedEffect(tvModeState.isTvMode, isEmptyRoot, uiState.isSettingUpBuiltInAddon, uiState.isLoadingHome) {
        if (!tvModeState.isTvMode) return@LaunchedEffect
        if (isEmptyRoot && !uiState.isSettingUpBuiltInAddon) {
            emptyFocusRequester.requestFocusSafely()
        } else if (!isEmptyRoot && !uiState.isLoadingHome) {
            if (restoredPosterKey != null) {
                if (!restoredPosterFocusRequester.requestFocusSafely()) {
                    modeHomeFocusRequester.requestFocusSafely()
                }
            } else {
                modeHomeFocusRequester.requestFocusSafely()
            }
        }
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
                OutlinedTextField(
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
                    modifier = Modifier
                        .weight(1f)
                        .tvFocusStyle(RoundedCornerShape(16.dp), focusedScale = 1.01f)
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
                onOpenDetails = onOpenDetails,
                onRemoveContinueWatching = viewModel::removeFromContinueWatching,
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
    onOpenDetails: (String, String) -> Unit,
    onRemoveContinueWatching: (String, String) -> Unit,
    onNavigateToAddons: () -> Unit,
    onRefresh: () -> Unit,
) {
    val cardWidth = when {
        isTvMode -> 184.dp
        isWide -> 156.dp
        else -> 128.dp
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

        if (uiState.continueWatching.isNotEmpty()) {
            item(key = "continue_watching") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.vod_continue_watching),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            items = uiState.continueWatching,
                            key = { it.metaKey },
                        ) { entry ->
                            val focusKey = "cw_${entry.metaKey}"
                            ContinueWatchingCard(
                                entry = entry,
                                width = cardWidth,
                                isTvMode = isTvMode,
                                modifier = if (restoredPosterKey == focusKey) {
                                    Modifier.focusRequester(restoredPosterFocusRequester)
                                } else {
                                    Modifier
                                },
                                onFocused = { onPosterFocused(focusKey) },
                                onClick = { onOpenDetails(entry.type, entry.metaId) },
                                onRemove = { onRemoveContinueWatching(entry.type, entry.metaId) },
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
private fun ContinueWatchingCard(
    entry: VodLibraryEntity,
    width: androidx.compose.ui.unit.Dp,
    isTvMode: Boolean,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val fraction = if (entry.durationMs > 0L) {
        (entry.positionMs.toFloat() / entry.durationMs.toFloat()).coerceIn(0.03f, 1f)
    } else {
        0.1f
    }
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = modifier
            .width(width)
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape, focusLabel = entry.name, onFocused = onFocused)
            .testTag("vod_continue_${entry.metaId}"),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            ) {
                if (entry.posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = entry.posterUrl,
                        contentDescription = entry.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier
                            .size(36.dp)
                            .align(Alignment.Center),
                    )
                }
                if (!isTvMode) {
                    IconButton(
                        onClick = onRemove,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(32.dp)
                            .padding(4.dp)
                            .tvFocusStyle(CircleShape),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.vod_remove_continue),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            LinearProgressIndicator(
                progress = { fraction },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp),
            )
            Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val epText = if (entry.lastSeason != null && entry.lastEpisodeNumber != null) {
                    "S${entry.lastSeason} · E${entry.lastEpisodeNumber}"
                } else {
                    entry.year.ifBlank { entry.type }
                }
                if (epText.isNotBlank()) {
                    Text(
                        text = epText,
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
