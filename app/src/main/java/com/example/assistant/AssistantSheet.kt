package com.example.assistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.example.ui.components.PureStreamTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.RegisterTvInitialFocus
import com.example.ui.theme.pureStreamTextFieldColors
import com.example.ui.theme.requestFocusSafely
import com.example.ui.theme.tvFocusStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantSheet(
    uiState: AssistantUiState,
    autoStartListeningSignal: Int = 0,
    onConsumeAutoStartListening: () -> Unit = {},
    onDismiss: () -> Unit,
    onInputChanged: (String) -> Unit,
    onSendClick: () -> Unit,
    onVoiceResult: (String) -> Unit,
    onSetListening: (Boolean) -> Unit,
    onShowNotice: (Int) -> Unit,
    onClearNotice: () -> Unit,
    onClearChat: () -> Unit,
    onAcknowledgeDisclosure: () -> Unit,
    onChannelChipClick: (ChannelChip) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val adaptiveInfo = LocalAdaptiveLayoutInfo.current
    val tvModeState = LocalTvModeState.current
    val listState = rememberLazyListState()
    val micFocusRequester = remember { FocusRequester() }
    val disclosureFocusRequester = remember { FocusRequester() }

    var speechRecognizer by remember { mutableStateOf<SpeechRecognizer?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            speechRecognizer?.destroy()
            speechRecognizer = null
        }
    }

    val startVoiceListening = remember(context) {
        {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onShowNotice(R.string.assistant_mic_unavailable)
            } else {
                val recognizer = speechRecognizer
                    ?: SpeechRecognizer.createSpeechRecognizer(context).also { created ->
                        speechRecognizer = created
                    }
                recognizer.setRecognitionListener(
                    object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            onSetListening(true)
                        }

                        override fun onBeginningOfSpeech() = Unit
                        override fun onRmsChanged(rmsdB: Float) = Unit
                        override fun onBufferReceived(buffer: ByteArray?) = Unit

                        override fun onEndOfSpeech() {
                            onSetListening(false)
                        }

                        override fun onError(error: Int) {
                            onSetListening(false)
                            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                                onShowNotice(R.string.assistant_mic_permission_denied)
                            }
                        }

                        override fun onResults(results: Bundle?) {
                            onSetListening(false)
                            val spoken = results
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                            if (!spoken.isNullOrEmpty()) {
                                onVoiceResult(spoken)
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) = Unit
                        override fun onEvent(eventType: Int, params: Bundle?) = Unit
                    },
                )
                val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                    )
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                onSetListening(true)
                recognizer.startListening(recognizerIntent)
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        if (isGranted) {
            startVoiceListening()
        } else {
            onShowNotice(R.string.assistant_mic_permission_denied)
        }
    }

    val handleMicTap = {
        if (uiState.isListening) {
            speechRecognizer?.stopListening()
            onSetListening(false)
        } else {
            val hasPermission = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) {
                startVoiceListening()
            } else {
                permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val dismissPanel = {
        speechRecognizer?.cancel()
        onSetListening(false)
        onDismiss()
    }

    LaunchedEffect(uiState.messages.size, uiState.isSending) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    LaunchedEffect(autoStartListeningSignal, uiState.hasAcknowledgedDisclosure) {
        if (autoStartListeningSignal > 0 && uiState.hasAcknowledgedDisclosure) {
            onConsumeAutoStartListening()
            if (!uiState.isListening) {
                handleMicTap()
            }
        }
    }

    if (tvModeState.isTvMode) {
        if (uiState.hasAcknowledgedDisclosure) {
            RegisterTvInitialFocus(
                key = "assistant_mic",
                focusRequester = micFocusRequester,
                label = "assistant_mic_button",
            )
        } else {
            RegisterTvInitialFocus(
                key = "assistant_disclosure",
                focusRequester = disclosureFocusRequester,
                label = "assistant_disclosure_accept",
            )
        }
    }

    LaunchedEffect(tvModeState.isTvMode, uiState.hasAcknowledgedDisclosure) {
        if (tvModeState.isTvMode) {
            if (uiState.hasAcknowledgedDisclosure) {
                micFocusRequester.requestFocusSafely()
            } else {
                disclosureFocusRequester.requestFocusSafely()
            }
        }
    }

    if (adaptiveInfo.isWideScreen || tvModeState.isTvMode) {
        BackHandler(onBack = dismissPanel)
        val sidePanelWidth = if (tvModeState.isTvMode) {
            (adaptiveInfo.availableWidth * 0.48f).coerceIn(380.dp, 620.dp)
        } else {
            (adaptiveInfo.availableWidth * 0.40f).coerceIn(300.dp, 560.dp)
        }
        val panelShape = if (tvModeState.isTvMode) {
            RoundedCornerShape(24.dp)
        } else {
            RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
        }

        Box(
            modifier = modifier
                .fillMaxSize()
                .then(
                    if (tvModeState.isTvMode) {
                        Modifier.padding(
                            horizontal = tvModeState.safeHorizontalMargin,
                            vertical = tvModeState.safeVerticalMargin,
                        )
                    } else {
                        Modifier
                    },
                )
                .testTag("assistant_side_panel_container"),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = dismissPanel,
                    ),
            )

            val sidePanelAlpha = if (tvModeState.isTvMode) {
                com.example.ui.theme.LocalSidePanelAlpha.current
            } else {
                1f
            }
            Surface(
                shape = panelShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = sidePanelAlpha),
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(sidePanelWidth)
                    .fillMaxHeight()
                    .then(
                        if (tvModeState.isTvMode) {
                            Modifier
                        } else {
                            Modifier.windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Vertical + WindowInsetsSides.End,
                                ),
                            )
                        },
                    )
                    .imePadding()
                    .testTag("assistant_side_panel"),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    AssistantPanelBody(
                        uiState = uiState,
                        listState = listState,
                        fillAvailableHeight = true,
                        showCloseButton = true,
                        micFocusRequester = micFocusRequester,
                        disclosureFocusRequester = disclosureFocusRequester,
                        isTvMode = tvModeState.isTvMode,
                        onCloseClick = dismissPanel,
                        onInputChanged = onInputChanged,
                        onSendClick = onSendClick,
                        onMicTap = handleMicTap,
                        onClearNotice = onClearNotice,
                        onClearChat = onClearChat,
                        onAcknowledgeDisclosure = onAcknowledgeDisclosure,
                        onChannelChipClick = onChannelChipClick,
                    )
                }
            }
        }
    } else {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = dismissPanel,
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.72f),
            modifier = modifier.testTag("assistant_sheet"),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            ) {
                AssistantPanelBody(
                    uiState = uiState,
                    listState = listState,
                    fillAvailableHeight = false,
                    showCloseButton = false,
                    micFocusRequester = micFocusRequester,
                    disclosureFocusRequester = disclosureFocusRequester,
                    isTvMode = false,
                    onCloseClick = dismissPanel,
                    onInputChanged = onInputChanged,
                    onSendClick = onSendClick,
                    onMicTap = handleMicTap,
                    onClearNotice = onClearNotice,
                    onClearChat = onClearChat,
                    onAcknowledgeDisclosure = onAcknowledgeDisclosure,
                    onChannelChipClick = onChannelChipClick,
                )
            }
        }
    }
}

