package com.example.ui.theme

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

/**
 * Stores the last-focused item key per screen so D-pad focus is restored
 * when returning from detail or player screens.
 */
@Stable
class TvFocusMemory {
    private val lastFocusedKeys = mutableStateMapOf<String, String>()

    fun recordFocus(screenKey: String, itemKey: String) {
        lastFocusedKeys[screenKey] = itemKey
    }

    fun getLastFocused(screenKey: String): String? = lastFocusedKeys[screenKey]
}

val LocalTvFocusMemory = staticCompositionLocalOf { TvFocusMemory() }

/**
 * TV-friendly focus indicator: draws a high-visibility 3dp chartreuse outline and
 * applies a subtle spring scale-up whenever the target component holds input/D-pad focus.
 */
fun Modifier.tvFocusStyle(
    shape: Shape = RoundedCornerShape(16.dp),
    focusedScale: Float = 1.04f,
    borderWidth: Dp = 3.dp,
    onFocused: (() -> Unit)? = null,
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) focusedScale else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "tv_focus_scale",
    )
    val focusColor = MaterialTheme.colorScheme.primary

    this
        .zIndex(if (isFocused) 1f else 0f)
        .onFocusChanged { focusState ->
            isFocused = focusState.isFocused
            if (focusState.isFocused) {
                onFocused?.invoke()
            }
        }
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            drawContent()
            if (isFocused) {
                val outline = shape.createOutline(size, layoutDirection, this)
                drawOutline(
                    outline = outline,
                    color = focusColor,
                    style = Stroke(width = borderWidth.toPx()),
                )
            }
        }
}

/**
 * Intercepts long-press OK / Enter (via native long-press flag or repeatCount) and the TV Menu
 * key so D-pad users can open item context menus without a touchscreen.
 */
fun Modifier.onTvLongPressOrMenu(onTrigger: () -> Unit): Modifier = composed {
    var ignoreNextUp by remember { mutableStateOf(false) }
    onPreviewKeyEvent { keyEvent ->
        val isSelectKey = keyEvent.key == Key.DirectionCenter ||
            keyEvent.key == Key.Enter ||
            keyEvent.key == Key.NumPadEnter
        val isMenuKey = keyEvent.key == Key.Menu

        when (keyEvent.type) {
            KeyEventType.KeyDown -> {
                val native = keyEvent.nativeKeyEvent
                val isLongSelect = isSelectKey &&
                    (native.isLongPress ||
                        (native.flags and AndroidKeyEvent.FLAG_LONG_PRESS) != 0 ||
                        native.repeatCount > 0)
                if (isLongSelect || isMenuKey) {
                    if (!ignoreNextUp) {
                        ignoreNextUp = true
                        onTrigger()
                    }
                    true
                } else {
                    false
                }
            }
            KeyEventType.KeyUp -> {
                if ((isSelectKey || isMenuKey) && ignoreNextUp) {
                    ignoreNextUp = false
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }
}

@Composable
fun pureStreamTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    focusedLeadingIconColor = MaterialTheme.colorScheme.tertiary,
    unfocusedLeadingIconColor = MaterialTheme.colorScheme.tertiary,
    focusedTrailingIconColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    cursorColor = MaterialTheme.colorScheme.primary,
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    focusedTextColor = MaterialTheme.colorScheme.onSurface,
    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
)
