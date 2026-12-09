package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.core.database.ChannelEntity
import com.example.guide.data.ChannelNowNext
import com.example.settings.data.GuideRowSize
import com.example.ui.theme.LocalSidePanelAlpha
import com.example.ui.theme.pureStreamPanelTextShadow
import com.example.ui.theme.tvSelectable
import kotlinx.coroutines.flow.distinctUntilChanged

@Immutable
data class SidePanelGroupEntry(
    val key: String,
    val title: String,
    val count: Int,
    val icon: ImageVector,
)

@Immutable
data class SidePanelRowMetrics(
    val rowHeight: Dp,
    val primaryTextSize: TextUnit,
    val secondaryTextSize: TextUnit,
    val numberTextSize: TextUnit,
    val logoSize: Dp,
    val iconSize: Dp,
    val horizontalPadding: Dp,
    val verticalSpacing: Dp,
    val rowCornerRadius: Dp,
) {
    companion object {
        fun forRowSize(rowSize: GuideRowSize): SidePanelRowMetrics = when (rowSize) {
            GuideRowSize.COMPACT -> SidePanelRowMetrics(
                rowHeight = 26.dp,
                primaryTextSize = 11.sp,
                secondaryTextSize = 10.sp,
                numberTextSize = 10.sp,
                logoSize = 18.dp,
                iconSize = 14.dp,
                horizontalPadding = 8.dp,
                verticalSpacing = 2.dp,
                rowCornerRadius = 6.dp,
            )
            GuideRowSize.MEDIUM -> SidePanelRowMetrics(
                rowHeight = 36.dp,
                primaryTextSize = 12.sp,
                secondaryTextSize = 11.sp,
                numberTextSize = 11.sp,
                logoSize = 22.dp,
                iconSize = 18.dp,
                horizontalPadding = 10.dp,
                verticalSpacing = 4.dp,
                rowCornerRadius = 10.dp,
            )
            GuideRowSize.COMFORTABLE -> SidePanelRowMetrics(
                rowHeight = 52.dp,
                primaryTextSize = 14.sp,
                secondaryTextSize = 12.sp,
                numberTextSize = 12.sp,
                logoSize = 28.dp,
                iconSize = 22.dp,
                horizontalPadding = 12.dp,
                verticalSpacing = 6.dp,
                rowCornerRadius = 14.dp,
            )
        }
    }
}

