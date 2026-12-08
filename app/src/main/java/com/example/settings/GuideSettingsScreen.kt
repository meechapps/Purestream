package com.example.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.settings.data.MAX_GUIDE_TIME_SHIFT_HOURS
import com.example.settings.data.MIN_GUIDE_TIME_SHIFT_HOURS
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuideSettingsScreen(
    viewModel: GuideSettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val tvModeState = LocalTvModeState.current
    val initialFocusRequester = remember { FocusRequester() }
    val shiftHours = uiState.settings.timeShiftHours
    val syncStatus = uiState.syncStatus

    RegisterTvInitialFocus(
        key = "guide_settings",
        focusRequester = initialFocusRequester,
        label = "guide_shift_minus_button",
        enabled = tvModeState.isTvMode,
    )

    LaunchedEffect(tvModeState.isTvMode) {
        if (tvModeState.isTvMode) {
            initialFocusRequester.requestFocusSafely()
        }
    }

    val cardShape = RoundedCornerShape(18.dp)
    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("guide_settings_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(brush = PureStreamThemeTokens.colors.headerGradient),
            ) {
                TopAppBar(
                    title = { Text(stringResource(R.string.guide_settings_title)) },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(shape = CircleShape)
                                .testTag("guide_settings_back_button"),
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
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = stringResource(R.string.guide_shift_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.guide_shift_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        val shiftLabel = when {
                            shiftHours > 0 -> stringResource(R.string.guide_shift_positive, shiftHours)
                            shiftHours < 0 -> stringResource(R.string.guide_shift_negative, shiftHours)
                            else -> stringResource(R.string.guide_shift_zero)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = shiftLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = if (shiftHours == 0) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.testTag("guide_shift_value"),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalIconButton(
                                    onClick = { viewModel.setTimeShiftHours(shiftHours - 1) },
                                    enabled = shiftHours > MIN_GUIDE_TIME_SHIFT_HOURS,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .focusRequester(initialFocusRequester)
                                        .tvFocusStyle(CircleShape, focusLabel = "guide_shift_minus_button")
                                        .testTag("guide_shift_minus_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Remove,
                                        contentDescription = "-1 hour",
                                    )
                                }
                                FilledTonalIconButton(
                                    onClick = { viewModel.setTimeShiftHours(shiftHours + 1) },
                                    enabled = shiftHours < MAX_GUIDE_TIME_SHIFT_HOURS,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .tvFocusStyle(CircleShape)
                                        .testTag("guide_shift_plus_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "+1 hour",
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Slider(
                            value = shiftHours.toFloat(),
                            onValueChange = { viewModel.setTimeShiftHours(it.roundToInt()) },
                            valueRange = MIN_GUIDE_TIME_SHIFT_HOURS.toFloat()..MAX_GUIDE_TIME_SHIFT_HOURS.toFloat(),
                            steps = (MAX_GUIDE_TIME_SHIFT_HOURS - MIN_GUIDE_TIME_SHIFT_HOURS) - 1,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .tvFocusStyle(RoundedCornerShape(12.dp), focusLabel = "guide_shift_slider")
                                .testTag("guide_shift_slider"),
                        )

                        if (shiftHours != 0) {
                            Spacer(modifier = Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = { viewModel.setTimeShiftHours(0) },
                                modifier = Modifier
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("guide_shift_reset_button"),
                            ) {
                                Text(stringResource(R.string.guide_shift_reset))
                            }
                        }
                    }
                }

                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = stringResource(R.string.guide_row_size_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.guide_row_size_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            com.example.settings.data.GuideRowSize.entries.forEach { rowSize ->
                                val isSelected = uiState.settings.rowSize == rowSize
                                Surface(
                                    onClick = { viewModel.setRowSize(rowSize) },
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
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .tvFocusStyle(RoundedCornerShape(12.dp), focusLabel = "guide_row_size_${rowSize.name.lowercase()}")
                                        .testTag("guide_row_size_${rowSize.name.lowercase()}"),
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = when (rowSize) {
                                                com.example.settings.data.GuideRowSize.COMPACT -> stringResource(R.string.guide_row_size_compact)
                                                com.example.settings.data.GuideRowSize.MEDIUM -> stringResource(R.string.guide_row_size_medium)
                                                com.example.settings.data.GuideRowSize.COMFORTABLE -> stringResource(R.string.guide_row_size_comfortable)
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.surface,
                    border = cardBorder,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = stringResource(R.string.guide_sync_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.guide_sync_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = stringResource(
                                R.string.guide_sync_counts,
                                uiState.totalGuideChannels,
                                uiState.totalProgrammes,
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                        )

                        val updatedLabel = remember(syncStatus.lastSyncedAt) {
                            if (syncStatus.lastSyncedAt > 0L) {
                                DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                    .format(Date(syncStatus.lastSyncedAt))
                            } else {
                                null
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (updatedLabel != null) {
                                stringResource(R.string.guide_last_updated, updatedLabel)
                            } else {
                                stringResource(R.string.guide_never_updated)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        if (syncStatus.isSyncing) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LinearProgressIndicator(
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("guide_settings_progress"),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.guide_refreshing_label),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }

                        val syncError = syncStatus.lastErrorMessage
                        if (syncError != null) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ErrorOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = syncError,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = viewModel::clearError) {
                                        Text(
                                            text = stringResource(R.string.action_dismiss),
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = viewModel::refreshGuide,
                            enabled = !syncStatus.isSyncing,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(RoundedCornerShape(50))
                                .testTag("guide_settings_refresh_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.guide_refresh_button))
                        }
                    }
                }
            }
        }
    }
}
