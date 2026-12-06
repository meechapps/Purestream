package com.example.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.guide.data.GuideRepository
import com.example.playlists.data.PlaylistRepository
import com.example.settings.data.AssistantSettings
import com.example.settings.data.AssistantSettingsRepository
import com.example.settings.data.GuideSettings
import com.example.settings.data.GuideSettingsRepository
import com.example.settings.data.PlaybackSettings
import com.example.settings.data.PlaybackSettingsRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val playlistCount: Int = 0,
    val playbackSettings: PlaybackSettings = PlaybackSettings(),
    val guideSettings: GuideSettings = GuideSettings(),
    val guideProgrammeCount: Int = 0,
    val assistantSettings: AssistantSettings = AssistantSettings(),
)

class SettingsViewModel(
    playlistRepository: PlaylistRepository,
    playbackSettingsRepository: PlaybackSettingsRepository,
    guideSettingsRepository: GuideSettingsRepository,
    guideRepository: GuideRepository,
    private val assistantSettingsRepository: AssistantSettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<SettingsUiState> = combine(
        playlistRepository.playlistCount,
        playbackSettingsRepository.settings,
        guideSettingsRepository.settings,
        guideRepository.totalProgrammeCount,
        assistantSettingsRepository.settings,
    ) { playlistCount, playbackSettings, guideSettings, guideProgrammeCount, assistantSettings ->
        SettingsUiState(
            playlistCount = playlistCount,
            playbackSettings = playbackSettings,
            guideSettings = guideSettings,
            guideProgrammeCount = guideProgrammeCount,
            assistantSettings = assistantSettings,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState(),
    )

    fun setAssistantEnabled(enabled: Boolean) {
        viewModelScope.launch {
            assistantSettingsRepository.setEnabled(enabled)
        }
    }

    companion object {
        fun provideFactory(
            playlistRepository: PlaylistRepository,
            playbackSettingsRepository: PlaybackSettingsRepository,
            guideSettingsRepository: GuideSettingsRepository,
            guideRepository: GuideRepository,
            assistantSettingsRepository: AssistantSettingsRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    SettingsViewModel(
                        playlistRepository = playlistRepository,
                        playbackSettingsRepository = playbackSettingsRepository,
                        guideSettingsRepository = guideSettingsRepository,
                        guideRepository = guideRepository,
                        assistantSettingsRepository = assistantSettingsRepository,
                    )
                }
            }
        }
    }
}
