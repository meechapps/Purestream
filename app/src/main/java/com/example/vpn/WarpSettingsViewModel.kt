package com.example.vpn

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class WarpSettingsUiState(
    val vpnState: WarpVpnState = WarpVpnState(),
    val statusNotice: String? = null,
    val isPerformingAction: Boolean = false,
    val pendingVpnPermissionIntent: Intent? = null,
)

class WarpSettingsViewModel(
    private val warpVpnRepository: WarpVpnRepository,
) : ViewModel() {

    private val localActionState = MutableStateFlow(LocalActionState())

    val uiState: StateFlow<WarpSettingsUiState> = combine(
        warpVpnRepository.vpnState,
        localActionState,
    ) { vpnState, local ->
        WarpSettingsUiState(
            vpnState = vpnState,
            statusNotice = local.statusNotice,
            isPerformingAction = local.isPerformingAction || vpnState.isBusy,
            pendingVpnPermissionIntent = local.pendingPermissionIntent,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = WarpSettingsUiState(),
    )

    fun toggleConnection() {
        val current = uiState.value.vpnState
        if (current.isBusy) return
        viewModelScope.launch {
            if (current.isConnected) {
                warpVpnRepository.disconnect()
            } else {
                when (val result = warpVpnRepository.connect()) {
                    WarpConnectResult.Connected -> Unit
                    is WarpConnectResult.NeedsVpnPermission -> {
                        localActionState.update { it.copy(pendingPermissionIntent = result.intent) }
                    }
                    is WarpConnectResult.Error -> {
                        localActionState.update { it.copy(statusNotice = result.message) }
                    }
                }
            }
        }
    }

    fun onVpnPermissionResult(granted: Boolean, deniedMessage: String) {
        localActionState.update { it.copy(pendingPermissionIntent = null) }
        if (!granted) {
            localActionState.update { it.copy(statusNotice = deniedMessage) }
            return
        }
        viewModelScope.launch {
            when (val result = warpVpnRepository.connect(skipPermissionCheck = true)) {
                WarpConnectResult.Connected -> Unit
                is WarpConnectResult.NeedsVpnPermission -> {
                    localActionState.update { it.copy(statusNotice = deniedMessage) }
                }
                is WarpConnectResult.Error -> {
                    localActionState.update { it.copy(statusNotice = result.message) }
                }
            }
        }
    }

    fun setRoutingMode(mode: WarpRoutingMode) {
        viewModelScope.launch {
            warpVpnRepository.setRoutingMode(mode)
        }
    }

    fun setBypassLan(bypass: Boolean) {
        viewModelScope.launch {
            warpVpnRepository.setBypassLan(bypass)
        }
    }

    fun setAutoConnectOnLaunch(autoConnect: Boolean) {
        viewModelScope.launch {
            warpVpnRepository.setAutoConnectOnLaunch(autoConnect)
        }
    }

    fun verifyConnection() {
        viewModelScope.launch {
            warpVpnRepository.verifyWarpConnection().onFailure { err ->
                localActionState.update { it.copy(statusNotice = err.message ?: "Trace check failed.") }
            }
        }
    }

    fun registerNewProfile(successNotice: String) {
        viewModelScope.launch {
            localActionState.update { it.copy(isPerformingAction = true) }
            val result = warpVpnRepository.registerNewProfile()
            localActionState.update {
                it.copy(
                    isPerformingAction = false,
                    statusNotice = if (result.isSuccess) {
                        successNotice
                    } else {
                        result.exceptionOrNull()?.message ?: "WARP registration failed."
                    },
                )
            }
        }
    }

    fun applyWarpPlusLicense(licenseKey: String, successNotice: String) {
        viewModelScope.launch {
            localActionState.update { it.copy(isPerformingAction = true) }
            val result = warpVpnRepository.applyWarpPlusLicense(licenseKey)
            localActionState.update {
                it.copy(
                    isPerformingAction = false,
                    statusNotice = if (result.isSuccess) {
                        successNotice
                    } else {
                        result.exceptionOrNull()?.message ?: "Unable to apply license key."
                    },
                )
            }
        }
    }

    fun importCustomConfig(rawConf: String, successNotice: String) {
        viewModelScope.launch {
            localActionState.update { it.copy(isPerformingAction = true) }
            val result = warpVpnRepository.importCustomConfig(rawConf)
            localActionState.update {
                it.copy(
                    isPerformingAction = false,
                    statusNotice = if (result.isSuccess) {
                        successNotice
                    } else {
                        result.exceptionOrNull()?.message ?: "Invalid WireGuard configuration."
                    },
                )
            }
        }
    }

    fun resetProfile(resetNotice: String) {
        viewModelScope.launch {
            warpVpnRepository.clearProfile()
            localActionState.update { it.copy(statusNotice = resetNotice) }
        }
    }

    fun postNotice(message: String) {
        localActionState.update { it.copy(statusNotice = message) }
    }

    fun clearNotice() {
        localActionState.update { it.copy(statusNotice = null) }
    }

    private data class LocalActionState(
        val isPerformingAction: Boolean = false,
        val statusNotice: String? = null,
        val pendingPermissionIntent: Intent? = null,
    )

    companion object {
        fun provideFactory(
            warpVpnRepository: WarpVpnRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    WarpSettingsViewModel(
                        warpVpnRepository = warpVpnRepository,
                    )
                }
            }
        }
    }
}