@Composable
fun SidePanelGroupList(
    groups: List<SidePanelGroupEntry>,
    activeGroupKey: String,
    rowSize: GuideRowSize,
    listState: LazyListState,
    focusRequesters: Map<String, FocusRequester>,
    onSelectGroup: (String) -> Unit,
    modifier: Modifier = Modifier,
    headerTitle: String? = null,
    onGroupFocused: ((String) -> Unit)? = null,
    onDirectionRight: (() -> Unit)? = null,
    onUserInteraction: () -> Unit = {},
    panelShape: Shape = RoundedCornerShape(20.dp),
    panelTestTag: String = "side_panel_groups",
    itemTestTagPrefix: String = "side_panel_group_item_",
) {
    val panelAlpha = LocalSidePanelAlpha.current
    val metrics = remember(rowSize) { SidePanelRowMetrics.forRowSize(rowSize) }
    val textShadow = remember { pureStreamPanelTextShadow() }
    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            onUserInteraction()
        }
    }

    Surface(
        shape = panelShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = panelAlpha),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxHeight()
            .focusGroup()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    onUserInteraction()
                    if (keyEvent.key == Key.DirectionRight && onDirectionRight != null) {
                        onDirectionRight()
                        return@onPreviewKeyEvent true
                    }
                }
                false
            }
            .testTag(panelTestTag),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (!headerTitle.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.titleSmall.copy(shadow = textShadow),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                )
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(metrics.verticalSpacing),
            ) {
                items(
                    items = groups,
                    key = { it.key },
                ) { item ->
                    val isSelected = item.key == activeGroupKey
                    val requester = focusRequesters[item.key]
                    val itemShape = RoundedCornerShape(metrics.rowCornerRadius)
                    var isFocused by remember(item.key) { mutableStateOf(false) }

                    val rowBackground = if (isFocused) primaryColor else Color.Transparent
                    val contentColor = when {
                        isFocused -> onPrimaryColor
                        isSelected -> primaryColor
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    val iconTint = when {
                        isFocused -> onPrimaryColor
                        isSelected -> primaryColor
                        else -> MaterialTheme.colorScheme.tertiary
                    }
                    val countColor = when {
                        isFocused -> onPrimaryColor.copy(alpha = 0.85f)
                        isSelected -> primaryColor
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val titleStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = metrics.primaryTextSize,
                        lineHeight = metrics.primaryTextSize * 1.15f,
                        shadow = if (isFocused) null else textShadow,
                    )
                    val countStyle = MaterialTheme.typography.labelSmall.copy(
                        fontSize = metrics.secondaryTextSize,
                        lineHeight = metrics.secondaryTextSize * 1.1f,
                        shadow = if (isFocused) null else textShadow,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(metrics.rowHeight)
                            .clip(itemShape)
                            .background(rowBackground)
                            .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                            .drawBehind {
                                if (isSelected && !isFocused) {
                                    val barWidth = 3.dp.toPx()
                                    drawRect(
                                        color = primaryColor,
                                        topLeft = Offset.Zero,
                                        size = Size(barWidth, size.height),
                                    )
                                }
                            }
                            .tvSelectable(
                                shape = itemShape,
                                borderWidth = 2.dp,
                                focusLabel = "${itemTestTagPrefix}${item.key}",
                                onFocused = {
                                    onUserInteraction()
                                    onGroupFocused?.invoke(item.key)
                                },
                                onFocusChange = { focused -> isFocused = focused },
                                onClick = {
                                    onUserInteraction()
                                    onSelectGroup(item.key)
                                },
                            )
                            .padding(horizontal = metrics.horizontalPadding)
                            .testTag("${itemTestTagPrefix}${item.key}"),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.title,
                            tint = iconTint,
                            modifier = Modifier.size(metrics.iconSize),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = item.title,
                            style = titleStyle,
                            color = contentColor,
                            fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = item.count.toString(),
                            style = countStyle,
                            color = countColor,
                            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SidePanelChannelList(
    headerTitle: String,
    channelCount: Int,
    channels: List<ChannelEntity>,
    activeChannelId: Long,
    nowNextByChannelId: Map<Long, ChannelNowNext>,
    currentTimeMs: Long,
    rowSize: GuideRowSize,
    listState: LazyListState,
    focusRequesters: Map<Long, FocusRequester>,
    isLoading: Boolean,
    hasMoreChannels: Boolean,
    onLoadMore: () -> Unit,
    onVisibleChannelIdsChanged: (List<Long>) -> Unit,
    onSelectChannel: (Long) -> Unit,
    onDirectionLeft: () -> Unit,
    onDirectionRight: () -> Unit,
    modifier: Modifier = Modifier,
    onChannelFocused: ((Long) -> Unit)? = null,
    onUserInteraction: () -> Unit = {},
    panelShape: Shape = RoundedCornerShape(20.dp),
    panelTestTag: String = "side_panel_channels",
) {
    val panelAlpha = LocalSidePanelAlpha.current
    val metrics = remember(rowSize) { SidePanelRowMetrics.forRowSize(rowSize) }
    val textShadow = remember { pureStreamPanelTextShadow() }
    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary

    LaunchedEffect(listState, channels) {
        snapshotFlow {
            val info = listState.layoutInfo
            val visibleIds = info.visibleItemsInfo.mapNotNull { item ->
                channels.getOrNull(item.index)?.id
            }
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            visibleIds to lastVisible
        }
            .distinctUntilChanged()
            .collect { (visibleIds, lastVisible) ->
                if (visibleIds.isNotEmpty()) {
                    onVisibleChannelIdsChanged(visibleIds)
                }
                if (hasMoreChannels && !isLoading && lastVisible >= (channels.size - 12).coerceAtLeast(0)) {
                    onLoadMore()
                }
            }
    }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            onUserInteraction()
        }
    }

    Surface(
        shape = panelShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = panelAlpha),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxHeight()
            .focusGroup()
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
            .testTag(panelTestTag),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = headerTitle,
                    style = MaterialTheme.typography.titleSmall.copy(shadow = textShadow),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = channelCount.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(shadow = textShadow),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (channels.isEmpty() && isLoading) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            color = primaryColor,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(metrics.verticalSpacing),
                    ) {
                        itemsIndexed(
                            items = channels,
                            key = { _, item -> item.id },
                        ) { index, channel ->
                            val isActive = channel.id == activeChannelId
                            val requester = focusRequesters[channel.id]
                            val itemShape = RoundedCornerShape(metrics.rowCornerRadius)
                            val nowProgram = nowNextByChannelId[channel.id]?.now
                            val progress = nowProgram?.progressFraction(currentTimeMs)
                            var isFocused by remember(channel.id) { mutableStateOf(false) }

                            val rowBackground = if (isFocused) primaryColor else Color.Transparent
                            val nameColor = when {
                                isFocused -> onPrimaryColor
                                isActive -> primaryColor
                                else -> MaterialTheme.colorScheme.onSurface
                            }
                            val numberColor = when {
                                isFocused -> onPrimaryColor.copy(alpha = 0.85f)
                                isActive -> primaryColor
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val programColor = when {
                                isFocused -> onPrimaryColor.copy(alpha = 0.78f)
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            val progressColor = if (isFocused) onPrimaryColor else primaryColor
                            val numberStyle = MaterialTheme.typography.labelSmall.copy(
                                fontSize = metrics.numberTextSize,
                                lineHeight = metrics.numberTextSize * 1.1f,
                                shadow = if (isFocused) null else textShadow,
                            )
                            val nameStyle = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = metrics.primaryTextSize,
                                lineHeight = metrics.primaryTextSize * 1.15f,
                                shadow = if (isFocused) null else textShadow,
                            )
                            val programStyle = MaterialTheme.typography.bodySmall.copy(
                                fontSize = metrics.secondaryTextSize,
                                lineHeight = metrics.secondaryTextSize * 1.15f,
                                shadow = if (isFocused) null else textShadow,
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(metrics.rowHeight)
                                    .clip(itemShape)
                                    .background(rowBackground)
                                    .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                                    .drawBehind {
                                        if (isActive && !isFocused) {
                                            val barWidth = 3.dp.toPx()
                                            drawRect(
                                                color = primaryColor,
                                                topLeft = Offset.Zero,
                                                size = Size(barWidth, size.height),
                                            )
                                        }
                                        if (progress != null) {
                                            val lineHeightPx = 2.dp.toPx()
                                            val lineY = size.height - lineHeightPx
                                            drawRect(
                                                color = progressColor.copy(alpha = 0.22f),
                                                topLeft = Offset(0f, lineY),
                                                size = Size(size.width, lineHeightPx),
                                            )
                                            drawRect(
                                                color = progressColor,
                                                topLeft = Offset(0f, lineY),
                                                size = Size(size.width * progress.coerceIn(0f, 1f), lineHeightPx),
                                            )
                                        }
                                    }
                                    .tvSelectable(
                                        shape = itemShape,
                                        borderWidth = 2.dp,
                                        focusLabel = "side_panel_channel_${channel.id}",
                                        onFocused = {
                                            onUserInteraction()
                                            onChannelFocused?.invoke(channel.id)
                                        },
                                        onFocusChange = { focused -> isFocused = focused },
                                        onClick = {
                                            onUserInteraction()
                                            onSelectChannel(channel.id)
                                        },
                                    )
                                    .padding(horizontal = metrics.horizontalPadding)
                                    .testTag("side_panel_channel_row_${channel.id}"),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = (index + 1).toString(),
                                        style = numberStyle,
                                        color = numberColor,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                    )

                                    if (!channel.logoUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = channel.logoUrl,
                                            contentDescription = null,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .size(metrics.logoSize)
                                                .clip(RoundedCornerShape(4.dp)),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.LiveTv,
                                            contentDescription = null,
                                            tint = if (isFocused) onPrimaryColor else MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(metrics.logoSize * 0.85f),
                                        )
                                    }

                                    Text(
                                        text = channel.name,
                                        style = nameStyle,
                                        color = nameColor,
                                        fontWeight = if (isActive || isFocused) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(if (nowProgram != null) 1.05f else 1f),
                                    )

                                    if (nowProgram != null) {
                                        Text(
                                            text = nowProgram.title,
                                            style = programStyle,
                                            color = programColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(0.95f),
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
}
