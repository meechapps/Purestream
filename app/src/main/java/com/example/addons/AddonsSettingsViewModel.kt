package com.example.addons

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.addons.data.AddonRepository
import com.example.addons.data.RegisteredAddon
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AddonsSettingsUiState(
    val addons: List<RegisteredAddon> = emptyList(),
    val isAddDialogOpen: Boolean = false,
    val urlInput: String = "",
    val isAdding: Boolean = false,
    val dialogError: String? = null,
    val statusNotice: String? = null,
    val addonPendingDelete: RegisteredAddon? = null,
)

class AddonsSettingsViewModel(
    private val addonRepository: AddonRepository,
) : ViewModel() {

    private val localState = MutableStateFlow(LocalAddonsState())

    val uiState: StateFlow<AddonsSettingsUiState> = combine(
        addonRepository.addons,
        localState,
    ) { addons, local ->
        AddonsSettingsUiState(
            addons = addons,
            isAddDialogOpen = local.isAddDialogOpen,
            urlInput = local.urlInput,
            isAdding = local.isAdding,
            dialogError = local.dialogError,
            statusNotice = local.statusNotice,
            addonPendingDelete = local.addonPendingDelete,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AddonsSettingsUiState(),
    )

    fun openAddDialog() {
        localState.update {
            it.copy(
                isAddDialogOpen = true,
                urlInput = "",
                isAdding = false,
                dialogError = null,
            )
        }
    }

    fun dismissAddDialog() {
        localState.update {
            it.copy(
                isAddDialogOpen = false,
                isAdding = false,
                dialogError = null,
            )
        }
    }

    fun onUrlInputChanged(value: String) {
        localState.update { it.copy(urlInput = value, dialogError = null) }
    }

    fun submitAddAddon() {
        val rawUrl = localState.value.urlInput.trim()
        if (rawUrl.isEmpty() || localState.value.isAdding) {
            if (rawUrl.isEmpty()) {
                localState.update { it.copy(dialogError = "Please enter a manifest.json or stremio:// URL.") }
            }
            return
        }

        localState.update { it.copy(isAdding = true, dialogError = null) }
        viewModelScope.launch {
            runCatching {
                addonRepository.addAddon(rawUrl)
            }.onSuccess { added ->
                localState.update {
                    it.copy(
                        isAddDialogOpen = false,
                        urlInput = "",
                        isAdding = false,
                        dialogError = null,
                        statusNotice = "Added ${added.name} (${added.domain})",
                    )
                }
            }.onFailure { error ->
                localState.update {
                    it.copy(
                        isAdding = false,
                        dialogError = error.message ?: "Unable to fetch or parse addon manifest.",
                    )
                }
            }
        }
    }

    fun setAddonEnabled(addonId: Long, enabled: Boolean) {
        viewModelScope.launch {
            addonRepository.setAddonEnabled(addonId, enabled)
        }
    }

    fun moveAddon(addonId: Long, moveUp: Boolean) {
        viewModelScope.launch {
            addonRepository.moveAddon(addonId, moveUp)
        }
    }

    fun requestDeleteAddon(addon: RegisteredAddon) {
        localState.update { it.copy(addonPendingDelete = addon) }
    }

    fun dismissDeleteDialog() {
        localState.update { it.copy(addonPendingDelete = null) }
    }

    fun confirmDeleteAddon() {
        val target = localState.value.addonPendingDelete ?: return
        localState.update { it.copy(addonPendingDelete = null) }
        viewModelScope.launch {
            addonRepository.removeAddon(target.id)
            localState.update { it.copy(statusNotice = "Removed ${target.name}") }
        }
    }

    fun clearStatusNotice() {
        localState.update { it.copy(statusNotice = null) }
    }

    private data class LocalAddonsState(
        val isAddDialogOpen: Boolean = false,
        val urlInput: String = "",
        val isAdding: Boolean = false,
        val dialogError: String? = null,
        val statusNotice: String? = null,
        val addonPendingDelete: RegisteredAddon? = null,
    )

    companion object {
        fun provideFactory(addonRepository: AddonRepository): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    AddonsSettingsViewModel(addonRepository = addonRepository)
                }
            }
        }
    }
}
