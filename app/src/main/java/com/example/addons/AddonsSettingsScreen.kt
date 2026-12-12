package com.example.addons

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.addons.data.RegisteredAddon
import com.example.ui.components.PureStreamTextField
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

internal const val TORRENTIO_PUBLIC_URL = "https://torrentio.strem.fun"

internal fun isTorrentioAddon(addon: RegisteredAddon): Boolean {
    val domain = addon.domain.trim().lowercase()
    val manifestId = addon.manifestId.trim().lowercase()
    return domain == "torrentio.strem.fun" ||
        domain.endsWith(".torrentio.strem.fun") ||
        manifestId == "com.stremio.torrentio.addon" ||
        manifestId.contains("torrentio")
}

internal fun tryOpenExternalBrowserUrl(context: Context, url: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val canResolve = runCatching {
        context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) != null
    }.getOrDefault(false)
    if (!canResolve) return false
    return runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}

internal fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
    return runCatching {
        val hints = mapOf(
            EncodeHintType.MARGIN to 2,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
        )
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = matrix.width
        val height = matrix.height
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            val rowOffset = y * width
            for (x in 0 until width) {
                pixels[rowOffset + x] = if (matrix[x, y]) {
                    android.graphics.Color.BLACK
                } else {
                    android.graphics.Color.WHITE
                }
            }
        }
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, width, 0, 0, width, height)
        }
    }.getOrNull()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddonsSettingsScreen(
    viewModel: AddonsSettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tvModeState = LocalTvModeState.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val addFabFocusRequester = remember { FocusRequester() }
    val urlInputFocusRequester = remember { FocusRequester() }
    val torrentioQrCloseFocusRequester = remember { FocusRequester() }
    var showTorrentioQrDialog by rememberSaveable { mutableStateOf(false) }

    RegisterTvInitialFocus(
        key = "addons_settings",
        focusRequester = addFabFocusRequester,
        label = "addons_add_fab",
        enabled = tvModeState.isTvMode && !uiState.isAddDialogOpen && !showTorrentioQrDialog,
    )

    LaunchedEffect(tvModeState.isTvMode, uiState.isAddDialogOpen, showTorrentioQrDialog) {
        if (tvModeState.isTvMode && !uiState.isAddDialogOpen && !showTorrentioQrDialog) {
            addFabFocusRequester.requestFocusSafely()
        }
    }

    LaunchedEffect(uiState.statusNotice) {
        val notice = uiState.statusNotice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(notice)
        viewModel.clearStatusNotice()
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("addons_settings_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.addons_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(CircleShape)
                            .testTag("addons_back_button"),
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
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = viewModel::openAddDialog,
                shape = RoundedCornerShape(18.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = {
                    Icon(
                        imageVector = Icons.Outlined.Add,
                        contentDescription = null,
                    )
                },
                text = {
                    Text(text = stringResource(R.string.addons_add_button))
                },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .focusRequester(addFabFocusRequester)
                    .tvFocusStyle(RoundedCornerShape(18.dp), focusLabel = "addons_add_fab")
                    .testTag("addons_add_fab"),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            if (uiState.addons.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 560.dp)
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(56.dp),
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.addons_empty_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.addons_empty_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(
                        items = uiState.addons,
                        key = { _, item -> item.id },
                    ) { index, addon ->
                        AddonCard(
                            addon = addon,
                            canMoveUp = index > 0,
                            canMoveDown = index < uiState.addons.lastIndex,
                            onToggleEnabled = { enabled -> viewModel.setAddonEnabled(addon.id, enabled) },
                            onMoveUp = { viewModel.moveAddon(addon.id, moveUp = true) },
                            onMoveDown = { viewModel.moveAddon(addon.id, moveUp = false) },
                            onDelete = { viewModel.requestDeleteAddon(addon) },
                            onOpenTorrentioSettings = {
                                val opened = tryOpenExternalBrowserUrl(context, TORRENTIO_PUBLIC_URL)
                                if (!opened) {
                                    showTorrentioQrDialog = true
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (uiState.isAddDialogOpen) {
        AlertDialog(
            onDismissRequest = { if (!uiState.isAdding) viewModel.dismissAddDialog() },
            title = { Text(text = stringResource(R.string.addons_add_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.addons_add_dialog_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    LaunchedEffect(tvModeState.isTvMode) {
                        if (tvModeState.isTvMode) {
                            urlInputFocusRequester.requestFocusSafely()
                        }
                    }
                    val fieldShape = RoundedCornerShape(14.dp)
                    PureStreamTextField(
                        value = uiState.urlInput,
                        onValueChange = viewModel::onUrlInputChanged,
                        singleLine = true,
                        enabled = !uiState.isAdding,
                        label = { Text(stringResource(R.string.addons_url_label)) },
                        placeholder = { Text(stringResource(R.string.addons_url_placeholder)) },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done,
                        ),
                        shape = fieldShape,
                        colors = pureStreamTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(urlInputFocusRequester)
                            .testTag("addons_url_input"),
                    )
                    if (uiState.isAdding) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = stringResource(R.string.addons_validating_manifest),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    val error = uiState.dialogError
                    if (error != null) {
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("addons_dialog_error"),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = viewModel::submitAddAddon,
                    enabled = !uiState.isAdding && uiState.urlInput.isNotBlank(),
                    modifier = Modifier
                        .tvFocusStyle(RoundedCornerShape(50))
                        .testTag("addons_submit_button"),
                ) {
                    Text(stringResource(R.string.action_add))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissAddDialog,
                    enabled = !uiState.isAdding,
                    modifier = Modifier.tvFocusStyle(RoundedCornerShape(50)),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val pendingDelete = uiState.addonPendingDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissDeleteDialog,
            title = { Text(stringResource(R.string.addons_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.addons_delete_message,
                        pendingDelete.name,
                        pendingDelete.domain,
                    ),
                )
            },
            confirmButton = {
                Button(
                    onClick = viewModel::confirmDeleteAddon,
                    modifier = Modifier
                        .tvFocusStyle(RoundedCornerShape(50))
                        .testTag("addons_confirm_delete_button"),
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = viewModel::dismissDeleteDialog,
                    modifier = Modifier.tvFocusStyle(RoundedCornerShape(50)),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showTorrentioQrDialog) {
        val qrBitmap = remember { generateQrBitmap(TORRENTIO_PUBLIC_URL) }
        LaunchedEffect(showTorrentioQrDialog, tvModeState.isTvMode) {
            if (tvModeState.isTvMode) {
                torrentioQrCloseFocusRequester.requestFocusSafely()
            }
        }
        AlertDialog(
            onDismissRequest = { showTorrentioQrDialog = false },
            title = { Text(text = stringResource(R.string.addons_torrentio_qr_title)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("torrentio_qr_dialog"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.addons_torrentio_qr_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = TORRENTIO_PUBLIC_URL,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("torrentio_qr_url_text"),
                    )
                    if (qrBitmap != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = Color.White,
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = stringResource(R.string.addons_torrentio_qr_content_description),
                                modifier = Modifier
                                    .padding(12.dp)
                                    .size(200.dp)
                                    .testTag("torrentio_qr_image"),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showTorrentioQrDialog = false },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .focusRequester(torrentioQrCloseFocusRequester)
                        .tvFocusStyle(RoundedCornerShape(50), focusLabel = "torrentio_qr_close")
                        .testTag("torrentio_qr_close_button"),
                ) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddonCard(
    addon: RegisteredAddon,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onOpenTorrentioSettings: () -> Unit,
) {
    val cardShape = RoundedCornerShape(18.dp)
    val resources = addon.manifest.supportedResourceNames
    val capabilityBadges = buildList {
        val catalogCount = addon.manifest.catalogs.size
        if (catalogCount > 0 || "catalog" in resources) {
            add(stringResource(R.string.addons_cap_catalogs, catalogCount))
        }
        if ("meta" in resources) add(stringResource(R.string.addons_cap_meta))
        if ("stream" in resources) add(stringResource(R.string.addons_cap_streams))
        if ("subtitles" in resources) add(stringResource(R.string.addons_cap_subtitles))
    }

    Surface(
        shape = cardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (addon.isEnabled) {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("addon_card_${addon.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = addon.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = "v${addon.version}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Public,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp),
                        )
                        // Privacy: strictly display domain only, never the full URL.
                        Text(
                            text = addon.domain,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("addon_domain_${addon.id}"),
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                    checked = addon.isEnabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                        uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        uncheckedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                    modifier = Modifier
                        .tvFocusStyle(RoundedCornerShape(16.dp))
                        .testTag("addon_enable_switch_${addon.id}"),
                )
            }

            if (addon.description.isNotBlank()) {
                Text(
                    text = addon.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (capabilityBadges.isNotEmpty() || addon.manifest.types.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (badge in capabilityBadges) {
                        CapabilityBadge(
                            label = badge,
                            highlighted = true,
                        )
                    }
                    for (type in addon.manifest.types) {
                        CapabilityBadge(
                            label = type,
                            highlighted = false,
                        )
                    }
                }
            }

            val isTorrentio = isTorrentioAddon(addon)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isTorrentio) {
                    OutlinedButton(
                        onClick = onOpenTorrentioSettings,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(
                                shape = RoundedCornerShape(50),
                                focusLabel = "addon_settings_${addon.id}",
                            )
                            .testTag("addon_settings_${addon.id}"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.addons_settings_button))
                    }
                    Spacer(modifier = Modifier.weight(1f))
                }
                IconButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(CircleShape)
                        .testTag("addon_move_up_${addon.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ArrowUpward,
                        contentDescription = stringResource(R.string.addons_move_up),
                    )
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(CircleShape)
                        .testTag("addon_move_down_${addon.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ArrowDownward,
                        contentDescription = stringResource(R.string.addons_move_down),
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .tvFocusStyle(CircleShape)
                        .testTag("addon_delete_${addon.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun CapabilityBadge(
    label: String,
    highlighted: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
            },
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}
