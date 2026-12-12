package com.example.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.addons.data.AddonRepository
import com.example.guide.data.GuideRepository
import com.example.live.data.ChannelRepository
import com.example.playlists.data.PlaylistRepository
import com.example.settings.data.AppearanceSettings
import com.example.settings.data.AppearanceSettingsRepository
import com.example.settings.data.AssistantSettings
import com.example.settings.data.AssistantSettingsRepository
import com.example.settings.data.DeveloperSettings
import com.example.settings.data.DeveloperSettingsRepository
import com.example.settings.data.GuideSettings
import com.example.settings.data.GuideSettingsRepository
import com.example.settings.data.HistorySettings
import com.example.settings.data.HistorySettingsRepository
import com.example.settings.data.PlaybackSettings
import com.example.settings.data.PlaybackSettingsRepository
import com.example.streaming.StreamingServerConnectionState
import com.example.streaming.StreamingServerRepository
import com.example.vpn.WarpVpnRepository
import com.example.vpn.WarpVpnState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val playlistCount: Int = 0,
    val addonCount: Int = 0,
    val playbackSettings: PlaybackSettings = PlaybackSettings(),
    val guideSettings: GuideSettings = GuideSettings(),
    val guideProgrammeCount: Int = 0,
    val appearanceSettings: AppearanceSettings = AppearanceSettings(),
    val historySettings: HistorySettings = HistorySettings(),
    val assistantSettings: AssistantSettings = AssistantSettings(),
    val developerSettings: DeveloperSettings = DeveloperSettings(),
    val hiddenChannelCount: Int = 0,
    val isAssistantConfigured: Boolean = true,
    val streamingServerState: StreamingServerConnectionState = StreamingServerConnectionState(),
    val warpVpnState: WarpVpnState = WarpVpnState(),
)

class SettingsViewModel(
    playlistRepository: PlaylistRepository,
    addonRepository: AddonRepository,
    playbackSettingsRepository: PlaybackSettingsRepository,
    guideSettingsRepository: GuideSettingsRepository,
    guideRepository: GuideRepository,
    private val assistantSettingsRepository: AssistantSettingsRepository,
    private val developerSettingsRepository: DeveloperSettingsRepository? = null,
    private val channelRepository: ChannelRepository? = null,
    private val appearanceSettingsRepository: AppearanceSettingsRepository? = null,
    private val streamingServerRepository: StreamingServerRepository? = null,
    private val warpVpnRepository: WarpVpnRepository? = null,
    private val historySettingsRepository: HistorySettingsRepository? = null,
    private val isAssistantConfigured: Boolean = true,
) : ViewModel() {

    private val coreCountsFlow = combine(
        playlistRepository.playlistCount,
        addonRepository.addonCount,
        guideRepository.totalProgrammeCount,
        channelRepository?.hiddenChannelCount ?: flowOf(0),
    ) { playlistCount, addonCount, guideProgrammeCount, hiddenChannelCount ->
        CoreCountsSnapshot(playlistCount, addonCount, guideProgrammeCount, hiddenChannelCount)
    }

    private val extraSettingsFlow = combine(
        developerSettingsRepository?.settings ?: flowOf(DeveloperSettings()),
        appearanceSettingsRepository?.settings ?: flowOf(AppearanceSettings()),
        streamingServerRepository?.connectionState ?: flowOf(StreamingServerConnectionState()),
        warpVpnRepository?.vpnState ?: flowOf(WarpVpnState()),
        historySettingsRepository?.settings ?: flowOf(HistorySettings()),
    ) { developerSettings, appearanceSettings, streamingServerState, warpVpnState, historySettings ->
        ExtraSettingsSnapshot(
            developerSettings = developerSettings,
            appearanceSettings = appearanceSettings,
            streamingServerState = streamingServerState,
            warpVpnState = warpVpnState,
            historySettings = historySettings,
        )
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        coreCountsFlow,
        playbackSettingsRepository.settings,
        guideSettingsRepository.settings,
        assistantSettingsRepository.settings,
        extraSettingsFlow,
    ) { counts, playbackSettings, guideSettings, assistantSettings, extra ->
        SettingsUiState(
            playlistCount = counts.playlistCount,
            addonCount = counts.addonCount,
            playbackSettings = playbackSettings,
            guideSettings = guideSettings,
            guideProgrammeCount = counts.guideProgrammeCount,
            appearanceSettings = extra.appearanceSettings,
            historySettings = extra.historySettings,
            assistantSettings = assistantSettings,
            developerSettings = extra.developerSettings,
            hiddenChannelCount = counts.hiddenChannelCount,
            isAssistantConfigured = isAssistantConfigured,
            streamingServerState = extra.streamingServerState,
            warpVpnState = extra.warpVpnState,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState(isAssistantConfigured = isAssistantConfigured),
    )

    fun setAssistantEnabled(enabled: Boolean) {
        viewModelScope.launch {
            assistantSettingsRepository.setEnabled(enabled)
        }
    }

    fun setForceTvMode(forced: Boolean) {
        viewModelScope.launch {
            developerSettingsRepository?.setForceTvMode(forced)
        }
    }

    fun setShowFocusDebug(enabled: Boolean) {
        viewModelScope.launch {
            developerSettingsRepository?.setShowFocusDebug(enabled)
        }
    }

    fun unhideAllChannels() {
        viewModelScope.launch {
            channelRepository?.unhideAllChannels()
        }
    }

    private data class CoreCountsSnapshot(
        val playlistCount: Int,
        val addonCount: Int,
        val guideProgrammeCount: Int,
        val hiddenChannelCount: Int,
    )

    private data class ExtraSettingsSnapshot(
        val developerSettings: DeveloperSettings,
        val appearanceSettings: AppearanceSettings,
        val streamingServerState: StreamingServerConnectionState,
        val warpVpnState: WarpVpnState,
        val historySettings: HistorySettings,
    )

    companion object {
        fun provideFactory(
            playlistRepository: PlaylistRepository,
            addonRepository: AddonRepository,
            playbackSettingsRepository: PlaybackSettingsRepository,
            guideSettingsRepository: GuideSettingsRepository,
            guideRepository: GuideRepository,
            assistantSettingsRepository: AssistantSettingsRepository,
            developerSettingsRepository: DeveloperSettingsRepository? = null,
            channelRepository: ChannelRepository? = null,
            appearanceSettingsRepository: AppearanceSettingsRepository? = null,
            streamingServerRepository: StreamingServerRepository? = null,
            warpVpnRepository: WarpVpnRepository? = null,
            historySettingsRepository: HistorySettingsRepository? = null,
            isAssistantConfigured: Boolean = true,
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
                        developerSettingsRepository = developerSettingsRepository,
                        channelRepository = channelRepository,
                        appearanceSettingsRepository = appearanceSettingsRepository,
                        streamingServerRepository = streamingServerRepository,
                        warpVpnRepository = warpVpnRepository,
                        historySettingsRepository = historySettingsRepository,
                        isAssistantConfigured = isAssistantConfigured,
                    )
                }
            }
        }
    }
}
