package com.example.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.addons.data.AddonRepository
import com.example.addons.data.AddonStatusItem
import com.example.addons.data.StremioMetaItem
import com.example.addons.data.TorrentStreamSpec
import com.example.core.database.VodLibraryEntity
import com.example.history.PlaybackHistoryItem
import com.example.history.PlaybackHistoryRepository
import com.example.streaming.StreamingServerConnectionState
import com.example.streaming.StreamingServerRepository
import com.example.streaming.StreamingServerRequestException
import com.example.streaming.TorrentFileEntry
import com.example.streaming.TorrentLaunchSessionStore
import com.example.streaming.TorrentLaunchSpec
import com.example.streaming.UnsupportedTorrentFilesException
import com.example.vod.data.DiscoverCatalogChoice
import com.example.vod.data.HomeCatalogRow
import com.example.vod.data.ProviderVodRepository
import com.example.vod.data.ProviderVodSyncStatus
import com.example.vod.data.VodHistoryResumeOutcome
import com.example.vod.data.VodRepository
import com.example.vod.data.VodSourceFilter
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class VodBrowseMode {
    HOME,
    DISCOVER,
    SEARCH,
}

data class MagnetDialogState(
    val isOpen: Boolean = false,
    val magnetInput: String = "",
    val isInspecting: Boolean = false,
    val parsedSpec: TorrentStreamSpec? = null,
    val videoFiles: List<TorrentFileEntry> = emptyList(),
    val errorMessage: String? = null,
    val errorRawDetails: String? = null,
)

data class VodUiState(
    val hasEnabledAddons: Boolean = false,
    val hasXtreamPlaylists: Boolean = false,
    val totalProviderVodCount: Int = 0,
    val providerSyncStatus: ProviderVodSyncStatus = ProviderVodSyncStatus(),
    val isSettingUpBuiltInAddon: Boolean = false,
    val builtInSetupError: String? = null,
    val sourceFilter: VodSourceFilter = VodSourceFilter.ALL,
    val mode: VodBrowseMode = VodBrowseMode.HOME,
    val continueWatching: List<VodLibraryEntity> = emptyList(),
    val recentPlaybackHistory: List<VodLibraryEntity> = emptyList(),
    val historyEntries: List<PlaybackHistoryItem> = emptyList(),
    val myList: List<VodLibraryEntity> = emptyList(),
    val homeRows: List<HomeCatalogRow> = emptyList(),
    val homeStatuses: List<AddonStatusItem> = emptyList(),
    val isLoadingHome: Boolean = false,
    val discoverCatalogs: List<DiscoverCatalogChoice> = emptyList(),
    val availableTypes: List<String> = emptyList(),
    val selectedType: String? = null,
    val selectedCatalogKey: String? = null,
    val selectedGenre: String? = null,
    val discoverItems: List<StremioMetaItem> = emptyList(),
    val isLoadingDiscover: Boolean = false,
    val discoverError: String? = null,
    val canLoadMoreDiscover: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<StremioMetaItem> = emptyList(),
    val searchStatuses: List<AddonStatusItem> = emptyList(),
    val isSearching: Boolean = false,
    val hasExecutedSearch: Boolean = false,
    val streamingServerState: StreamingServerConnectionState = StreamingServerConnectionState(),
    val magnetDialog: MagnetDialogState = MagnetDialogState(),
)

