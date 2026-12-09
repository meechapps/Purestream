package com.example.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.settings.data.DEFAULT_SIDE_PANEL_OPACITY_PERCENT
import com.example.settings.data.MAX_SIDE_PANEL_OPACITY_PERCENT
import com.example.settings.data.MIN_SIDE_PANEL_OPACITY_PERCENT
import com.example.settings.data.STEP_SIDE_PANEL_OPACITY_PERCENT
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.pureStreamPanelTextShadow
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsScreen(
    viewModel: AppearanceSettingsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val tvModeState = LocalTvModeState.current
    val inputModeManager = LocalInputModeManager.current
    val sliderFocusRequester = remember { FocusRequester() }

    RegisterTvInitialFocus(
        key = "appearance_settings",
        focusRequester = sliderFocusRequester,
        label = "appearance_panel_opacity_slider",
        enabled = tvModeState.isTvMode,
    )

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    LaunchedEffect(tvModeState.isTvMode) {
        if (tvModeState.isTvMode) {
            inputModeManager.requestInputMode(InputMode.Keyboard)
            sliderFocusRequester.requestFocusSafely()
        }
    }

    val cardShape = RoundedCornerShape(18.dp)
    val cardBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    val opacityPercent = settings.sidePanelOpacityPercent
    val opacityAlpha = settings.sidePanelOpacity
    val sliderSteps = ((MAX_SIDE_PANEL_OPACITY_PERCENT - MIN_SIDE_PANEL_OPACITY_PERCENT) / STEP_SIDE_PANEL_OPACITY_PERCENT) - 1

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .testTag("appearance_settings_screen"),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(brush = PureStreamThemeTokens.colors.headerGradient),
            ) {
                TopAppBar(
                    title = { Text(stringResource(R.string.appearance_settings_title)) },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(shape = CircleShape)
                                .testTag("appearance_settings_back_button"),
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
                            text = stringResource(R.string.appearance_side_panel_transparency_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.appearance_side_panel_transparency_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(R.string.appearance_side_panel_opacity_value, opacityPercent),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("appearance_opacity_value"),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalIconButton(
                                    onClick = { viewModel.stepSidePanelOpacity(-STEP_SIDE_PANEL_OPACITY_PERCENT) },
                                    enabled = opacityPercent > MIN_SIDE_PANEL_OPACITY_PERCENT,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .tvFocusStyle(CircleShape, focusLabel = "appearance_opacity_minus")
                                        .testTag("appearance_opacity_minus_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Remove,
                                        contentDescription = "-5%",
                                    )
                                }
                                FilledTonalIconButton(
                                    onClick = { viewModel.stepSidePanelOpacity(STEP_SIDE_PANEL_OPACITY_PERCENT) },
                                    enabled = opacityPercent < MAX_SIDE_PANEL_OPACITY_PERCENT,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .tvFocusStyle(CircleShape, focusLabel = "appearance_opacity_plus")
                                        .testTag("appearance_opacity_plus_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Add,
                                        contentDescription = "+5%",
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(sliderFocusRequester)
                                .onPreviewKeyEvent { keyEvent ->
                                    if (keyEvent.type != KeyEventType.KeyDown) {
                                        return@onPreviewKeyEvent false
                                    }
                                    when (keyEvent.key) {
                                        Key.DirectionLeft -> {
                                            viewModel.stepSidePanelOpacity(-STEP_SIDE_PANEL_OPACITY_PERCENT)
                                            true
                                        }
                                        Key.DirectionRight -> {
                                            viewModel.stepSidePanelOpacity(STEP_SIDE_PANEL_OPACITY_PERCENT)
                                            true
                                        }
                                        else -> false
                                    }
                                }
                                .tvFocusStyle(
                                    RoundedCornerShape(12.dp),
                                    focusedScale = 1.0f,
                                    focusLabel = "appearance_panel_opacity_slider",
                                )
                                .focusable()
                                .padding(horizontal = 4.dp)
                                .testTag("appearance_opacity_slider"),
                        ) {
                            Slider(
                                value = opacityPercent.toFloat(),
                                onValueChange = { viewModel.setSidePanelOpacityPercent(it.roundToInt()) },
                                valueRange = MIN_SIDE_PANEL_OPACITY_PERCENT.toFloat()..MAX_SIDE_PANEL_OPACITY_PERCENT.toFloat(),
                                steps = sliderSteps,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary,
                                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "30%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "100%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        if (opacityPercent != DEFAULT_SIDE_PANEL_OPACITY_PERCENT) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = viewModel::resetDefaults,
                                modifier = Modifier
                                    .tvFocusStyle(RoundedCornerShape(50))
                                    .testTag("appearance_opacity_reset_button"),
                            ) {
                                Text(stringResource(R.string.appearance_reset_default))
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Text(
                            text = stringResource(R.string.appearance_preview_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        SidePanelTransparencyPreviewSwatch(
                            panelAlpha = opacityAlpha,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(152.dp)
                                .testTag("appearance_preview_swatch"),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SidePanelTransparencyPreviewSwatch(
    panelAlpha: Float,
    modifier: Modifier = Modifier,
) {
    val swatchShape = RoundedCornerShape(16.dp)
    val panelShape = RoundedCornerShape(14.dp)
    val textShadow = remember { pureStreamPanelTextShadow() }
    val stripeColorA = MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f)
    val stripeColorB = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val stripeColorC = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.30f)
    val backdropColor = MaterialTheme.colorScheme.background

    Box(
        modifier = modifier
            .clip(swatchShape)
            .background(backdropColor),
    ) {
        // High-contrast striped backdrop so panel translucency is immediately visible
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stripeWidth = 24.dp.toPx()
            val stripeColors = listOf(stripeColorA, stripeColorB, stripeColorC, Color(0xFF1D3557))
            var x = -size.height
            var index = 0
            while (x < size.width + size.height) {
                drawRect(
                    color = stripeColors[index % stripeColors.size],
                    topLeft = Offset(x, 0f),
                    size = Size(stripeWidth, size.height),
                )
                x += stripeWidth
                index++
            }
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = panelShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = panelAlpha),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                modifier = Modifier
                    .width(170.dp)
                    .fillMaxHeight(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.player_panel_groups_title),
                        style = MaterialTheme.typography.labelLarge.copy(shadow = textShadow),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primary,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LiveTv,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.guide_group_all_channels),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Sports HD",
                            style = MaterialTheme.typography.labelSmall.copy(shadow = textShadow),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.appearance_preview_video_area),
                    style = MaterialTheme.typography.labelMedium.copy(shadow = textShadow),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
