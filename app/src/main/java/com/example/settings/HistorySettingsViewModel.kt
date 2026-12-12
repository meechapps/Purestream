package com.example.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.history.PlaybackHistoryRepository
import com.example.settings.data.HistoryRetention
import com.example.settings.data.HistorySettings
import com.example.settings.data.HistorySettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HistorySettingsUiState(
    val settings: HistorySettings = HistorySettings(),
    val showClearDialog: Boolean = false,
    val historyClearedNotice: Boolean = false,
)

class HistorySettingsViewModel(
    private val historySettingsRepository: HistorySettingsRepository,
    private val playbackHistoryRepository: PlaybackHistoryRepository? = null,
) : ViewModel() {

    private val showClearDialog = MutableStateFlow(false)
    private val historyClearedNotice = MutableStateFlow(false)

    val uiState: StateFlow<HistorySettingsUiState> = combine(
        historySettingsRepository.settings,
        showClearDialog,
        historyClearedNotice,
    ) { settings, dialogOpen, clearedNotice ->
        HistorySettingsUiState(
            settings = settings,
            showClearDialog = dialogOpen,
            historyClearedNotice = clearedNotice,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HistorySettingsUiState(),
    )

    fun setPaused(paused: Boolean) {
        viewModelScope.launch {
            historySettingsRepository.setPaused(paused)
            historyClearedNotice.value = false
        }
    }

    fun setRetention(retention: HistoryRetention) {
        viewModelScope.launch {
            historySettingsRepository.setRetention(retention)
            playbackHistoryRepository?.applyRetentionPolicy()
            historyClearedNotice.value = false
        }
    }

    fun openClearDialog() {
        showClearDialog.value = true
    }

    fun dismissClearDialog() {
        showClearDialog.value = false
    }

    fun confirmClearHistory() {
        viewModelScope.launch {
            playbackHistoryRepository?.clearAllHistory()
            showClearDialog.value = false
            historyClearedNotice.value = true
        }
    }

    companion object {
        fun provideFactory(
            historySettingsRepository: HistorySettingsRepository,
            playbackHistoryRepository: PlaybackHistoryRepository? = null,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    HistorySettingsViewModel(
                        historySettingsRepository = historySettingsRepository,
                        playbackHistoryRepository = playbackHistoryRepository,
                    )
                }
            }
        }
    }
}
