package com.example.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.settings.data.AppearanceSettings
import com.example.settings.data.AppearanceSettingsRepository
import com.example.settings.data.MAX_SIDE_PANEL_OPACITY_PERCENT
import com.example.settings.data.MIN_SIDE_PANEL_OPACITY_PERCENT
import com.example.settings.data.STEP_SIDE_PANEL_OPACITY_PERCENT
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AppearanceSettingsViewModel(
    private val appearanceSettingsRepository: AppearanceSettingsRepository,
) : ViewModel() {

    val settings: StateFlow<AppearanceSettings> = appearanceSettingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppearanceSettings(),
    )

    fun setSidePanelOpacityPercent(percent: Int) {
        viewModelScope.launch {
            appearanceSettingsRepository.setSidePanelOpacityPercent(percent)
        }
    }

    fun stepSidePanelOpacity(deltaPercent: Int) {
        val current = settings.value.sidePanelOpacityPercent
        val target = (current + deltaPercent)
            .coerceIn(MIN_SIDE_PANEL_OPACITY_PERCENT, MAX_SIDE_PANEL_OPACITY_PERCENT)
        setSidePanelOpacityPercent(target)
    }

    fun resetDefaults() {
        viewModelScope.launch {
            appearanceSettingsRepository.setSidePanelOpacityPercent(85)
        }
    }

    companion object {
        const val STEP_PERCENT = STEP_SIDE_PANEL_OPACITY_PERCENT

        fun provideFactory(
            appearanceSettingsRepository: AppearanceSettingsRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    AppearanceSettingsViewModel(
                        appearanceSettingsRepository = appearanceSettingsRepository,
                    )
                }
            }
        }
    }
}
