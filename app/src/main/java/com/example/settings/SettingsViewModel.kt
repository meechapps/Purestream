package com.example.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.playlists.data.PlaylistRepository
import com.example.settings.data.PlaybackSettings
import com.example.settings.data.PlaybackSettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class SettingsUiState(
    val playlistCount: Int = 0,
    val playbackSettings: PlaybackSettings = PlaybackSettings(),
)

class SettingsViewModel(
    playlistRepository: PlaylistRepository,
    playbackSettingsRepository: PlaybackSettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        playlistRepository.playlistCount,
        playbackSettingsRepository.settings,
    ) { playlistCount, playbackSettings ->
        SettingsUiState(
            playlistCount = playlistCount,
            playbackSettings = playbackSettings,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState(),
    )

    companion object {
        fun provideFactory(
            playlistRepository: PlaylistRepository,
            playbackSettingsRepository: PlaybackSettingsRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    SettingsViewModel(
                        playlistRepository = playlistRepository,
                        playbackSettingsRepository = playbackSettingsRepository,
                    )
                }
            }
        }
    }
}
