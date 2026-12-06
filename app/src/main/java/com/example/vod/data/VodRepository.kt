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
import com.example.core.database.VodLibraryDao
import com.example.core.database.VodLibraryEntity
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.supervisorScope
import java.util.concurrent.ConcurrentHashMap

data class HomeCatalogRow(
    val key: String,
    val addonId: Long,
    val addonName: String,
    val catalogId: String,
    val catalogName: String,
    val type: String,
    val items: List<StremioMetaItem>,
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

class VodRepository(
    private val addonRepository: AddonRepository,
    private val httpClient: StremioHttpClient,
    private val vodLibraryDao: VodLibraryDao,
    private val playbackSessionStore: VodPlaybackSessionStore,
) {
    private val itemLookupCache = ConcurrentHashMap<String, StremioMetaItem>()
    private val metaDetailsCache = ConcurrentHashMap<String, StremioMetaDetails>()
    private val metaTypeHints = ConcurrentHashMap<String, String>()
    private val assistantIndexedStreams = ConcurrentHashMap<Int, CachedAssistantStream>()

    fun observeContinueWatching(): Flow<List<VodLibraryEntity>> =
        vodLibraryDao.observeContinueWatching()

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

    suspend fun savePlaybackProgress(
        spec: VodPlaybackLaunchSpec,
        positionMs: Long,
        durationMs: Long,
    ) {
        val key = VodLibraryEntity.buildMetaKey(spec.metaType, spec.metaId)
        val existing = vodLibraryDao.getEntry(key)
        val safePosition = positionMs.coerceAtLeast(0L)
        val safeDuration = durationMs.coerceAtLeast(0L)
        val finished = safeDuration > 0L && safePosition >= (safeDuration * 0.96).toLong()
        val now = System.currentTimeMillis()

        val updated = (existing ?: VodLibraryEntity(
            metaKey = key,
            metaId = spec.metaId,
            type = spec.metaType,
            name = spec.title,
            posterUrl = spec.posterUrl,
        )).copy(
            name = spec.title.ifBlank { existing?.name.orEmpty() },
            posterUrl = spec.posterUrl.ifBlank { existing?.posterUrl.orEmpty() },
            lastEpisodeId = spec.episodeId,
            lastEpisodeTitle = spec.episodeTitle,
            lastSeason = spec.season,
            lastEpisodeNumber = spec.episodeNumber,
            lastStreamName = spec.streamName,
            positionMs = if (finished) 0L else safePosition,
            durationMs = if (finished) 0L else safeDuration,
            lastWatchedAt = if (finished) 0L else now,
        )
        vodLibraryDao.upsert(updated)
    }

    suspend fun loadHomeCatalogs(bypassCache: Boolean = false): HomeFeedResult = supervisorScope {
        val enabled = addonRepository.getEnabledAddonEntities()
        val tasks = mutableListOf<kotlinx.coroutines.Deferred<Pair<HomeCatalogRow?, AddonStatusItem>>>()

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
                tasks += async {
                    try {
                        val items = httpClient.fetchCatalog(
                            manifestUrl = entity.manifestUrl,
                            type = catalog.type,
                            catalogId = catalog.id,
                            extras = emptyMap(),
                            bypassCache = bypassCache,
                        )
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

        val completed = tasks.awaitAll()
        HomeFeedResult(
            rows = completed.mapNotNull { it.first },
            statuses = completed.map { it.second }.distinctBy { "${it.addonId}:${it.success}:${it.errorMessage}" },
        )
    }

    suspend fun getDiscoverCatalogChoices(): List<DiscoverCatalogChoice> {
        val enabled = addonRepository.getEnabledAddonEntities()
        return buildList {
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
                            ),
                        )
                    }
                }
            }
        }
    }

    suspend fun loadDiscoverCatalogPage(
        choice: DiscoverCatalogChoice,
        genre: String?,
        skip: Int,
        bypassCache: Boolean = false,
    ): Result<List<StremioMetaItem>> {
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
            )
            cacheItems(items)
            items
        }.recoverCatching { t ->
            throw IllegalStateException(StremioUrlUtils.sanitizeErrorMessage(t, targetEntity.domain))
        }
    }

    suspend fun searchCatalogs(
        query: String,
        typeFilter: String? = null,
    ): Pair<List<StremioMetaItem>, List<AddonStatusItem>> = supervisorScope {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@supervisorScope emptyList<StremioMetaItem>() to emptyList()

        val enabled = addonRepository.getEnabledAddonEntities()
        val tasks = mutableListOf<kotlinx.coroutines.Deferred<Pair<List<StremioMetaItem>, AddonStatusItem>>>()

        for ((entity, manifest) in enabled) {
            val searchable = manifest.catalogs.filter { catalog ->
                catalog.supportsSearch &&
                    AddonRequestRouter.supportsCatalog(manifest, catalog.type, catalog.id) &&
                    (typeFilter.isNullOrBlank() || catalog.type.equals(typeFilter, ignoreCase = true))
            }
            for (catalog in searchable) {
                tasks += async {
                    try {
                        val items = httpClient.fetchCatalog(
                            manifestUrl = entity.manifestUrl,
                            type = catalog.type,
                            catalogId = catalog.id,
                            extras = mapOf("search" to cleanQuery),
                        )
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

        val results = tasks.awaitAll()
        val merged = results.flatMap { it.first }
            .distinctBy { "${it.type.lowercase()}:${it.id}" }
        val statuses = results.map { it.second }
        merged to statuses
    }

    suspend fun getMetaDetails(type: String, metaId: String): StremioMetaDetails {
        val cacheKey = VodLibraryEntity.buildMetaKey(type, metaId)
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
                    return@coroutineScope candidate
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
    ): StreamLookupResult = supervisorScope {
        val enabled = addonRepository.getEnabledAddonEntities()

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

        val streamTasks = streamAddons.map { (entity, _) ->
            async {
                try {
                    val streams = httpClient.fetchStreams(
                        addonId = entity.id,
                        addonName = entity.name,
                        manifestUrl = entity.manifestUrl,
                        type = type,
                        id = targetId,
                    )
                    AddonStreamsGroup(
                        addonId = entity.id,
                        addonName = entity.name,
                        domain = entity.domain,
                        streams = streams,
                    ) to AddonStatusItem(
                        addonId = entity.id,
                        addonName = entity.name,
                        domain = entity.domain,
                        success = true,
                        resultCount = streams.size,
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

        val streamResults = streamTasks.awaitAll()
        val addonSubtitles = subtitleTasks.awaitAll()
            .flatten()
            .distinctBy { it.url }

        StreamLookupResult(
            targetId = targetId,
            groups = streamResults.map { it.first },
            statuses = streamResults.map { it.second },
            addonSubtitles = addonSubtitles,
        )
    }

    suspend fun createPlaybackSession(
        details: StremioMetaDetails,
        stream: StremioStream,
        selectedVideo: StremioMetaVideo?,
        addonSubtitles: List<StremioSubtitleTrack>,
        resumePositionMs: Long,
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
                streamName = stream.displayHeadline,
                subtitles = mergedSubtitles,
                resumePositionMs = resumePositionMs,
            )
        }
    }

    // ---- Assistant Methods (Privacy-safe: never return URLs or addon addresses) ----

    suspend fun searchTitlesForAssistant(
        query: String,
        type: String? = null,
        limit: Int = 10,
    ): List<AssistantTitleSummary> {
        val cleanType = type?.trim()?.lowercase()?.ifBlank { null }
        val (remoteItems, _) = searchCatalogs(query = query, typeFilter = cleanType)
        val combined = if (remoteItems.isNotEmpty()) {
            remoteItems
        } else {
            val lower = query.trim().lowercase()
            itemLookupCache.values.filter { item ->
                item.name.lowercase().contains(lower) &&
                    (cleanType == null || item.type.equals(cleanType, ignoreCase = true))
            }
        }

        return combined.take(limit).map { item ->
            metaTypeHints[item.id] = item.type
            AssistantTitleSummary(
                id = item.id,
                type = item.type,
                name = item.name,
                year = item.year,
            )
        }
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

        val lookup = loadStreamsAndSubtitles(type = metaType, targetId = targetId)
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

    private fun cacheItems(items: List<StremioMetaItem>) {
        for (item in items) {
            val key = VodLibraryEntity.buildMetaKey(item.type, item.id)
            itemLookupCache[key] = item
            metaTypeHints[item.id] = item.type
        }
    }
}
