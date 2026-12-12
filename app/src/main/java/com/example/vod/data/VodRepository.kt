package com.example.vod.data

import com.example.addons.data.AddonRepository
import com.example.addons.data.AddonRequestRouter
import com.example.addons.data.AddonStatusItem
import com.example.addons.data.StremioHttpClient
import com.example.addons.data.StremioMetaDetails
import com.example.addons.data.StremioMetaItem
import com.example.addons.data.StremioMetaVideo
import com.example.addons.data.StremioStream
import com.example.addons.data.StremioSubtitleTrack
import com.example.addons.data.StremioUrlUtils
import com.example.core.database.ProviderVodIdUtils
import com.example.core.database.VodLibraryDao
import com.example.core.database.VodLibraryEntity
import com.example.settings.data.HistorySettingsRepository
import com.example.settings.data.PlaybackSettings
import com.example.settings.data.PlaybackSettingsRepository
import com.example.settings.data.StreamOrderPreference
import com.example.streaming.TorrentLaunchSessionStore
import com.example.streaming.TorrentLaunchSpec
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import java.util.concurrent.ConcurrentHashMap

enum class VodSourceFilter {
    ALL,
    ADDONS,
    PROVIDER,
}

data class HomeCatalogRow(
    val key: String,
    val addonId: Long,
    val addonName: String,
    val catalogId: String,
    val catalogName: String,
    val type: String,
    val items: List<StremioMetaItem>,
    val isProvider: Boolean = false,
)

data class HomeFeedResult(
    val rows: List<HomeCatalogRow>,
    val statuses: List<AddonStatusItem>,
)

data class DiscoverCatalogChoice(
    val key: String,
    val addonId: Long,
    val addonName: String,
    val catalogId: String,
    val catalogName: String,
    val type: String,
    val genreOptions: List<String>,
    val supportsSkip: Boolean,
    val isProvider: Boolean = false,
)

data class AddonStreamsGroup(
    val addonId: Long,
    val addonName: String,
    val domain: String,
    val streams: List<StremioStream>,
    val errorMessage: String? = null,
)

data class StreamLookupResult(
    val targetId: String,
    val groups: List<AddonStreamsGroup>,
    val statuses: List<AddonStatusItem>,
    val addonSubtitles: List<StremioSubtitleTrack>,
)

data class AssistantTitleSummary(
    val id: String,
    val type: String,
    val name: String,
    val year: String,
    val source: String = "Addon",
)

data class AssistantIndexedStream(
    val index: Int,
    val addonName: String,
    val qualityText: String,
    val isPlayable: Boolean,
    val note: String? = null,
)

private data class CachedAssistantStream(
    val metaId: String,
    val metaType: String,
    val title: String,
    val episodeId: String,
    val episodeTitle: String,
    val season: Int?,
    val episodeNumber: Int?,
    val posterUrl: String,
    val stream: StremioStream,
    val addonSubtitles: List<StremioSubtitleTrack>,
)

sealed interface VodHistoryResumeOutcome {
    data class VodSession(
        val sessionId: String,
        val title: String,
        val subtitle: String,
    ) : VodHistoryResumeOutcome

    data class TorrentSession(
        val torrentSessionId: String,
        val title: String,
        val subtitle: String,
    ) : VodHistoryResumeOutcome

    data object NotFound : VodHistoryResumeOutcome
}

