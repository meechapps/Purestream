package com.example.ui.theme

import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowHeightSizeClass
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/**
 * Adaptive layout state derived from official Material 3 [WindowSizeClass]
 * and the current container's available width/height (never hardware device type).
 */
@Immutable
data class AdaptiveLayoutInfo(
    val widthSizeClass: WindowWidthSizeClass = WindowWidthSizeClass.Compact,
    val heightSizeClass: WindowHeightSizeClass = WindowHeightSizeClass.Medium,
    val availableWidth: Dp = 400.dp,
    val availableHeight: Dp = 800.dp,
) {
    val isCompactWidth: Boolean get() = widthSizeClass == WindowWidthSizeClass.Compact
    val isMediumWidth: Boolean get() = widthSizeClass == WindowWidthSizeClass.Medium
    val isExpandedWidth: Boolean get() = widthSizeClass == WindowWidthSizeClass.Expanded
    val isWideScreen: Boolean get() = widthSizeClass != WindowWidthSizeClass.Compact
    val isCompactHeight: Boolean get() = heightSizeClass == WindowHeightSizeClass.Compact
}

val LocalAdaptiveLayoutInfo = staticCompositionLocalOf { AdaptiveLayoutInfo() }

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun rememberAdaptiveLayoutInfo(
    availableWidth: Dp,
    availableHeight: Dp,
): AdaptiveLayoutInfo {
    val safeWidth = availableWidth.coerceAtLeast(1.dp)
    val safeHeight = availableHeight.coerceAtLeast(1.dp)
    val sizeClass = WindowSizeClass.calculateFromSize(
        DpSize(width = safeWidth, height = safeHeight),
    )
    return AdaptiveLayoutInfo(
        widthSizeClass = sizeClass.widthSizeClass,
        heightSizeClass = sizeClass.heightSizeClass,
        availableWidth = availableWidth,
        availableHeight = availableHeight,
    )
}
