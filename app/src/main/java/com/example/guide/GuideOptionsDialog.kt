package com.example.guide

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AccessTime
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.database.ChannelEntity
import com.example.core.database.ChannelGroupSummary
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.live.data.FAVORITES_GROUP_KEY
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle

@Composable
fun GuideOptionsPanel(
    targetChannel: ChannelEntity?,
    selectedGroupKey: String,
    availableGroups: List<ChannelGroupSummary>,
    matchedOnly: Boolean,
    isSyncing: Boolean,
    onJumpToNow: () -> Unit,
    onRefreshGuide: () -> Unit,
    onSelectGroup: (String) -> Unit,
    onToggleMatchedOnly: () -> Unit,
    onToggleFavorite: (Long) -> Unit,
    onFixMatch: (ChannelEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    var showingGroupPicker by remember { mutableStateOf(false) }
    val firstOptionFocusRequester = remember { FocusRequester() }
    val groupFirstFocusRequester = remember { FocusRequester() }

    BackHandler {
        if (showingGroupPicker) {
            showingGroupPicker = false
        } else {
            onDismiss()
        }
    }

    if (showingGroupPicker) {
        RegisterTvInitialFocus(
            key = "guide_options_groups",
            focusRequester = groupFirstFocusRequester,
            label = "guide_group_all",
        )
    } else {
        RegisterTvInitialFocus(
            key = "guide_options_main",
            focusRequester = firstOptionFocusRequester,
            label = "guide_option_jump_to_now",
        )
    }

    LaunchedEffect(showingGroupPicker) {
        if (showingGroupPicker) {
            groupFirstFocusRequester.requestFocusSafely()
        } else {
            firstOptionFocusRequester.requestFocusSafely()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f))
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.Menu || event.key == Key.Escape)
                ) {
                    if (showingGroupPicker) {
                        showingGroupPicker = false
                    } else {
                        onDismiss()
                    }
                    true
                } else {
                    false
                }
            }
            .testTag("guide_options_panel"),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier
                .padding(24.dp)
                .widthIn(min = 340.dp, max = 460.dp)
                .heightIn(max = 520.dp),
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showingGroupPicker) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            onClick = { showingGroupPicker = false },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(RoundedCornerShape(12.dp))
                                .testTag("guide_options_group_back"),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.action_back))
                        }
                        Text(
                            text = stringResource(R.string.guide_option_select_group),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item(key = ALL_CHANNELS_GROUP_KEY) {
                            GuideGroupChoiceRow(
                                label = stringResource(R.string.guide_option_group_all),
                                selected = selectedGroupKey == ALL_CHANNELS_GROUP_KEY,
                                onClick = {
                                    onSelectGroup(ALL_CHANNELS_GROUP_KEY)
                                    onDismiss()
                                },
                                modifier = Modifier
                                    .focusRequester(groupFirstFocusRequester)
                                    .testTag("guide_group_choice_all"),
                            )
                        }
                        item(key = FAVORITES_GROUP_KEY) {
                            GuideGroupChoiceRow(
                                label = stringResource(R.string.guide_option_favorites),
                                selected = selectedGroupKey == FAVORITES_GROUP_KEY,
                                onClick = {
                                    onSelectGroup(FAVORITES_GROUP_KEY)
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("guide_group_choice_favorites"),
                            )
                        }
                        items(
                            items = availableGroups,
                            key = { "group_${it.groupTitle}" },
                        ) { group ->
                            GuideGroupChoiceRow(
                                label = group.groupTitle.ifBlank { "Uncategorized" },
                                trailingText = group.channelCount.toString(),
                                selected = selectedGroupKey == group.groupTitle,
                                onClick = {
                                    onSelectGroup(group.groupTitle)
                                    onDismiss()
                                },
                                modifier = Modifier.testTag("guide_group_choice_${group.groupTitle}"),
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.guide_options_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (targetChannel != null) {
                        Text(
                            text = targetChannel.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))

                    GuideOptionActionRow(
                        icon = Icons.Outlined.AccessTime,
                        label = stringResource(R.string.guide_jump_to_now),
                        onClick = {
                            onJumpToNow()
                            onDismiss()
                        },
                        modifier = Modifier
                            .focusRequester(firstOptionFocusRequester)
                            .testTag("guide_option_jump_to_now"),
                    )

                    GuideOptionActionRow(
                        icon = Icons.Outlined.Refresh,
                        label = if (isSyncing) {
                            stringResource(R.string.guide_refreshing_label)
                        } else {
                            stringResource(R.string.guide_refresh_button)
                        },
                        enabled = !isSyncing,
                        onClick = {
                            onRefreshGuide()
                            onDismiss()
                        },
                        modifier = Modifier.testTag("guide_option_refresh"),
                    )

                    val groupValueLabel = when (selectedGroupKey) {
                        ALL_CHANNELS_GROUP_KEY -> stringResource(R.string.guide_option_group_all)
                        FAVORITES_GROUP_KEY -> stringResource(R.string.guide_option_favorites)
                        else -> selectedGroupKey
                    }
                    GuideOptionActionRow(
                        icon = Icons.Outlined.Folder,
                        label = stringResource(R.string.guide_option_group),
                        valueLabel = groupValueLabel,
                        showChevron = true,
                        onClick = { showingGroupPicker = true },
                        modifier = Modifier.testTag("guide_option_group"),
                    )

                    GuideOptionToggleRow(
                        icon = Icons.Outlined.FilterList,
                        label = stringResource(R.string.guide_option_matched_only),
                        checked = matchedOnly,
                        onToggle = onToggleMatchedOnly,
                        modifier = Modifier.testTag("guide_option_matched_only"),
                    )

                    if (targetChannel != null) {
                        GuideOptionActionRow(
                            icon = if (targetChannel.isFavorite) {
                                Icons.Filled.Star
                            } else {
                                Icons.Outlined.StarOutline
                            },
                            label = stringResource(
                                if (targetChannel.isFavorite) {
                                    R.string.live_remove_favorite
                                } else {
                                    R.string.live_add_favorite
                                },
                            ),
                            iconTintPrimary = targetChannel.isFavorite,
                            onClick = {
                                onToggleFavorite(targetChannel.id)
                                onDismiss()
                            },
                            modifier = Modifier.testTag("guide_option_favorite"),
                        )

                        GuideOptionActionRow(
                            icon = Icons.Outlined.Build,
                            label = stringResource(R.string.guide_fix_match),
                            onClick = {
                                onDismiss()
                                onFixMatch(targetChannel)
                            },
                            modifier = Modifier.testTag("guide_option_fix_match"),
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(RoundedCornerShape(50))
                                .testTag("guide_options_close"),
                        ) {
                            Text(stringResource(R.string.action_close))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideOptionActionRow(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    valueLabel: String? = null,
    showChevron: Boolean = false,
    enabled: Boolean = true,
    iconTintPrimary: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape, focusLabel = label),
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
                tint = if (iconTintPrimary) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.tertiary
                },
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!valueLabel.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = valueLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (showChevron) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun GuideOptionToggleRow(
    icon: ImageVector,
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onToggle,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape, focusLabel = label),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Switch(
                checked = checked,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                ),
            )
        }
    }
}

@Composable
private fun GuideGroupChoiceRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape, focusLabel = label),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!trailingText.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = trailingText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            if (selected) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
