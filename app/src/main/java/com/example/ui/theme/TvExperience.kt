package com.example.ui.theme

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class TvModeState(
    val isSystemTv: Boolean = false,
    val isForcedTvMode: Boolean = false,
    val safeHorizontalMargin: Dp = 0.dp,
    val safeVerticalMargin: Dp = 0.dp,
) {
    val isTvMode: Boolean get() = isSystemTv || isForcedTvMode
}

val LocalTvModeState = staticCompositionLocalOf { TvModeState() }

/**
 * Detects whether the current Android runtime is a TV / Leanback device:
 * either UiModeManager reports UI_MODE_TYPE_TELEVISION or the device has no touchscreen.
 */
fun detectSystemTvMode(context: Context): Boolean {
    val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
    val isTelevisionMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
    val hasTouchscreen = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN)
    return isTelevisionMode || !hasTouchscreen
}

/**
 * Scales typography up gently in TV mode for comfortable 3-meter viewing
 * without clipping cards or overflowing standard layouts.
 */
fun tvScaledTypography(base: Typography, isTvMode: Boolean): Typography {
    if (!isTvMode) return base
    fun TextStyle.scaled(factor: Float): TextStyle = copy(
        fontSize = fontSize * factor,
        lineHeight = lineHeight * factor,
    )
    return base.copy(
        headlineLarge = base.headlineLarge.scaled(1.16f),
        headlineMedium = base.headlineMedium.scaled(1.18f),
        headlineSmall = base.headlineSmall.scaled(1.18f),
        titleLarge = base.titleLarge.scaled(1.20f),
        titleMedium = base.titleMedium.scaled(1.20f),
        titleSmall = base.titleSmall.scaled(1.18f),
        bodyLarge = base.bodyLarge.scaled(1.18f),
        bodyMedium = base.bodyMedium.scaled(1.16f),
        bodySmall = base.bodySmall.scaled(1.15f),
        labelLarge = base.labelLarge.scaled(1.15f),
        labelMedium = base.labelMedium.scaled(1.15f),
        labelSmall = base.labelSmall.scaled(1.12f),
    )
}
