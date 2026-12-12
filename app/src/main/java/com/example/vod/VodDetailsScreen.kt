package com.example.vod

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.addons.data.AddonStatusItem
import com.example.addons.data.StremioMetaDetails
import com.example.addons.data.StremioMetaVideo
import com.example.addons.data.StremioStream
import com.example.settings.data.StreamOrderPreference
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle
import com.example.vod.data.AddonStreamsGroup

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VodDetailsScreen(
    viewModel: VodDetailsViewModel,
    onNavigateBack: () -> Unit,
    onPlaySession: (sessionId: String) -> Unit,
    onLaunchTorrentConnect: (torrentSessionId: String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val tvModeState = LocalTvModeState.current
    val isWide = adaptiveInfo.isWideScreen || tvModeState.isTvMode
    val context = LocalContext.current
    val watchFocusRequester = remember { FocusRequester() }

    RegisterTvInitialFocus(
        key = "vod_details",
        focusRequester = watchFocusRequester,
        label = "vod_watch_button",
        enabled = tvModeState.isTvMode && uiState.details != null,
    )

    LaunchedEffect(uiState.details?.id, tvModeState.isTvMode) {
        if (tvModeState.isTvMode && uiState.details != null) {
            watchFocusRequester.requestFocusSafely()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("vod_details_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = uiState.details?.name.orEmpty(),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(CircleShape)
                            .testTag("vod_details_back"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        val details = uiState.details
        if (uiState.isLoadingDetails && details == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            return@Scaffold
        }

        if (details == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.vod_details_unavailable),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }

        if (uiState.playbackErrorMessage != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(innerPadding),
            ) {
                Text(
                    text = uiState.playbackErrorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                LazyColumn(
                    modifier = Modifier
                        .weight(if (uiState.seasons.isNotEmpty()) 1.15f else 1f)
                        .fillMaxHeight(),
                    contentPadding = PaddingValues(bottom = 36.dp),
                ) {
                    item(key = "hero_wide") {
                        DetailsBackdropAndHeader(
                            details = details,
                            inMyList = uiState.inMyList,
                            selectedEpisode = uiState.selectedEpisode,
                            resumePositionMs = uiState.resumePositionMs,
                            resumeDurationMs = uiState.resumeDurationMs,
                            resumeEpisodeId = uiState.resumeEpisodeId,
                            isLaunchingPlayback = uiState.isLaunchingProviderPlayback,
                            watchFocusRequester = watchFocusRequester,
                            onWatchClick = { viewModel.onWatchClicked(onPlaySession) },
                            onToggleMyList = viewModel::toggleMyList,
                        )
                    }
                    item(key = "meta_wide") {
                        DetailsBodyMetadata(
                            details = details,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                    }
                }

                if (uiState.seasons.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxHeight()
                            .padding(start = 8.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
                    ) {
                        SeasonAndEpisodesSection(
                            seasons = uiState.seasons,
                            selectedSeason = uiState.selectedSeason,
                            episodes = uiState.seasonEpisodes,
                            selectedEpisodeId = uiState.selectedEpisode?.id,
                            resumeEpisodeId = uiState.resumeEpisodeId,
                            resumePositionMs = uiState.resumePositionMs,
                            resumeDurationMs = uiState.resumeDurationMs,
                            onSelectSeason = viewModel::selectSeason,
                            onSelectEpisode = { episode ->
                                viewModel.onEpisodeClicked(episode, onPlaySession)
                            },
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .testTag("vod_details_phone_list"),
                contentPadding = PaddingValues(bottom = 48.dp),
            ) {
                item(key = "hero_phone") {
                    DetailsBackdropAndHeader(
                        details = details,
                        inMyList = uiState.inMyList,
                        selectedEpisode = uiState.selectedEpisode,
                        resumePositionMs = uiState.resumePositionMs,
                        resumeDurationMs = uiState.resumeDurationMs,
                        resumeEpisodeId = uiState.resumeEpisodeId,
                        isLaunchingPlayback = uiState.isLaunchingProviderPlayback,
                        watchFocusRequester = watchFocusRequester,
                        onWatchClick = { viewModel.onWatchClicked(onPlaySession) },
                        onToggleMyList = viewModel::toggleMyList,
                    )
                }
                item(key = "meta_phone") {
                    DetailsBodyMetadata(
                        details = details,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                if (uiState.seasons.isNotEmpty()) {
                    item(key = "seasons_phone") {
                        Spacer(modifier = Modifier.height(16.dp))
                        SeasonSelectorRow(
                            seasons = uiState.seasons,
                            selectedSeason = uiState.selectedSeason,
                            onSelectSeason = viewModel::selectSeason,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                    items(
                        items = uiState.seasonEpisodes,
                        key = { "ep_${it.id}" },
                    ) { episode ->
                        val isResumeEpisode = uiState.resumePositionMs > 0L &&
                            (uiState.resumeEpisodeId == episode.id)
                        EpisodeRowCard(
                            episode = episode,
                            isSelected = episode.id == uiState.selectedEpisode?.id,
                            isResumeEpisode = isResumeEpisode,
                            resumePositionMs = if (isResumeEpisode) uiState.resumePositionMs else 0L,
                            resumeDurationMs = if (isResumeEpisode) uiState.resumeDurationMs else 0L,
                            onClick = { viewModel.onEpisodeClicked(episode, onPlaySession) },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }

    if (uiState.isStreamSheetOpen) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = viewModel::dismissStreamSheet,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            StreamsPickerSheetContent(
                isLoading = uiState.isLoadingStreams,
                selectedEpisode = uiState.selectedEpisode,
                groups = uiState.streamGroups,
                statuses = uiState.streamStatuses,
                isStreamingServerConnected = uiState.streamingServerState.isConnected,
                streamOrderPreference = uiState.streamOrderPreference,
                showTorrentStreams = uiState.showTorrentStreams,
                onSelectDirectStream = { stream ->
                    viewModel.launchDirectStream(stream, onPlaySession)
                },
                onSelectTorrentStream = { stream ->
                    viewModel.launchTorrentStream(stream, onLaunchTorrentConnect)
                },
                onOpenExternalStream = { externalUrl ->
                    runCatching {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl))
                        context.startActivity(intent)
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsBackdropAndHeader(
    details: StremioMetaDetails,
    inMyList: Boolean,
    selectedEpisode: StremioMetaVideo?,
    resumePositionMs: Long,
    resumeDurationMs: Long,
    resumeEpisodeId: String,
    isLaunchingPlayback: Boolean,
    watchFocusRequester: FocusRequester,
    onWatchClick: () -> Unit,
    onToggleMyList: () -> Unit,
) {
    val canResumeSelection = resumePositionMs > 0L &&
        (selectedEpisode == null || resumeEpisodeId.isBlank() || resumeEpisodeId == selectedEpisode.id)
    val resumeProgressInfo = remember(canResumeSelection, resumePositionMs, resumeDurationMs) {
        if (canResumeSelection) {
            buildPlaybackHistoryProgressInfo(
                positionMs = resumePositionMs,
                durationMs = resumeDurationMs,
                isCompleted = false,
            )
        } else {
            null
        }
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            val backdrop = details.backgroundUrl.ifBlank { details.posterUrl }
            if (backdrop.isNotBlank()) {
                AsyncImage(
                    model = backdrop,
                    contentDescription = details.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
                                MaterialTheme.colorScheme.background,
                            ),
                        ),
                    ),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                modifier = Modifier
                    .width(108.dp)
                    .aspectRatio(2f / 3f),
            ) {
                if (details.posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = details.posterUrl,
                        contentDescription = details.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Movie,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = details.name,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (details.year.isNotBlank()) {
                        Text(
                            text = details.year,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (details.rating.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = details.rating,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Text(
                        text = details.type.replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    if (details.sourceLabel.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        ) {
                            Text(
                                text = details.sourceLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onWatchClick,
                        enabled = !isLaunchingPlayback,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .focusRequester(watchFocusRequester)
                            .tvFocusStyle(RoundedCornerShape(50))
                            .testTag("vod_watch_button"),
                    ) {
                        if (isLaunchingPlayback) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when {
                                canResumeSelection && selectedEpisode != null -> stringResource(
                                    R.string.vod_resume_episode,
                                    selectedEpisode.season,
                                    selectedEpisode.episode,
                                )
                                canResumeSelection -> stringResource(R.string.vod_resume_button)
                                selectedEpisode != null -> stringResource(
                                    R.string.vod_watch_episode,
                                    selectedEpisode.season,
                                    selectedEpisode.episode,
                                )
                                else -> stringResource(R.string.vod_watch_button)
                            },
                        )
                    }

                    OutlinedButton(
                        onClick = onToggleMyList,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(RoundedCornerShape(50))
                            .testTag("vod_mylist_toggle"),
                    ) {
                        Icon(
                            imageVector = if (inMyList) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                            tint = if (inMyList) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (inMyList) R.string.vod_in_my_list else R.string.vod_add_my_list,
                            ),
                        )
                    }
                }

                if (resumeProgressInfo != null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .testTag("vod_details_resume_indicator"),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        LinearProgressIndicator(
                            progress = { resumeProgressInfo.progressFraction },
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp)),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (resumeProgressInfo.positionAndDurationLabel.isNotBlank()) {
                                    resumeProgressInfo.positionAndDurationLabel
                                } else {
                                    stringResource(
                                        R.string.vod_resume_at_time,
                                        formatVodClockTime(resumePositionMs),
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            val rightBadge = buildString {
                                if (resumeProgressInfo.percentWatched > 0) {
                                    append("${resumeProgressInfo.percentWatched}%")
                                }
                                if (resumeProgressInfo.remainingLabel.isNotBlank()) {
                                    if (isNotEmpty()) append(" • ")
                                    append(resumeProgressInfo.remainingLabel)
                                }
                            }
                            if (rightBadge.isNotBlank()) {
                                Text(
                                    text = rightBadge,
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
}

@Composable
private fun DetailsBodyMetadata(
    details: StremioMetaDetails,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (details.genres.isNotEmpty()) {
            Text(
                text = details.genres.joinToString(" • "),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        if (details.description.isNotBlank()) {
            Text(
                text = details.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        if (details.cast.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = stringResource(R.string.vod_cast_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = details.cast.take(10).joinToString(", "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun SeasonAndEpisodesSection(
    seasons: List<Int>,
    selectedSeason: Int?,
    episodes: List<StremioMetaVideo>,
    selectedEpisodeId: String?,
    resumeEpisodeId: String,
    resumePositionMs: Long,
    resumeDurationMs: Long,
    onSelectSeason: (Int) -> Unit,
    onSelectEpisode: (StremioMetaVideo) -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {
        SeasonSelectorRow(
            seasons = seasons,
            selectedSeason = selectedSeason,
            onSelectSeason = onSelectSeason,
        )
        Spacer(modifier = Modifier.height(10.dp))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(
                items = episodes,
                key = { "ep_wide_${it.id}" },
            ) { episode ->
                val isResumeEpisode = resumePositionMs > 0L && resumeEpisodeId == episode.id
                EpisodeRowCard(
                    episode = episode,
                    isSelected = episode.id == selectedEpisodeId,
                    isResumeEpisode = isResumeEpisode,
                    resumePositionMs = if (isResumeEpisode) resumePositionMs else 0L,
                    resumeDurationMs = if (isResumeEpisode) resumeDurationMs else 0L,
                    onClick = { onSelectEpisode(episode) },
                )
            }
        }
    }
}

@Composable
private fun SeasonSelectorRow(
    seasons: List<Int>,
    selectedSeason: Int?,
    onSelectSeason: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.vod_seasons_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(modifier = Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(seasons) { season ->
                val isSelected = season == selectedSeason
                FilterChip(
                    selected = isSelected,
                    onClick = { onSelectSeason(season) },
                    label = { Text(stringResource(R.string.vod_season_label, season)) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .tvFocusStyle(RoundedCornerShape(12.dp))
                        .testTag("vod_season_$season"),
                )
            }
        }
    }
}

@Composable
private fun EpisodeRowCard(
    episode: StremioMetaVideo,
    isSelected: Boolean,
    isResumeEpisode: Boolean = false,
    resumePositionMs: Long = 0L,
    resumeDurationMs: Long = 0L,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resumeProgress = remember(isResumeEpisode, resumePositionMs, resumeDurationMs) {
        if (isResumeEpisode && resumePositionMs > 0L) {
            buildPlaybackHistoryProgressInfo(
                positionMs = resumePositionMs,
                durationMs = resumeDurationMs,
                isCompleted = false,
            )
        } else {
            null
        }
    }
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape)
            .testTag("vod_episode_${episode.season}_${episode.episode}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                ) {
                    Text(
                        text = "E${episode.episode}",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = episode.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (resumeProgress != null) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("vod_episode_resume_${episode.season}_${episode.episode}"),
                            ) {
                                Text(
                                    text = if (resumeProgress.percentWatched > 0) {
                                        stringResource(R.string.vod_resume_badge_percent, resumeProgress.percentWatched)
                                    } else {
                                        stringResource(R.string.vod_resume_badge)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    if (episode.overview.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = episode.overview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = stringResource(R.string.vod_watch_button),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            if (resumeProgress != null) {
                LinearProgressIndicator(
                    progress = { resumeProgress.progressFraction },
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }
        }
    }
}

enum class StreamSortOption {
    ADDON_ORDER,
    QUALITY,
    SIZE,
}

internal data class StreamPickerRowItem(
    val addonId: Long,
    val addonName: String,
    val indexInGroup: Int,
    val stream: StremioStream,
)

internal fun buildOrderedStreamRows(
    groups: List<AddonStreamsGroup>,
    streamOrderPreference: StreamOrderPreference,
    sortOption: StreamSortOption,
    showTorrentStreams: Boolean,
): List<StreamPickerRowItem> {
    val flattenedByGroup = groups.map { grp ->
        val filtered = if (showTorrentStreams) {
            grp.streams
        } else {
            grp.streams.filterNot { it.isTorrentOnly }
        }
        val sortedWithinGroup = when (sortOption) {
            StreamSortOption.ADDON_ORDER -> filtered
            StreamSortOption.QUALITY -> filtered.sortedWith(
                compareByDescending<StremioStream> { it.resolutionRank }
                    .thenByDescending { it.hasHdrOrDv }
                    .thenByDescending { it.parsedSizeBytes ?: 0L },
            )
            StreamSortOption.SIZE -> filtered.sortedWith(
                compareByDescending<StremioStream> { it.parsedSizeBytes ?: 0L }
                    .thenByDescending { it.resolutionRank },
            )
        }
        sortedWithinGroup.mapIndexed { idx, stream ->
            StreamPickerRowItem(
                addonId = grp.addonId,
                addonName = grp.addonName,
                indexInGroup = idx,
                stream = stream,
            )
        }
    }
    val flattened = flattenedByGroup.flatten()
    val direct = flattened.filter { it.stream.isDirectPlayable }
    val torrent = flattened.filter { it.stream.isTorrentStream }
    val external = flattened.filter { !it.stream.isDirectPlayable && !it.stream.isTorrentStream }

    return when (streamOrderPreference) {
        StreamOrderPreference.DIRECT_FIRST -> direct + torrent + external
        StreamOrderPreference.TORRENT_FIRST -> torrent + direct + external
        StreamOrderPreference.MIXED_BY_QUALITY -> {
            val combinedPlayable = direct + torrent
            val mixedSorted = when (sortOption) {
                StreamSortOption.SIZE -> combinedPlayable.sortedWith(
                    compareByDescending<StreamPickerRowItem> { it.stream.parsedSizeBytes ?: 0L }
                        .thenByDescending { it.stream.resolutionRank }
                        .thenByDescending { it.stream.hasHdrOrDv }
                        .thenBy { it.stream.streamSortPriority },
                )
                StreamSortOption.ADDON_ORDER,
                StreamSortOption.QUALITY,
                -> combinedPlayable.sortedWith(
                    compareByDescending<StreamPickerRowItem> { it.stream.resolutionRank }
                        .thenByDescending { it.stream.hasHdrOrDv }
                        .thenByDescending { it.stream.parsedSizeBytes ?: 0L }
                        .thenBy { it.stream.streamSortPriority },
                )
            }
            mixedSorted + external
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamsPickerSheetContent(
    isLoading: Boolean,
    selectedEpisode: StremioMetaVideo?,
    groups: List<AddonStreamsGroup>,
    statuses: List<AddonStatusItem>,
    isStreamingServerConnected: Boolean,
    streamOrderPreference: StreamOrderPreference,
    showTorrentStreams: Boolean,
    onSelectDirectStream: (StremioStream) -> Unit,
    onSelectTorrentStream: (StremioStream) -> Unit,
    onOpenExternalStream: (String) -> Unit,
) {
    val tvModeState = LocalTvModeState.current
    val firstStreamFocusRequester = remember { FocusRequester() }
    var sortOption by rememberSaveable { mutableStateOf(StreamSortOption.ADDON_ORDER) }

    val orderedRows = remember(groups, streamOrderPreference, sortOption, showTorrentStreams) {
        buildOrderedStreamRows(
            groups = groups,
            streamOrderPreference = streamOrderPreference,
            sortOption = sortOption,
            showTorrentStreams = showTorrentStreams,
        )
    }
    val firstPlayableKey = remember(orderedRows, isStreamingServerConnected) {
        orderedRows
            .firstOrNull { item ->
                val st = item.stream
                st.isDirectPlayable ||
                    (st.isTorrentStream && isStreamingServerConnected) ||
                    st.isExternalOnly
            }
            ?.let { item -> "${item.addonId}_${item.indexInGroup}" }
    }

    RegisterTvInitialFocus(
        key = "vod_streams_sheet",
        focusRequester = firstStreamFocusRequester,
        label = "vod_stream_first",
        enabled = tvModeState.isTvMode && !isLoading && firstPlayableKey != null,
    )

    LaunchedEffect(tvModeState.isTvMode, isLoading, firstPlayableKey) {
        if (tvModeState.isTvMode && !isLoading && firstPlayableKey != null) {
            firstStreamFocusRequester.requestFocusSafely()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 720.dp)
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
            .testTag("vod_streams_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = if (selectedEpisode != null) {
                stringResource(
                    R.string.vod_streams_title_episode,
                    selectedEpisode.season,
                    selectedEpisode.episode,
                )
            } else {
                stringResource(R.string.vod_streams_title)
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.vod_sort_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterVertically),
            )
            FilterChip(
                selected = sortOption == StreamSortOption.ADDON_ORDER,
                onClick = { sortOption = StreamSortOption.ADDON_ORDER },
                label = { Text(stringResource(R.string.vod_sort_addon)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .tvFocusStyle(RoundedCornerShape(12.dp))
                    .testTag("vod_sort_addon"),
            )
            FilterChip(
                selected = sortOption == StreamSortOption.QUALITY,
                onClick = { sortOption = StreamSortOption.QUALITY },
                label = { Text(stringResource(R.string.vod_sort_quality)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .tvFocusStyle(RoundedCornerShape(12.dp))
                    .testTag("vod_sort_quality"),
            )
            FilterChip(
                selected = sortOption == StreamSortOption.SIZE,
                onClick = { sortOption = StreamSortOption.SIZE },
                label = { Text(stringResource(R.string.vod_sort_size)) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .tvFocusStyle(RoundedCornerShape(12.dp))
                    .testTag("vod_sort_size"),
            )
        }

        if (isLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.vod_streams_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Column
        }

        if (statuses.isNotEmpty()) {
            FlowRow(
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
                    ) {
                        Text(
                            text = if (status.success) {
                                "${status.addonName} (${status.resultCount})"
                            } else {
                                status.errorMessage ?: "${status.addonName}: error"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (status.success) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        if (orderedRows.isEmpty()) {
            Text(
                text = stringResource(
                    if (!showTorrentStreams) R.string.vod_streams_empty_torrents_hidden else R.string.vod_streams_empty,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val directItems = orderedRows.filter { it.stream.isDirectPlayable }
            val torrentItems = orderedRows.filter { it.stream.isTorrentStream }
            val externalItems = orderedRows.filter { !it.stream.isDirectPlayable && !it.stream.isTorrentStream }

            if (streamOrderPreference == StreamOrderPreference.MIXED_BY_QUALITY) {
                val mixedPlayable = orderedRows.filter { it.stream.isDirectPlayable || it.stream.isTorrentStream }
                items(
                    items = mixedPlayable,
                    key = { "stream_mixed_${it.addonId}_${it.indexInGroup}" },
                ) { row ->
                    val itemKey = "${row.addonId}_${row.indexInGroup}"
                    StreamOptionRow(
                        stream = row.stream,
                        isStreamingServerConnected = isStreamingServerConnected,
                        addonLabel = row.addonName,
                        onClick = {
                            if (row.stream.isDirectPlayable) {
                                onSelectDirectStream(row.stream)
                            } else if (row.stream.isTorrentStream) {
                                onSelectTorrentStream(row.stream)
                            }
                        },
                        modifier = if (itemKey == firstPlayableKey) {
                            Modifier.focusRequester(firstStreamFocusRequester)
                        } else {
                            Modifier
                        },
                        testTag = "vod_stream_item_${row.addonId}_${row.indexInGroup}",
                    )
                }
            } else {
                val sections = when (streamOrderPreference) {
                    StreamOrderPreference.TORRENT_FIRST -> listOf(
                        "torrent" to torrentItems,
                        "direct" to directItems,
                    )
                    StreamOrderPreference.DIRECT_FIRST,
                    StreamOrderPreference.MIXED_BY_QUALITY,
                    -> listOf(
                        "direct" to directItems,
                        "torrent" to torrentItems,
                    )
                }

                sections.forEach { (sectionKey, sectionItems) ->
                    if (sectionItems.isNotEmpty()) {
                        val groupedByAddon = sectionItems.groupBy { it.addonId }
                        groupedByAddon.forEach { (addonId, rows) ->
                            item(key = "header_${sectionKey}_$addonId") {
                                Text(
                                    text = rows.first().addonName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                            items(
                                items = rows,
                                key = { "stream_${sectionKey}_${it.addonId}_${it.indexInGroup}" },
                            ) { row ->
                                val itemKey = "${row.addonId}_${row.indexInGroup}"
                                StreamOptionRow(
                                    stream = row.stream,
                                    isStreamingServerConnected = isStreamingServerConnected,
                                    onClick = {
                                        if (row.stream.isDirectPlayable) {
                                            onSelectDirectStream(row.stream)
                                        } else if (row.stream.isTorrentStream) {
                                            onSelectTorrentStream(row.stream)
                                        }
                                    },
                                    modifier = if (itemKey == firstPlayableKey) {
                                        Modifier.focusRequester(firstStreamFocusRequester)
                                    } else {
                                        Modifier
                                    },
                                    testTag = "vod_stream_item_${row.addonId}_${row.indexInGroup}",
                                )
                            }
                        }
                    }
                }
            }

            if (externalItems.isNotEmpty()) {
                val externalByAddon = externalItems.groupBy { it.addonId }
                externalByAddon.forEach { (addonId, rows) ->
                    item(key = "header_external_$addonId") {
                        Text(
                            text = rows.first().addonName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    items(
                        items = rows,
                        key = { "stream_external_${it.addonId}_${it.indexInGroup}" },
                    ) { row ->
                        val itemKey = "${row.addonId}_${row.indexInGroup}"
                        StreamOptionRow(
                            stream = row.stream,
                            isStreamingServerConnected = isStreamingServerConnected,
                            onClick = { row.stream.externalUrl?.let(onOpenExternalStream) },
                            modifier = if (itemKey == firstPlayableKey) {
                                Modifier.focusRequester(firstStreamFocusRequester)
                            } else {
                                Modifier
                            },
                            testTag = "vod_stream_item_${row.addonId}_${row.indexInGroup}",
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StreamOptionRow(
    stream: StremioStream,
    isStreamingServerConnected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    addonLabel: String? = null,
    testTag: String,
) {
    val isTorrent = stream.isTorrentStream
    val isEnabled = stream.isDirectPlayable ||
        (isTorrent && isStreamingServerConnected) ||
        stream.isExternalOnly
    val shape = RoundedCornerShape(14.dp)

    Surface(
        onClick = onClick,
        enabled = isEnabled,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (isEnabled) 1f else 0.52f)
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape, focusLabel = stream.displayHeadline)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!addonLabel.isNullOrBlank()) {
                    Text(
                        text = addonLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = stream.displayHeadline,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (stream.displayDetails.isNotBlank()) {
                    Text(
                        text = stream.displayDetails,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (stream.qualityTags.isNotEmpty() || isTorrent || stream.isExternalOnly) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (tag in stream.qualityTags) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                            ) {
                                Text(
                                    text = tag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (isTorrent) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (isStreamingServerConnected) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            ) {
                                Text(
                                    text = stringResource(R.string.vod_torrent_needs_server),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isStreamingServerConnected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            if (!isStreamingServerConnected) {
                                Text(
                                    text = stringResource(R.string.vod_torrent_needs_setup),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        } else if (stream.isExternalOnly) {
                            Text(
                                text = stringResource(R.string.vod_external_stream_label),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }
            }

            if (stream.isDirectPlayable || (isTorrent && isStreamingServerConnected)) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = stringResource(R.string.vod_watch_button),
                    tint = MaterialTheme.colorScheme.primary,
                )
            } else if (stream.isExternalOnly) {
                Icon(
                    imageVector = Icons.Outlined.OpenInNew,
                    contentDescription = stringResource(R.string.vod_external_stream_label),
                    tint = MaterialTheme.colorScheme.tertiary,
                )
            }
        }
    }
}
