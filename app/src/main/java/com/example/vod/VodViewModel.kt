package com.example.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.addons.data.AddonRepository
import com.example.addons.data.AddonStatusItem
import com.example.addons.data.StremioMetaItem
import com.example.core.database.VodLibraryEntity
import com.example.vod.data.DiscoverCatalogChoice
import com.example.vod.data.HomeCatalogRow
import com.example.vod.data.ProviderVodRepository
import com.example.vod.data.ProviderVodSyncStatus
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
)

class VodViewModel(
    private val addonRepository: AddonRepository,
    private val vodRepository: VodRepository,
    private val providerVodRepository: ProviderVodRepository? = null,
) : ViewModel() {

    private val localState = MutableStateFlow(LocalVodState())
    private var homeJob: Job? = null
    private var discoverJob: Job? = null
    private var searchJob: Job? = null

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

    private val libraryFlow = combine(
        vodRepository.observeContinueWatching(),
        vodRepository.observeMyList(),
    ) { continueWatching, myList ->
        continueWatching to myList
    }

    val uiState: StateFlow<VodUiState> = combine(
        sourceStateFlow,
        libraryFlow,
        localState,
    ) { sources, (continueWatching, myList), local ->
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
            continueWatching = continueWatching,
            myList = myList,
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
            vodRepository.clearContinueWatching(type = type, metaId = metaId)
        }
    }

    fun dismissProviderSyncError() {
        providerVodRepository?.clearSyncError()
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
        ): ViewModelProvider.Factory {
            return viewModelFactory {
                initializer {
                    VodViewModel(
                        addonRepository = addonRepository,
                        vodRepository = vodRepository,
                        providerVodRepository = providerVodRepository,
                    )
                }
            }
        }
    }
}