class VodViewModel(
    private val addonRepository: AddonRepository,
    private val vodRepository: VodRepository,
    private val providerVodRepository: ProviderVodRepository? = null,
    private val streamingServerRepository: StreamingServerRepository? = null,
    private val torrentSessionStore: TorrentLaunchSessionStore? = null,
    private val playbackHistoryRepository: PlaybackHistoryRepository? = null,
) : ViewModel() {

    private val localState = MutableStateFlow(LocalVodState())
    private val magnetDialogState = MutableStateFlow(MagnetDialogState())
    private var homeJob: Job? = null
    private var discoverJob: Job? = null
    private var searchJob: Job? = null
    private var magnetInspectJob: Job? = null

    private val builtInSetupFlow = combine(
        addonRepository.isSeedingBuiltInAddons,
        addonRepository.builtInSeedError,
    ) { isSeeding, error -> isSeeding to error }

    private val providerMetaFlow = combine(
        providerVodRepository?.hasXtreamPlaylists ?: flowOf(false),
        providerVodRepository?.totalProviderVodCount ?: flowOf(0),
        providerVodRepository?.syncStatus ?: MutableStateFlow(ProviderVodSyncStatus()),
    ) { hasXtream, totalCount, syncStatus ->
        Triple(hasXtream, totalCount, syncStatus)
    }

    private val sourceStateFlow = combine(
        addonRepository.enabledAddons,
        builtInSetupFlow,
        providerMetaFlow,
    ) { enabledAddons, (isSeeding, seedError), (hasXtream, totalCount, syncStatus) ->
        SourceSnapshot(
            hasEnabledAddons = enabledAddons.isNotEmpty(),
            isSettingUpBuiltInAddon = isSeeding,
            builtInSetupError = seedError,
            hasXtreamPlaylists = hasXtream,
            totalProviderVodCount = totalCount,
            providerSyncStatus = syncStatus,
        )
    }

    private val fallbackHistoryFlow = combine(
        vodRepository.observeRecentPlaybackHistory(),
        addonRepository.addons,
    ) { recentHistory, registeredAddons ->
        val installedKeys = registeredAddons
            .map { PlaybackHistoryRepository.AddonKey(id = it.id, manifestId = it.manifestId) }
            .toSet()
        recentHistory.map { entity ->
            PlaybackHistoryRepository.mapVodToItem(entity = entity, installedKeys = installedKeys)
        }
    }

    private val libraryFlow = combine(
        vodRepository.observeContinueWatching(),
        vodRepository.observeRecentPlaybackHistory(),
        vodRepository.observeMyList(),
        playbackHistoryRepository?.observeHistory(limit = 30) ?: fallbackHistoryFlow,
    ) { continueWatching, recentHistory, myList, historyEntries ->
        LibrarySnapshot(
            continueWatching = continueWatching,
            recentPlaybackHistory = recentHistory,
            myList = myList,
            historyEntries = historyEntries,
        )
    }

    private val streamingAndMagnetFlow = combine(
        streamingServerRepository?.connectionState ?: flowOf(StreamingServerConnectionState()),
        magnetDialogState,
    ) { serverState, magnetDialog ->
        serverState to magnetDialog
    }

    val uiState: StateFlow<VodUiState> = combine(
        sourceStateFlow,
        libraryFlow,
        localState,
        streamingAndMagnetFlow,
    ) { sources, library, local, (serverState, magnetDialog) ->
        val filteredCatalogs = if (local.selectedType.isNullOrBlank()) {
            local.discoverCatalogs
        } else {
            local.discoverCatalogs.filter { it.type.equals(local.selectedType, ignoreCase = true) }
        }
        val activeCatalog = filteredCatalogs.firstOrNull { it.key == local.selectedCatalogKey }
            ?: filteredCatalogs.firstOrNull()

        VodUiState(
            hasEnabledAddons = sources.hasEnabledAddons,
            hasXtreamPlaylists = sources.hasXtreamPlaylists,
            totalProviderVodCount = sources.totalProviderVodCount,
            providerSyncStatus = sources.providerSyncStatus,
            isSettingUpBuiltInAddon = sources.isSettingUpBuiltInAddon,
            builtInSetupError = sources.builtInSetupError,
            sourceFilter = local.sourceFilter,
            mode = local.mode,
            continueWatching = library.continueWatching,
            recentPlaybackHistory = library.recentPlaybackHistory,
            historyEntries = library.historyEntries,
            myList = library.myList,
            homeRows = local.homeRows,
            homeStatuses = local.homeStatuses,
            isLoadingHome = local.isLoadingHome,
            discoverCatalogs = filteredCatalogs,
            availableTypes = local.discoverCatalogs.map { it.type }.distinct(),
            selectedType = local.selectedType,
            selectedCatalogKey = activeCatalog?.key,
            selectedGenre = local.selectedGenre,
            discoverItems = local.discoverItems,
            isLoadingDiscover = local.isLoadingDiscover,
            discoverError = local.discoverError,
            canLoadMoreDiscover = local.canLoadMoreDiscover,
            searchQuery = local.searchQuery,
            searchResults = local.searchResults,
            searchStatuses = local.searchStatuses,
            isSearching = local.isSearching,
            hasExecutedSearch = local.hasExecutedSearch,
            streamingServerState = serverState,
            magnetDialog = magnetDialog,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = VodUiState(),
    )

    fun retryBuiltInAddonSetup() {
        viewModelScope.launch {
            addonRepository.ensureBuiltInAddonsSeeded()
        }
    }

    init {
        viewModelScope.launch {
            providerVodRepository?.refreshIfStale()
        }
        viewModelScope.launch {
            val isProviderSyncingFlow = (providerVodRepository?.syncStatus ?: MutableStateFlow(ProviderVodSyncStatus()))
                .map { it.isSyncing }
                .distinctUntilChanged()
            combine(
                addonRepository.enabledAddons,
                providerVodRepository?.hasXtreamPlaylists ?: flowOf(false),
                isProviderSyncingFlow,
            ) { enabled, hasXtream, isSyncing ->
                Triple(enabled.isNotEmpty(), hasXtream, isSyncing)
            }.distinctUntilChanged().collect { (hasAddons, hasXtream, _) ->
                if (hasAddons || hasXtream) {
                    loadHomeAndDiscoverSetup(bypassCache = false)
                } else {
                    localState.update {
                        it.copy(
                            homeRows = emptyList(),
                            homeStatuses = emptyList(),
                            discoverCatalogs = emptyList(),
                            discoverItems = emptyList(),
                            searchResults = emptyList(),
                        )
                    }
                }
            }
        }
    }

    fun selectSourceFilter(sourceFilter: VodSourceFilter) {
        if (localState.value.sourceFilter == sourceFilter) return
        localState.update {
            it.copy(
                sourceFilter = sourceFilter,
                selectedType = null,
                selectedCatalogKey = null,
                selectedGenre = null,
            )
        }
        loadHomeAndDiscoverSetup(bypassCache = false)
        if (localState.value.mode == VodBrowseMode.SEARCH && localState.value.hasExecutedSearch) {
            submitSearch()
        }
    }

    fun selectMode(mode: VodBrowseMode) {
        localState.update { it.copy(mode = mode) }
        if (mode == VodBrowseMode.DISCOVER && localState.value.discoverItems.isEmpty()) {
            loadDiscoverPage(reset = true)
        }
    }

    fun refreshHome() {
        val state = uiState.value
        if (state.hasXtreamPlaylists && state.sourceFilter != VodSourceFilter.ADDONS) {
            viewModelScope.launch {
                providerVodRepository?.refreshAllProviderLibraries()
            }
        }
        loadHomeAndDiscoverSetup(bypassCache = true)
    }

    fun onSearchQueryChanged(query: String) {
        localState.update {
            it.copy(
                searchQuery = query,
                mode = if (query.isNotBlank()) VodBrowseMode.SEARCH else it.mode,
            )
        }
    }

    fun submitSearch() {
        val cleanQuery = localState.value.searchQuery.trim()
        if (cleanQuery.isEmpty()) {
            localState.update {
                it.copy(
                    searchResults = emptyList(),
                    searchStatuses = emptyList(),
                    hasExecutedSearch = false,
                )
            }
            return
        }
        val activeSource = localState.value.sourceFilter
        searchJob?.cancel()
        localState.update {
            it.copy(
                mode = VodBrowseMode.SEARCH,
                isSearching = true,
                hasExecutedSearch = true,
            )
        }
        searchJob = viewModelScope.launch {
            val (results, statuses) = vodRepository.searchCatalogs(
                query = cleanQuery,
                sourceFilter = activeSource,
            )
            localState.update {
                it.copy(
                    searchResults = results,
                    searchStatuses = statuses,
                    isSearching = false,
                )
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        localState.update {
            it.copy(
                searchQuery = "",
                searchResults = emptyList(),
                searchStatuses = emptyList(),
                isSearching = false,
                hasExecutedSearch = false,
                mode = VodBrowseMode.HOME,
            )
        }
    }

    fun selectDiscoverType(type: String?) {
        localState.update {
            it.copy(
                selectedType = type,
                selectedCatalogKey = null,
                selectedGenre = null,
            )
        }
        loadDiscoverPage(reset = true)
    }

    fun selectDiscoverCatalog(catalogKey: String) {
        localState.update {
            it.copy(
                selectedCatalogKey = catalogKey,
                selectedGenre = null,
            )
        }
        loadDiscoverPage(reset = true)
    }

    fun selectDiscoverGenre(genre: String?) {
        localState.update { it.copy(selectedGenre = genre) }
        loadDiscoverPage(reset = true)
    }

    fun loadMoreDiscover() {
        val current = localState.value
        if (current.isLoadingDiscover || !current.canLoadMoreDiscover) return
        loadDiscoverPage(reset = false)
    }

    fun removeFromContinueWatching(type: String, metaId: String) {
        viewModelScope.launch {
            vodRepository.removeFromPlaybackHistory(type = type, metaId = metaId)
        }
    }

    fun removeHistoryEntry(item: PlaybackHistoryItem) {
        viewModelScope.launch {
            if (playbackHistoryRepository != null) {
                playbackHistoryRepository.removeHistoryItem(item)
            } else {
                item.vodEntity?.let { vod ->
                    vodRepository.removeFromPlaybackHistory(type = vod.type, metaId = vod.metaId)
                }
            }
        }
    }

    fun clearPlaybackHistory() {
        viewModelScope.launch {
            if (playbackHistoryRepository != null) {
                playbackHistoryRepository.clearAllHistory()
            } else {
                vodRepository.clearPlaybackHistory()
            }
        }
    }

    fun dismissProviderSyncError() {
        providerVodRepository?.clearSyncError()
    }

    fun openMagnetDialog() {
        magnetInspectJob?.cancel()
        magnetDialogState.value = MagnetDialogState(isOpen = true)
    }

    fun dismissMagnetDialog(removeInspectedIfUnlaunched: Boolean = true) {
        magnetInspectJob?.cancel()
        val parsed = magnetDialogState.value.parsedSpec
        if (removeInspectedIfUnlaunched && parsed != null) {
            streamingServerRepository?.removeTorrentAsync(parsed.infoHash)
        }
        magnetDialogState.value = MagnetDialogState(isOpen = false)
    }

    fun onMagnetInputChanged(value: String) {
        magnetDialogState.update {
            it.copy(
                magnetInput = value,
                errorMessage = null,
                errorRawDetails = null,
            )
        }
    }

    fun inspectMagnetLink() {
        val serverRepo = streamingServerRepository ?: return
        val raw = magnetDialogState.value.magnetInput.trim()
        if (raw.isEmpty()) {
            magnetDialogState.update {
                it.copy(errorMessage = "Paste a magnet:? link first.")
            }
            return
        }
        if (!serverRepo.connectionState.value.isConnected) {
            magnetDialogState.update {
                it.copy(errorMessage = "Set up a streaming server in Settings first.")
            }
            return
        }

        magnetInspectJob?.cancel()
        magnetDialogState.update {
            it.copy(
                isInspecting = true,
                parsedSpec = null,
                videoFiles = emptyList(),
                errorMessage = null,
                errorRawDetails = null,
            )
        }
        magnetInspectJob = viewModelScope.launch {
            try {
                val (spec, files) = serverRepo.inspectMagnetForVideoFiles(raw)
                magnetDialogState.update {
                    it.copy(
                        isInspecting = false,
                        parsedSpec = spec,
                        videoFiles = files,
                        errorMessage = null,
                        errorRawDetails = null,
                    )
                }
            } catch (err: StreamingServerRequestException) {
                magnetDialogState.update {
                    it.copy(
                        isInspecting = false,
                        errorMessage = com.example.addons.data.StremioUrlUtils.maskSensitiveText(err.summary),
                        errorRawDetails = com.example.addons.data.StremioUrlUtils.maskSensitiveText(err.rawDetails),
                    )
                }
            } catch (err: UnsupportedTorrentFilesException) {
                magnetDialogState.update {
                    it.copy(
                        isInspecting = false,
                        errorMessage = com.example.addons.data.StremioUrlUtils.maskSensitiveText(
                            err.message ?: "No playable video files found.",
                        ),
                        errorRawDetails = err.rawDetails?.let { raw ->
                            com.example.addons.data.StremioUrlUtils.maskSensitiveText(raw)
                        },
                    )
                }
            } catch (t: Throwable) {
                magnetDialogState.update {
                    it.copy(
                        isInspecting = false,
                        errorMessage = com.example.addons.data.StremioUrlUtils.maskSensitiveText(
                            t.message ?: "Unable to load magnet link.",
                        ),
                        errorRawDetails = null,
                    )
                }
            }
        }
    }

    fun selectMagnetVideoFile(
        file: TorrentFileEntry,
        onLaunchTorrentConnect: (torrentSessionId: String) -> Unit,
    ) {
        val spec = magnetDialogState.value.parsedSpec ?: return
        val store = torrentSessionStore ?: return
        val launchSpec = store.createSession { sessionId ->
            TorrentLaunchSpec(
                sessionId = sessionId,
                infoHash = spec.infoHash,
                explicitFileIdx = file.index,
                useExactFileIndex = true,
                sources = spec.sources,
                filenameHint = file.displayName,
                title = spec.displayName?.ifBlank { null } ?: file.displayName,
                subtitle = file.displayName,
                metaId = VodLibraryEntity.buildMagnetMetaId(spec.infoHash, file.index),
                metaType = VodLibraryEntity.TYPE_TORRENT,
                episodeId = VodLibraryEntity.buildMagnetMetaId(spec.infoHash, file.index),
                streamName = file.displayName,
                isMagnetLaunch = true,
            )
        }
        // Do NOT remove torrent when launching Connecting to peers
        dismissMagnetDialog(removeInspectedIfUnlaunched = false)
        onLaunchTorrentConnect(launchSpec.sessionId)
    }

    fun onHistoryEntryClick(
        item: PlaybackHistoryItem,
        onPlayChannel: (channelId: Long) -> Unit,
        onPlayVodSession: (sessionId: String) -> Unit,
        onOpenDetails: (type: String, metaId: String) -> Unit,
        onLaunchTorrentConnect: (torrentSessionId: String) -> Unit,
    ) {
        if (item.isUnavailable) return
        val chId = item.channelId
        if (item.isLive && chId != null) {
            onPlayChannel(chId)
            return
        }
        val entry = item.vodEntity ?: return
        viewModelScope.launch {
            val isServerConnected = streamingServerRepository?.connectionState?.value?.isConnected == true
            when (
                val outcome = vodRepository.resumeFromHistoryEntity(
                    entry = entry,
                    streamingServerConnected = isServerConnected,
                    torrentSessionStore = torrentSessionStore,
                )
            ) {
                is VodHistoryResumeOutcome.VodSession -> onPlayVodSession(outcome.sessionId)
                is VodHistoryResumeOutcome.TorrentSession -> onLaunchTorrentConnect(outcome.torrentSessionId)
                VodHistoryResumeOutcome.NotFound -> {
                    if (entry.type != VodLibraryEntity.TYPE_TORRENT) {
                        onOpenDetails(entry.type, entry.metaId)
                    }
                }
            }
        }
    }

    fun onContinueWatchingEntryClick(
        entry: VodLibraryEntity,
        onOpenDetails: (type: String, metaId: String) -> Unit,
        onLaunchTorrentConnect: (torrentSessionId: String) -> Unit,
    ) {
        val store = torrentSessionStore
        val isMagnetEntry = entry.type == VodLibraryEntity.TYPE_TORRENT &&
            entry.torrentInfoHash.isNotBlank() &&
            entry.torrentFileIdx != null &&
            store != null

        if (isMagnetEntry) {
            val launchSpec = store!!.createSession { sessionId ->
                TorrentLaunchSpec(
                    sessionId = sessionId,
                    infoHash = entry.torrentInfoHash,
                    explicitFileIdx = entry.torrentFileIdx,
                    useExactFileIndex = true,
                    sources = emptyList(),
                    filenameHint = entry.torrentFilename.ifBlank { entry.lastStreamName }.ifBlank { null },
                    title = entry.name,
                    subtitle = entry.torrentFilename.ifBlank { entry.lastStreamName },
                    metaId = entry.metaId,
                    metaType = entry.type,
                    episodeId = entry.lastEpisodeId.ifBlank { entry.metaId },
                    episodeTitle = entry.lastEpisodeTitle,
                    season = entry.lastSeason,
                    episodeNumber = entry.lastEpisodeNumber,
                    posterUrl = entry.posterUrl,
                    streamName = entry.lastStreamName,
                    resumePositionMs = entry.positionMs,
                    isMagnetLaunch = true,
                    sourceAddonId = entry.sourceAddonId,
                    sourceAddonManifestId = entry.sourceAddonManifestId,
                    sourceAddonName = entry.sourceAddonName,
                    streamKey = entry.streamKey,
                )
            }
            onLaunchTorrentConnect(launchSpec.sessionId)
        } else {
            onOpenDetails(entry.type, entry.metaId)
        }
    }

    private fun loadHomeAndDiscoverSetup(bypassCache: Boolean) {
        val filter = localState.value.sourceFilter
        homeJob?.cancel()
        localState.update { it.copy(isLoadingHome = true) }
        homeJob = viewModelScope.launch {
            val catalogs = vodRepository.getDiscoverCatalogChoices(sourceFilter = filter)
            val homeFeed = vodRepository.loadHomeCatalogs(
                sourceFilter = filter,
                bypassCache = bypassCache,
            )
            localState.update {
                it.copy(
                    homeRows = homeFeed.rows,
                    homeStatuses = homeFeed.statuses,
                    discoverCatalogs = catalogs,
                    isLoadingHome = false,
                )
            }
            if (localState.value.mode == VodBrowseMode.DISCOVER) {
                loadDiscoverPage(reset = true)
            }
        }
    }

    private fun loadDiscoverPage(reset: Boolean) {
        val current = localState.value
        val filtered = if (current.selectedType.isNullOrBlank()) {
            current.discoverCatalogs
        } else {
            current.discoverCatalogs.filter { it.type.equals(current.selectedType, ignoreCase = true) }
        }
        val activeCatalog = filtered.firstOrNull { it.key == current.selectedCatalogKey }
            ?: filtered.firstOrNull()
        if (activeCatalog == null) {
            localState.update {
                it.copy(
                    discoverItems = emptyList(),
                    isLoadingDiscover = false,
                    discoverError = null,
                    canLoadMoreDiscover = false,
                )
            }
            return
        }

        discoverJob?.cancel()
        val skip = if (reset) 0 else current.discoverItems.size
        localState.update {
            it.copy(
                selectedCatalogKey = activeCatalog.key,
                isLoadingDiscover = true,
                discoverError = null,
                discoverItems = if (reset) emptyList() else it.discoverItems,
            )
        }

        discoverJob = viewModelScope.launch {
            val result = vodRepository.loadDiscoverCatalogPage(
                choice = activeCatalog,
                genre = current.selectedGenre,
                skip = skip,
            )
            result.onSuccess { pageItems ->
                localState.update { state ->
                    val merged = if (reset) {
                        pageItems
                    } else {
                        (state.discoverItems + pageItems).distinctBy { "${it.sourceLabel}:${it.type}:${it.id}" }
                    }
                    state.copy(
                        discoverItems = merged,
                        isLoadingDiscover = false,
                        discoverError = null,
                        canLoadMoreDiscover = pageItems.isNotEmpty() &&
                            (activeCatalog.supportsSkip || pageItems.size >= 15),
                    )
                }
            }.onFailure { err ->
                localState.update {
                    it.copy(
                        isLoadingDiscover = false,
                        discoverError = err.message ?: "Failed to load catalog.",
                        canLoadMoreDiscover = false,
                    )
                }
            }
        }
    }

    private data class LibrarySnapshot(
        val continueWatching: List<VodLibraryEntity>,
        val recentPlaybackHistory: List<VodLibraryEntity>,
        val myList: List<VodLibraryEntity>,
        val historyEntries: List<PlaybackHistoryItem>,
    )

    private data class SourceSnapshot(
        val hasEnabledAddons: Boolean,
        val isSettingUpBuiltInAddon: Boolean,
        val builtInSetupError: String?,
        val hasXtreamPlaylists: Boolean,
        val totalProviderVodCount: Int,
        val providerSyncStatus: ProviderVodSyncStatus,
    )

    private data class LocalVodState(
        val sourceFilter: VodSourceFilter = VodSourceFilter.ALL,
        val mode: VodBrowseMode = VodBrowseMode.HOME,
        val homeRows: List<HomeCatalogRow> = emptyList(),
        val homeStatuses: List<AddonStatusItem> = emptyList(),
        val isLoadingHome: Boolean = false,
        val discoverCatalogs: List<DiscoverCatalogChoice> = emptyList(),
        val selectedType: String? = null,
        val selectedCatalogKey: String? = null,
        val selectedGenre: String? = null,
        val discoverItems: List<StremioMetaItem> = emptyList(),
        val isLoadingDiscover: Boolean = false,
        val discoverError: String? = null,
        val canLoadMoreDiscover: Boolean = false,
        val searchQuery: String = "",
        val searchResults: List<StremioMetaItem> = emptyList(),
        val searchStatuses: List<AddonStatusItem> = emptyList(),
        val isSearching: Boolean = false,
        val hasExecutedSearch: Boolean = false,
    )

    companion object {
        fun provideFactory(
            addonRepository: AddonRepository,
            vodRepository: VodRepository,
            providerVodRepository: ProviderVodRepository? = null,
            streamingServerRepository: StreamingServerRepository? = null,
            torrentSessionStore: TorrentLaunchSessionStore? = null,
            playbackHistoryRepository: PlaybackHistoryRepository? = null,
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    VodViewModel(
                        addonRepository = addonRepository,
                        vodRepository = vodRepository,
                        providerVodRepository = providerVodRepository,
                        streamingServerRepository = streamingServerRepository,
                        torrentSessionStore = torrentSessionStore,
                        playbackHistoryRepository = playbackHistoryRepository,
                    )
                }
            }
        }
    }
}
