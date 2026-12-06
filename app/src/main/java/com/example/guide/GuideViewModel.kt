package com.example.guide

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.core.database.ChannelEntity
import com.example.core.database.GuideChannelEntity
import com.example.guide.data.ChannelMatcher
import com.example.guide.data.DisplayProgramme
import com.example.guide.data.GuideRepository
import com.example.guide.data.GuideSyncStatus
import com.example.guide.data.GuideWorkScheduler
import com.example.live.data.ChannelRepository
import com.example.settings.data.GuideSettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val GUIDE_CHANNELS_PAGE_SIZE = 50
private const val HOUR_MS = 3_600_000L
private const val HALF_HOUR_MS = 1_800_000L
private const val TIMELINE_DURATION_HOURS = 12L

data class GuideUiState(
    val searchQuery: String = "",
    val matchedOnly: Boolean = false,
    val channels: List<ChannelEntity> = emptyList(),
    val matchingCount: Int = 0,
    val isLoadingChannels: Boolean = false,
    val hasMoreChannels: Boolean = false,
    val timelineStartMs: Long = 0L,
    val timelineDurationHours: Long = TIMELINE_DURATION_HOURS,
    val programmesByChannelId: Map<Long, List<DisplayProgramme>> = emptyMap(),
    val currentTimeMs: Long = System.currentTimeMillis(),
    val jumpToNowTrigger: Long = 0L,
    val selectedProgrammeChannel: ChannelEntity? = null,
    val selectedProgramme: DisplayProgramme? = null,
    val matchTargetChannel: ChannelEntity? = null,
    val matchCandidates: List<GuideChannelEntity> = emptyList(),
    val syncStatus: GuideSyncStatus = GuideSyncStatus(),
    val timeShiftHours: Int = 0,
)

