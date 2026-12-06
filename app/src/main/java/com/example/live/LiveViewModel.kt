package com.example.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.database.ChannelEntity
import com.example.core.database.ChannelGroupSummary
import com.example.core.database.GuideChannelEntity
import com.example.guide.data.ChannelNowNext
import com.example.guide.data.GuideRepository
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.live.data.ChannelRepository
import com.example.live.data.FAVORITES_GROUP_KEY
import com.example.live.data.RECENTS_GROUP_KEY
import com.example.playlists.data.PlaylistImportStatus
import com.example.playlists.data.PlaylistRepository
import com.example.settings.data.GuideSettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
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
    val nowNextByChannelId: Map<Long, ChannelNowNext> = emptyMap(),
    val currentTimeMs: Long = System.currentTimeMillis(),
    val matchTargetChannel: ChannelEntity? = null,
    val matchCandidates: List<GuideChannelEntity> = emptyList(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class LiveViewModel(
    private val channelRepository: ChannelRepository,
    private val playlistRepository: PlaylistRepository,
    private val guideRepository: GuideRepository,
    private val guideSettingsRepository: GuideSettingsRepository,
) : ViewModel() {

    private val _groupSearchQuery = MutableStateFlow("")
    private val _selectedGroupKey = MutableStateFlow<String?>(null)
    private val _channelSearchQuery = MutableStateFlow("")
    private val _pageState = MutableStateFlow(LiveChannelsPageState())
    private val _nowNextByChannelId = MutableStateFlow<Map<Long, ChannelNowNext>>(emptyMap())
    private val _currentTimeMs = MutableStateFlow(System.currentTimeMillis())
    private val _matchTargetChannel = MutableStateFlow<ChannelEntity?>(null)
    private val _matchCandidates = MutableStateFlow<List<GuideChannelEntity>>(emptyList())
    private val _matchRefreshSignal = MutableStateFlow(0)

    private var loadJob: Job? = null
    private var matchSearchJob: Job? = null

    var savedGroupScrollIndex: Int = 0
        private set
    var savedGroupScrollOffset: Int = 0
        private set
    var savedChannelScrollIndex: Int = 0
        private set
    var savedChannelScrollOffset: Int = 0
        private set

    fun saveGroupScrollPosition(index: Int, offset: Int) {
        savedGroupScrollIndex = index
        savedGroupScrollOffset = offset
    }

    fun saveChannelScrollPosition(index: Int, offset: Int) {
        savedChannelScrollIndex = index
        savedChannelScrollOffset = offset
    }

    private val filteredGroupsFlow = _groupSearchQuery
        .debounce { query -> if (query.isEmpty()) 0L else 120L }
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

    private val guideOverlayFlow = combine(
        _nowNextByChannelId,
        _currentTimeMs,
        _matchTargetChannel,
        _matchCandidates,
    ) { nowNext, nowMs, targetChannel, candidates ->
        GuideOverlaySnapshot(
            nowNextByChannelId = nowNext,
            currentTimeMs = nowMs,
            matchTargetChannel = targetChannel,
            matchCandidates = candidates,
        )
    }

    val uiState: StateFlow<LiveUiState> = combine(
        groupSectionFlow,
        playlistRepository.importStatus,
        _pageState,
        guideOverlayFlow,
    ) { groupSection, importStatus, pageState, guideOverlay ->
        groupSection.copy(
            importStatus = importStatus,
            pageState = pageState,
            nowNextByChannelId = guideOverlay.nowNextByChannelId,
            currentTimeMs = guideOverlay.currentTimeMs,
            matchTargetChannel = guideOverlay.matchTargetChannel,
            matchCandidates = guideOverlay.matchCandidates,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LiveUiState(),
    )

    private val tickerFlow = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000L)
        }
    }

    init {
        viewModelScope.launch {
            val debouncedChannelQuery = _channelSearchQuery
                .debounce { query -> if (query.isEmpty()) 0L else 180L }
                .distinctUntilChanged()
            combine(
                _selectedGroupKey,
                debouncedChannelQuery,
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

        viewModelScope.launch {
            combine(
                _pageState.map { it.channels }.distinctUntilChanged(),
                guideSettingsRepository.settings,
                guideRepository.totalProgrammeCount,
                tickerFlow,
                _matchRefreshSignal,
            ) { channels, guideSettings, _, nowMs, _ ->
                Triple(channels, guideSettings.timeShiftHours, nowMs)
            }.collect { (channels, timeShiftHours, nowMs) ->
                _currentTimeMs.value = nowMs
                if (channels.isEmpty()) {
                    _nowNextByChannelId.value = emptyMap()
                } else {
                    _nowNextByChannelId.value = guideRepository.getNowNextForChannels(
                        channels = channels,
                        nowMs = nowMs,
                        timeShiftHours = timeShiftHours,
                    )
                }
            }
        }
    }

    fun onGroupSearchChanged(query: String) {
        if (_groupSearchQuery.value != query) {
            savedGroupScrollIndex = 0
            savedGroupScrollOffset = 0
        }
        _groupSearchQuery.value = query
    }

    fun onChannelSearchChanged(query: String) {
        if (_channelSearchQuery.value != query) {
            savedChannelScrollIndex = 0
            savedChannelScrollOffset = 0
        }
        _channelSearchQuery.value = query
        _pageState.update { it.copy(channelSearchQuery = query) }
    }

    fun selectGroup(groupKey: String) {
        if (_selectedGroupKey.value != groupKey) {
            savedChannelScrollIndex = 0
            savedChannelScrollOffset = 0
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
        savedChannelScrollIndex = 0
        savedChannelScrollOffset = 0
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
        savedChannelScrollIndex = 0
        savedChannelScrollOffset = 0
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

    fun hideChannel(channelId: Long) {
        viewModelScope.launch {
            channelRepository.setHidden(channelId = channelId, isHidden = true)
            _pageState.update { state ->
                val wasPresent = state.channels.any { it.id == channelId }
                state.copy(
                    channels = state.channels.filterNot { it.id == channelId },
                    matchingCount = if (wasPresent) (state.matchingCount - 1).coerceAtLeast(0) else state.matchingCount,
                )
            }
        }
    }

    fun openMatchPicker(channel: ChannelEntity) {
        _matchTargetChannel.value = channel
        searchGuideChannels("")
    }

    fun dismissMatchPicker() {
        matchSearchJob?.cancel()
        _matchTargetChannel.value = null
        _matchCandidates.value = emptyList()
    }

    fun searchGuideChannels(query: String) {
        val target = _matchTargetChannel.value ?: return
        matchSearchJob?.cancel()
        matchSearchJob = viewModelScope.launch {
            _matchCandidates.value = guideRepository.searchGuideChannelsForPicker(
                preferredPlaylistId = target.playlistId,
                query = query,
            )
        }
    }

    fun selectManualGuideMatch(channelId: Long, guideChannel: GuideChannelEntity?) {
        viewModelScope.launch {
            guideRepository.setManualChannelMatch(channelId = channelId, guideChannel = guideChannel)
            val updated = channelRepository.getChannelById(channelId)
            if (updated != null) {
                _pageState.update { state ->
                    state.copy(
                        channels = state.channels.map { existing ->
                            if (existing.id == channelId) updated else existing
                        },
                    )
                }
            }
            _matchRefreshSignal.update { it + 1 }
            dismissMatchPicker()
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

    private data class GuideOverlaySnapshot(
        val nowNextByChannelId: Map<Long, ChannelNowNext>,
        val currentTimeMs: Long,
        val matchTargetChannel: ChannelEntity?,
        val matchCandidates: List<GuideChannelEntity>,
    )

    companion object {
        fun provideFactory(
            channelRepository: ChannelRepository,
            playlistRepository: PlaylistRepository,
            guideRepository: GuideRepository,
            guideSettingsRepository: GuideSettingsRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    LiveViewModel(
                        channelRepository = channelRepository,
                        playlistRepository = playlistRepository,
                        guideRepository = guideRepository,
                        guideSettingsRepository = guideSettingsRepository,
                    )
                }
            }
        }
    }
}
