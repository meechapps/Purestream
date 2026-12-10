package com.example.playlists

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.PlaylistPlay
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistType
import com.example.guide.data.PlaylistGuideStats
import com.example.guide.data.extractGuideDomain
import com.example.ui.components.PureStreamTextField
import com.example.ui.theme.LocalTvFocusRegistry
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistsScreen(
    viewModel: PlaylistsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tvModeState = LocalTvModeState.current
    val addFabFocusRequester = remember { FocusRequester() }
    val emptyAddFocusRequester = remember { FocusRequester() }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var playlistToRenameId by rememberSaveable { mutableStateOf<Long?>(null) }
    var playlistToGuideStatusId by rememberSaveable { mutableStateOf<Long?>(null) }
    var playlistToDeleteId by rememberSaveable { mutableStateOf<Long?>(null) }

    val playlistToRename = uiState.playlists.firstOrNull { it.id == playlistToRenameId }
    val playlistToGuideStatus = uiState.playlists.firstOrNull { it.id == playlistToGuideStatusId }
    val playlistToDelete = uiState.playlists.firstOrNull { it.id == playlistToDeleteId }
    val tvFocusRegistry = LocalTvFocusRegistry.current
    var initialFocusApplied by rememberSaveable { mutableStateOf(false) }

    if (tvModeState.isTvMode) {
        if (uiState.playlists.isEmpty()) {
            RegisterTvInitialFocus(
                key = "playlists_empty",
                focusRequester = emptyAddFocusRequester,
                label = "playlists_empty_add_button",
            )
        } else {
            RegisterTvInitialFocus(
                key = "playlists_fab",
                focusRequester = addFabFocusRequester,
                label = "playlists_add_fab",
            )
        }
    }

    DisposableEffect(tvFocusRegistry, uiState.playlists.isEmpty()) {
        val target = if (uiState.playlists.isEmpty()) emptyAddFocusRequester else addFabFocusRequester
        tvFocusRegistry.contentEntryFocusRequester = target
        onDispose {
            if (tvFocusRegistry.contentEntryFocusRequester === target) {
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
        val target = if (uiState.playlists.isEmpty()) emptyAddFocusRequester else addFabFocusRequester
        val requested = target.requestFocusSafely()
        if (requested) {
            initialFocusApplied = true
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("playlists_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(brush = PureStreamThemeTokens.colors.headerGradient),
            ) {
                TopAppBar(
                    title = { Text(text = stringResource(R.string.playlists_title)) },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(shape = CircleShape)
                                .testTag("playlists_back_button"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(PureStreamThemeTokens.colors.headerBorder.copy(alpha = 0.45f)),
                )
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .focusRequester(addFabFocusRequester)
                    .tvFocusStyle(RoundedCornerShape(16.dp), focusLabel = "playlists_add_fab")
                    .testTag("playlists_add_fab"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.playlists_add),
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (uiState.importStatus.isImporting ||
                uiState.guideSyncStatus.isSyncing ||
                uiState.providerSyncStatus.isSyncing
            ) {
                LinearProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("playlists_loading_indicator"),
                )
            }

            if (uiState.providerSyncStatus.isSyncing) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("playlists_vod_sync_banner"),
                ) {
                    Text(
                        text = stringResource(
                            R.string.vod_provider_sync_progress,
                            uiState.providerSyncStatus.moviesImported,
                            uiState.providerSyncStatus.seriesImported,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            val globalError = uiState.importStatus.lastErrorMessage
                ?: uiState.guideSyncStatus.lastErrorMessage
            if (globalError != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 680.dp)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .testTag("playlists_error_banner"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = globalError,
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

            if (uiState.playlists.isEmpty()) {
                Box(
                    modifier = Modifier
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
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.PlaylistPlay,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(48.dp),
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = stringResource(R.string.playlists_empty_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.playlists_empty_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(22.dp))
                            Button(
                                onClick = { showAddDialog = true },
                                modifier = Modifier
                                    .focusRequester(emptyAddFocusRequester)
                                    .tvFocusStyle(RoundedCornerShape(50), focusLabel = "playlists_empty_add_button")
                                    .testTag("playlists_empty_add_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(text = stringResource(R.string.playlists_add))
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 12.dp,
                        bottom = 88.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(
                        items = uiState.playlists,
                        key = { it.id },
                    ) { playlist ->
                        val isRefreshing = playlist.id in uiState.importStatus.activePlaylistIds
                        val guideStats = uiState.playlistGuideStats[playlist.id]
                            ?: PlaylistGuideStats(
                                playlistId = playlist.id,
                                programCount = playlist.epgProgramCount,
                                matchedChannels = 0,
                                totalChannels = playlist.channelCount,
                            )
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            PlaylistCard(
                                playlist = playlist,
                                guideStats = guideStats,
                                isRefreshing = isRefreshing,
                                onRefreshClick = {
                                    if (!isRefreshing) {
                                        viewModel.refreshPlaylist(playlist.id)
                                    }
                                },
                                onOpenGuideStatusClick = { playlistToGuideStatusId = playlist.id },
                                onRenameClick = { playlistToRenameId = playlist.id },
                                onDeleteClick = { playlistToDeleteId = playlist.id },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .widthIn(max = 680.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddPlaylistDialog(
            onDismiss = { showAddDialog = false },
            onAddM3u = { name, url, customEpg ->
                showAddDialog = false
                viewModel.addM3uPlaylist(
                    name = name,
                    url = url,
                    customEpgUrl = customEpg,
                )
            },
            onAddXtream = { name, server, user, pass, customEpg ->
                showAddDialog = false
                viewModel.addXtreamPlaylist(
                    name = name,
                    serverUrl = server,
                    username = user,
                    password = pass,
                    customEpgUrl = customEpg,
                )
            },
        )
    }

    playlistToGuideStatus?.let { target ->
        val stats = uiState.playlistGuideStats[target.id]
            ?: PlaylistGuideStats(
                playlistId = target.id,
                programCount = target.epgProgramCount,
                matchedChannels = 0,
                totalChannels = target.channelCount,
            )
        PlaylistGuideStatusDialog(
            playlist = target,
            guideStats = stats,
            isGuideSyncing = uiState.guideSyncStatus.isSyncing,
            onRefreshGuideNow = { viewModel.refreshGuideForPlaylist(target.id) },
            onSaveManualGuideUrl = { newCustomEpgUrl ->
                viewModel.updateCustomEpgUrl(target.id, newCustomEpgUrl)
            },
            onDismiss = { playlistToGuideStatusId = null },
        )
    }

    playlistToRename?.let { target ->
        RenamePlaylistDialog(
            currentName = target.name,
            onDismiss = { playlistToRenameId = null },
            onConfirm = { newName ->
                viewModel.renamePlaylist(target.id, newName)
                playlistToRenameId = null
            },
        )
    }

    playlistToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { playlistToDeleteId = null },
            title = { Text(stringResource(R.string.playlists_delete_title)) },
            text = {
                Text(stringResource(R.string.playlists_delete_message, target.name))
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deletePlaylist(target.id)
                        playlistToDeleteId = null
                    },
                    modifier = Modifier
                        .tvFocusStyle(RoundedCornerShape(50))
                        .testTag("playlist_confirm_delete_button"),
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { playlistToDeleteId = null },
                    modifier = Modifier.tvFocusStyle(RoundedCornerShape(50)),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun PlaylistCard(
    playlist: PlaylistEntity,
    guideStats: PlaylistGuideStats,
    isRefreshing: Boolean,
    onRefreshClick: () -> Unit,
    onOpenGuideStatusClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val typeLabel = if (playlist.type == PlaylistType.XTREAM.name) {
        stringResource(R.string.playlists_type_xtream)
    } else {
        stringResource(R.string.playlists_type_m3u)
    }

    val updatedText = remember(playlist.lastUpdatedAt) {
        if (playlist.lastUpdatedAt > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(Date(playlist.lastUpdatedAt))
        } else {
            null
        }
    }

    val guideDomain = remember(playlist.effectiveEpgUrl) {
        extractGuideDomain(playlist.effectiveEpgUrl)
    }
    val guideBadge = when {
        playlist.customEpgUrl.isNotBlank() -> stringResource(R.string.playlists_epg_custom_badge)
        playlist.autoEpgUrl.isNotBlank() -> stringResource(R.string.playlists_epg_auto_badge)
        else -> stringResource(R.string.playlists_epg_none_badge)
    }

    val cardShape = RoundedCornerShape(18.dp)
    Surface(
        onClick = onRefreshClick,
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .tvFocusStyle(shape = cardShape)
            .testTag("playlist_card_${playlist.id}"),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = typeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    val metaText = buildString {
                        append(stringResource(R.string.live_channels_count, playlist.channelCount))
                        if (updatedText != null) {
                            append(" • ")
                            append(updatedText)
                        }
                    }
                    Text(
                        text = metaText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (guideDomain != null) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ) {
                            Text(
                                text = if (guideDomain != null) "$guideBadge • $guideDomain" else guideBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (guideDomain != null) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        if (guideStats.programCount > 0) {
                            Text(
                                text = stringResource(
                                    R.string.playlists_epg_programs_meta,
                                    guideStats.programCount,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        if (playlist.type == PlaylistType.XTREAM.name &&
                            (playlist.vodMovieCount > 0 || playlist.vodSeriesCount > 0)
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.playlists_vod_counts_meta,
                                    playlist.vodMovieCount,
                                    playlist.vodSeriesCount,
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                if (isRefreshing) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .padding(horizontal = 12.dp)
                            .size(22.dp),
                        strokeWidth = 2.5.dp,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = stringResource(R.string.playlists_tap_to_refresh),
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                }

                IconButton(
                    onClick = onRenameClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(shape = CircleShape)
                        .testTag("playlist_rename_${playlist.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = stringResource(R.string.action_rename),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                IconButton(
                    onClick = onDeleteClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(shape = CircleShape)
                        .testTag("playlist_delete_${playlist.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onOpenGuideStatusClick,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(50), focusLabel = "playlist_guide_status_${playlist.id}")
                        .testTag("playlist_guide_status_${playlist.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CalendarMonth,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.playlists_guide_status_action))
                }

                Column(modifier = Modifier.weight(1f)) {
                    when {
                        playlist.lastError != null -> {
                            Text(
                                text = playlist.lastError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        playlist.epgLastError != null -> {
                            Text(
                                text = playlist.epgLastError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        playlist.vodLastError != null -> {
                            Text(
                                text = playlist.vodLastError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        else -> {
                            Text(
                                text = if (isRefreshing) {
                                    stringResource(R.string.playlists_importing)
                                } else {
                                    stringResource(R.string.playlists_tap_to_refresh)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistGuideStatusDialog(
    playlist: PlaylistEntity,
    guideStats: PlaylistGuideStats,
    isGuideSyncing: Boolean,
    onRefreshGuideNow: () -> Unit,
    onSaveManualGuideUrl: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var manualUrl by rememberSaveable(playlist.id, playlist.customEpgUrl) {
        mutableStateOf(playlist.customEpgUrl)
    }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }
    val fieldShape = RoundedCornerShape(14.dp)

    val domain = remember(playlist.effectiveEpgUrl) {
        extractGuideDomain(playlist.effectiveEpgUrl)
    }
    val urlStatusText = if (domain != null) {
        stringResource(R.string.playlists_guide_url_found, domain)
    } else {
        stringResource(R.string.playlists_guide_url_not_found)
    }
    val lastImportText = remember(playlist.epgLastUpdatedAt) {
        if (playlist.epgLastUpdatedAt > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(Date(playlist.epgLastUpdatedAt))
        } else {
            null
        }
    } ?: stringResource(R.string.guide_never_updated)

    val totalChannels = if (guideStats.totalChannels > 0) {
        guideStats.totalChannels
    } else {
        playlist.channelCount
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
        ),
        modifier = Modifier
            .padding(horizontal = 24.dp)
            .widthIn(min = 280.dp, max = 520.dp)
            .testTag("playlist_guide_status_dialog"),
        title = {
            Column {
                Text(text = stringResource(R.string.playlists_guide_status_title))
                Text(
                    text = playlist.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GuideStatusRow(
                            label = stringResource(R.string.playlists_guide_url_label),
                            value = urlStatusText,
                            valueTestTag = "guide_status_url_value",
                        )
                        GuideStatusRow(
                            label = stringResource(R.string.playlists_guide_last_import_label),
                            value = lastImportText,
                            valueTestTag = "guide_status_last_import_value",
                        )
                        GuideStatusRow(
                            label = stringResource(R.string.playlists_guide_programs_stored_label),
                            value = guideStats.programCount.toString(),
                            valueTestTag = "guide_status_programs_value",
                        )
                        GuideStatusRow(
                            label = stringResource(R.string.playlists_guide_channels_matched_label),
                            value = stringResource(
                                R.string.playlists_guide_channels_matched_value,
                                guideStats.matchedChannels,
                                totalChannels,
                            ),
                            valueTestTag = "guide_status_matched_value",
                        )
                    }
                }

                val lastError = playlist.epgLastError?.takeIf { it.isNotBlank() }
                if (lastError != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.playlists_guide_last_error_label),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = lastError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.testTag("guide_status_error_value"),
                            )
                        }
                    }
                }

                Button(
                    onClick = onRefreshGuideNow,
                    enabled = !isGuideSyncing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(50))
                        .testTag("guide_status_refresh_button"),
                ) {
                    if (isGuideSyncing) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.guide_refreshing_label))
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.playlists_guide_refresh_now))
                    }
                }

                PureStreamTextField(
                    value = manualUrl,
                    onValueChange = {
                        manualUrl = it
                        validationError = null
                    },
                    label = { Text(stringResource(R.string.playlists_guide_manual_url_label)) },
                    placeholder = { Text("https://.../guide.xml.gz") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                    shape = fieldShape,
                    colors = pureStreamTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("guide_status_manual_url_input"),
                )
                if (validationError != null) {
                    Text(
                        text = validationError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                OutlinedButton(
                    onClick = {
                        val trimmed = manualUrl.trim()
                        if (trimmed.isNotEmpty() &&
                            !trimmed.startsWith("http://", ignoreCase = true) &&
                            !trimmed.startsWith("https://", ignoreCase = true)
                        ) {
                            validationError = "TV Guide URL must start with http:// or https://"
                            return@OutlinedButton
                        }
                        onSaveManualGuideUrl(trimmed)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(50))
                        .testTag("guide_status_save_url_button"),
                ) {
                    Text(stringResource(R.string.playlists_guide_save_url))
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(RoundedCornerShape(50))
                    .testTag("guide_status_close_button"),
            ) {
                Text(stringResource(R.string.action_close))
            }
        },
    )
}

@Composable
private fun GuideStatusRow(
    label: String,
    value: String,
    valueTestTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag(valueTestTag),
        )
    }
}

@Composable
private fun RenamePlaylistDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var name by rememberSaveable(currentName) { mutableStateOf(currentName) }
    val fieldShape = RoundedCornerShape(14.dp)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.playlists_rename_title)) },
        text = {
            PureStreamTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.playlists_field_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                shape = fieldShape,
                colors = pureStreamTextFieldColors(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("playlist_rename_input"),
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(name.trim())
                    }
                },
                modifier = Modifier
                    .tvFocusStyle(RoundedCornerShape(50))
                    .testTag("playlist_rename_save_button"),
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvFocusStyle(RoundedCornerShape(50)),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
