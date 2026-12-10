package com.example.ui.theme

import android.util.Log
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

const val PURE_STREAM_TV_LOG_TAG = "PureStreamTV"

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
 * Tracks the currently focused item name for debugging and holds a stack of
 * active screen initial-focus targets so D-pad navigation can recover if nothing
 * currently holds focus.
 */
@Stable
class TvFocusRegistry {
    private data class InitialFocusEntry(
        val key: Any,
        val label: String,
        val requestFocus: () -> Boolean,
    )

    var focusedItemName by mutableStateOf<String?>(null)
        private set

    var userMovedFocus by mutableStateOf(false)
        private set

    var contentEntryFocusRequester by mutableStateOf<FocusRequester?>(null)
    var activeRailFocusRequester by mutableStateOf<FocusRequester?>(null)

    private var activeToken: Any? = null
    private val initialFocusStack = mutableStateListOf<InitialFocusEntry>()

    fun notifyUserMovedFocus() {
        userMovedFocus = true
    }

    fun onItemFocused(token: Any, label: String) {
        activeToken = token
        if (focusedItemName != label) {
            focusedItemName = label
            Log.d(PURE_STREAM_TV_LOG_TAG, "Focused: $label")
        }
    }

    fun onItemBlurred(token: Any) {
        if (activeToken === token) {
            activeToken = null
            focusedItemName = null
        }
    }

    fun registerInitialFocus(key: Any, label: String, requestFocus: () -> Boolean) {
        initialFocusStack.removeAll { it.key == key }
        initialFocusStack.add(InitialFocusEntry(key = key, label = label, requestFocus = requestFocus))
    }

    fun unregisterInitialFocus(key: Any) {
        initialFocusStack.removeAll { it.key == key }
    }

    fun requestInitialFocus(): String? {
        for (index in initialFocusStack.lastIndex downTo 0) {
            val entry = initialFocusStack[index]
            val requested = runCatching { entry.requestFocus() }.getOrDefault(false)
            if (requested) {
                return entry.label
            }
        }
        return null
    }
}

val LocalTvFocusRegistry = staticCompositionLocalOf { TvFocusRegistry() }

@Composable
fun RegisterTvInitialFocus(
    key: Any,
    focusRequester: FocusRequester,
    label: String,
    enabled: Boolean = true,
) {
    val registry = LocalTvFocusRegistry.current
    DisposableEffect(registry, key, focusRequester, label, enabled) {
        if (enabled) {
            registry.registerInitialFocus(key = key, label = label) {
                focusRequester.requestFocus()
                true
            }
        }
        onDispose {
            registry.unregisterInitialFocus(key)
        }
    }
}

/**
 * Requests focus cleanly even if called on the first composition frame before
 * lazy lists or newly-mounted subtrees have completed their first layout pass.
 */
suspend fun FocusRequester.requestFocusSafely(): Boolean {
    if (runCatching { requestFocus() }.isSuccess) return true
    withFrameNanos { }
    if (runCatching { requestFocus() }.isSuccess) return true
    withFrameNanos { }
    return runCatching { requestFocus() }.isSuccess
}

fun Modifier.trackTvFocus(focusLabel: String): Modifier = composed {
    val tvFocusRegistry = LocalTvFocusRegistry.current
    val token = remember { Any() }

    DisposableEffect(tvFocusRegistry, token) {
        onDispose { tvFocusRegistry.onItemBlurred(token) }
    }

    onFocusChanged { focusState ->
        if (focusState.isFocused) {
            tvFocusRegistry.onItemFocused(token, focusLabel)
        } else {
            tvFocusRegistry.onItemBlurred(token)
        }
    }
}

/**
 * TV-friendly focus indicator: draws a high-visibility 3dp chartreuse outline and
 * applies a subtle spring scale-up whenever the target component holds input/D-pad focus.
 */
fun Modifier.tvFocusStyle(
    shape: Shape = RoundedCornerShape(16.dp),
    focusedScale: Float = 1.04f,
    borderWidth: Dp = 3.dp,
    focusLabel: String? = null,
    onFocused: (() -> Unit)? = null,
): Modifier = composed {
    val tvFocusRegistry = LocalTvFocusRegistry.current
    val token = remember { Any() }
    val resolvedLabel = focusLabel ?: "item_${Integer.toHexString(System.identityHashCode(token))}"
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) focusedScale else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "tv_focus_scale",
    )
    val focusColor = MaterialTheme.colorScheme.primary

    DisposableEffect(tvFocusRegistry, token) {
        onDispose { tvFocusRegistry.onItemBlurred(token) }
    }

    this
        .zIndex(if (isFocused) 1f else 0f)
        .onFocusChanged { focusState ->
            isFocused = focusState.isFocused
            if (focusState.isFocused) {
                tvFocusRegistry.onItemFocused(token, resolvedLabel)
                onFocused?.invoke()
            } else {
                tvFocusRegistry.onItemBlurred(token)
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
 * Single OK-press / click selectable modifier tailored for TV list rows.
 * Draws the chartreuse focus outline strictly inside the row bounds so compact rows
 * never clip the outline, and supports focus tracking + D-pad single-press selection.
 */
fun Modifier.tvSelectable(
    shape: Shape = RoundedCornerShape(8.dp),
    borderWidth: Dp = 2.dp,
    focusLabel: String? = null,
    onFocused: (() -> Unit)? = null,
    onFocusChange: ((Boolean) -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val tvFocusRegistry = LocalTvFocusRegistry.current
    val token = remember { Any() }
    val resolvedLabel = focusLabel ?: "selectable_${Integer.toHexString(System.identityHashCode(token))}"
    var isFocused by remember { mutableStateOf(false) }
    val focusColor = MaterialTheme.colorScheme.primary
    val interactionSource = remember { MutableInteractionSource() }

    DisposableEffect(tvFocusRegistry, token) {
        onDispose { tvFocusRegistry.onItemBlurred(token) }
    }

    this
        .onFocusChanged { focusState ->
            isFocused = focusState.isFocused
            onFocusChange?.invoke(focusState.isFocused)
            if (focusState.isFocused) {
                tvFocusRegistry.onItemFocused(token, resolvedLabel)
                onFocused?.invoke()
            } else {
                tvFocusRegistry.onItemBlurred(token)
            }
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            role = Role.Button,
            onClick = onClick,
        )
        .drawWithContent {
            drawContent()
            if (isFocused) {
                val strokePx = borderWidth.toPx()
                val inset = strokePx / 2f
                val insetSize = Size(
                    width = (size.width - strokePx).coerceAtLeast(1f),
                    height = (size.height - strokePx).coerceAtLeast(1f),
                )
                translate(left = inset, top = inset) {
                    val outline = shape.createOutline(insetSize, layoutDirection, this)
                    drawOutline(
                        outline = outline,
                        color = focusColor,
                        style = Stroke(width = strokePx),
                    )
                }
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
