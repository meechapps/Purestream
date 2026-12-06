package com.example.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    LaunchedEffect(isFocused) {
        if (!isFocused) {
            isActivated = false
        }
    }

    val effectiveReadOnly = if (isTv && !isActivated) true else readOnly

    val resolvedPlaceholder: @Composable (() -> Unit)? = if (isTv && isFocused && !isActivated) {
        { Text(text = "Press OK to edit") }
    } else {
        placeholder
    }

    val enhancedModifier = modifier
        .tvFocusStyle(shape = shape, focusLabel = focusLabel)
        .onFocusChanged { state ->
            isFocused = state.isFocused
        }
        .then(
            if (isTv) {
                Modifier.onPreviewKeyEvent { keyEvent ->
                    val isSelectKey = keyEvent.key == Key.DirectionCenter ||
                        keyEvent.key == Key.Enter ||
                        keyEvent.key == Key.NumPadEnter
                    if (isFocused && !isActivated && isSelectKey && keyEvent.type == KeyEventType.KeyDown) {
                        isActivated = true
                        keyboardController?.show()
                        true
                    } else if (isFocused && isActivated && keyEvent.key == Key.Back && keyEvent.type == KeyEventType.KeyDown) {
                        isActivated = false
                        keyboardController?.hide()
                        true
                    } else {
                        false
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
                keyboardController?.hide()
                keyboardActions.onDone?.invoke(this)
            },
            onNext = {
                isActivated = false
                keyboardController?.hide()
                focusManager.moveFocus(FocusDirection.Next)
                keyboardActions.onNext?.invoke(this)
            },
            onSearch = {
                isActivated = false
                keyboardController?.hide()
                keyboardActions.onSearch?.invoke(this)
            },
            onSend = {
                isActivated = false
                keyboardController?.hide()
                keyboardActions.onSend?.invoke(this)
            },
            onGo = {
                isActivated = false
                keyboardController?.hide()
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
        interactionSource = interactionSource,
        shape = shape,
        colors = colors,
    )
}
