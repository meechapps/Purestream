package com.example.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.database.GroupOverrideWithStats
import com.example.core.database.PlaylistEntity
import com.example.playlists.data.PlaylistRepository
import com.example.settings.data.GroupMoveDirection
import com.example.settings.data.GroupOverrideRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GroupsSettingsUiState(
    val playlists: List<PlaylistEntity> = emptyList(),
    val selectedPlaylistId: Long? = null,
    val searchQuery: String = "",
    val allGroups: List<GroupOverrideWithStats> = emptyList(),
    val filteredGroups: List<GroupOverrideWithStats> = emptyList(),
    val isLoading: Boolean = false,
)

class GroupsSettingsViewModel(
    private val playlistRepository: PlaylistRepository,
    private val groupOverrideRepository: GroupOverrideRepository,
) : ViewModel() {

    private val _selectedPlaylistId = MutableStateFlow<Long?>(null)
    private val _searchQuery = MutableStateFlow("")

    @OptIn(ExperimentalCoroutinesApi::class)
    val uiState: StateFlow<GroupsSettingsUiState> = combine(
        playlistRepository.playlists,
        _selectedPlaylistId,
        _searchQuery,
    ) { playlists, selectedId, query ->
        Triple(playlists, selectedId, query)
    }.flatMapLatest { (playlists, explicitSelectedId, query) ->
        val activePlaylistId = explicitSelectedId ?: playlists.firstOrNull()?.id
        if (activePlaylistId == null) {
            flowOf(
                GroupsSettingsUiState(
                    playlists = playlists,
                    selectedPlaylistId = null,
                    searchQuery = query,
                    allGroups = emptyList(),
                    filteredGroups = emptyList(),
                ),
            )
        } else {
            groupOverrideRepository.observeGroupsWithStats(activePlaylistId).combine(_searchQuery) { groups, q ->
                val cleanQuery = q.trim()
                val filtered = if (cleanQuery.isEmpty()) {
                    groups
                } else {
                    groups.filter {
                        it.displayName.contains(cleanQuery, ignoreCase = true) ||
                            it.originalGroupName.contains(cleanQuery, ignoreCase = true)
                    }
                }
                GroupsSettingsUiState(
                    playlists = playlists,
                    selectedPlaylistId = activePlaylistId,
                    searchQuery = q,
                    allGroups = groups,
                    filteredGroups = filtered,
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = GroupsSettingsUiState(isLoading = true),
    )

    fun selectPlaylist(playlistId: Long) {
        _selectedPlaylistId.value = playlistId
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun renameGroup(originalGroupName: String, newName: String) {
        val playlistId = uiState.value.selectedPlaylistId ?: return
        viewModelScope.launch {
            groupOverrideRepository.renameGroup(
                playlistId = playlistId,
                originalGroupName = originalGroupName,
                newName = newName,
            )
        }
    }

    fun toggleGroupEnabled(originalGroupName: String, isEnabled: Boolean) {
        val playlistId = uiState.value.selectedPlaylistId ?: return
        viewModelScope.launch {
            groupOverrideRepository.toggleGroupEnabled(
                playlistId = playlistId,
                originalGroupName = originalGroupName,
                isEnabled = isEnabled,
            )
        }
    }

    fun moveGroup(originalGroupName: String, direction: GroupMoveDirection) {
        val playlistId = uiState.value.selectedPlaylistId ?: return
        viewModelScope.launch {
            groupOverrideRepository.moveGroup(
                playlistId = playlistId,
                originalGroupName = originalGroupName,
                direction = direction,
            )
        }
    }

    fun includeAll() {
        val playlistId = uiState.value.selectedPlaylistId ?: return
        viewModelScope.launch {
            groupOverrideRepository.setAllEnabled(playlistId, isEnabled = true)
        }
    }

    fun excludeAll() {
        val playlistId = uiState.value.selectedPlaylistId ?: return
        viewModelScope.launch {
            groupOverrideRepository.setAllEnabled(playlistId, isEnabled = false)
        }
    }

    fun resetToDefaults() {
        val playlistId = uiState.value.selectedPlaylistId ?: return
        viewModelScope.launch {
            groupOverrideRepository.resetToDefaults(playlistId)
        }
    }

    companion object {
        fun provideFactory(
            playlistRepository: PlaylistRepository,
            groupOverrideRepository: GroupOverrideRepository,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                GroupsSettingsViewModel(
                    playlistRepository = playlistRepository,
                    groupOverrideRepository = groupOverrideRepository,
                )
            }
        }
    }
}
