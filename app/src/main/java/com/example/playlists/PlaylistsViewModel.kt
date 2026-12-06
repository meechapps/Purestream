package com.example.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.database.PlaylistEntity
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
)

class PlaylistsViewModel(
    private val playlistRepository: PlaylistRepository,
) : ViewModel() {

    val uiState: StateFlow<PlaylistsUiState> = combine(
        playlistRepository.playlists,
        playlistRepository.importStatus,
    ) { playlists, status ->
        PlaylistsUiState(
            playlists = playlists,
            importStatus = status,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PlaylistsUiState(),
    )

    fun addM3uPlaylist(name: String, url: String) {
        viewModelScope.launch {
            playlistRepository.addM3uPlaylist(name = name, url = url)
        }
    }

    fun addXtreamPlaylist(
        name: String,
        serverUrl: String,
        username: String,
        password: String,
    ) {
        viewModelScope.launch {
            playlistRepository.addXtreamPlaylist(
                name = name,
                serverUrl = serverUrl,
                username = username,
                password = password,
            )
        }
    }

    fun refreshPlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistRepository.refreshPlaylist(playlistId)
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch {
            playlistRepository.renamePlaylist(playlistId, newName)
        }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            playlistRepository.deletePlaylist(playlistId)
        }
    }

    fun clearError() {
        playlistRepository.clearError()
    }

    companion object {
        fun provideFactory(playlistRepository: PlaylistRepository): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    PlaylistsViewModel(playlistRepository)
                }
            }
        }
    }
}
