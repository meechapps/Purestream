package com.example.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.streaming.StreamingServerBackendMode
import com.example.streaming.StreamingServerStatus
import com.example.ui.components.PureStreamTextField
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StreamingServerSettingsScreen(
    viewModel: StreamingServerSettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tvModeState = LocalTvModeState.current
    val snackbarHostState = remember { SnackbarHostState() }
    val switchFocusRequester = remember { FocusRequester() }
    var showErrorDetails by rememberSaveable { mutableStateOf(false) }

    RegisterTvInitialFocus(
        key = "streaming_server_settings",
        focusRequester = switchFocusRequester,
        label = "streaming_server_enabled_item",
        enabled = tvModeState.isTvMode,
    )

    LaunchedEffect(tvModeState.isTvMode) {
        if (tvModeState.isTvMode) {
            switchFocusRequester.requestFocusSafely()
        }
    }

    LaunchedEffect(uiState.statusNotice) {
        val notice = uiState.statusNotice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(notice)
        viewModel.clearStatusNotice()
    }

    LaunchedEffect(uiState.connectionState.error) {
        if (uiState.connectionState.error == null) {
            showErrorDetails = false
        }
    }

    val cardShape = RoundedCornerShape(18.dp)
    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    val connection = uiState.connectionState

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("streaming_server_settings_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(brush = PureStreamThemeTokens.colors.headerGradient),
            ) {
                TopAppBar(
                    title = { Text(stringResource(R.string.streaming_server_title)) },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(CircleShape)
                                .testTag("streaming_server_back_button"),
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
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 680.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Enable / Disable switch
                Surface(
                    onClick = { viewModel.setEnabled(!connection.isEnabled) },
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .focusRequester(switchFocusRequester)
                        .tvFocusStyle(cardShape, focusLabel = "streaming_server_enabled_item")
                        .testTag("streaming_server_enabled_item"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Dns,
                            contentDescription = null,
                            tint = if (connection.isEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.tertiary
                            },
                            modifier = Modifier.size(26.dp),
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.streaming_server_enable_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = stringResource(R.string.streaming_server_enable_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = connection.isEnabled,
                            onCheckedChange = viewModel::setEnabled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary,
                                uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                            ),
                            modifier = Modifier
                                .focusProperties { canFocus = false }
                                .testTag("streaming_server_enabled_switch"),
                        )
                    }
                }

                // Engine Mode selector (Built-in TorrServer, External TorrServer, External Stremio Server)
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.streaming_server_mode_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        EngineModeOptionRow(
                            title = stringResource(R.string.streaming_server_mode_builtin),
                            subtitle = stringResource(R.string.streaming_server_mode_builtin_subtitle),
                            selected = connection.backendMode == StreamingServerBackendMode.BUILTIN_TORRSERVER,
                            onClick = { viewModel.selectBackendMode(StreamingServerBackendMode.BUILTIN_TORRSERVER) },
                            testTag = "streaming_server_mode_builtin",
                        )
                        EngineModeOptionRow(
                            title = stringResource(R.string.streaming_server_mode_external_torrserver),
                            subtitle = stringResource(R.string.streaming_server_mode_external_torrserver_subtitle),
                            selected = connection.backendMode == StreamingServerBackendMode.EXTERNAL_TORRSERVER,
                            onClick = { viewModel.selectBackendMode(StreamingServerBackendMode.EXTERNAL_TORRSERVER) },
                            testTag = "streaming_server_mode_external_torrserver",
                        )
                        EngineModeOptionRow(
                            title = stringResource(R.string.streaming_server_mode_external_stremio),
                            subtitle = stringResource(R.string.streaming_server_mode_external_stremio_subtitle),
                            selected = connection.backendMode == StreamingServerBackendMode.EXTERNAL_STREMIO,
                            onClick = { viewModel.selectBackendMode(StreamingServerBackendMode.EXTERNAL_STREMIO) },
                            testTag = "streaming_server_mode_external_stremio",
                        )
                    }
                }

                if (connection.backendMode == StreamingServerBackendMode.BUILTIN_TORRSERVER) {
                    // Built-in RAM cache + Start & test card
                    Surface(
                        shape = cardShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = cardBorder,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.streaming_server_cache_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.streaming_server_cache_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(
                                    64 to R.string.streaming_server_cache_64,
                                    128 to R.string.streaming_server_cache_128,
                                    256 to R.string.streaming_server_cache_256,
                                ).forEach { (mb, labelRes) ->
                                    FilterChip(
                                        selected = connection.builtinCacheSizeMb == mb,
                                        onClick = { viewModel.selectBuiltinCacheSizeMb(mb) },
                                        label = { Text(stringResource(labelRes)) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                        ),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .tvFocusStyle(RoundedCornerShape(12.dp))
                                            .testTag("streaming_server_cache_$mb"),
                                    )
                                }
                            }

                            Button(
                                onClick = viewModel::saveAndTestConnection,
                                enabled = !uiState.isTesting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("streaming_server_test_button"),
                            ) {
                                if (uiState.isTesting) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.streaming_server_builtin_starting))
                                } else {
                                    Text(stringResource(R.string.streaming_server_builtin_start_test))
                                }
                            }
                        }
                    }
                } else {
                    // External server address & Test connection
                    val placeholderRes = if (connection.backendMode == StreamingServerBackendMode.EXTERNAL_TORRSERVER) {
                        R.string.streaming_server_address_placeholder_torrserver
                    } else {
                        R.string.streaming_server_address_placeholder
                    }

                    Surface(
                        shape = cardShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = cardBorder,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.streaming_server_address_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.streaming_server_address_subtitle),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            PureStreamTextField(
                                value = uiState.addressInput,
                                onValueChange = viewModel::onAddressChanged,
                                singleLine = true,
                                label = { Text(stringResource(R.string.streaming_server_address_label)) },
                                placeholder = { Text(stringResource(placeholderRes)) },
                                isError = uiState.localValidationError != null,
                                supportingText = uiState.localValidationError?.let { err ->
                                    {
                                        Text(
                                            text = err,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Done,
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { viewModel.saveAndTestConnection() },
                                ),
                                shape = RoundedCornerShape(14.dp),
                                colors = pureStreamTextFieldColors(),
                                focusLabel = "streaming_server_address_input",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("streaming_server_address_input"),
                            )

                            Button(
                                onClick = viewModel::saveAndTestConnection,
                                enabled = !uiState.isTesting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("streaming_server_test_button"),
                            ) {
                                if (uiState.isTesting) {
                                    CircularProgressIndicator(
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(stringResource(R.string.streaming_server_testing))
                                } else {
                                    Text(stringResource(R.string.streaming_server_test_button))
                                }
                            }
                        }
                    }
                }

                // Connection status card (host only — never displays full external server URL)
                val hostLabel = connection.hostOnly.ifBlank { stringResource(R.string.streaming_server_host_fallback) }
                when (connection.status) {
                    StreamingServerStatus.CONNECTED -> {
                        Surface(
                            shape = cardShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("streaming_server_status_card"),
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp),
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = stringResource(R.string.streaming_server_connected_host, hostLabel),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    val info = connection.serverInfo
                                    if (info != null) {
                                        val detailsParts = buildList {
                                            if (info.serverVersion.isNotBlank()) {
                                                add(stringResource(R.string.streaming_server_version_label, info.serverVersion))
                                            }
                                            if (!connection.isBuiltIn) {
                                                add(
                                                    stringResource(
                                                        R.string.streaming_server_interfaces_count,
                                                        info.networkInterfaces.size,
                                                    ),
                                                )
                                            }
                                            if (info.hardwareAccelerations.isNotEmpty()) {
                                                add(
                                                    stringResource(
                                                        R.string.streaming_server_hwaccel_count,
                                                        info.hardwareAccelerations.joinToString(", "),
                                                    ),
                                                )
                                            }
                                        }
                                        if (detailsParts.isNotEmpty()) {
                                            Text(
                                                text = detailsParts.joinToString(" • "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    StreamingServerStatus.CHECKING -> {
                        Surface(
                            shape = cardShape,
                            color = MaterialTheme.colorScheme.surface,
                            border = cardBorder,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("streaming_server_status_card"),
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.primary,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = stringResource(R.string.streaming_server_checking_host, hostLabel),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }

                    StreamingServerStatus.ERROR -> {
                        val failure = connection.error
                        Surface(
                            shape = cardShape,
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("streaming_server_status_card"),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(24.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (connection.hostOnly.isNotBlank()) {
                                                stringResource(R.string.streaming_server_error_host, connection.hostOnly)
                                            } else {
                                                stringResource(R.string.streaming_server_error_generic)
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                        Spacer(modifier = Modifier.height(3.dp))
                                        Text(
                                            text = failure?.message ?: stringResource(R.string.streaming_server_error_generic),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }

                                val rawDetails = failure?.rawDetails
                                if (!rawDetails.isNullOrBlank()) {
                                    TextButton(
                                        onClick = { showErrorDetails = !showErrorDetails },
                                        modifier = Modifier
                                            .tvFocusStyle(RoundedCornerShape(8.dp))
                                            .testTag("streaming_server_show_details_toggle"),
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
                                                .testTag("streaming_server_error_details"),
                                        ) {
                                            Text(
                                                text = rawDetails,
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
                        }
                    }

                    StreamingServerStatus.DISABLED,
                    StreamingServerStatus.NOT_CONFIGURED -> Unit
                }

                // Informational note
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.streaming_server_footer_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }

                Spacer(modifier = Modifier.height(64.dp))
            }
        }
    }
}

@Composable
private fun EngineModeOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val rowShape = RoundedCornerShape(14.dp)
    Surface(
        onClick = onClick,
        shape = rowShape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.2f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusStyle(rowShape, focusLabel = testTag)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                modifier = Modifier.focusProperties { canFocus = false },
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
