package com.example.settings

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.guide.data.GuideRepository
import com.example.guide.data.GuideSyncStatus
import com.example.guide.data.GuideWorkScheduler
import com.example.settings.data.GuideSettings
import com.example.settings.data.GuideSettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GuideSettingsUiState(
    val settings: GuideSettings = GuideSettings(),
    val syncStatus: GuideSyncStatus = GuideSyncStatus(),
    val totalGuideChannels: Int = 0,
    val totalProgrammes: Int = 0,
)

class GuideSettingsViewModel(
    private val appContext: Context,
    private val guideSettingsRepository: GuideSettingsRepository,
    private val guideRepository: GuideRepository,
) : ViewModel() {

    val uiState: StateFlow<GuideSettingsUiState> = combine(
        guideSettingsRepository.settings,
        guideRepository.syncStatus,
        guideRepository.totalGuideChannelCount,
        guideRepository.totalProgrammeCount,
    ) { settings, syncStatus, channelCount, programmeCount ->
        GuideSettingsUiState(
            settings = settings,
            syncStatus = syncStatus,
            totalGuideChannels = channelCount,
            totalProgrammes = programmeCount,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = GuideSettingsUiState(),
    )

    fun setTimeShiftHours(hours: Int) {
        viewModelScope.launch {
            guideSettingsRepository.setTimeShiftHours(hours)
        }
    }

    fun setRowSize(rowSize: com.example.settings.data.GuideRowSize) {
        viewModelScope.launch {
            guideSettingsRepository.setRowSize(rowSize)
        }
    }

    fun refreshGuide() {
        GuideWorkScheduler.enqueueImmediateSync(appContext)
    }

    fun clearError() {
        guideRepository.clearSyncError()
    }

    companion object {
        fun provideFactory(
            appContext: Context,
            guideSettingsRepository: GuideSettingsRepository,
            guideRepository: GuideRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    GuideSettingsViewModel(
                        appContext = appContext.applicationContext,
                        guideSettingsRepository = guideSettingsRepository,
                        guideRepository = guideRepository,
                    )
                }
            }
        }
    }
}
