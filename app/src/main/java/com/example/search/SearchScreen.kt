package com.example.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.live.ChannelLogo
import com.example.ui.components.PureStreamTextField
import com.example.ui.theme.LocalTvFocusRegistry
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle
import java.text.DateFormat
import java.util.Date

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onChannelClick: (Long) -> Unit,
    onOpenVodDetails: (type: String, metaId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tvModeState = LocalTvModeState.current
    val searchFocusRequester = remember { FocusRequester() }

    if (tvModeState.isTvMode) {
        RegisterTvInitialFocus(
            key = "search_screen",
            focusRequester = searchFocusRequester,
            label = "search_input",
        )
    }

    var initialFocusApplied by remember { mutableStateOf(false) }
    val tvFocusRegistry = LocalTvFocusRegistry.current

    DisposableEffect(searchFocusRequester) {
        tvFocusRegistry.contentEntryFocusRequester = searchFocusRequester
        onDispose {
            if (tvFocusRegistry.contentEntryFocusRequester === searchFocusRequester) {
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
        if (searchFocusRequester.requestFocusSafely()) {
            initialFocusApplied = true
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("search_screen"),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 1040.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PureStreamTextField(
                value = uiState.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.search_input_hint),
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
                    if (uiState.query.isNotEmpty()) {
                        IconButton(
                            onClick = viewModel::clearQuery,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(CircleShape),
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
                keyboardActions = KeyboardActions(onSearch = { viewModel.submitSearch() }),
                shape = RoundedCornerShape(16.dp),
                colors = pureStreamTextFieldColors(),
                focusLabel = "search_input",
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(searchFocusRequester)
                    .testTag("search_input"),
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 2.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                item(key = SearchFilter.ALL) {
                    SearchFilterChip(
                        label = stringResource(R.string.search_filter_all),
                        selected = uiState.selectedFilter == SearchFilter.ALL,
                        onClick = { viewModel.selectFilter(SearchFilter.ALL) },
                        testTag = "search_filter_all",
                    )
                }
                item(key = SearchFilter.CHANNELS) {
                    SearchFilterChip(
                        label = stringResource(R.string.search_filter_channels),
                        selected = uiState.selectedFilter == SearchFilter.CHANNELS,
                        onClick = { viewModel.selectFilter(SearchFilter.CHANNELS) },
                        testTag = "search_filter_channels",
                    )
                }
                item(key = SearchFilter.GUIDE) {
                    SearchFilterChip(
                        label = stringResource(R.string.search_filter_guide),
                        selected = uiState.selectedFilter == SearchFilter.GUIDE,
                        onClick = { viewModel.selectFilter(SearchFilter.GUIDE) },
                        testTag = "search_filter_guide",
                    )
                }
                item(key = SearchFilter.VOD) {
                    SearchFilterChip(
                        label = stringResource(R.string.search_filter_vod),
                        selected = uiState.selectedFilter == SearchFilter.VOD,
                        onClick = { viewModel.selectFilter(SearchFilter.VOD) },
                        testTag = "search_filter_vod",
                    )
                }
            }

            if (uiState.isSearching) {
                LinearProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .testTag("search_loading_indicator"),
                )
            }

            val results = uiState.displayedResults
            when {
                uiState.query.isBlank() -> {
                    SearchPlaceholderBox(
                        title = stringResource(R.string.search_prompt_title),
                        subtitle = stringResource(R.string.search_prompt_subtitle),
                        testTag = "search_prompt_state",
                    )
                }
                uiState.isSearching && results.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
                uiState.hasSearched && results.isEmpty() -> {
                    SearchPlaceholderBox(
                        title = stringResource(R.string.search_empty_results),
                        subtitle = null,
                        testTag = "search_empty_state",
                    )
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .testTag("search_results_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        items(
                            items = results,
                            key = { it.stableKey },
                        ) { item ->
                            when (item) {
                                is SearchResultItem.ChannelResult -> {
                                    SearchChannelResultCard(
                                        result = item,
                                        onClick = { onChannelClick(item.channel.id) },
                                    )
                                }
                                is SearchResultItem.GuideResult -> {
                                    SearchGuideResultCard(
                                        result = item,
                                        onClick = { onChannelClick(item.programme.channelId) },
                                    )
                                }
                                is SearchResultItem.VodResult -> {
                                    SearchVodResultCard(
                                        result = item,
                                        onClick = {
                                            onOpenVodDetails(item.item.type, item.item.id)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val shape = RoundedCornerShape(12.dp)
    FilterChip(
        selected = selected,
        onClick = onClick,
        shape = shape,
        label = {
            Text(
                text = label,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surface,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = MaterialTheme.colorScheme.outline,
            selectedBorderColor = MaterialTheme.colorScheme.primary,
        ),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape = shape, focusLabel = testTag)
            .testTag(testTag),
    )
}

@Composable
private fun SearchChannelResultCard(
    result: SearchResultItem.ChannelResult,
    onClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(14.dp)
    val channel = result.channel
    val nowProg = result.nowNext?.now

    Surface(
        onClick = onClick,
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape = cardShape, focusLabel = "search_ch_${channel.name}")
            .testTag("search_result_channel_${channel.id}"),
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
                modifier = Modifier.size(46.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = channel.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = when {
                    nowProg != null -> stringResource(R.string.live_now_prefix, nowProg.title)
                    channel.groupTitle.isNotBlank() -> channel.groupTitle
                    else -> stringResource(R.string.guide_no_program_info)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (nowProg != null) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            SearchSourceBadge(text = stringResource(R.string.search_badge_channel))
        }
    }
}

@Composable
private fun SearchGuideResultCard(
    result: SearchResultItem.GuideResult,
    onClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(14.dp)
    val prog = result.programme
    val timeText = remember(prog.startTimeMs, prog.endTimeMs) {
        val df = DateFormat.getTimeInstance(DateFormat.SHORT)
        "${df.format(Date(prog.startTimeMs))} – ${df.format(Date(prog.endTimeMs))}"
    }

    Surface(
        onClick = onClick,
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape = cardShape, focusLabel = "search_guide_${prog.title}")
            .testTag("search_result_guide_${prog.channelId}_${prog.startTimeMs}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelLogo(
                logoUrl = result.channelLogoUrl,
                channelName = prog.channelName,
                modifier = Modifier.size(46.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = prog.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${prog.channelName} • $timeText",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (result.isAiringNow) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            SearchSourceBadge(
                text = if (result.isAiringNow) {
                    stringResource(R.string.guide_now_badge)
                } else {
                    stringResource(R.string.search_badge_guide)
                },
                highlight = result.isAiringNow,
            )
        }
    }
}

@Composable
private fun SearchVodResultCard(
    result: SearchResultItem.VodResult,
    onClick: () -> Unit,
) {
    val cardShape = RoundedCornerShape(14.dp)
    val item = result.item
    val badgeText = if (item.type.equals("series", ignoreCase = true)) {
        stringResource(R.string.search_badge_series)
    } else {
        stringResource(R.string.search_badge_movie)
    }

    Surface(
        onClick = onClick,
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape = cardShape, focusLabel = "search_vod_${item.name}")
            .testTag("search_result_vod_${item.type}_${item.id}"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Movie,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(22.dp),
                )
                if (item.posterUrl.isNotBlank()) {
                    AsyncImage(
                        model = item.posterUrl,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val infoParts = listOfNotNull(
                    item.year.takeIf { it.isNotBlank() },
                    item.sourceLabel.takeIf { it.isNotBlank() },
                )
                if (infoParts.isNotEmpty()) {
                    Text(
                        text = infoParts.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            SearchSourceBadge(text = badgeText)
        }
    }
}

@Composable
private fun SearchSourceBadge(
    text: String,
    highlight: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlight) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (highlight) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.tertiary
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun SearchPlaceholderBox(
    title: String,
    subtitle: String?,
    testTag: String,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.widthIn(max = 420.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.LiveTv,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
