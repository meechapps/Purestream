package com.example.ui.components

import android.content.Context
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.tvFocusStyle

@Composable
fun PureStreamTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    prefix: @Composable (() -> Unit)? = null,
    suffix: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    interactionSource: MutableInteractionSource? = null,
    shape: Shape = RoundedCornerShape(14.dp),
    colors: TextFieldColors = pureStreamTextFieldColors(),
    focusLabel: String? = null,
) {
    val tvModeState = LocalTvModeState.current
    val isTv = tvModeState.isTvMode
    var isActivated by remember { mutableStateOf(false) }
    var isFocused by remember { mutableStateOf(false) }
    var isRefocusingForEdit by remember { mutableStateOf(false) }
    var consumeNextSelectKeyUp by remember { mutableStateOf(false) }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val internalFocusRequester = remember { FocusRequester() }
    val resolvedInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
    val view = LocalView.current
    val context = LocalContext.current

    fun hideIme() {
        keyboardController?.hide()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }

    // Activate on pointer tap/click when running in TV mode (e.g., emulator click/touch)
    LaunchedEffect(resolvedInteractionSource, isTv, enabled, readOnly) {
        if (!isTv || !enabled || readOnly) return@LaunchedEffect
        resolvedInteractionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Release && !isActivated) {
                isActivated = true
            }
        }
    }

    val effectiveReadOnly = if (isTv && !isActivated) true else readOnly

    // Once activated in TV mode with effectiveReadOnly=false committed, re-establish focus so
    // CoreTextField starts a TextInputSession, then show the software keyboard.
    LaunchedEffect(isTv, isActivated, effectiveReadOnly) {
        if (!isTv || !isActivated || effectiveReadOnly) return@LaunchedEffect
        isRefocusingForEdit = true
        try {
            kotlinx.coroutines.yield()
            if (isFocused) {
                focusManager.clearFocus(force = true)
            }
            runCatching { internalFocusRequester.requestFocus() }
            keyboardController?.show()
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
        } finally {
            isRefocusingForEdit = false
        }
    }

    BackHandler(enabled = isTv && isActivated && isFocused) {
        isActivated = false
        hideIme()
    }

    val resolvedPlaceholder: @Composable (() -> Unit)? = if (isTv && isFocused && !isActivated) {
        { Text(text = "Press OK to edit") }
    } else {
        placeholder
    }

    val enhancedModifier = modifier
        .focusRequester(internalFocusRequester)
        .tvFocusStyle(shape = shape, focusLabel = focusLabel)
        .onFocusChanged { state ->
            val nowFocused = state.isFocused || state.hasFocus
            isFocused = nowFocused
            if (!nowFocused && !isRefocusingForEdit) {
                isActivated = false
            }
        }
        .then(
            if (isTv) {
                Modifier.onPreviewKeyEvent { keyEvent ->
                    val isSelectKey = keyEvent.key == Key.DirectionCenter ||
                        keyEvent.key == Key.Enter ||
                        keyEvent.key == Key.NumPadEnter
                    when {
                        isFocused && !isActivated && enabled && !readOnly &&
                            isSelectKey && keyEvent.type == KeyEventType.KeyDown -> {
                            consumeNextSelectKeyUp = true
                            isActivated = true
                            true
                        }
                        consumeNextSelectKeyUp && isSelectKey && keyEvent.type == KeyEventType.KeyUp -> {
                            consumeNextSelectKeyUp = false
                            true
                        }
                        isFocused && isActivated && keyEvent.key == Key.Back &&
                            keyEvent.type == KeyEventType.KeyDown -> {
                            isActivated = false
                            hideIme()
                            true
                        }
                        else -> false
                    }
                }
            } else {
                Modifier
            }
        )

    val effectiveKeyboardActions = if (isTv) {
        KeyboardActions(
            onDone = {
                isActivated = false
                hideIme()
                keyboardActions.onDone?.invoke(this)
            },
            onNext = {
                isActivated = false
                hideIme()
                focusManager.moveFocus(FocusDirection.Next)
                keyboardActions.onNext?.invoke(this)
            },
            onSearch = {
                isActivated = false
                hideIme()
                keyboardActions.onSearch?.invoke(this)
            },
            onSend = {
                isActivated = false
                hideIme()
                keyboardActions.onSend?.invoke(this)
            },
            onGo = {
                isActivated = false
                hideIme()
                keyboardActions.onGo?.invoke(this)
            },
        )
    } else {
        keyboardActions
    }

    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = enhancedModifier,
        enabled = enabled,
        readOnly = effectiveReadOnly,
        textStyle = textStyle,
        label = label,
        placeholder = resolvedPlaceholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        prefix = prefix,
        suffix = suffix,
        supportingText = supportingText,
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = effectiveKeyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        interactionSource = resolvedInteractionSource,
        shape = shape,
        colors = colors,
    )
}
