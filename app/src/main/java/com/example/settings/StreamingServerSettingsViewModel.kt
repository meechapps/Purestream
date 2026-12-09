package com.example.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.streaming.StreamingServerBackendMode
import com.example.streaming.StreamingServerConnectionState
import com.example.streaming.StreamingServerRepository
import com.example.streaming.StreamingServerSettingsRepository
import com.example.streaming.StreamingServerStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StreamingServerSettingsUiState(
    val addressInput: String = "",
    val isTesting: Boolean = false,
    val connectionState: StreamingServerConnectionState = StreamingServerConnectionState(),
    val localValidationError: String? = null,
    val statusNotice: String? = null,
)

class StreamingServerSettingsViewModel(
    private val settingsRepository: StreamingServerSettingsRepository,
    private val streamingServerRepository: StreamingServerRepository,
) : ViewModel() {

    private val localState = MutableStateFlow(LocalState())

    val uiState: StateFlow<StreamingServerSettingsUiState> = combine(
        streamingServerRepository.connectionState,
        localState,
    ) { connection, local ->
        val input = if (local.hasInitializedInput) {
            local.addressInput
        } else if (!connection.isBuiltIn) {
            connection.rawServerUrl
        } else {
            ""
        }
        StreamingServerSettingsUiState(
            addressInput = input,
            isTesting = local.isTesting || connection.status == StreamingServerStatus.CHECKING,
            connectionState = connection,
            localValidationError = local.localValidationError,
            statusNotice = local.statusNotice,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = StreamingServerSettingsUiState(),
    )

    init {
        viewModelScope.launch {
            val saved = settingsRepository.settings.first()
            localState.update {
                if (it.hasInitializedInput) {
                    it
                } else {
                    it.copy(addressInput = saved.serverUrl, hasInitializedInput = true)
                }
            }
        }
    }

    fun onAddressChanged(newValue: String) {
        localState.update {
            it.copy(
                addressInput = newValue,
                hasInitializedInput = true,
                localValidationError = null,
            )
        }
    }

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val currentMode = uiState.value.connectionState.backendMode
            val currentInput = localState.value.addressInput.trim()
            if (currentMode != StreamingServerBackendMode.BUILTIN_TORRSERVER && currentInput.isNotEmpty()) {
                streamingServerRepository.saveServerUrl(currentInput)
            }
            streamingServerRepository.setEnabled(enabled)
        }
    }

    fun selectBackendMode(mode: StreamingServerBackendMode) {
        viewModelScope.launch {
            localState.update { it.copy(localValidationError = null) }
            streamingServerRepository.setBackendMode(mode)
        }
    }

    fun selectBuiltinCacheSizeMb(cacheSizeMb: Int) {
        viewModelScope.launch {
            streamingServerRepository.setBuiltinCacheSizeMb(cacheSizeMb)
        }
    }

    fun saveAndTestConnection() {
        val currentMode = uiState.value.connectionState.backendMode
        if (currentMode == StreamingServerBackendMode.BUILTIN_TORRSERVER) {
            viewModelScope.launch {
                localState.update { it.copy(isTesting = true, localValidationError = null) }
                val result = streamingServerRepository.testConnection(rawUrlOverride = null)
                localState.update {
                    it.copy(
                        isTesting = false,
                        statusNotice = if (result.isSuccess) {
                            "Built-in TorrServer started and responded"
                        } else {
                            null
                        },
                    )
                }
            }
            return
        }

        val currentInput = uiState.value.addressInput.trim()
        if (currentInput.isEmpty()) {
            val hint = if (currentMode == StreamingServerBackendMode.EXTERNAL_TORRSERVER) {
                "Enter a TorrServer address (e.g. http://127.0.0.1:8090)."
            } else {
                "Enter a streaming server address (e.g. http://192.168.1.50:11470)."
            }
            localState.update { it.copy(localValidationError = hint) }
            return
        }
        viewModelScope.launch {
            localState.update { it.copy(isTesting = true, localValidationError = null) }
            val result = streamingServerRepository.testConnection(rawUrlOverride = currentInput)
            val updatedSaved = settingsRepository.getSettings()
            localState.update {
                it.copy(
                    isTesting = false,
                    addressInput = updatedSaved.serverUrl.ifBlank { currentInput },
                    hasInitializedInput = true,
                    statusNotice = if (result.isSuccess) {
                        val host = updatedSaved.hostOnly.ifBlank { "streaming server" }
                        "Connected to $host"
                    } else {
                        null
                    },
                )
            }
        }
    }

    fun clearStatusNotice() {
        localState.update { it.copy(statusNotice = null) }
    }

    private data class LocalState(
        val addressInput: String = "",
        val hasInitializedInput: Boolean = false,
        val isTesting: Boolean = false,
        val localValidationError: String? = null,
        val statusNotice: String? = null,
    )

    companion object {
        fun provideFactory(
            settingsRepository: StreamingServerSettingsRepository,
            streamingServerRepository: StreamingServerRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    StreamingServerSettingsViewModel(
                        settingsRepository = settingsRepository,
                        streamingServerRepository = streamingServerRepository,
                    )
                }
            }
        }
    }
}
