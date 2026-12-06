package com.example.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.database.ChannelEntity
import com.example.core.database.ChannelGroupSummary
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.live.data.ChannelRepository
import com.example.live.data.FAVORITES_GROUP_KEY
import com.example.live.data.RECENTS_GROUP_KEY
import com.example.playlists.data.PlaylistImportStatus
import com.example.playlists.data.PlaylistRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val CHANNEL_PAGE_SIZE = 150

data class LiveChannelsPageState(
    val selectedGroupKey: String? = null,
    val channelSearchQuery: String = "",
    val channels: List<ChannelEntity> = emptyList(),
    val matchingCount: Int = 0,
    val isLoadingPage: Boolean = false,
    val hasMore: Boolean = false,
)

data class LiveUiState(
    val allGroups: List<ChannelGroupSummary> = emptyList(),
    val filteredGroups: List<ChannelGroupSummary> = emptyList(),
    val groupSearchQuery: String = "",
    val totalChannelCount: Int = 0,
    val favoriteCount: Int = 0,
    val recentCount: Int = 0,
    val importStatus: PlaylistImportStatus = PlaylistImportStatus(),
    val pageState: LiveChannelsPageState = LiveChannelsPageState(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class LiveViewModel(
    private val channelRepository: ChannelRepository,
    private val playlistRepository: PlaylistRepository,
) : ViewModel() {

    private val _groupSearchQuery = MutableStateFlow("")
    private val _selectedGroupKey = MutableStateFlow<String?>(null)
    private val _channelSearchQuery = MutableStateFlow("")
    private val _pageState = MutableStateFlow(LiveChannelsPageState())

    private var loadJob: Job? = null

    private val filteredGroupsFlow = _groupSearchQuery
        .debounce(120)
        .distinctUntilChanged()
        .flatMapLatest { query -> channelRepository.observeGroups(query) }

    private val countsFlow = combine(
        channelRepository.totalChannelCount,
        channelRepository.favoriteCount,
        channelRepository.recentCount,
    ) { total, favorites, recents ->
        Triple(total, favorites, recents)
    }

    private val groupSectionFlow = combine(
        channelRepository.groups,
        filteredGroupsFlow,
        countsFlow,
        _groupSearchQuery,
    ) { allGroups, filteredGroups, counts, groupQuery ->
        LiveUiState(
            allGroups = allGroups,
            filteredGroups = filteredGroups,
            groupSearchQuery = groupQuery,
            totalChannelCount = counts.first,
            favoriteCount = counts.second,
            recentCount = counts.third,
        )
    }

    val uiState: StateFlow<LiveUiState> = combine(
        groupSectionFlow,
        playlistRepository.importStatus,
        _pageState,
    ) { groupSection, importStatus, pageState ->
        groupSection.copy(
            importStatus = importStatus,
            pageState = pageState,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LiveUiState(),
    )

    init {
        viewModelScope.launch {
            combine(
                _selectedGroupKey,
                _channelSearchQuery.debounce(180).distinctUntilChanged(),
                countsFlow,
            ) { groupKey, query, _ ->
                groupKey to query
            }.collect { (groupKey, query) ->
                if (groupKey == null) {
                    loadJob?.cancel()
                    _pageState.update {
                        it.copy(
                            selectedGroupKey = null,
                            channels = emptyList(),
                            matchingCount = 0,
                            isLoadingPage = false,
                            hasMore = false,
                        )
                    }
                } else {
                    reloadFromStart(groupKey, query)
                }
            }
        }
    }

    fun onGroupSearchChanged(query: String) {
        _groupSearchQuery.value = query
    }

    fun onChannelSearchChanged(query: String) {
        _channelSearchQuery.value = query
        _pageState.update { it.copy(channelSearchQuery = query) }
    }

    fun selectGroup(groupKey: String) {
        if (_selectedGroupKey.value != groupKey) {
            _channelSearchQuery.value = ""
            _pageState.update {
                it.copy(
                    selectedGroupKey = groupKey,
                    channelSearchQuery = "",
                )
            }
            _selectedGroupKey.value = groupKey
        }
    }

    fun applyExternalSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        _selectedGroupKey.value = ALL_CHANNELS_GROUP_KEY
        _channelSearchQuery.value = clean
        _pageState.update {
            it.copy(
                selectedGroupKey = ALL_CHANNELS_GROUP_KEY,
                channelSearchQuery = clean,
            )
        }
    }

    fun clearSelectedGroup() {
        _channelSearchQuery.value = ""
        _selectedGroupKey.value = null
        _pageState.update {
            LiveChannelsPageState()
        }
    }

    fun toggleFavorite(channelId: Long) {
        viewModelScope.launch {
            val newFavorite = channelRepository.toggleFavorite(channelId)
            _pageState.update { state ->
                val updatedList = if (state.selectedGroupKey == FAVORITES_GROUP_KEY && !newFavorite) {
                    state.channels.filterNot { it.id == channelId }
                } else {
                    state.channels.map { channel ->
                        if (channel.id == channelId) channel.copy(isFavorite = newFavorite) else channel
                    }
                }
                state.copy(channels = updatedList)
            }
        }
    }

    fun loadNextPage() {
        val current = _pageState.value
        val groupKey = current.selectedGroupKey ?: return
        if (current.isLoadingPage || !current.hasMore) return
        if (groupKey == RECENTS_GROUP_KEY) return

        val query = _channelSearchQuery.value
        val offset = current.channels.size

        _pageState.update { it.copy(isLoadingPage = true) }
        loadJob = viewModelScope.launch {
            val nextPage = channelRepository.getChannelsPageForGroupKey(
                groupKey = groupKey,
                query = query,
                limit = CHANNEL_PAGE_SIZE,
                offset = offset,
            )
            _pageState.update { state ->
                if (state.selectedGroupKey != groupKey) {
                    state
                } else {
                    state.copy(
                        channels = state.channels + nextPage,
                        isLoadingPage = false,
                        hasMore = nextPage.size == CHANNEL_PAGE_SIZE,
                    )
                }
            }
        }
    }

    fun clearError() {
        playlistRepository.clearError()
    }

    private fun reloadFromStart(groupKey: String, query: String) {
        loadJob?.cancel()
        _pageState.update {
            it.copy(
                selectedGroupKey = groupKey,
                isLoadingPage = true,
                channels = emptyList(),
                hasMore = false,
            )
        }

        loadJob = viewModelScope.launch {
            val totalMatching = channelRepository.countChannelsMatchingForGroupKey(groupKey, query)
            val firstPage = channelRepository.getChannelsPageForGroupKey(
                groupKey = groupKey,
                query = query,
                limit = CHANNEL_PAGE_SIZE,
                offset = 0,
            )
            _pageState.update { state ->
                if (state.selectedGroupKey != groupKey) {
                    state
                } else {
                    state.copy(
                        channels = firstPage,
                        matchingCount = totalMatching,
                        isLoadingPage = false,
                        hasMore = groupKey != RECENTS_GROUP_KEY && firstPage.size == CHANNEL_PAGE_SIZE,
                    )
                }
            }
        }
    }

    companion object {
        fun provideFactory(
            channelRepository: ChannelRepository,
            playlistRepository: PlaylistRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    LiveViewModel(
                        channelRepository = channelRepository,
                        playlistRepository = playlistRepository,
                    )
                }
            }
        }
    }
}
