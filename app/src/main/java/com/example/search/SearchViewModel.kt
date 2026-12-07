package com.example.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.addons.data.StremioMetaItem
import com.example.core.database.ChannelEntity
import com.example.guide.data.ChannelNowNext
import com.example.guide.data.GuideRepository
import com.example.guide.data.GuideSearchProgrammeResult
import com.example.live.data.ChannelRepository
import com.example.settings.data.GuideSettingsRepository
import com.example.vod.data.VodRepository
import com.example.vod.data.VodSourceFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

enum class SearchFilter {
    ALL,
    CHANNELS,
    GUIDE,
    VOD,
}

sealed interface SearchResultItem {
    val stableKey: String

    data class ChannelResult(
        val channel: ChannelEntity,
        val nowNext: ChannelNowNext?,
    ) : SearchResultItem {
        override val stableKey: String = "ch_${channel.id}"
    }

    data class GuideResult(
        val programme: GuideSearchProgrammeResult,
        val channelLogoUrl: String,
        val isAiringNow: Boolean,
    ) : SearchResultItem {
        override val stableKey: String =
            "guide_${programme.channelId}_${programme.startTimeMs}_${programme.title}"
    }

    data class VodResult(
        val item: StremioMetaItem,
    ) : SearchResultItem {
        override val stableKey: String = "vod_${item.type}_${item.id}_${item.sourceLabel}"
    }
}

data class SearchUiState(
    val query: String = "",
    val selectedFilter: SearchFilter = SearchFilter.ALL,
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val channelResults: List<SearchResultItem.ChannelResult> = emptyList(),
    val guideResults: List<SearchResultItem.GuideResult> = emptyList(),
    val vodResults: List<SearchResultItem.VodResult> = emptyList(),
) {
    val displayedResults: List<SearchResultItem>
        get() = when (selectedFilter) {
            SearchFilter.ALL -> channelResults + guideResults + vodResults
            SearchFilter.CHANNELS -> channelResults
            SearchFilter.GUIDE -> guideResults
            SearchFilter.VOD -> vodResults
        }
}

class SearchViewModel(
    private val channelRepository: ChannelRepository,
    private val guideRepository: GuideRepository,
    private val guideSettingsRepository: GuideSettingsRepository,
    private val vodRepository: VodRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChange(newQuery: String) {
        if (_uiState.value.query == newQuery) return
        _uiState.update { it.copy(query = newQuery) }
        scheduleSearch(immediate = false)
    }

    fun clearQuery() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                query = "",
                isSearching = false,
                hasSearched = false,
                channelResults = emptyList(),
                guideResults = emptyList(),
                vodResults = emptyList(),
            )
        }
    }

    fun selectFilter(filter: SearchFilter) {
        if (_uiState.value.selectedFilter == filter) return
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun submitSearch() {
        scheduleSearch(immediate = true)
    }

    private fun scheduleSearch(immediate: Boolean) {
        val cleanQuery = _uiState.value.query.trim()
        searchJob?.cancel()
        if (cleanQuery.isEmpty()) {
            _uiState.update {
                it.copy(
                    isSearching = false,
                    hasSearched = false,
                    channelResults = emptyList(),
                    guideResults = emptyList(),
                    vodResults = emptyList(),
                )
            }
            return
        }

        searchJob = viewModelScope.launch {
            if (!immediate) {
                delay(280L)
            }
            _uiState.update { it.copy(isSearching = true) }
            val nowMs = System.currentTimeMillis()
            val timeShiftHours = runCatching {
                guideSettingsRepository.getSettings().timeShiftHours
            }.getOrDefault(0)

            val (channels, guideHits, vodItems) = supervisorScope {
                val channelsDeferred = async {
                    runCatching {
                        val found = channelRepository.searchChannelEntities(cleanQuery, limit = 25)
                        val nowNextMap = if (found.isNotEmpty()) {
                            runCatching {
                                guideRepository.getNowNextForChannels(
                                    channels = found,
                                    nowMs = nowMs,
                                    timeShiftHours = timeShiftHours,
                                )
                            }.getOrDefault(emptyMap())
                        } else {
                            emptyMap()
                        }
                        found.map { ch ->
                            SearchResultItem.ChannelResult(
                                channel = ch,
                                nowNext = nowNextMap[ch.id],
                            )
                        }
                    }.getOrDefault(emptyList())
                }

                val guideDeferred = async {
                    runCatching {
                        val hits = guideRepository.searchGuide(
                            query = cleanQuery,
                            hoursAhead = 24,
                            nowMs = nowMs,
                            limit = 25,
                        )
                        val channelsById = channelRepository.getChannelsByIds(hits.map { it.channelId })
                        hits.map { hit ->
                            SearchResultItem.GuideResult(
                                programme = hit,
                                channelLogoUrl = channelsById[hit.channelId]?.logoUrl.orEmpty(),
                                isAiringNow = nowMs in hit.startTimeMs until hit.endTimeMs,
                            )
                        }
                    }.getOrDefault(emptyList())
                }

                val vodDeferred = async {
                    runCatching {
                        vodRepository.searchCatalogs(
                            query = cleanQuery,
                            sourceFilter = VodSourceFilter.ALL,
                        ).first.map { item ->
                            SearchResultItem.VodResult(item = item)
                        }
                    }.getOrDefault(emptyList())
                }

                Triple(
                    channelsDeferred.await(),
                    guideDeferred.await(),
                    vodDeferred.await(),
                )
            }

            _uiState.update { state ->
                if (state.query.trim() != cleanQuery) {
                    state
                } else {
                    state.copy(
                        isSearching = false,
                        hasSearched = true,
                        channelResults = channels,
                        guideResults = guideHits,
                        vodResults = vodItems,
                    )
                }
            }
        }
    }

    companion object {
        fun provideFactory(
            channelRepository: ChannelRepository,
            guideRepository: GuideRepository,
            guideSettingsRepository: GuideSettingsRepository,
            vodRepository: VodRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    SearchViewModel(
                        channelRepository = channelRepository,
                        guideRepository = guideRepository,
                        guideSettingsRepository = guideSettingsRepository,
                        vodRepository = vodRepository,
                    )
                }
            }
        }
    }
}
