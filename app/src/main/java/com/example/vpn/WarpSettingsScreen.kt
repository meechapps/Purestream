package com.example.vpn

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.addons.generateQrBitmap
import com.example.ui.components.PureStreamTextField
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WarpSettingsScreen(
    viewModel: WarpSettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val vpnState = uiState.vpnState
    val tvModeState = LocalTvModeState.current
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val connectFocusRequester = remember { FocusRequester() }
    var initialFocusApplied by rememberSaveable { mutableStateOf(false) }

    var showLicenseDialog by rememberSaveable { mutableStateOf(false) }
    var licenseInput by rememberSaveable { mutableStateOf("") }
    var showImportDialog by rememberSaveable { mutableStateOf(false) }
    var importConfInput by rememberSaveable { mutableStateOf("") }
    var showExportDialog by rememberSaveable { mutableStateOf(false) }
    var revealPrivateKey by rememberSaveable { mutableStateOf(false) }

    val deniedMessage = stringResource(R.string.warp_permission_denied)
    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.onVpnPermissionResult(
            granted = result.resultCode == Activity.RESULT_OK,
            deniedMessage = deniedMessage,
        )
    }

    LaunchedEffect(uiState.pendingVpnPermissionIntent) {
        val intent = uiState.pendingVpnPermissionIntent ?: return@LaunchedEffect
        vpnPermissionLauncher.launch(intent)
    }

    RegisterTvInitialFocus(
        key = "warp_settings",
        focusRequester = connectFocusRequester,
        label = "warp_connect_button",
        enabled = tvModeState.isTvMode,
    )

    LaunchedEffect(tvModeState.isTvMode) {
        if (tvModeState.isTvMode && !initialFocusApplied) {
            if (connectFocusRequester.requestFocusSafely()) {
                initialFocusApplied = true
            }
        }
    }

    LaunchedEffect(uiState.statusNotice) {
        val notice = uiState.statusNotice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(notice)
        viewModel.clearNotice()
    }

    val cardShape = RoundedCornerShape(18.dp)
    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

    val registeredNotice = stringResource(R.string.warp_registered_notice)
    val importedNotice = stringResource(R.string.warp_imported_notice)
    val licenseAppliedNotice = stringResource(R.string.warp_license_applied_notice)
    val resetNotice = stringResource(R.string.warp_profile_reset_notice)
    val copiedNotice = stringResource(R.string.warp_copied_notice)

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("warp_settings_screen"),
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
                    title = { Text(stringResource(R.string.warp_settings_title)) },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(CircleShape)
                                .testTag("warp_back_button"),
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
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Status & Connect Card
                val statusBorderColor = when (vpnState.status) {
                    WarpTunnelStatus.CONNECTED -> MaterialTheme.colorScheme.primary
                    WarpTunnelStatus.ERROR -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                }
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (vpnState.isConnected) 1.5.dp else 1.dp,
                        color = statusBorderColor,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("warp_status_card"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(brush = PureStreamThemeTokens.colors.cardAccentGradient)
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (vpnState.isConnected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                            ) {
                                Box(
                                    modifier = Modifier.size(46.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (vpnState.isBusy) {
                                        CircularProgressIndicator(
                                            color = MaterialTheme.colorScheme.primary,
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = when (vpnState.status) {
                                                WarpTunnelStatus.CONNECTED -> Icons.Outlined.CheckCircle
                                                WarpTunnelStatus.ERROR -> Icons.Outlined.ErrorOutline
                                                else -> Icons.Outlined.Shield
                                            },
                                            contentDescription = null,
                                            tint = when (vpnState.status) {
                                                WarpTunnelStatus.CONNECTED -> MaterialTheme.colorScheme.primary
                                                WarpTunnelStatus.ERROR -> MaterialTheme.colorScheme.error
                                                else -> MaterialTheme.colorScheme.tertiary
                                            },
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (vpnState.status) {
                                        WarpTunnelStatus.CONNECTED -> stringResource(R.string.warp_status_connected)
                                        WarpTunnelStatus.CONNECTING -> stringResource(R.string.warp_status_connecting)
                                        WarpTunnelStatus.REGISTERING -> stringResource(R.string.warp_status_registering)
                                        WarpTunnelStatus.ERROR -> stringResource(R.string.warp_status_error)
                                        WarpTunnelStatus.DISCONNECTED -> stringResource(R.string.warp_status_disconnected)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (vpnState.isConnected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                                Spacer(modifier = Modifier.height(3.dp))
                                val profile = vpnState.profile
                                val subtitle = when {
                                    !vpnState.errorMessage.isNullOrBlank() -> vpnState.errorMessage.orEmpty()
                                    profile != null -> {
                                        val accountLabel = when {
                                            profile.isImportedConfig -> stringResource(R.string.warp_profile_account_custom)
                                            profile.warpPlus -> stringResource(R.string.warp_profile_account_plus)
                                            else -> stringResource(R.string.warp_profile_account_free)
                                        }
                                        val scopeLabel = if (vpnState.routingMode == WarpRoutingMode.APP_ONLY) {
                                            stringResource(R.string.warp_scope_app_only)
                                        } else {
                                            stringResource(R.string.warp_scope_entire_device)
                                        }
                                        stringResource(R.string.warp_status_subtitle_ready, accountLabel, scopeLabel)
                                    }
                                    else -> stringResource(R.string.warp_status_subtitle_unregistered)
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (!vpnState.errorMessage.isNullOrBlank()) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }

                        if (vpnState.isConnected) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.warp_traffic_down,
                                            formatTrafficBytes(vpnState.rxBytes),
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.warp_traffic_up,
                                            formatTrafficBytes(vpnState.txBytes),
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = viewModel::toggleConnection,
                            enabled = !vpnState.isBusy,
                            colors = if (vpnState.isConnected) {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                )
                            } else {
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .focusRequester(connectFocusRequester)
                                .tvFocusStyle(RoundedCornerShape(50), focusLabel = "warp_connect_button")
                                .testTag("warp_connect_button"),
                        ) {
                            Icon(
                                imageVector = if (vpnState.isConnected) {
                                    Icons.Outlined.PowerSettingsNew
                                } else {
                                    Icons.Outlined.PlayArrow
                                },
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (vpnState.isConnected) {
                                        R.string.warp_disconnect_button
                                    } else {
                                        R.string.warp_connect_button
                                    },
                                ),
                            )
                        }
                    }
                }

                // Routing & Split Tunneling Card
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.warp_routing_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val appOnlySelected = vpnState.routingMode == WarpRoutingMode.APP_ONLY
                            FilterChip(
                                selected = appOnlySelected,
                                onClick = { viewModel.setRoutingMode(WarpRoutingMode.APP_ONLY) },
                                label = { Text(stringResource(R.string.warp_scope_app_only)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(RoundedCornerShape(12.dp))
                                    .testTag("warp_scope_app_only"),
                            )
                            FilterChip(
                                selected = !appOnlySelected,
                                onClick = { viewModel.setRoutingMode(WarpRoutingMode.ENTIRE_DEVICE) },
                                label = { Text(stringResource(R.string.warp_scope_entire_device)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(RoundedCornerShape(12.dp))
                                    .testTag("warp_scope_entire_device"),
                            )
                        }

                        Text(
                            text = stringResource(
                                if (vpnState.routingMode == WarpRoutingMode.APP_ONLY) {
                                    R.string.warp_scope_app_only_desc
                                } else {
                                    R.string.warp_scope_entire_device_desc
                                },
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        WarpSwitchRow(
                            icon = Icons.Outlined.Lan,
                            title = stringResource(R.string.warp_bypass_lan_title),
                            subtitle = stringResource(R.string.warp_bypass_lan_summary),
                            checked = vpnState.bypassLan,
                            onToggle = viewModel::setBypassLan,
                            testTag = "warp_bypass_lan_item",
                        )

                        WarpSwitchRow(
                            icon = Icons.Outlined.PowerSettingsNew,
                            title = stringResource(R.string.warp_auto_connect_title),
                            subtitle = stringResource(R.string.warp_auto_connect_summary),
                            checked = vpnState.autoConnectOnLaunch,
                            onToggle = viewModel::setAutoConnectOnLaunch,
                            testTag = "warp_auto_connect_item",
                        )
                    }
                }

                // Tunnel Verification Card
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Public,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.tertiary,
                            )
                            Text(
                                text = stringResource(R.string.warp_verify_section_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        Text(
                            text = stringResource(R.string.warp_verify_caveat),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        val trace = vpnState.traceResult
                        if (trace != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (trace.isWarpActive) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics(mergeDescendants = true) {}
                                    .testTag("warp_trace_result"),
                            ) {
                                Text(
                                    text = if (trace.isWarpActive) {
                                        stringResource(
                                            R.string.warp_trace_active,
                                            trace.warpModeLabel,
                                            trace.colo.ifBlank { "—" },
                                            trace.clientIp.ifBlank { "—" },
                                        )
                                    } else {
                                        stringResource(
                                            R.string.warp_trace_inactive,
                                            trace.warpModeLabel,
                                            trace.colo.ifBlank { "—" },
                                            trace.clientIp.ifBlank { "—" },
                                        )
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (trace.isWarpActive) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = viewModel::verifyConnection,
                            enabled = !vpnState.isCheckingTrace,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(RoundedCornerShape(50))
                                .testTag("warp_verify_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(
                                    if (vpnState.isCheckingTrace) {
                                        R.string.warp_verify_checking
                                    } else {
                                        R.string.warp_verify_button
                                    },
                                ),
                            )
                        }
                    }
                }

                // WireGuard Profile & Keys Card
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.warp_profile_section_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )

                        val profile = vpnState.profile
                        if (profile != null) {
                            Text(
                                text = stringResource(
                                    R.string.warp_profile_details_line,
                                    profile.endpointHost,
                                    profile.addressV4.ifBlank { profile.addressV6 },
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (profile.maskedDeviceId.isNotBlank()) {
                                Text(
                                    text = stringResource(
                                        R.string.warp_profile_device_line,
                                        profile.maskedDeviceId,
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.registerNewProfile(registeredNotice) },
                                enabled = !uiState.isPerformingAction,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("warp_register_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.warp_register_new_button))
                            }

                            if (profile != null && !profile.isImportedConfig) {
                                OutlinedButton(
                                    onClick = { showLicenseDialog = true },
                                    enabled = !uiState.isPerformingAction,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .tvFocusStyle(RoundedCornerShape(50))
                                        .testTag("warp_license_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.VpnKey,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.warp_license_button))
                                }
                            }

                            OutlinedButton(
                                onClick = { showImportDialog = true },
                                enabled = !uiState.isPerformingAction,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("warp_import_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.UploadFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.warp_import_button))
                            }

                            if (profile != null) {
                                OutlinedButton(
                                    onClick = {
                                        revealPrivateKey = false
                                        showExportDialog = true
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .tvFocusStyle(RoundedCornerShape(50))
                                        .testTag("warp_export_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.QrCode2,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.warp_export_button))
                                }

                                OutlinedButton(
                                    onClick = { viewModel.resetProfile(resetNotice) },
                                    enabled = !uiState.isPerformingAction,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .tvFocusStyle(RoundedCornerShape(50))
                                        .testTag("warp_reset_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.warp_reset_button))
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(48.dp))
            }
        }
    }

    if (showLicenseDialog) {
        AlertDialog(
            onDismissRequest = { showLicenseDialog = false },
            title = { Text(stringResource(R.string.warp_license_dialog_title)) },
            text = {
                PureStreamTextField(
                    value = licenseInput,
                    onValueChange = { licenseInput = it },
                    placeholder = { Text(stringResource(R.string.warp_license_dialog_hint)) },
                    singleLine = true,
                    colors = pureStreamTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("warp_license_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.applyWarpPlusLicense(licenseInput, licenseAppliedNotice)
                        licenseInput = ""
                        showLicenseDialog = false
                    },
                    enabled = licenseInput.isNotBlank(),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(50)),
                ) {
                    Text(stringResource(R.string.warp_license_apply_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showLicenseDialog = false },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(50)),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text(stringResource(R.string.warp_import_dialog_title)) },
            text = {
                PureStreamTextField(
                    value = importConfInput,
                    onValueChange = { importConfInput = it },
                    placeholder = { Text(stringResource(R.string.warp_import_dialog_hint)) },
                    minLines = 5,
                    maxLines = 10,
                    colors = pureStreamTextFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("warp_import_input"),
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.importCustomConfig(importConfInput, importedNotice)
                        importConfInput = ""
                        showImportDialog = false
                    },
                    enabled = importConfInput.isNotBlank(),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(50))
                        .testTag("warp_import_confirm_button"),
                ) {
                    Text(stringResource(R.string.warp_import_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showImportDialog = false },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(RoundedCornerShape(50)),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showExportDialog) {
        val profile = vpnState.profile
        if (profile != null) {
            val fullConf = remember(profile, vpnState.routingMode, vpnState.bypassLan) {
                WarpConfigBuilder.buildConfigText(
                    profile = profile,
                    routingMode = vpnState.routingMode,
                    bypassLan = vpnState.bypassLan,
                    appPackageName = context.packageName,
                    maskPrivateKey = false,
                    includeAppRouting = false,
                )
            }
            val displayConf = remember(fullConf, revealPrivateKey) {
                WarpConfigBuilder.buildConfigText(
                    profile = profile,
                    routingMode = vpnState.routingMode,
                    bypassLan = vpnState.bypassLan,
                    appPackageName = context.packageName,
                    maskPrivateKey = !revealPrivateKey,
                    includeAppRouting = false,
                )
            }
            val qrBitmap = remember(fullConf) { generateQrBitmap(fullConf, 420) }

            AlertDialog(
                onDismissRequest = { showExportDialog = false },
                title = { Text(stringResource(R.string.warp_export_dialog_title)) },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (qrBitmap != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.White,
                            ) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = stringResource(R.string.warp_export_qr_desc),
                                    modifier = Modifier
                                        .size(180.dp)
                                        .padding(8.dp),
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = displayConf,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 8,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                        TextButton(
                            onClick = { revealPrivateKey = !revealPrivateKey },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(RoundedCornerShape(50)),
                        ) {
                            Icon(
                                imageVector = if (revealPrivateKey) {
                                    Icons.Outlined.VisibilityOff
                                } else {
                                    Icons.Outlined.Visibility
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(
                                    if (revealPrivateKey) {
                                        R.string.warp_export_hide_key
                                    } else {
                                        R.string.warp_export_reveal_key
                                    },
                                ),
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(fullConf))
                            viewModel.postNotice(copiedNotice)
                            showExportDialog = false
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(RoundedCornerShape(50)),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.warp_export_copy_action))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showExportDialog = false },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(RoundedCornerShape(50)),
                    ) {
                        Text(stringResource(R.string.action_close))
                    }
                },
            )
        }
    }
}

@Composable
private fun WarpSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    testTag: String,
) {
    Surface(
        onClick = { onToggle(!checked) },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .tvFocusStyle(RoundedCornerShape(14.dp), focusLabel = testTag)
            .testTag(testTag),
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
                tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(24.dp),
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
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
                checked = checked,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                    uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                ),
                modifier = Modifier.focusProperties { canFocus = false },
            )
        }
    }
}

internal fun formatTrafficBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(java.util.Locale.US, "%.1f MB", mb)
    val gb = mb / 1024.0
    return String.format(java.util.Locale.US, "%.2f GB", gb)
}