class VodRepository(
    private val addonRepository: AddonRepository,
    private val httpClient: StremioHttpClient,
    private val vodLibraryDao: VodLibraryDao,
    private val playbackSessionStore: VodPlaybackSessionStore,
    private val providerVodRepository: ProviderVodRepository? = null,
    private val playbackSettingsRepository: PlaybackSettingsRepository? = null,
    private val historySettingsRepository: HistorySettingsRepository? = null,
) {
    private val itemLookupCache = ConcurrentHashMap<String, StremioMetaItem>()
    private val metaDetailsCache = ConcurrentHashMap<String, StremioMetaDetails>()
    private val metaTypeHints = ConcurrentHashMap<String, String>()
    private val assistantIndexedStreams = ConcurrentHashMap<Int, CachedAssistantStream>()

    fun observeContinueWatching(): Flow<List<VodLibraryEntity>> =
        vodLibraryDao.observeContinueWatching()

    fun observeRecentPlaybackHistory(limit: Int = 20): Flow<List<VodLibraryEntity>> =
        vodLibraryDao.observeRecentPlaybackHistory(limit)

    fun observeMyList(): Flow<List<VodLibraryEntity>> =
        vodLibraryDao.observeMyList()

    fun observeLibraryEntry(type: String, metaId: String): Flow<VodLibraryEntity?> =
        vodLibraryDao.observeEntry(VodLibraryEntity.buildMetaKey(type, metaId))

    suspend fun getLibraryEntry(type: String, metaId: String): VodLibraryEntity? =
        vodLibraryDao.getEntry(VodLibraryEntity.buildMetaKey(type, metaId))

    suspend fun toggleMyList(details: StremioMetaDetails): Boolean {
        val key = VodLibraryEntity.buildMetaKey(details.type, details.id)
        val existing = vodLibraryDao.getEntry(key)
        val nextInList = !(existing?.inMyList ?: false)
        val now = System.currentTimeMillis()
        val updated = (existing ?: VodLibraryEntity(
            metaKey = key,
            metaId = details.id,
            type = details.type,
            name = details.name,
            posterUrl = details.posterUrl,
            year = details.year,
        )).copy(
            name = details.name,
            posterUrl = details.posterUrl.ifBlank { existing?.posterUrl.orEmpty() },
            year = details.year.ifBlank { existing?.year.orEmpty() },
            inMyList = nextInList,
            myListAddedAt = if (nextInList) now else 0L,
        )
        vodLibraryDao.upsert(updated)
        return nextInList
    }

    suspend fun clearContinueWatching(type: String, metaId: String) {
        vodLibraryDao.clearContinueWatching(VodLibraryEntity.buildMetaKey(type, metaId))
    }

    suspend fun removeFromPlaybackHistory(type: String, metaId: String) {
        vodLibraryDao.clearContinueWatching(VodLibraryEntity.buildMetaKey(type, metaId))
    }

    suspend fun clearPlaybackHistory() {
        vodLibraryDao.clearAllPlaybackHistory()
    }

    suspend fun prunePlaybackHistoryOlderThan(cutoffMs: Long) {
        vodLibraryDao.prunePlaybackHistoryOlderThan(cutoffMs)
    }

    suspend fun getTorrentResumePositionMs(infoHash: String, fileIdx: Int): Long {
        val cleanHash = infoHash.trim().lowercase()
        if (cleanHash.isEmpty() || fileIdx < 0) return 0L
        return vodLibraryDao.getEntryByTorrent(cleanHash, fileIdx)?.positionMs ?: 0L
    }

    suspend fun savePlaybackProgress(
        spec: VodPlaybackLaunchSpec,
        positionMs: Long,
        durationMs: Long,
    ) {
        if (historySettingsRepository?.isHistoryPaused() == true) {
            return
        }

        val cleanHash = spec.torrentInfoHash?.trim()?.lowercase().orEmpty()
        val fileIdx = spec.torrentFileIdx
        val isTorrent = cleanHash.isNotEmpty() && fileIdx != null && fileIdx >= 0

        val torrentMatched = if (isTorrent) {
            vodLibraryDao.getEntryByTorrent(cleanHash, fileIdx!!)
        } else {
            null
        }
        val defaultKey = VodLibraryEntity.buildMetaKey(spec.metaType, spec.metaId)
        val existingByKey = vodLibraryDao.getEntry(defaultKey)
        val existing = existingByKey ?: torrentMatched
        val key = existingByKey?.metaKey
            ?: if (spec.metaType == VodLibraryEntity.TYPE_TORRENT) {
                torrentMatched?.metaKey ?: defaultKey
            } else {
                defaultKey
            }

        val safePosition = positionMs.coerceAtLeast(0L)
        val safeDuration = durationMs.coerceAtLeast(0L)
        val finished = safeDuration > 0L && safePosition >= (safeDuration * 0.96).toLong()
        val now = System.currentTimeMillis()
        val safeStreamName = PlaybackHistorySanitizer.sanitizeText(spec.streamName)
        val safeFilename = PlaybackHistorySanitizer.sanitizeFilename(spec.torrentFilename)
        val safeAddonName = PlaybackHistorySanitizer.sanitizeText(spec.sourceAddonName)
        val resolvedStreamKey = spec.streamKey.ifBlank {
            if (isTorrent) {
                PlaybackHistorySanitizer.buildTorrentKey(cleanHash, fileIdx)
            } else {
                existing?.streamKey.orEmpty()
            }
        }

        val updated = (existing ?: VodLibraryEntity(
            metaKey = key,
            metaId = spec.metaId,
            type = spec.metaType,
            name = spec.title,
            posterUrl = spec.posterUrl,
        )).copy(
            metaKey = key,
            name = spec.title.ifBlank { existing?.name.orEmpty() },
            posterUrl = spec.posterUrl.ifBlank { existing?.posterUrl.orEmpty() },
            lastEpisodeId = spec.episodeId,
            lastEpisodeTitle = spec.episodeTitle,
            lastSeason = spec.season,
            lastEpisodeNumber = spec.episodeNumber,
            lastStreamName = safeStreamName,
            positionMs = if (finished) 0L else safePosition,
            durationMs = if (safeDuration > 0L) safeDuration else (existing?.durationMs ?: 0L),
            lastWatchedAt = now,
            isCompleted = finished,
            torrentInfoHash = if (isTorrent) cleanHash else existing?.torrentInfoHash.orEmpty(),
            torrentFileIdx = if (isTorrent) fileIdx else existing?.torrentFileIdx,
            // Never store tracker URLs, passkeys, or magnet URIs in playback history.
            torrentSources = "",
            torrentFilename = if (safeFilename.isNotEmpty()) {
                safeFilename
            } else {
                existing?.torrentFilename.orEmpty()
            },
            sourceAddonId = if (spec.sourceAddonId > 0L) spec.sourceAddonId else (existing?.sourceAddonId ?: 0L),
            sourceAddonManifestId = spec.sourceAddonManifestId.ifBlank {
                existing?.sourceAddonManifestId.orEmpty()
            },
            sourceAddonName = safeAddonName.ifBlank { existing?.sourceAddonName.orEmpty() },
            streamKey = resolvedStreamKey.ifBlank { existing?.streamKey.orEmpty() },
        )
        vodLibraryDao.upsert(updated)
    }

    suspend fun loadHomeCatalogs(
        sourceFilter: VodSourceFilter = VodSourceFilter.ALL,
        bypassCache: Boolean = false,
    ): HomeFeedResult = supervisorScope {
        val addonTasks = mutableListOf<Deferred<Pair<HomeCatalogRow?, AddonStatusItem>>>()

        if (sourceFilter != VodSourceFilter.PROVIDER) {
            val enabled = addonRepository.getEnabledAddonEntities()
            for ((entity, manifest) in enabled) {
                if (!AddonRequestRouter.supportsResource(manifest, "catalog", manifest.types.firstOrNull() ?: "movie") &&
                    manifest.resources.none { it.name.equals("catalog", ignoreCase = true) }
                ) {
                    continue
                }
                val homeCatalogs = manifest.catalogs.filter { catalog ->
                    !catalog.hasRequiredExtra &&
                        AddonRequestRouter.supportsCatalog(manifest, catalog.type, catalog.id)
                }
                for (catalog in homeCatalogs) {
                    addonTasks += async {
                        try {
                            val items = httpClient.fetchCatalog(
                                manifestUrl = entity.manifestUrl,
                                type = catalog.type,
                                catalogId = catalog.id,
                                extras = emptyMap(),
                                bypassCache = bypassCache,
                            ).map { it.copy(sourceLabel = entity.name) }
                            cacheItems(items)
                            val row = if (items.isNotEmpty()) {
                                HomeCatalogRow(
                                    key = "${entity.id}:${catalog.type}:${catalog.id}",
                                    addonId = entity.id,
                                    addonName = entity.name,
                                    catalogId = catalog.id,
                                    catalogName = catalog.name,
                                    type = catalog.type,
                                    items = items,
                                    isProvider = false,
                                )
                            } else {
                                null
                            }
                            row to AddonStatusItem(
                                addonId = entity.id,
                                addonName = entity.name,
                                domain = entity.domain,
                                success = true,
                                resultCount = items.size,
                            )
                        } catch (t: Throwable) {
                            null to AddonStatusItem(
                                addonId = entity.id,
                                addonName = entity.name,
                                domain = entity.domain,
                                success = false,
                                errorMessage = StremioUrlUtils.sanitizeErrorMessage(t, entity.domain),
                            )
                        }
                    }
                }
            }
        }

        val providerTask: Deferred<List<HomeCatalogRow>>? =
            if (sourceFilter != VodSourceFilter.ADDONS && providerVodRepository != null) {
                async {
                    val rows = providerVodRepository.loadProviderHomeRows()
                    rows.forEach { cacheItems(it.items) }
                    rows
                }
            } else {
                null
            }

        val completedAddons = addonTasks.awaitAll()
        val providerRows = providerTask?.await().orEmpty()

        val allRows = buildList {
            if (sourceFilter == VodSourceFilter.PROVIDER) {
                addAll(providerRows)
            } else {
                addAll(completedAddons.mapNotNull { it.first })
                if (sourceFilter == VodSourceFilter.ALL) {
                    addAll(providerRows)
                }
            }
        }

        val statuses = buildList {
            addAll(completedAddons.map { it.second }.distinctBy { "${it.addonId}:${it.success}:${it.errorMessage}" })
            if (sourceFilter != VodSourceFilter.ADDONS && providerVodRepository != null) {
                val totalProvider = providerRows.sumOf { it.items.size }
                if (totalProvider > 0) {
                    add(
                        AddonStatusItem(
                            addonId = PROVIDER_STREAM_ADDON_ID,
                            addonName = PROVIDER_SOURCE_LABEL,
                            domain = "provider",
                            success = true,
                            resultCount = totalProvider,
                        ),
                    )
                }
            }
        }

        HomeFeedResult(
            rows = allRows,
            statuses = statuses,
        )
    }

    suspend fun getDiscoverCatalogChoices(
        sourceFilter: VodSourceFilter = VodSourceFilter.ALL,
    ): List<DiscoverCatalogChoice> {
        val addonChoices = if (sourceFilter != VodSourceFilter.PROVIDER) {
            val enabled = addonRepository.getEnabledAddonEntities()
            buildList {
                for ((entity, manifest) in enabled) {
                    for (catalog in manifest.catalogs) {
                        if (!catalog.hasRequiredExtra &&
                            AddonRequestRouter.supportsCatalog(manifest, catalog.type, catalog.id)
                        ) {
                            add(
                                DiscoverCatalogChoice(
                                    key = "${entity.id}:${catalog.type}:${catalog.id}",
                                    addonId = entity.id,
                                    addonName = entity.name,
                                    catalogId = catalog.id,
                                    catalogName = catalog.name,
                                    type = catalog.type,
                                    genreOptions = catalog.genreOptions,
                                    supportsSkip = catalog.supportsSkip,
                                    isProvider = false,
                                ),
                            )
                        }
                    }
                }
            }
        } else {
            emptyList()
        }

        val providerChoices = if (sourceFilter != VodSourceFilter.ADDONS && providerVodRepository != null) {
            val categories = providerVodRepository.getProviderDiscoverCategories(mediaType = null)
            val byType = categories.groupBy { it.mediaType }
            byType.entries.map { (mediaType, cats) ->
                val label = if (mediaType == "series") "My Provider • Series" else "My Provider • Movies"
                DiscoverCatalogChoice(
                    key = "provider:$mediaType",
                    addonId = PROVIDER_STREAM_ADDON_ID,
                    addonName = PROVIDER_SOURCE_LABEL,
                    catalogId = "provider_$mediaType",
                    catalogName = label,
                    type = mediaType,
                    genreOptions = cats.map { it.categoryName }.distinct(),
                    supportsSkip = true,
                    isProvider = true,
                )
            }
        } else {
            emptyList()
        }

        return addonChoices + providerChoices
    }

    suspend fun loadDiscoverCatalogPage(
        choice: DiscoverCatalogChoice,
        genre: String?,
        skip: Int,
        bypassCache: Boolean = false,
    ): Result<List<StremioMetaItem>> {
        if (choice.isProvider) {
            val providerRepo = providerVodRepository
                ?: return Result.success(emptyList())
            return runCatching {
                val (items, _) = providerRepo.loadProviderDiscoverPage(
                    mediaType = choice.type,
                    categoryName = genre,
                    limit = 60,
                    offset = skip,
                )
                cacheItems(items)
                items
            }
        }

        val enabled = addonRepository.getEnabledAddonEntities()
        val targetEntity = enabled.firstOrNull { it.first.id == choice.addonId }?.first
            ?: return Result.failure(IllegalStateException("Addon is disabled or removed."))

        val extras = linkedMapOf<String, String>()
        if (!genre.isNullOrBlank()) {
            extras["genre"] = genre
        }
        if (skip > 0) {
            extras["skip"] = skip.toString()
        }

        return runCatching {
            val items = httpClient.fetchCatalog(
                manifestUrl = targetEntity.manifestUrl,
                type = choice.type,
                catalogId = choice.catalogId,
                extras = extras,
                bypassCache = bypassCache,
            ).map { it.copy(sourceLabel = targetEntity.name) }
            cacheItems(items)
            items
        }.recoverCatching { t ->
            throw IllegalStateException(StremioUrlUtils.sanitizeErrorMessage(t, targetEntity.domain))
        }
    }

    suspend fun searchCatalogs(
        query: String,
        typeFilter: String? = null,
        sourceFilter: VodSourceFilter = VodSourceFilter.ALL,
    ): Pair<List<StremioMetaItem>, List<AddonStatusItem>> = supervisorScope {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@supervisorScope emptyList<StremioMetaItem>() to emptyList()

        val addonTasks = mutableListOf<Deferred<Pair<List<StremioMetaItem>, AddonStatusItem>>>()
        if (sourceFilter != VodSourceFilter.PROVIDER) {
            val enabled = addonRepository.getEnabledAddonEntities()
            for ((entity, manifest) in enabled) {
                val searchable = manifest.catalogs.filter { catalog ->
                    catalog.supportsSearch &&
                        AddonRequestRouter.supportsCatalog(manifest, catalog.type, catalog.id) &&
                        (typeFilter.isNullOrBlank() || catalog.type.equals(typeFilter, ignoreCase = true))
                }
                for (catalog in searchable) {
                    addonTasks += async {
                        try {
                            val items = httpClient.fetchCatalog(
                                manifestUrl = entity.manifestUrl,
                                type = catalog.type,
                                catalogId = catalog.id,
                                extras = mapOf("search" to cleanQuery),
                            ).map { it.copy(sourceLabel = entity.name) }
                            cacheItems(items)
                            items to AddonStatusItem(
                                addonId = entity.id,
                                addonName = entity.name,
                                domain = entity.domain,
                                success = true,
                                resultCount = items.size,
                            )
                        } catch (t: Throwable) {
                            emptyList<StremioMetaItem>() to AddonStatusItem(
                                addonId = entity.id,
                                addonName = entity.name,
                                domain = entity.domain,
                                success = false,
                                errorMessage = StremioUrlUtils.sanitizeErrorMessage(t, entity.domain),
                            )
                        }
                    }
                }
            }
        }

        val providerTask: Deferred<Pair<List<StremioMetaItem>, AddonStatusItem?>>? =
            if (sourceFilter != VodSourceFilter.ADDONS && providerVodRepository != null) {
                async {
                    val items = providerVodRepository.searchProviderItems(
                        query = cleanQuery,
                        mediaType = typeFilter,
                        limit = 50,
                    )
                    cacheItems(items)
                    val hasXtream = providerVodRepository.hasXtreamPlaylists.first()
                    val status = if (hasXtream || items.isNotEmpty()) {
                        AddonStatusItem(
                            addonId = PROVIDER_STREAM_ADDON_ID,
                            addonName = PROVIDER_SOURCE_LABEL,
                            domain = "provider",
                            success = true,
                            resultCount = items.size,
                        )
                    } else {
                        null
                    }
                    items to status
                }
            } else {
                null
            }

        val addonResults = addonTasks.awaitAll()
        val providerPair = providerTask?.await()

        val addonItems = addonResults.flatMap { it.first }
        val providerItems = providerPair?.first.orEmpty()

        val merged = buildList {
            if (sourceFilter == VodSourceFilter.PROVIDER) {
                addAll(providerItems)
            } else {
                addAll(providerItems)
                addAll(addonItems)
            }
        }.distinctBy { "${it.sourceLabel}:${it.type.lowercase()}:${it.id}" }

        val statuses = buildList {
            providerPair?.second?.let { add(it) }
            addAll(addonResults.map { it.second })
        }

        merged to statuses
    }

    suspend fun getMetaDetails(type: String, metaId: String): StremioMetaDetails {
        val cacheKey = VodLibraryEntity.buildMetaKey(type, metaId)
        if (ProviderVodIdUtils.isProviderMetaId(metaId)) {
            val providerDetails = providerVodRepository?.getProviderMetaDetails(type = type, metaId = metaId)
            if (providerDetails != null) {
                metaDetailsCache[cacheKey] = providerDetails
                metaTypeHints[providerDetails.id] = providerDetails.type
                return providerDetails
            }
        }

        val enabled = addonRepository.getEnabledAddonEntities()
        val matchingMetaAddons = enabled.filter { (_, manifest) ->
            AddonRequestRouter.supportsResource(
                manifest = manifest,
                resourceName = "meta",
                type = type,
                targetId = metaId,
            )
        }

        val fetched = coroutineScope {
            for ((entity, _) in matchingMetaAddons) {
                val candidate = runCatching {
                    httpClient.fetchMeta(
                        manifestUrl = entity.manifestUrl,
                        type = type,
                        id = metaId,
                    )
                }.getOrNull()
                if (candidate != null) {
                    val cachedItem = itemLookupCache[cacheKey]
                    val resolvedImdb = candidate.imdbId.ifBlank { cachedItem?.imdbId.orEmpty() }
                    val resolvedTmdb = candidate.tmdbId.ifBlank { cachedItem?.tmdbId.orEmpty() }
                    val source = candidate.sourceLabel.ifBlank {
                        cachedItem?.sourceLabel?.ifBlank { null } ?: entity.name
                    }
                    return@coroutineScope candidate.copy(
                        imdbId = resolvedImdb,
                        tmdbId = resolvedTmdb,
                        sourceLabel = source,
                    )
                }
            }
            null
        }

        if (fetched != null) {
            metaDetailsCache[cacheKey] = fetched
            metaTypeHints[fetched.id] = fetched.type
            return fetched
        }

        metaDetailsCache[cacheKey]?.let { return it }

        val cachedItem = itemLookupCache[cacheKey]
        if (cachedItem != null) {
            return StremioMetaDetails(
                id = cachedItem.id,
                type = cachedItem.type,
                name = cachedItem.name,
                posterUrl = cachedItem.posterUrl,
                backgroundUrl = cachedItem.backgroundUrl,
                year = cachedItem.year,
                rating = cachedItem.rating,
                description = cachedItem.description,
                genres = cachedItem.genres,
                imdbId = cachedItem.imdbId,
                tmdbId = cachedItem.tmdbId,
                sourceLabel = cachedItem.sourceLabel,
            )
        }

        val libraryEntry = vodLibraryDao.getEntry(cacheKey)
        if (libraryEntry != null) {
            return StremioMetaDetails(
                id = libraryEntry.metaId,
                type = libraryEntry.type,
                name = libraryEntry.name,
                posterUrl = libraryEntry.posterUrl,
                year = libraryEntry.year,
                sourceLabel = if (ProviderVodIdUtils.isProviderMetaId(libraryEntry.metaId)) {
                    PROVIDER_SOURCE_LABEL
                } else {
                    ""
                },
            )
        }

        return StremioMetaDetails(
            id = metaId,
            type = type,
            name = metaId,
        )
    }

    suspend fun loadStreamsAndSubtitles(
        type: String,
        targetId: String,
        details: StremioMetaDetails? = null,
    ): StreamLookupResult = supervisorScope {
        val isProviderTarget = ProviderVodIdUtils.isProviderMetaId(targetId)
        val baseMetaId = if (isProviderTarget) {
            ProviderVodIdUtils.parseAppMetaId(targetId)?.let { (pid, rid) ->
                ProviderVodIdUtils.buildAppMetaId(pid, rid)
            } ?: targetId
        } else {
            targetId.substringBefore(':')
        }

        val cacheKey = VodLibraryEntity.buildMetaKey(type, baseMetaId)
        val effectiveDetails = details
            ?: metaDetailsCache[cacheKey]
            ?: itemLookupCache[cacheKey]?.let { item ->
                StremioMetaDetails(
                    id = item.id,
                    type = item.type,
                    name = item.name,
                    posterUrl = item.posterUrl,
                    backgroundUrl = item.backgroundUrl,
                    year = item.year,
                    rating = item.rating,
                    description = item.description,
                    genres = item.genres,
                    imdbId = item.imdbId,
                    tmdbId = item.tmdbId,
                    sourceLabel = item.sourceLabel,
                )
            }

        val providerTask: Deferred<AddonStreamsGroup?> = async {
            providerVodRepository?.resolveMatchedProviderStream(
                type = type,
                targetId = targetId,
                details = effectiveDetails,
            )
        }

        val enabled = if (isProviderTarget) {
            emptyList()
        } else {
            addonRepository.getEnabledAddonEntities()
        }

        val streamAddons = enabled.filter { (_, manifest) ->
            AddonRequestRouter.supportsResource(
                manifest = manifest,
                resourceName = "stream",
                type = type,
                targetId = targetId,
            )
        }

        val subtitleAddons = enabled.filter { (_, manifest) ->
            AddonRequestRouter.supportsResource(
                manifest = manifest,
                resourceName = "subtitles",
                type = type,
                targetId = targetId,
            )
        }

        val playbackSettings = playbackSettingsRepository?.getSettings() ?: PlaybackSettings()
        val showTorrentStreams = playbackSettings.showTorrentStreams
        val streamOrder = playbackSettings.streamOrder

        val streamTasks = streamAddons.map { (entity, _) ->
            async {
                try {
                    val streams = httpClient.fetchStreams(
                        addonId = entity.id,
                        addonName = entity.name,
                        manifestUrl = entity.manifestUrl,
                        type = type,
                        id = targetId,
                    ).map { it.copy(addonManifestId = entity.manifestId) }
                    val visibleStreams = if (showTorrentStreams) {
                        streams
                    } else {
                        streams.filterNot { it.isTorrentOnly }
                    }
                    val sortedStreams = sortStreamsForPreference(visibleStreams, streamOrder)
                    AddonStreamsGroup(
                        addonId = entity.id,
                        addonName = entity.name,
                        domain = entity.domain,
                        streams = sortedStreams,
                    ) to AddonStatusItem(
                        addonId = entity.id,
                        addonName = entity.name,
                        domain = entity.domain,
                        success = true,
                        resultCount = sortedStreams.size,
                    )
                } catch (t: Throwable) {
                    val safeError = StremioUrlUtils.sanitizeErrorMessage(t, entity.domain)
                    AddonStreamsGroup(
                        addonId = entity.id,
                        addonName = entity.name,
                        domain = entity.domain,
                        streams = emptyList(),
                        errorMessage = safeError,
                    ) to AddonStatusItem(
                        addonId = entity.id,
                        addonName = entity.name,
                        domain = entity.domain,
                        success = false,
                        errorMessage = safeError,
                    )
                }
            }
        }

        val subtitleTasks = subtitleAddons.map { (entity, _) ->
            async {
                runCatching {
                    httpClient.fetchSubtitles(
                        manifestUrl = entity.manifestUrl,
                        type = type,
                        id = targetId,
                    )
                }.getOrDefault(emptyList())
            }
        }

        val providerGroup = providerTask.await()
        val streamResults = streamTasks.awaitAll()
        val addonSubtitles = subtitleTasks.awaitAll()
            .flatten()
            .distinctBy { it.url }

        val sortedAddonGroups = streamResults
            .map { it.first }
            .sortedBy { grp ->
                when (streamOrder) {
                    StreamOrderPreference.DIRECT_FIRST -> grp.streams.minOfOrNull { it.streamSortPriority } ?: Int.MAX_VALUE
                    StreamOrderPreference.TORRENT_FIRST -> grp.streams.minOfOrNull { stream ->
                        when {
                            stream.isTorrentStream -> 0
                            stream.isDirectPlayable -> 1
                            else -> 2
                        }
                    } ?: Int.MAX_VALUE
                    StreamOrderPreference.MIXED_BY_QUALITY -> -(grp.streams.maxOfOrNull { it.resolutionRank } ?: -1)
                }
            }

        val finalGroups = buildList {
            if (providerGroup != null) add(providerGroup)
            addAll(sortedAddonGroups)
        }

        val finalStatuses = buildList {
            if (providerGroup != null) {
                add(
                    AddonStatusItem(
                        addonId = PROVIDER_STREAM_ADDON_ID,
                        addonName = PROVIDER_STREAM_GROUP_NAME,
                        domain = "provider",
                        success = true,
                        resultCount = providerGroup.streams.size,
                    ),
                )
            }
            addAll(streamResults.map { it.second })
        }

        StreamLookupResult(
            targetId = targetId,
            groups = finalGroups,
            statuses = finalStatuses,
            addonSubtitles = addonSubtitles,
        )
    }

    suspend fun createDirectProviderPlaybackSession(
        details: StremioMetaDetails,
        selectedVideo: StremioMetaVideo?,
        resumePositionMs: Long,
    ): VodPlaybackLaunchSpec? {
        val targetId = selectedVideo?.id ?: details.id
        val providerGroup = providerVodRepository?.resolveMatchedProviderStream(
            type = details.type,
            targetId = targetId,
            details = details,
        ) ?: return null

        val directStream = providerGroup.streams.firstOrNull { it.isDirectPlayable } ?: return null
        return createPlaybackSession(
            details = details,
            stream = directStream,
            selectedVideo = selectedVideo,
            addonSubtitles = emptyList(),
            resumePositionMs = resumePositionMs,
        )
    }

    suspend fun createPlaybackSession(
        details: StremioMetaDetails,
        stream: StremioStream,
        selectedVideo: StremioMetaVideo?,
        addonSubtitles: List<StremioSubtitleTrack>,
        resumePositionMs: Long,
        alternateStreams: List<StremioStream> = emptyList(),
    ): VodPlaybackLaunchSpec {
        val streamUrl = requireNotNull(stream.url) { "Stream does not have a direct URL." }
        val episodeId = selectedVideo?.id ?: details.id
        val episodeTitle = selectedVideo?.title.orEmpty()
        val subtitleLabel = buildString {
            if (selectedVideo != null) {
                append("S${selectedVideo.season} · E${selectedVideo.episode}")
                if (selectedVideo.title.isNotBlank()) {
                    append(" — ${selectedVideo.title}")
                }
            } else if (details.year.isNotBlank()) {
                append(details.year)
            }
        }
        val mergedSubtitles = (stream.subtitles + addonSubtitles)
            .filter { it.url.isNotBlank() }
            .distinctBy { it.url }

        val alternateSpecs = alternateStreams
            .filter { it.isDirectPlayable && it != stream }
            .take(6)
            .map { altStream ->
                val altSubs = (altStream.subtitles + addonSubtitles)
                    .filter { it.url.isNotBlank() }
                    .distinctBy { it.url }
                val altKey = PlaybackHistorySanitizer.buildStreamKey(altStream, details.id, episodeId)
                playbackSessionStore.createSession { altId ->
                    VodPlaybackLaunchSpec(
                        sessionId = altId,
                        streamUrl = altStream.url.orEmpty(),
                        requestHeaders = altStream.requestHeaders,
                        title = details.name,
                        subtitle = subtitleLabel,
                        metaId = details.id,
                        metaType = details.type,
                        episodeId = episodeId,
                        episodeTitle = episodeTitle,
                        season = selectedVideo?.season,
                        episodeNumber = selectedVideo?.episode,
                        posterUrl = details.posterUrl,
                        streamName = PlaybackHistorySanitizer.sanitizeText(altStream.displayHeadline),
                        subtitles = altSubs,
                        resumePositionMs = resumePositionMs,
                        torrentFilename = PlaybackHistorySanitizer.sanitizeFilename(altStream.filename),
                        sourceAddonId = altStream.addonId,
                        sourceAddonManifestId = altStream.addonManifestId,
                        sourceAddonName = PlaybackHistorySanitizer.sanitizeText(altStream.addonName),
                        streamKey = altKey,
                    )
                }
            }

        val resolvedStreamKey = PlaybackHistorySanitizer.buildStreamKey(stream, details.id, episodeId)
        val safeFilename = PlaybackHistorySanitizer.sanitizeFilename(stream.filename)
        val safeStreamName = PlaybackHistorySanitizer.sanitizeText(stream.displayHeadline)
        val safeAddonName = PlaybackHistorySanitizer.sanitizeText(stream.addonName)

        return playbackSessionStore.createSession { sessionId ->
            VodPlaybackLaunchSpec(
                sessionId = sessionId,
                streamUrl = streamUrl,
                requestHeaders = stream.requestHeaders,
                title = details.name,
                subtitle = subtitleLabel,
                metaId = details.id,
                metaType = details.type,
                episodeId = episodeId,
                episodeTitle = episodeTitle,
                season = selectedVideo?.season,
                episodeNumber = selectedVideo?.episode,
                posterUrl = details.posterUrl,
                streamName = safeStreamName,
                subtitles = mergedSubtitles,
                resumePositionMs = resumePositionMs,
                torrentFilename = safeFilename,
                alternateStreamSessionIds = alternateSpecs.map { it.sessionId },
                sourceAddonId = stream.addonId,
                sourceAddonManifestId = stream.addonManifestId,
                sourceAddonName = safeAddonName,
                streamKey = resolvedStreamKey,
            )
        }
    }

    fun createTorrentPlaybackSession(
        streamUrl: String,
        infoHash: String,
        fileIdx: Int,
        sources: List<String>,
        filename: String,
        title: String,
        subtitle: String,
        metaId: String,
        metaType: String,
        episodeId: String,
        episodeTitle: String,
        season: Int?,
        episodeNumber: Int?,
        posterUrl: String,
        streamName: String,
        resumePositionMs: Long,
        sourceAddonId: Long = 0L,
        sourceAddonManifestId: String = "",
        sourceAddonName: String = "",
        streamKey: String = "",
    ): VodPlaybackLaunchSpec {
        val cleanHash = infoHash.trim().lowercase()
        val safeFilename = PlaybackHistorySanitizer.sanitizeFilename(filename)
        val safeStreamName = PlaybackHistorySanitizer.sanitizeText(streamName)
        val safeAddonName = PlaybackHistorySanitizer.sanitizeText(sourceAddonName)
        val resolvedStreamKey = streamKey.ifBlank {
            PlaybackHistorySanitizer.buildTorrentKey(cleanHash, fileIdx)
        }
        return playbackSessionStore.createSession { sessionId ->
            VodPlaybackLaunchSpec(
                sessionId = sessionId,
                streamUrl = streamUrl,
                title = title,
                subtitle = subtitle,
                metaId = metaId,
                metaType = metaType,
                episodeId = episodeId,
                episodeTitle = episodeTitle,
                season = season,
                episodeNumber = episodeNumber,
                posterUrl = posterUrl,
                streamName = safeStreamName,
                resumePositionMs = resumePositionMs,
                torrentInfoHash = cleanHash,
                torrentFileIdx = fileIdx,
                torrentSources = sources,
                torrentFilename = safeFilename,
                sourceAddonId = sourceAddonId,
                sourceAddonManifestId = sourceAddonManifestId,
                sourceAddonName = safeAddonName,
                streamKey = resolvedStreamKey,
            )
        }
    }

    suspend fun resumeFromHistoryEntity(
        entry: VodLibraryEntity,
        streamingServerConnected: Boolean = false,
        torrentSessionStore: TorrentLaunchSessionStore? = null,
    ): VodHistoryResumeOutcome {
        val playbackSettings = playbackSettingsRepository?.getSettings() ?: PlaybackSettings()
        if (entry.type == VodLibraryEntity.TYPE_TORRENT) {
            if (playbackSettings.showTorrentStreams &&
                streamingServerConnected &&
                torrentSessionStore != null &&
                entry.torrentInfoHash.isNotBlank() &&
                entry.torrentFileIdx != null
            ) {
                val launchSpec = torrentSessionStore.createSession { sessionId ->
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
                return VodHistoryResumeOutcome.TorrentSession(
                    torrentSessionId = launchSpec.sessionId,
                    title = launchSpec.title,
                    subtitle = launchSpec.subtitle,
                )
            }
            return VodHistoryResumeOutcome.NotFound
        }

        val details = getMetaDetails(type = entry.type, metaId = entry.metaId)
        val isEpisodeTarget = entry.type.equals("series", ignoreCase = true) ||
            (entry.lastSeason != null && entry.lastEpisodeNumber != null) ||
            entry.lastEpisodeId.contains(':')
        val selectedVideo: StremioMetaVideo? = if (isEpisodeTarget) {
            details.videos.firstOrNull { video ->
                (entry.lastEpisodeId.isNotBlank() && video.id == entry.lastEpisodeId) ||
                    (entry.lastSeason != null && entry.lastEpisodeNumber != null &&
                        video.season == entry.lastSeason && video.episode == entry.lastEpisodeNumber)
            } ?: entry.lastEpisodeId.takeIf { it.isNotBlank() }?.let { epId ->
                StremioMetaVideo(
                    id = epId,
                    title = entry.lastEpisodeTitle,
                    season = entry.lastSeason ?: 1,
                    episode = entry.lastEpisodeNumber ?: 1,
                )
            }
        } else {
            null
        }

        val targetId = selectedVideo?.id ?: entry.lastEpisodeId.ifBlank { details.id }
        val lookup = loadStreamsAndSubtitles(
            type = details.type,
            targetId = targetId,
            details = details,
        )
        val allStreams = lookup.groups.flatMap { it.streams }
        val directPlayables = allStreams.filter { it.isDirectPlayable }
        val playableStreams = allStreams.filter { stream ->
            stream.isDirectPlayable ||
                (stream.isTorrentStream && playbackSettings.showTorrentStreams && streamingServerConnected && torrentSessionStore != null)
        }
        if (playableStreams.isEmpty()) {
            return VodHistoryResumeOutcome.NotFound
        }

        val chosen = findMatchingHistoryStream(
            entry = entry,
            metaId = details.id,
            targetId = targetId,
            candidates = playableStreams,
        ) ?: return VodHistoryResumeOutcome.NotFound

        val resumeMs = if (entry.isCompleted) 0L else entry.positionMs
        if (chosen.isDirectPlayable) {
            val session = createPlaybackSession(
                details = details,
                stream = chosen,
                selectedVideo = selectedVideo,
                addonSubtitles = lookup.addonSubtitles,
                resumePositionMs = resumeMs,
                alternateStreams = directPlayables.filter { it != chosen },
            )
            return VodHistoryResumeOutcome.VodSession(
                sessionId = session.sessionId,
                title = session.title,
                subtitle = session.subtitle,
            )
        }

        val torrentSpec = chosen.torrentSpec ?: return VodHistoryResumeOutcome.NotFound
        val subtitleLabel = buildString {
            if (selectedVideo != null) {
                append("S${selectedVideo.season} · E${selectedVideo.episode}")
                if (selectedVideo.title.isNotBlank()) {
                    append(" — ${selectedVideo.title}")
                }
            } else if (details.year.isNotBlank()) {
                append(details.year)
            }
        }
        val safeFilename = PlaybackHistorySanitizer.sanitizeFilename(
            chosen.filename?.takeIf { it.isNotBlank() } ?: torrentSpec.displayName,
        ).ifBlank { entry.torrentFilename }
        val safeStreamName = PlaybackHistorySanitizer.sanitizeText(chosen.displayHeadline)
            .ifBlank { entry.lastStreamName }
        val launchSpec = torrentSessionStore!!.createSession { sessionId ->
            TorrentLaunchSpec(
                sessionId = sessionId,
                infoHash = torrentSpec.infoHash,
                explicitFileIdx = torrentSpec.fileIdx ?: entry.torrentFileIdx,
                sources = torrentSpec.sources,
                filenameHint = safeFilename.ifBlank { null },
                title = details.name,
                subtitle = subtitleLabel,
                metaId = details.id,
                metaType = details.type,
                episodeId = targetId,
                episodeTitle = selectedVideo?.title.orEmpty(),
                season = selectedVideo?.season,
                episodeNumber = selectedVideo?.episode,
                posterUrl = details.posterUrl,
                streamName = safeStreamName,
                resumePositionMs = resumeMs,
                sourceAddonId = chosen.addonId,
                sourceAddonManifestId = chosen.addonManifestId,
                sourceAddonName = PlaybackHistorySanitizer.sanitizeText(chosen.addonName),
                streamKey = PlaybackHistorySanitizer.buildStreamKey(chosen, details.id, targetId),
            )
        }
        return VodHistoryResumeOutcome.TorrentSession(
            torrentSessionId = launchSpec.sessionId,
            title = launchSpec.title,
            subtitle = launchSpec.subtitle,
        )
    }

    private fun findMatchingHistoryStream(
        entry: VodLibraryEntity,
        metaId: String,
        targetId: String,
        candidates: List<StremioStream>,
    ): StremioStream? {
        if (entry.streamKey.isNotBlank()) {
            candidates.firstOrNull { stream ->
                PlaybackHistorySanitizer.buildStreamKey(stream, metaId, targetId) == entry.streamKey
            }?.let { return it }
        }
        if (entry.torrentInfoHash.isNotBlank()) {
            candidates.firstOrNull { stream ->
                val tSpec = stream.torrentSpec ?: return@firstOrNull false
                tSpec.infoHash.equals(entry.torrentInfoHash, ignoreCase = true) &&
                    (entry.torrentFileIdx == null || tSpec.fileIdx == null || tSpec.fileIdx == entry.torrentFileIdx)
            }?.let { return it }
        }
        if (entry.torrentFilename.isNotBlank()) {
            candidates.firstOrNull { stream ->
                val candidateFile = PlaybackHistorySanitizer.sanitizeFilename(
                    stream.filename?.takeIf { it.isNotBlank() } ?: stream.torrentSpec?.displayName,
                )
                candidateFile.equals(entry.torrentFilename, ignoreCase = true)
            }?.let { return it }
        }
        if (entry.lastStreamName.isNotBlank()) {
            candidates.firstOrNull { stream ->
                val sameAddon = entry.sourceAddonManifestId.isBlank() ||
                    stream.addonManifestId == entry.sourceAddonManifestId
                sameAddon && PlaybackHistorySanitizer.sanitizeText(stream.displayHeadline)
                    .equals(entry.lastStreamName, ignoreCase = true)
            }?.let { return it }
        }
        if (entry.sourceAddonManifestId == VodLibraryEntity.PROVIDER_SOURCE_MANIFEST_ID ||
            ProviderVodIdUtils.isProviderMetaId(entry.metaId)
        ) {
            candidates.firstOrNull {
                it.addonManifestId == VodLibraryEntity.PROVIDER_SOURCE_MANIFEST_ID && it.isDirectPlayable
            }?.let { return it }
        }
        return candidates.firstOrNull { it.isDirectPlayable } ?: candidates.firstOrNull()
    }

    // ---- Assistant Methods (Privacy-safe: never return URLs or addon/provider addresses) ----

    suspend fun searchTitlesForAssistant(
        query: String,
        type: String? = null,
        limit: Int = 10,
    ): List<AssistantTitleSummary> = supervisorScope {
        val cleanQuery = query.trim()
        val cleanType = type?.trim()?.lowercase()?.ifBlank { null }

        val addonTask = async {
            searchCatalogs(
                query = cleanQuery,
                typeFilter = cleanType,
                sourceFilter = VodSourceFilter.ADDONS,
            ).first
        }
        val providerTask = async {
            providerVodRepository?.searchProviderItems(
                query = cleanQuery,
                mediaType = cleanType,
                limit = limit,
            ).orEmpty()
        }

        val remoteAddonItems = addonTask.await()
        val providerItems = providerTask.await()
        cacheItems(providerItems)

        val fallbackCachedAddons = if (remoteAddonItems.isEmpty()) {
            val lower = cleanQuery.lowercase()
            itemLookupCache.values.filter { item ->
                !ProviderVodIdUtils.isProviderMetaId(item.id) &&
                    item.name.lowercase().contains(lower) &&
                    (cleanType == null || item.type.equals(cleanType, ignoreCase = true))
            }
        } else {
            emptyList()
        }

        val effectiveAddons = (if (remoteAddonItems.isNotEmpty()) remoteAddonItems else fallbackCachedAddons)
            .map { item ->
                metaTypeHints[item.id] = item.type
                AssistantTitleSummary(
                    id = item.id,
                    type = item.type,
                    name = item.name,
                    year = item.year,
                    source = "Addon",
                )
            }

        val effectiveProvider = providerItems.map { item ->
            metaTypeHints[item.id] = item.type
            AssistantTitleSummary(
                id = item.id,
                type = item.type,
                name = item.name,
                year = item.year,
                source = PROVIDER_SOURCE_LABEL,
            )
        }

        // Balance results from both sources cleanly when both return hits.
        val merged = mutableListOf<AssistantTitleSummary>()
        var pIdx = 0
        var aIdx = 0
        while (merged.size < limit && (pIdx < effectiveProvider.size || aIdx < effectiveAddons.size)) {
            if (pIdx < effectiveProvider.size) {
                merged.add(effectiveProvider[pIdx++])
            }
            if (merged.size < limit && aIdx < effectiveAddons.size) {
                merged.add(effectiveAddons[aIdx++])
            }
        }
        merged
    }

    suspend fun getTitleDetailsForAssistant(id: String): StremioMetaDetails? {
        val cleanId = id.trim()
        if (cleanId.isEmpty()) return null
        val guessedType = metaTypeHints[cleanId]
        val candidates = if (guessedType != null) {
            listOf(guessedType, if (guessedType == "series") "movie" else "series")
        } else {
            listOf("movie", "series")
        }

        for (typeCandidate in candidates) {
            val details = getMetaDetails(type = typeCandidate, metaId = cleanId)
            if (details.name != cleanId || details.description.isNotBlank() || details.videos.isNotEmpty()) {
                return details
            }
        }
        return null
    }

    suspend fun listStreamsForAssistant(
        id: String,
        season: Int? = null,
        episode: Int? = null,
    ): List<AssistantIndexedStream> {
        val cleanId = id.trim()
        val details = getTitleDetailsForAssistant(cleanId)
        val metaType = when {
            season != null && episode != null -> "series"
            details != null -> details.type
            else -> metaTypeHints[cleanId] ?: "movie"
        }

        val targetVideo = if (season != null && episode != null) {
            details?.videos?.firstOrNull { it.season == season && it.episode == episode }
        } else {
            null
        }
        val targetId = when {
            targetVideo != null -> targetVideo.id
            season != null && episode != null -> "$cleanId:$season:$episode"
            else -> cleanId
        }

        val lookup = loadStreamsAndSubtitles(
            type = metaType,
            targetId = targetId,
            details = details,
        )
        assistantIndexedStreams.clear()

        val indexed = mutableListOf<AssistantIndexedStream>()
        var nextIndex = 0
        for (group in lookup.groups) {
            for (stream in group.streams) {
                if (stream.isTorrentOnly) continue
                val currentIdx = nextIndex++
                if (stream.isDirectPlayable) {
                    assistantIndexedStreams[currentIdx] = CachedAssistantStream(
                        metaId = details?.id ?: cleanId,
                        metaType = metaType,
                        title = details?.name ?: cleanId,
                        episodeId = targetId,
                        episodeTitle = targetVideo?.title.orEmpty(),
                        season = season,
                        episodeNumber = episode,
                        posterUrl = details?.posterUrl.orEmpty(),
                        stream = stream,
                        addonSubtitles = lookup.addonSubtitles,
                    )
                    indexed.add(
                        AssistantIndexedStream(
                            index = currentIdx,
                            addonName = group.addonName,
                            qualityText = stream.assistantSummaryText,
                            isPlayable = true,
                        ),
                    )
                }
            }
        }
        return indexed
    }

    suspend fun createPlaybackSessionFromAssistantIndex(index: Int): VodPlaybackLaunchSpec? {
        val cached = assistantIndexedStreams[index] ?: return null
        val entry = vodLibraryDao.getEntry(VodLibraryEntity.buildMetaKey(cached.metaType, cached.metaId))
        val resumeMs = if (entry != null && entry.lastEpisodeId == cached.episodeId) entry.positionMs else 0L
        val dummyDetails = StremioMetaDetails(
            id = cached.metaId,
            type = cached.metaType,
            name = cached.title,
            posterUrl = cached.posterUrl,
        )
        val video = if (cached.season != null && cached.episodeNumber != null) {
            StremioMetaVideo(
                id = cached.episodeId,
                title = cached.episodeTitle,
                season = cached.season,
                episode = cached.episodeNumber,
            )
        } else {
            null
        }
        return createPlaybackSession(
            details = dummyDetails,
            stream = cached.stream,
            selectedVideo = video,
            addonSubtitles = cached.addonSubtitles,
            resumePositionMs = resumeMs,
        )
    }

    private fun sortStreamsForPreference(
        streams: List<StremioStream>,
        streamOrder: StreamOrderPreference,
    ): List<StremioStream> {
        return when (streamOrder) {
            StreamOrderPreference.DIRECT_FIRST -> streams.sortedBy { it.streamSortPriority }
            StreamOrderPreference.TORRENT_FIRST -> streams.sortedBy { stream ->
                when {
                    stream.isTorrentStream -> 0
                    stream.isDirectPlayable -> 1
                    else -> 2
                }
            }
            StreamOrderPreference.MIXED_BY_QUALITY -> streams.sortedWith(
                compareBy<StremioStream> { it.isExternalOnly }
                    .thenByDescending { it.resolutionRank }
                    .thenByDescending { it.hasHdrOrDv }
                    .thenByDescending { it.parsedSizeBytes ?: 0L }
                    .thenBy { it.streamSortPriority },
            )
        }
    }

    private fun cacheItems(items: List<StremioMetaItem>) {
        for (item in items) {
            val key = VodLibraryEntity.buildMetaKey(item.type, item.id)
            itemLookupCache[key] = item
            metaTypeHints[item.id] = item.type
        }
    }
}
