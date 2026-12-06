package com.example.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.addons.data.AddonRepository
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
    val addonCount: Int = 0,
    val playbackSettings: PlaybackSettings = PlaybackSettings(),
    val guideSettings: GuideSettings = GuideSettings(),
    val guideProgrammeCount: Int = 0,
    val assistantSettings: AssistantSettings = AssistantSettings(),
)

class SettingsViewModel(
    playlistRepository: PlaylistRepository,
    addonRepository: AddonRepository,
    playbackSettingsRepository: PlaybackSettingsRepository,
    guideSettingsRepository: GuideSettingsRepository,
    guideRepository: GuideRepository,
    private val assistantSettingsRepository: AssistantSettingsRepository,
) : ViewModel() {

    private val coreCountsFlow = combine(
        playlistRepository.playlistCount,
        addonRepository.addonCount,
        guideRepository.totalProgrammeCount,
    ) { playlistCount, addonCount, guideProgrammeCount ->
        Triple(playlistCount, addonCount, guideProgrammeCount)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        coreCountsFlow,
        playbackSettingsRepository.settings,
        guideSettingsRepository.settings,
        assistantSettingsRepository.settings,
    ) { (playlistCount, addonCount, guideProgrammeCount), playbackSettings, guideSettings, assistantSettings ->
        SettingsUiState(
            playlistCount = playlistCount,
            addonCount = addonCount,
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
            addonRepository: AddonRepository,
            playbackSettingsRepository: PlaybackSettingsRepository,
            guideSettingsRepository: GuideSettingsRepository,
            guideRepository: GuideRepository,
            assistantSettingsRepository: AssistantSettingsRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    SettingsViewModel(
                        playlistRepository = playlistRepository,
                        addonRepository = addonRepository,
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
