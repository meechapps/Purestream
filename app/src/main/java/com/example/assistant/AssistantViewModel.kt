package com.example.assistant

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.settings.data.AssistantSettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AssistantRole {
    USER,
    ASSISTANT,
}

data class AssistantMessage(
    val id: Long,
    val role: AssistantRole,
    val text: String,
    val channelChips: List<ChannelChip> = emptyList(),
    val isError: Boolean = false,
)

data class AssistantUiState(
    val isConfigured: Boolean = true,
    val isEnabled: Boolean = true,
    val hasAcknowledgedDisclosure: Boolean = false,
    val messages: List<AssistantMessage> = emptyList(),
    val inputText: String = "",
    val isSending: Boolean = false,
    val isListening: Boolean = false,
    val noticeMessageResId: Int? = null,
    val noticeErrorDetails: String? = null,
)

class AssistantViewModel(
    private val assistantSettingsRepository: AssistantSettingsRepository,
    private val toolRegistry: ToolRegistry,
    geminiClient: GeminiAssistantClient? = null,
    val isConfigured: Boolean = true,
) : ViewModel() {

    private val geminiClient: GeminiAssistantClient? = geminiClient ?: if (isConfigured) {
        runCatching { GeminiAssistantClient(toolRegistry) }.getOrNull()
    } else {
        null
    }

    private var nextMessageId = 1L

    private val _uiState = MutableStateFlow(
        AssistantUiState(
            isConfigured = isConfigured,
            isEnabled = isConfigured,
        ),
    )
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()

    private val _closeSheetEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val closeSheetEvents: SharedFlow<Unit> = _closeSheetEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            assistantSettingsRepository.settings.collect { settings ->
                _uiState.update { state ->
                    state.copy(
                        isConfigured = isConfigured,
                        isEnabled = isConfigured && settings.isEnabled,
                        hasAcknowledgedDisclosure = settings.hasAcknowledgedDisclosure,
                    )
                }
            }
        }
    }

    fun onInputChanged(text: String) {
        _uiState.update {
            it.copy(
                inputText = text,
                noticeMessageResId = null,
                noticeErrorDetails = null,
            )
        }
    }

    fun setListening(listening: Boolean) {
        _uiState.update { it.copy(isListening = listening) }
    }

    fun showNotice(messageResId: Int) {
        _uiState.update {
            it.copy(
                noticeMessageResId = messageResId,
                noticeErrorDetails = null,
            )
        }
    }

    fun clearNotice() {
        _uiState.update {
            it.copy(
                noticeMessageResId = null,
                noticeErrorDetails = null,
            )
        }
    }

    fun acknowledgeDisclosure() {
        viewModelScope.launch {
            assistantSettingsRepository.acknowledgeDisclosure()
        }
    }

    fun clearChat() {
        geminiClient?.clearHistory()
        _uiState.update {
            it.copy(
                messages = emptyList(),
                isSending = false,
                noticeMessageResId = null,
                noticeErrorDetails = null,
            )
        }
    }

    fun sendCurrentInput() {
        val text = _uiState.value.inputText.trim()
        if (text.isEmpty() || _uiState.value.isSending) return
        _uiState.update {
            it.copy(
                inputText = "",
                noticeMessageResId = null,
                noticeErrorDetails = null,
            )
        }
        sendPrompt(text)
    }

    fun sendVoiceResult(spokenText: String) {
        val clean = spokenText.trim()
        if (clean.isEmpty()) return
        _uiState.update {
            it.copy(
                isListening = false,
                inputText = "",
                noticeMessageResId = null,
                noticeErrorDetails = null,
            )
        }
        sendPrompt(clean)
    }

    private fun sendPrompt(prompt: String) {
        val userMsg = AssistantMessage(
            id = nextMessageId++,
            role = AssistantRole.USER,
            text = prompt,
        )
        _uiState.update {
            it.copy(
                messages = it.messages + userMsg,
                isSending = true,
            )
        }

        if (geminiClient == null) {
            _uiState.update {
                it.copy(
                    isSending = false,
                    noticeMessageResId = R.string.settings_assistant_not_configured,
                )
            }
            return
        }

        viewModelScope.launch {
            try {
                if (!_uiState.value.hasAcknowledgedDisclosure) {
                    assistantSettingsRepository.acknowledgeDisclosure()
                }
                val result = geminiClient.sendMessage(prompt)
                val assistantMsg = AssistantMessage(
                    id = nextMessageId++,
                    role = AssistantRole.ASSISTANT,
                    text = result.replyText,
                    channelChips = result.channelChips,
                )
                _uiState.update {
                    it.copy(
                        messages = it.messages + assistantMsg,
                        isSending = false,
                    )
                }
                if (result.shouldCloseSheet) {
                    _closeSheetEvents.tryEmit(Unit)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val mapped = mapAssistantError(e)
                Log.e(
                    ASSISTANT_LOG_TAG,
                    "Assistant request failed [${mapped.category}]: ${mapped.safeDetails}",
                    e,
                )
                _uiState.update {
                    it.copy(
                        isSending = false,
                        noticeMessageResId = mapped.messageResId,
                        noticeErrorDetails = mapped.safeDetails,
                    )
                }
            }
        }
    }

    fun onChannelChipClicked(chip: ChannelChip) {
        viewModelScope.launch {
            val result = toolRegistry.execute(
                name = LiveAssistantToolNames.PLAY_CHANNEL,
                arguments = ToolArguments(mapOf("channel_id" to chip.id)),
            )
            when (result) {
                is ToolResult.Success -> _closeSheetEvents.tryEmit(Unit)
                is ToolResult.Error -> {
                    val errorMsg = AssistantMessage(
                        id = nextMessageId++,
                        role = AssistantRole.ASSISTANT,
                        text = result.message,
                        isError = true,
                    )
                    _uiState.update { it.copy(messages = it.messages + errorMsg) }
                }
                is ToolResult.RequiresConfirmation -> Unit
            }
        }
    }

    companion object {
        fun provideFactory(
            assistantSettingsRepository: AssistantSettingsRepository,
            toolRegistry: ToolRegistry,
            isConfigured: Boolean = true,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    AssistantViewModel(
                        assistantSettingsRepository = assistantSettingsRepository,
                        toolRegistry = toolRegistry,
                        isConfigured = isConfigured,
                    )
                }
            }
        }
    }
}
