package com.example.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.database.PlaylistEntity
import com.example.guide.data.GuideRepository
import com.example.guide.data.GuideSyncStatus
import com.example.playlists.data.PlaylistImportStatus
import com.example.playlists.data.PlaylistRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaylistsUiState(
    val playlists: List<PlaylistEntity> = emptyList(),
    val importStatus: PlaylistImportStatus = PlaylistImportStatus(),
    val guideSyncStatus: GuideSyncStatus = GuideSyncStatus(),
)

class PlaylistsViewModel(
    private val playlistRepository: PlaylistRepository,
    private val guideRepository: GuideRepository,
) : ViewModel() {

    val uiState: StateFlow<PlaylistsUiState> = combine(
        playlistRepository.playlists,
        playlistRepository.importStatus,
        guideRepository.syncStatus,
    ) { playlists, status, guideStatus ->
        PlaylistsUiState(
            playlists = playlists,
            importStatus = status,
            guideSyncStatus = guideStatus,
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
                guideRepository.refreshAllGuides()
            }
        }
    }

    fun refreshPlaylist(playlistId: Long) {
        viewModelScope.launch {
            val result = playlistRepository.refreshPlaylist(playlistId)
            if (result.isSuccess) {
                guideRepository.refreshGuideForPlaylist(playlistId)
            }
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
    }

    companion object {
        fun provideFactory(
            playlistRepository: PlaylistRepository,
            guideRepository: GuideRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    PlaylistsViewModel(
                        playlistRepository = playlistRepository,
                        guideRepository = guideRepository,
                    )
                }
            }
        }
    }
}
