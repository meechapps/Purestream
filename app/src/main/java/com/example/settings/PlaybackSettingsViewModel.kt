package com.example.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.settings.data.BufferSizePreset
import com.example.settings.data.PlaybackSettings
import com.example.settings.data.PlaybackSettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PlaybackSettingsViewModel(
    private val playbackSettingsRepository: PlaybackSettingsRepository,
) : ViewModel() {

    val settings: StateFlow<PlaybackSettings> = playbackSettingsRepository.settings
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = PlaybackSettings(),
        )

    fun setBufferSize(preset: BufferSizePreset) {
        viewModelScope.launch {
            playbackSettingsRepository.setBufferSize(preset)
        }
    }

    fun setCustomUserAgent(userAgent: String) {
        viewModelScope.launch {
            playbackSettingsRepository.setCustomUserAgent(userAgent)
        }
    }

    fun setPreferredSubtitleLanguage(lang: String) {
        viewModelScope.launch {
            playbackSettingsRepository.setPreferredSubtitleLanguage(lang)
        }
    }

    companion object {
        fun provideFactory(
            playbackSettingsRepository: PlaybackSettingsRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    PlaybackSettingsViewModel(playbackSettingsRepository)
                }
            }
        }
    }
}
