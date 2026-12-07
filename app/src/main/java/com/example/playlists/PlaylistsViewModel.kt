package com.example.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistType
import com.example.guide.data.GuideRepository
import com.example.guide.data.GuideSyncStatus
import com.example.guide.data.PlaylistGuideStats
import com.example.playlists.data.PlaylistImportStatus
import com.example.playlists.data.PlaylistRepository
import com.example.vod.data.ProviderVodRepository
import com.example.vod.data.ProviderVodSyncStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaylistsUiState(
    val playlists: List<PlaylistEntity> = emptyList(),
    val importStatus: PlaylistImportStatus = PlaylistImportStatus(),
    val guideSyncStatus: GuideSyncStatus = GuideSyncStatus(),
    val providerSyncStatus: ProviderVodSyncStatus = ProviderVodSyncStatus(),
    val playlistGuideStats: Map<Long, PlaylistGuideStats> = emptyMap(),
)

class PlaylistsViewModel(
    private val playlistRepository: PlaylistRepository,
    private val guideRepository: GuideRepository,
    private val providerVodRepository: ProviderVodRepository? = null,
) : ViewModel() {

    private val emptyProviderStatus = MutableStateFlow(ProviderVodSyncStatus())

    val uiState: StateFlow<PlaylistsUiState> = combine(
        playlistRepository.playlists,
        playlistRepository.importStatus,
        guideRepository.syncStatus,
        providerVodRepository?.syncStatus ?: emptyProviderStatus,
        guideRepository.observePlaylistGuideStats(),
    ) { playlists, status, guideStatus, providerStatus, guideStats ->
        PlaylistsUiState(
            playlists = playlists,
            importStatus = status,
            guideSyncStatus = guideStatus,
            providerSyncStatus = providerStatus,
            playlistGuideStats = guideStats,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PlaylistsUiState(),
    )

    fun addM3uPlaylist(name: String, url: String, customEpgUrl: String = "") {
        viewModelScope.launch {
            val result = playlistRepository.addM3uPlaylist(
                name = name,
                url = url,
                customEpgUrl = customEpgUrl,
            )
            if (result.isSuccess) {
                guideRepository.refreshAllGuides()
            }
        }
    }

    fun addXtreamPlaylist(
        name: String,
        serverUrl: String,
        username: String,
        password: String,
        customEpgUrl: String = "",
    ) {
        viewModelScope.launch {
            val result = playlistRepository.addXtreamPlaylist(
                name = name,
                serverUrl = serverUrl,
                username = username,
                password = password,
                customEpgUrl = customEpgUrl,
            )
            if (result.isSuccess) {
                launch { guideRepository.refreshAllGuides() }
                launch { providerVodRepository?.refreshIfStale() }
            }
        }
    }

    fun refreshPlaylist(playlistId: Long) {
        viewModelScope.launch {
            val result = playlistRepository.refreshPlaylist(playlistId)
            if (result.isSuccess) {
                launch { guideRepository.refreshGuideForPlaylist(playlistId) }
                val isXtream = uiState.value.playlists.firstOrNull { it.id == playlistId }?.type == PlaylistType.XTREAM.name
                if (isXtream) {
                    launch { providerVodRepository?.refreshProviderLibraryForPlaylist(playlistId) }
                }
            }
        }
    }

    fun refreshGuideForPlaylist(playlistId: Long) {
        viewModelScope.launch {
            guideRepository.refreshGuideForPlaylist(playlistId)
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            playlistRepository.renamePlaylist(playlistId, newName)
        }
    }

    fun updateCustomEpgUrl(playlistId: Long, customEpgUrl: String) {
        viewModelScope.launch {
            val result = playlistRepository.updateCustomEpgUrl(playlistId, customEpgUrl)
            if (result.isSuccess) {
                guideRepository.refreshGuideForPlaylist(playlistId)
            }
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistRepository.deletePlaylist(playlistId)
            guideRepository.recomputeAllChannelMatches()
        }
    }

    fun clearError() {
        playlistRepository.clearError()
        guideRepository.clearSyncError()
        providerVodRepository?.clearSyncError()
    }

    companion object {
        fun provideFactory(
            playlistRepository: PlaylistRepository,
            guideRepository: GuideRepository,
            providerVodRepository: ProviderVodRepository? = null,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    PlaylistsViewModel(
                        playlistRepository = playlistRepository,
                        guideRepository = guideRepository,
                        providerVodRepository = providerVodRepository,
                    )
                }
            }
        }
    }
}