@Composable
private fun ColumnScope.AssistantPanelBody(
    uiState: AssistantUiState,
    listState: LazyListState,
    fillAvailableHeight: Boolean,
    showCloseButton: Boolean,
    micFocusRequester: FocusRequester,
    disclosureFocusRequester: FocusRequester,
    isTvMode: Boolean,
    onCloseClick: () -> Unit,
    onInputChanged: (String) -> Unit,
    onSendClick: () -> Unit,
    onMicTap: () -> Unit,
    onClearNotice: () -> Unit,
    onClearChat: () -> Unit,
    onAcknowledgeDisclosure: () -> Unit,
    onChannelChipClick: (ChannelChip) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(brush = PureStreamThemeTokens.colors.paneHeaderGradient)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Outlined.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.assistant_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.assistant_subtitle),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(
            onClick = onClearChat,
            enabled = (uiState.messages.isNotEmpty() || uiState.inputText.isNotEmpty()) && !uiState.isSending,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .tvFocusStyle(RoundedCornerShape(12.dp))
                .testTag("assistant_clear_chat_button"),
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteSweep,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.assistant_clear_chat),
                color = MaterialTheme.colorScheme.tertiary,
            )
        }
        if (showCloseButton) {
            IconButton(
                onClick = onCloseClick,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .tvFocusStyle(CircleShape)
                    .testTag("assistant_close_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
    )

    if (!uiState.hasAcknowledgedDisclosure) {
        Box(
            modifier = if (fillAvailableHeight) {
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
            } else {
                Modifier.fillMaxWidth()
            },
            contentAlignment = Alignment.Center,
        ) {
            DisclosureNoticeCard(
                onContinue = onAcknowledgeDisclosure,
                buttonFocusRequester = disclosureFocusRequester,
                modifier = Modifier.padding(20.dp),
            )
        }
    } else {
        val listModifier = if (fillAvailableHeight) {
            Modifier
                .fillMaxWidth()
                .weight(1f)
        } else {
            Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp, max = 380.dp)
        }

        LazyColumn(
            state = listState,
            modifier = listModifier.testTag("assistant_message_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.messages.isEmpty() && !uiState.isSending) {
                item(key = "welcome") {
                    AssistantBubble(
                        text = stringResource(R.string.assistant_welcome_message),
                        chips = emptyList(),
                        isError = false,
                        onChannelChipClick = onChannelChipClick,
                    )
                }
            } else {
                items(
                    items = uiState.messages,
                    key = { it.id },
                ) { message ->
                    if (message.role == AssistantRole.USER) {
                        UserBubble(text = message.text)
                    } else {
                        AssistantBubble(
                            text = message.text,
                            chips = message.channelChips,
                            isError = message.isError,
                            onChannelChipClick = onChannelChipClick,
                        )
                    }
                }
            }

            if (uiState.isSending) {
                item(key = "loading") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        val noticeResId = uiState.noticeMessageResId
        val noticeErrorDetails = uiState.noticeErrorDetails
        if (noticeResId != null) {
            var showDetails by rememberSaveable(noticeResId, noticeErrorDetails) {
                mutableStateOf(false)
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("assistant_notice_banner"),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(noticeResId),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if (showDetails && !noticeErrorDetails.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(
                                1.dp,
                                MaterialTheme.colorScheme.error.copy(alpha = 0.35f),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = noticeErrorDetails,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("assistant_error_details_text"),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (!noticeErrorDetails.isNullOrBlank()) {
                            TextButton(
                                onClick = { showDetails = !showDetails },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .tvFocusStyle(RoundedCornerShape(10.dp))
                                    .testTag("assistant_error_details_toggle"),
                            ) {
                                Text(
                                    text = stringResource(
                                        if (showDetails) {
                                            R.string.assistant_error_hide_details
                                        } else {
                                            R.string.assistant_error_show_details
                                        },
                                    ),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        TextButton(
                            onClick = onClearNotice,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(RoundedCornerShape(10.dp))
                                .testTag("assistant_notice_dismiss_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.action_dismiss),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }

        if (uiState.isListening) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.GraphicEq,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.assistant_listening),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PureStreamTextField(
                value = uiState.inputText,
                onValueChange = onInputChanged,
                placeholder = {
                    Text(
                        text = stringResource(R.string.assistant_input_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                singleLine = true,
                colors = pureStreamTextFieldColors(),
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (uiState.inputText.isNotBlank() && !uiState.isSending) {
                            onSendClick()
                        }
                    },
                ),
                focusLabel = "assistant_input_field",
                modifier = Modifier
                    .weight(1f)
                    .testTag("assistant_input_field"),
            )

            Surface(
                onClick = onMicTap,
                shape = CircleShape,
                color = if (uiState.isListening) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                border = BorderStroke(
                    1.dp,
                    if (uiState.isListening) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                    },
                ),
                modifier = Modifier
                    .size(if (isTvMode) 56.dp else 48.dp)
                    .focusRequester(micFocusRequester)
                    .tvFocusStyle(CircleShape)
                    .testTag("assistant_mic_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (uiState.isListening) {
                            Icons.Outlined.GraphicEq
                        } else {
                            Icons.Outlined.Mic
                        },
                        contentDescription = stringResource(
                            if (uiState.isListening) {
                                R.string.assistant_mic_stop
                            } else {
                                R.string.assistant_mic_start
                            },
                        ),
                        tint = if (uiState.isListening) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.tertiary
                        },
                    )
                }
            }

            val canSend = uiState.inputText.isNotBlank() && !uiState.isSending
            Surface(
                onClick = onSendClick,
                enabled = canSend,
                shape = CircleShape,
                color = if (canSend) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier
                    .size(48.dp)
                    .tvFocusStyle(CircleShape)
                    .testTag("assistant_send_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.assistant_send),
                        tint = if (canSend) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DisclosureNoticeCard(
    onContinue: () -> Unit,
    buttonFocusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
        modifier = modifier
            .fillMaxWidth()
            .testTag("assistant_disclosure_card"),
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PrivacyTip,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = stringResource(R.string.assistant_disclosure_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = stringResource(R.string.assistant_disclosure_message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onContinue,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .focusRequester(buttonFocusRequester)
                    .tvFocusStyle(RoundedCornerShape(14.dp))
                    .testTag("assistant_disclosure_continue_button"),
            ) {
                Text(text = stringResource(R.string.assistant_disclosure_continue))
            }
        }
    }
}

@Composable
private fun UserBubble(
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantBubble(
    text: String,
    chips: List<ChannelChip>,
    isError: Boolean,
    onChannelChipClick: (ChannelChip) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp),
            color = if (isError) {
                MaterialTheme.colorScheme.errorContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
            border = BorderStroke(
                1.dp,
                if (isError) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                },
            ),
            modifier = Modifier.widthIn(max = 360.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isError) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }

        if (chips.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                chips.take(5).forEach { chip ->
                    Surface(
                        onClick = { onChannelChipClick(chip) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .tvFocusStyle(RoundedCornerShape(14.dp))
                            .testTag("assistant_channel_chip_${chip.id}"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text(
                                    text = chip.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (chip.group.isNotBlank()) {
                                    Text(
                                        text = chip.group,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
