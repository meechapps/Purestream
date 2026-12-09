package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.unit.dp

private val PureStreamDarkColorScheme = darkColorScheme(
    primary = ChartreusePrimary,
    onPrimary = PureBlack,
    primaryContainer = ChartreusePrimary,
    onPrimaryContainer = PureBlack,
    secondary = RoyalPurple,
    onSecondary = TextPrimary,
    secondaryContainer = PurpleContainerDark,
    onSecondaryContainer = LightPurple,
    tertiary = LightPurple,
    onTertiary = PureBlack,
    tertiaryContainer = PurpleContainerDark,
    onTertiaryContainer = TextPrimary,
    background = ObsidianBackground,
    onBackground = TextPrimary,
    surface = PlumSurface,
    onSurface = TextPrimary,
    surfaceVariant = PlumSurfaceElevated,
    onSurfaceVariant = TextMuted,
    surfaceContainerLowest = ObsidianBackground,
    surfaceContainerLow = PlumSurface,
    surfaceContainer = PlumSurface,
    surfaceContainerHigh = PlumSurfaceElevated,
    surfaceContainerHighest = PlumSurfaceHighest,
    outline = PlumOutline,
    outlineVariant = PlumSurfaceHighest,
    error = CoralError,
    onError = PureBlack,
    errorContainer = CoralErrorContainer,
    onErrorContainer = OnCoralErrorContainer,
    scrim = PureBlack,
)

val PureStreamShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Immutable
data class PureStreamExtendedColors(
    val lightPurple: Color = LightPurple,
    val royalPurple: Color = RoyalPurple,
    val headerBorder: Color = PlumOutline,
    val playerBackdrop: Color = PureBlack,
    val playerChipBackground: Color = PlayerChipSurface,
    val guideAiringSurface: Color = GuideSurfaceAiring,
    val guidePreviewBackdrop: Color = GuidePreviewBackdrop,
    val headerGradient: Brush = Brush.verticalGradient(
        colors = listOf(PurpleHeaderStart, PurpleHeaderMid, ObsidianBackground),
    ),
    val paneHeaderGradient: Brush = Brush.horizontalGradient(
        colors = listOf(PurpleHeaderStart.copy(alpha = 0.72f), PlumSurface),
    ),
    val bottomBarGradient: Brush = Brush.verticalGradient(
        colors = listOf(PlumSurface, ObsidianBackground),
    ),
    val playerTopOverlayGradient: Brush = Brush.verticalGradient(
        colors = listOf(PlayerOverlayTop, PlumSurface.copy(alpha = 0.55f), Color.Transparent),
    ),
    val playerBottomOverlayGradient: Brush = Brush.verticalGradient(
        colors = listOf(Color.Transparent, PlumSurface.copy(alpha = 0.55f), PlayerOverlayBottom),
    ),
    val cardAccentGradient: Brush = Brush.linearGradient(
        colors = listOf(RoyalPurple.copy(alpha = 0.24f), ChartreusePrimary.copy(alpha = 0.14f)),
    ),
)

val LocalPureStreamColors = staticCompositionLocalOf { PureStreamExtendedColors() }
val LocalSidePanelAlpha = staticCompositionLocalOf { 0.85f }

fun pureStreamPanelTextShadow(): Shadow = Shadow(
    color = Color.Black.copy(alpha = 0.78f),
    offset = Offset(0f, 1.5f),
    blurRadius = 4f,
)

object PureStreamThemeTokens {
    val colors: PureStreamExtendedColors
        @Composable
        get() = LocalPureStreamColors.current
}

@Composable
fun PureStreamTheme(
    isTvMode: Boolean = false,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalPureStreamColors provides PureStreamExtendedColors(),
    ) {
        MaterialTheme(
            colorScheme = PureStreamDarkColorScheme,
            typography = tvScaledTypography(PureStreamTypography, isTvMode),
            shapes = PureStreamShapes,
            content = content,
        )
    }
}
