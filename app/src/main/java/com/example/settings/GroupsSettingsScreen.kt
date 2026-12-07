package com.example.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.VerticalAlignBottom
import androidx.compose.material.icons.outlined.VerticalAlignTop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.database.GroupOverrideWithStats
import com.example.settings.data.GroupMoveDirection
import com.example.ui.components.PureStreamTextField
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.onTvLongPressOrMenu
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupsSettingsScreen(
    viewModel: GroupsSettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tvModeState = LocalTvModeState.current
    val listState = rememberLazyListState()

    val searchFocusRequester = remember { FocusRequester() }
    var selectedGroupForAction by remember { mutableStateOf<GroupOverrideWithStats?>(null) }
    var groupToRename by remember { mutableStateOf<GroupOverrideWithStats?>(null) }

    RegisterTvInitialFocus(
        key = "groups_settings_search",
        focusRequester = searchFocusRequester,
        label = "groups_search_input",
        enabled = tvModeState.isTvMode,
    )

    LaunchedEffect(tvModeState.isTvMode) {
        if (tvModeState.isTvMode) {
            searchFocusRequester.requestFocusSafely()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 16.dp)
            .testTag("groups_settings_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 840.dp),
        ) {
            // Header with Back button and Title
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .tvFocusStyle(RoundedCornerShape(50), focusLabel = "groups_back_button")
                        .testTag("groups_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = stringResource(R.string.groups_organizer_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.settings_groups_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Playlist selector if multiple playlists exist
            if (uiState.playlists.size > 1) {
                Text(
                    text = stringResource(R.string.groups_select_playlist),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(uiState.playlists, key = { it.id }) { playlist ->
                        val isSelected = playlist.id == uiState.selectedPlaylistId
                        Surface(
                            onClick = { viewModel.selectPlaylist(playlist.id) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                            ),
                            modifier = Modifier
                                .tvFocusStyle(RoundedCornerShape(12.dp), focusLabel = "playlist_chip_${playlist.id}")
                                .testTag("playlist_chip_${playlist.id}"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = playlist.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
            }

            // Search box
            PureStreamTextField(
                value = uiState.searchQuery,
                onValueChange = viewModel::onSearchQueryChanged,
                placeholder = { Text(stringResource(R.string.groups_search_placeholder)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(searchFocusRequester)
                    .testTag("groups_search_input"),
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Bulk actions row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = viewModel::includeAll,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .tvFocusStyle(RoundedCornerShape(10.dp), focusLabel = "groups_include_all_button")
                        .testTag("groups_include_all_button"),
                ) {
                    Icon(imageVector = Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.groups_include_all), style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = viewModel::excludeAll,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .tvFocusStyle(RoundedCornerShape(10.dp), focusLabel = "groups_exclude_all_button")
                        .testTag("groups_exclude_all_button"),
                ) {
                    Icon(imageVector = Icons.Outlined.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.groups_exclude_all), style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = viewModel::resetToDefaults,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .tvFocusStyle(RoundedCornerShape(10.dp), focusLabel = "groups_reset_defaults_button")
                        .testTag("groups_reset_defaults_button"),
                ) {
                    Icon(imageVector = Icons.Outlined.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.groups_reset_defaults), style = MaterialTheme.typography.labelMedium)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Groups list
            if (uiState.filteredGroups.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = stringResource(R.string.groups_empty_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.groups_empty_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(
                        items = uiState.filteredGroups,
                        key = { it.originalGroupName },
                    ) { group ->
                        val itemShape = RoundedCornerShape(14.dp)
                        Surface(
                            shape = itemShape,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .combinedClickable(
                                    onClick = { selectedGroupForAction = group },
                                    onLongClick = { selectedGroupForAction = group },
                                )
                                .onTvLongPressOrMenu { selectedGroupForAction = group }
                                .tvFocusStyle(shape = itemShape, focusLabel = "group_row_${group.originalGroupName}")
                                .testTag("group_row_${group.originalGroupName}"),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DragHandle,
                                    contentDescription = "Order handle",
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = group.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (group.isEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )

                                        if (group.isNew) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(MaterialTheme.colorScheme.primary)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.groups_badge_new),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.Black,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }

                                        if (group.isRenamed) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.groups_badge_renamed),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontWeight = FontWeight.Medium,
                                                )
                                            }
                                        }
                                    }

                                    if (group.isRenamed) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = stringResource(R.string.groups_original_label, group.originalGroupName),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(2.dp))
                                    val countText = if (group.channelCount == 1) {
                                        stringResource(R.string.groups_count_channels_one)
                                    } else {
                                        stringResource(R.string.groups_count_channels, group.channelCount)
                                    }
                                    Text(
                                        text = countText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Switch(
                                    checked = group.isEnabled,
                                    onCheckedChange = { isChecked ->
                                        viewModel.toggleGroupEnabled(group.originalGroupName, isChecked)
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                                    ),
                                    modifier = Modifier
                                        .focusProperties { canFocus = false }
                                        .testTag("group_switch_${group.originalGroupName}"),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Group Action Menu Dialog
    selectedGroupForAction?.let { group ->
        AlertDialog(
            onDismissRequest = { selectedGroupForAction = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .widthIn(min = 280.dp, max = 500.dp)
                .testTag("group_action_dialog"),
            title = {
                Text(
                    text = group.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GroupActionMenuItem(
                        icon = Icons.Outlined.Edit,
                        label = stringResource(R.string.groups_action_rename),
                        testTag = "group_action_rename",
                        onClick = {
                            selectedGroupForAction = null
                            groupToRename = group
                        },
                    )
                    GroupActionMenuItem(
                        icon = if (group.isEnabled) Icons.Outlined.Close else Icons.Outlined.Check,
                        label = if (group.isEnabled) stringResource(R.string.groups_action_exclude) else stringResource(R.string.groups_action_include),
                        testTag = "group_action_toggle_enabled",
                        onClick = {
                            viewModel.toggleGroupEnabled(group.originalGroupName, !group.isEnabled)
                            selectedGroupForAction = null
                        },
                    )
                    GroupActionMenuItem(
                        icon = Icons.Outlined.KeyboardArrowUp,
                        label = stringResource(R.string.groups_action_move_up),
                        testTag = "group_action_move_up",
                        onClick = {
                            viewModel.moveGroup(group.originalGroupName, GroupMoveDirection.UP)
                            selectedGroupForAction = null
                        },
                    )
                    GroupActionMenuItem(
                        icon = Icons.Outlined.KeyboardArrowDown,
                        label = stringResource(R.string.groups_action_move_down),
                        testTag = "group_action_move_down",
                        onClick = {
                            viewModel.moveGroup(group.originalGroupName, GroupMoveDirection.DOWN)
                            selectedGroupForAction = null
                        },
                    )
                    GroupActionMenuItem(
                        icon = Icons.Outlined.VerticalAlignTop,
                        label = stringResource(R.string.groups_action_move_top),
                        testTag = "group_action_move_top",
                        onClick = {
                            viewModel.moveGroup(group.originalGroupName, GroupMoveDirection.TOP)
                            selectedGroupForAction = null
                        },
                    )
                    GroupActionMenuItem(
                        icon = Icons.Outlined.VerticalAlignBottom,
                        label = stringResource(R.string.groups_action_move_bottom),
                        testTag = "group_action_move_bottom",
                        onClick = {
                            viewModel.moveGroup(group.originalGroupName, GroupMoveDirection.BOTTOM)
                            selectedGroupForAction = null
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { selectedGroupForAction = null },
                    modifier = Modifier
                        .tvFocusStyle(RoundedCornerShape(8.dp), focusLabel = "group_action_cancel")
                        .testTag("group_action_cancel"),
                ) {
                    Text("Close")
                }
            },
        )
    }

    // Rename Dialog
    groupToRename?.let { group ->
        var renameText by remember { mutableStateOf(group.displayName) }
        val renameFocusRequester = remember { FocusRequester() }

        AlertDialog(
            onDismissRequest = { groupToRename = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
            modifier = Modifier
                .widthIn(min = 280.dp, max = 500.dp)
                .testTag("group_rename_dialog"),
            title = {
                Text(
                    text = stringResource(R.string.groups_rename_dialog_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.groups_rename_dialog_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    PureStreamTextField(
                        value = renameText,
                        onValueChange = { renameText = it },
                        label = { Text(stringResource(R.string.groups_rename_field_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(renameFocusRequester)
                            .testTag("group_rename_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.renameGroup(group.originalGroupName, renameText)
                        groupToRename = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.Black,
                    ),
                    modifier = Modifier
                        .tvFocusStyle(RoundedCornerShape(8.dp), focusLabel = "group_rename_save")
                        .testTag("group_rename_save_button"),
                ) {
                    Text(stringResource(R.string.groups_rename_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { groupToRename = null },
                    modifier = Modifier
                        .tvFocusStyle(RoundedCornerShape(8.dp), focusLabel = "group_rename_cancel")
                        .testTag("group_rename_cancel_button"),
                ) {
                    Text(stringResource(R.string.groups_rename_cancel))
                }
            },
        )
    }
}

@Composable
private fun GroupActionMenuItem(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusStyle(shape = shape, focusLabel = testTag)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
