package com.example.playlists

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.database.PlaylistType
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.tvFocusStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPlaylistDialog(
    onDismiss: () -> Unit,
    onAddM3u: (name: String, url: String, customEpgUrl: String) -> Unit,
    onAddXtream: (
        name: String,
        serverUrl: String,
        username: String,
        password: String,
        customEpgUrl: String,
    ) -> Unit,
) {
    var selectedType by rememberSaveable { mutableStateOf(PlaylistType.M3U) }
    var name by rememberSaveable { mutableStateOf("") }
    var m3uUrl by rememberSaveable { mutableStateOf("") }
    var serverUrl by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var customEpgUrl by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }
    val tvModeState = LocalTvModeState.current
    val initialFocusRequester = remember { FocusRequester() }

    LaunchedEffect(tvModeState.isTvMode) {
        if (tvModeState.isTvMode) {
            runCatching { initialFocusRequester.requestFocus() }
        }
    }

    val fieldShape = RoundedCornerShape(14.dp)
    val fieldColors = pureStreamTextFieldColors()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(text = stringResource(R.string.playlists_add))
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val segmentColors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primary,
                    activeContentColor = MaterialTheme.colorScheme.onPrimary,
                    activeBorderColor = MaterialTheme.colorScheme.primary,
                    inactiveContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    inactiveContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    inactiveBorderColor = MaterialTheme.colorScheme.outline,
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val m3uShape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    SegmentedButton(
                        selected = selectedType == PlaylistType.M3U,
                        onClick = {
                            selectedType = PlaylistType.M3U
                            validationError = null
                        },
                        shape = m3uShape,
                        colors = segmentColors,
                        modifier = Modifier
                            .focusRequester(initialFocusRequester)
                            .tvFocusStyle(shape = m3uShape)
                            .testTag("playlist_type_m3u"),
                    ) {
                        Text(text = stringResource(R.string.playlists_type_m3u))
                    }
                    val xtreamShape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    SegmentedButton(
                        selected = selectedType == PlaylistType.XTREAM,
                        onClick = {
                            selectedType = PlaylistType.XTREAM
                            validationError = null
                        },
                        shape = xtreamShape,
                        colors = segmentColors,
                        modifier = Modifier
                            .tvFocusStyle(shape = xtreamShape)
                            .testTag("playlist_type_xtream"),
                    ) {
                        Text(text = stringResource(R.string.playlists_type_xtream))
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        validationError = null
                    },
                    label = { Text(stringResource(R.string.playlists_field_name)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    shape = fieldShape,
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusStyle(shape = fieldShape, focusedScale = 1.015f)
                        .testTag("playlist_name_input"),
                )

                if (selectedType == PlaylistType.M3U) {
                    OutlinedTextField(
                        value = m3uUrl,
                        onValueChange = {
                            m3uUrl = it
                            validationError = null
                        },
                        label = { Text(stringResource(R.string.playlists_field_m3u_url)) },
                        singleLine = true,
                        shape = fieldShape,
                        colors = fieldColors,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusStyle(shape = fieldShape, focusedScale = 1.015f)
                            .testTag("playlist_m3u_url_input"),
                    )
                } else {
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = {
                            serverUrl = it
                            validationError = null
                        },
                        label = { Text(stringResource(R.string.playlists_field_server_url)) },
                        singleLine = true,
                        shape = fieldShape,
                        colors = fieldColors,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusStyle(shape = fieldShape, focusedScale = 1.015f)
                            .testTag("playlist_xtream_server_input"),
                    )
                    OutlinedTextField(
                        value = username,
                        onValueChange = {
                            username = it
                            validationError = null
                        },
                        label = { Text(stringResource(R.string.playlists_field_username)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        shape = fieldShape,
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusStyle(shape = fieldShape, focusedScale = 1.015f)
                            .testTag("playlist_xtream_user_input"),
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = {
                            password = it
                            validationError = null
                        },
                        label = { Text(stringResource(R.string.playlists_field_password)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Next,
                        ),
                        shape = fieldShape,
                        colors = fieldColors,
                        visualTransformation = if (showPassword) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showPassword = !showPassword },
                                modifier = Modifier.tvFocusStyle(shape = CircleShape),
                            ) {
                                Icon(
                                    imageVector = if (showPassword) {
                                        Icons.Outlined.VisibilityOff
                                    } else {
                                        Icons.Outlined.Visibility
                                    },
                                    contentDescription = stringResource(
                                        if (showPassword) {
                                            R.string.action_hide_password
                                        } else {
                                            R.string.action_show_password
                                        },
                                    ),
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvFocusStyle(shape = fieldShape, focusedScale = 1.015f)
                            .testTag("playlist_xtream_pass_input"),
                    )
                }

                OutlinedTextField(
                    value = customEpgUrl,
                    onValueChange = {
                        customEpgUrl = it
                        validationError = null
                    },
                    label = { Text(stringResource(R.string.playlists_field_custom_epg_url)) },
                    singleLine = true,
                    shape = fieldShape,
                    colors = fieldColors,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .tvFocusStyle(shape = fieldShape, focusedScale = 1.015f)
                        .testTag("playlist_custom_epg_input"),
                )

                if (validationError != null) {
                    Text(
                        text = validationError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmedName = name.trim()
                    val trimmedEpg = customEpgUrl.trim()
                    if (trimmedName.isBlank()) {
                        validationError = "Please enter a playlist name."
                        return@Button
                    }
                    if (selectedType == PlaylistType.M3U) {
                        val trimmedUrl = m3uUrl.trim()
                        if (trimmedUrl.isBlank()) {
                            validationError = "Please enter an M3U or M3U8 URL."
                            return@Button
                        }
                        onAddM3u(trimmedName, trimmedUrl, trimmedEpg)
                    } else {
                        val trimmedServer = serverUrl.trim()
                        val trimmedUser = username.trim()
                        val trimmedPass = password.trim()
                        if (trimmedServer.isBlank() || trimmedUser.isBlank() || trimmedPass.isBlank()) {
                            validationError = "Server URL, username, and password are all required."
                            return@Button
                        }
                        onAddXtream(trimmedName, trimmedServer, trimmedUser, trimmedPass, trimmedEpg)
                    }
                },
                modifier = Modifier
                    .tvFocusStyle(RoundedCornerShape(50))
                    .testTag("playlist_dialog_add_button"),
            ) {
                Text(stringResource(R.string.action_add))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .tvFocusStyle(RoundedCornerShape(50))
                    .testTag("playlist_dialog_cancel_button"),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