class GuideViewModel(
    private val appContext: Context,
    private val channelRepository: ChannelRepository,
    private val guideRepository: GuideRepository,
    private val guideSettingsRepository: GuideSettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        GuideUiState(
            timelineStartMs = calculateInitialTimelineStart(System.currentTimeMillis()),
        ),
    )
    val uiState: StateFlow<GuideUiState> = _uiState.asStateFlow()

    private var channelLoadJob: Job? = null
    private var programmeLoadJob: Job? = null
    private var matchSearchJob: Job? = null

    init {
        // Observe sync status
        viewModelScope.launch {
            guideRepository.syncStatus.collect { status ->
                _uiState.update { it.copy(syncStatus = status) }
            }
        }

        // Observe guide settings and refresh programmes when shift changes
        viewModelScope.launch {
            guideSettingsRepository.settings.collect { settings ->
                _uiState.update { it.copy(timeShiftHours = settings.timeShiftHours) }
                reloadProgrammesForCurrentChannels()
            }
        }

        // Observe when new programmes are imported to reload programmes
        viewModelScope.launch {
            guideRepository.totalProgrammeCount.collect {
                reloadProgrammesForCurrentChannels()
            }
        }

        // 30s ticker to update currentTimeMs
        viewModelScope.launch {
            while (isActive) {
                delay(30_000L)
                _uiState.update { it.copy(currentTimeMs = System.currentTimeMillis()) }
            }
        }

        reloadChannels(resetScroll = true)
    }

    fun onSearchQueryChange(query: String) {
        if (_uiState.value.searchQuery == query) return
        _uiState.update { it.copy(searchQuery = query) }
        reloadChannels(resetScroll = true)
    }

    fun onToggleMatchedOnly() {
        _uiState.update { it.copy(matchedOnly = !it.matchedOnly) }
        reloadChannels(resetScroll = true)
    }

    fun loadMoreChannels() {
        val state = _uiState.value
        if (state.isLoadingChannels || !state.hasMoreChannels) return
        val offset = state.channels.size
        _uiState.update { it.copy(isLoadingChannels = true) }

        channelLoadJob?.cancel()
        channelLoadJob = viewModelScope.launch {
            val nextPage = guideRepository.getGuideOrderedChannelsPage(
                query = state.searchQuery,
                matchedOnly = state.matchedOnly,
                limit = GUIDE_CHANNELS_PAGE_SIZE,
                offset = offset,
            )
            val updatedChannels = state.channels + nextPage
            _uiState.update { current ->
                current.copy(
                    channels = updatedChannels,
                    isLoadingChannels = false,
                    hasMoreChannels = nextPage.size == GUIDE_CHANNELS_PAGE_SIZE,
                )
            }
            loadProgrammesForChannels(updatedChannels)
        }
    }

    fun jumpToNow() {
        val nowMs = System.currentTimeMillis()
        val newStart = calculateInitialTimelineStart(nowMs)
        _uiState.update {
            it.copy(
                timelineStartMs = newStart,
                currentTimeMs = nowMs,
                jumpToNowTrigger = it.jumpToNowTrigger + 1,
            )
        }
        reloadProgrammesForCurrentChannels()
    }

    fun shiftTimeline(deltaHours: Long) {
        val currentStart = _uiState.value.timelineStartMs
        val nowMs = System.currentTimeMillis()
        val minAllowed = nowMs - 12L * HOUR_MS
        val maxAllowed = nowMs + 6L * 24L * HOUR_MS
        val target = (currentStart + deltaHours * HOUR_MS).coerceIn(minAllowed, maxAllowed)

        _uiState.update { it.copy(timelineStartMs = target) }
        reloadProgrammesForCurrentChannels()
    }

    fun refreshGuide() {
        GuideWorkScheduler.enqueueImmediateSync(appContext)
    }

    fun clearSyncError() {
        guideRepository.clearSyncError()
    }

    fun selectProgramme(channel: ChannelEntity, programme: DisplayProgramme) {
        _uiState.update {
            it.copy(
                selectedProgrammeChannel = channel,
                selectedProgramme = programme,
            )
        }
    }

    fun dismissProgrammeDetails() {
        _uiState.update {
            it.copy(
                selectedProgrammeChannel = null,
                selectedProgramme = null,
            )
        }
    }

    fun openMatchPicker(channel: ChannelEntity) {
        _uiState.update {
            it.copy(
                matchTargetChannel = channel,
                matchCandidates = emptyList(),
            )
        }
        searchGuideChannels("")
    }

    fun dismissMatchPicker() {
        matchSearchJob?.cancel()
        _uiState.update {
            it.copy(
                matchTargetChannel = null,
                matchCandidates = emptyList(),
            )
        }
    }

    fun searchGuideChannels(query: String) {
        val target = _uiState.value.matchTargetChannel ?: return
        matchSearchJob?.cancel()
        matchSearchJob = viewModelScope.launch {
            val candidates = guideRepository.searchGuideChannelsForPicker(
                preferredPlaylistId = target.playlistId,
                query = query,
                limit = 60,
            )
            _uiState.update { it.copy(matchCandidates = candidates) }
        }
    }

    fun selectManualGuideMatch(guideChannel: GuideChannelEntity) {
        val target = _uiState.value.matchTargetChannel ?: return
        viewModelScope.launch {
            guideRepository.setManualChannelMatch(
                channelId = target.id,
                guideChannel = guideChannel,
            )
            dismissMatchPicker()
            reloadChannels(resetScroll = false)
        }
    }

    fun resetMatchToAuto() {
        val target = _uiState.value.matchTargetChannel ?: return
        viewModelScope.launch {
            guideRepository.setManualChannelMatch(
                channelId = target.id,
                guideChannel = null,
            )
            dismissMatchPicker()
            reloadChannels(resetScroll = false)
        }
    }

    private fun reloadChannels(resetScroll: Boolean) {
        channelLoadJob?.cancel()
        val query = _uiState.value.searchQuery
        val matchedOnly = _uiState.value.matchedOnly

        _uiState.update {
            it.copy(
                isLoadingChannels = true,
                channels = if (resetScroll) emptyList() else it.channels,
            )
        }

        channelLoadJob = viewModelScope.launch {
            val total = guideRepository.countGuideOrderedChannels(query = query, matchedOnly = matchedOnly)
            val firstPage = guideRepository.getGuideOrderedChannelsPage(
                query = query,
                matchedOnly = matchedOnly,
                limit = GUIDE_CHANNELS_PAGE_SIZE,
                offset = 0,
            )
            _uiState.update {
                it.copy(
                    channels = firstPage,
                    matchingCount = total,
                    isLoadingChannels = false,
                    hasMoreChannels = firstPage.size == GUIDE_CHANNELS_PAGE_SIZE,
                )
            }
            loadProgrammesForChannels(firstPage)
        }
    }

    private fun reloadProgrammesForCurrentChannels() {
        loadProgrammesForChannels(_uiState.value.channels)
    }

    private fun loadProgrammesForChannels(channels: List<ChannelEntity>) {
        if (channels.isEmpty()) {
            _uiState.update { it.copy(programmesByChannelId = emptyMap()) }
            return
        }

        programmeLoadJob?.cancel()
        val startMs = _uiState.value.timelineStartMs
        val endMs = startMs + _uiState.value.timelineDurationHours * HOUR_MS
        val timeShift = _uiState.value.timeShiftHours

        programmeLoadJob = viewModelScope.launch {
            val programmeMap = guideRepository.getProgrammesForChannelsInWindow(
                channels = channels,
                windowStartMs = startMs,
                windowEndMs = endMs,
                timeShiftHours = timeShift,
            )
            _uiState.update { it.copy(programmesByChannelId = programmeMap) }
        }
    }

    companion object {
        fun calculateInitialTimelineStart(nowMs: Long): Long {
            // Anchor to current half hour minus 30 minutes so recent past of current show is visible
            val halfHourChunk = nowMs / HALF_HOUR_MS * HALF_HOUR_MS
            return halfHourChunk - HALF_HOUR_MS
        }

        fun provideFactory(
            appContext: Context,
            channelRepository: ChannelRepository,
            guideRepository: GuideRepository,
            guideSettingsRepository: GuideSettingsRepository,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    GuideViewModel(
                        appContext = appContext.applicationContext,
                        channelRepository = channelRepository,
                        guideRepository = guideRepository,
                        guideSettingsRepository = guideSettingsRepository,
                    )
                }
            }
        }
    }
}
