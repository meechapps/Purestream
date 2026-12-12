package com.example.vod.data

import androidx.room.withTransaction
import com.example.addons.data.StremioMetaDetails
import com.example.addons.data.StremioMetaItem
import com.example.addons.data.StremioMetaVideo
import com.example.addons.data.StremioStream
import com.example.core.database.AppDatabase
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistType
import com.example.core.database.ProviderCategorySummary
import com.example.core.database.ProviderVodIdUtils
import com.example.core.database.ProviderVodItemEntity
import com.example.core.database.ProviderVodMediaType
import com.example.playlists.data.PlaylistImportException
import com.example.playlists.data.XtreamClient
import com.example.playlists.data.XtreamSeriesInfo
import com.example.playlists.data.XtreamVodInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException

const val PROVIDER_SOURCE_LABEL = "My Provider"
const val PROVIDER_STREAM_GROUP_NAME = "From your provider"
const val PROVIDER_STREAM_ADDON_ID = -100L
const val PROVIDER_REFRESH_INTERVAL_HOURS = 24L
private const val PROVIDER_REFRESH_INTERVAL_MS = PROVIDER_REFRESH_INTERVAL_HOURS * 3_600_000L
private const val INFO_CACHE_TTL_MS = 10 * 60_000L
private val URL_REDACT_REGEX = Regex("(?:https?|stremio)://\\S+", RegexOption.IGNORE_CASE)

data class ProviderVodSyncStatus(
    val isSyncing: Boolean = false,
    val activePlaylistName: String? = null,
    val currentPhase: String = "",
    val completedPlaylists: Int = 0,
    val totalPlaylists: Int = 0,
    val moviesImported: Int = 0,
    val seriesImported: Int = 0,
    val lastSyncedAt: Long = 0L,
    val lastErrorMessage: String? = null,
)

private data class TimedCacheEntry<T>(
    val value: T,
    val cachedAtMs: Long,
)

class ProviderVodRepository(
    private val database: AppDatabase,
    private val xtreamClient: XtreamClient,
) {
    private val playlistDao = database.playlistDao()
    private val providerVodDao = database.providerVodDao()
    private val matcher = ProviderVodMatcher(providerVodDao)
    private val syncMutex = Mutex()

    private val _syncStatus = MutableStateFlow(ProviderVodSyncStatus())
    val syncStatus: StateFlow<ProviderVodSyncStatus> = _syncStatus.asStateFlow()

    private val vodInfoCache = ConcurrentHashMap<String, TimedCacheEntry<XtreamVodInfo>>()
    private val seriesInfoCache = ConcurrentHashMap<String, TimedCacheEntry<XtreamSeriesInfo>>()

    val hasXtreamPlaylists: Flow<Boolean> = playlistDao.observeXtreamPlaylistCount().map { it > 0 }
    val totalProviderVodCount: Flow<Int> = providerVodDao.observeTotalItemCount()
    val xtreamPlaylists: Flow<List<PlaylistEntity>> = playlistDao.observePlaylists().map { list ->
        list.filter { it.type == PlaylistType.XTREAM.name }
    }

    fun clearSyncError() {
        _syncStatus.update { it.copy(lastErrorMessage = null) }
    }

    suspend fun refreshIfStale(nowMs: Long = System.currentTimeMillis()) {
        val playlists = withContext(Dispatchers.IO) { playlistDao.getXtreamPlaylists() }
        if (playlists.isEmpty()) return
        val needsRefresh = playlists.any { playlist ->
            playlist.vodLastUpdatedAt == 0L || (nowMs - playlist.vodLastUpdatedAt) >= PROVIDER_REFRESH_INTERVAL_MS
        }
        if (needsRefresh) {
            refreshAllProviderLibraries(nowMs = nowMs)
        }
    }

    suspend fun refreshAllProviderLibraries(nowMs: Long = System.currentTimeMillis()): Result<Int> {
        if (!syncMutex.tryLock()) {
            return Result.success(0)
        }
        return try {
            withContext(Dispatchers.IO) {
                val xtreamList = playlistDao.getXtreamPlaylists()
                if (xtreamList.isEmpty()) {
                    _syncStatus.update {
                        it.copy(
                            isSyncing = false,
                            activePlaylistName = null,
                            currentPhase = "",
                            completedPlaylists = 0,
                            totalPlaylists = 0,
                            lastErrorMessage = null,
                        )
                    }
                    return@withContext Result.success(0)
                }

                _syncStatus.update {
                    it.copy(
                        isSyncing = true,
                        activePlaylistName = xtreamList.first().name,
                        currentPhase = "Movies",
                        completedPlaylists = 0,
                        totalPlaylists = xtreamList.size,
                        moviesImported = 0,
                        seriesImported = 0,
                        lastErrorMessage = null,
                    )
                }

                var runningMovies = 0
                var runningSeries = 0
                val errors = mutableListOf<String>()

                for ((index, playlist) in xtreamList.withIndex()) {
                    _syncStatus.update {
                        it.copy(
                            activePlaylistName = playlist.name,
                            completedPlaylists = index,
                        )
                    }
                    val outcome = importForSinglePlaylist(
                        playlist = playlist,
                        nowMs = nowMs,
                        baseMovies = runningMovies,
                        baseSeries = runningSeries,
                    )
                    runningMovies += outcome.moviesImported
                    runningSeries += outcome.seriesImported
                    if (outcome.errorMessage != null) {
                        errors.add("${playlist.name}: ${outcome.errorMessage}")
                    }
                }

                vodInfoCache.clear()
                seriesInfoCache.clear()

                val combinedError = errors.takeIf { it.isNotEmpty() }?.joinToString("\n")
                val totalImported = runningMovies + runningSeries
                _syncStatus.update {
                    it.copy(
                        isSyncing = false,
                        activePlaylistName = null,
                        currentPhase = "",
                        completedPlaylists = xtreamList.size,
                        totalPlaylists = xtreamList.size,
                        moviesImported = runningMovies,
                        seriesImported = runningSeries,
                        lastSyncedAt = if (errors.isEmpty() || totalImported > 0) nowMs else it.lastSyncedAt,
                        lastErrorMessage = combinedError,
                    )
                }

                if (errors.isNotEmpty() && totalImported == 0) {
                    Result.failure(PlaylistImportException(combinedError.orEmpty()))
                } else {
                    Result.success(totalImported)
                }
            }
        } finally {
            syncMutex.unlock()
        }
    }

    suspend fun refreshProviderLibraryForPlaylist(
        playlistId: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Result<Int> {
        if (!syncMutex.tryLock()) {
            return Result.success(0)
        }
        return try {
            withContext(Dispatchers.IO) {
                val playlist = playlistDao.getPlaylistById(playlistId)
                    ?: return@withContext Result.failure(PlaylistImportException("Playlist not found."))
                if (playlist.type != PlaylistType.XTREAM.name) {
                    return@withContext Result.success(0)
                }

                _syncStatus.update {
                    it.copy(
                        isSyncing = true,
                        activePlaylistName = playlist.name,
                        currentPhase = "Movies",
                        completedPlaylists = 0,
                        totalPlaylists = 1,
                        moviesImported = 0,
                        seriesImported = 0,
                        lastErrorMessage = null,
                    )
                }

                val outcome = importForSinglePlaylist(
                    playlist = playlist,
                    nowMs = nowMs,
                    baseMovies = 0,
                    baseSeries = 0,
                )

                vodInfoCache.clear()
                seriesInfoCache.clear()

                _syncStatus.update {
                    it.copy(
                        isSyncing = false,
                        activePlaylistName = null,
                        currentPhase = "",
                        completedPlaylists = 1,
                        totalPlaylists = 1,
                        moviesImported = outcome.moviesImported,
                        seriesImported = outcome.seriesImported,
                        lastSyncedAt = if (outcome.errorMessage == null) nowMs else it.lastSyncedAt,
                        lastErrorMessage = outcome.errorMessage,
                    )
                }

                if (outcome.errorMessage != null && outcome.moviesImported + outcome.seriesImported == 0) {
                    Result.failure(PlaylistImportException(outcome.errorMessage))
                } else {
                    Result.success(outcome.moviesImported + outcome.seriesImported)
                }
            }
        } finally {
            syncMutex.unlock()
        }
    }

    suspend fun loadProviderHomeRows(
        categoryLimit: Int = 20,
        itemsPerCategory: Int = 20,
    ): List<HomeCatalogRow> = withContext(Dispatchers.IO) {
        val categories = providerVodDao.getTopCategories(limit = categoryLimit)
        if (categories.isEmpty()) return@withContext emptyList()

        categories.mapNotNull { category ->
            val items = providerVodDao.getCategoryItemsPreview(
                mediaType = category.mediaType,
                categoryName = category.categoryName,
                limit = itemsPerCategory,
            ).map { it.toStremioMetaItem() }
            if (items.isEmpty()) {
                null
            } else {
                HomeCatalogRow(
                    key = "provider:${category.mediaType}:${category.categoryName}",
                    addonId = PROVIDER_STREAM_ADDON_ID,
                    addonName = PROVIDER_SOURCE_LABEL,
                    catalogId = category.categoryName,
                    catalogName = category.categoryName,
                    type = category.mediaType,
                    items = items,
                    isProvider = true,
                )
            }
        }
    }

    suspend fun getProviderDiscoverCategories(mediaType: String?): List<ProviderCategorySummary> =
        withContext(Dispatchers.IO) {
            val cleanType = mediaType?.trim()?.lowercase()?.ifBlank { null }
            providerVodDao.getCategories(mediaType = cleanType)
        }

    suspend fun loadProviderDiscoverPage(
        mediaType: String?,
        categoryName: String?,
        query: String = "",
        limit: Int = 60,
        offset: Int = 0,
    ): Pair<List<StremioMetaItem>, Int> = withContext(Dispatchers.IO) {
        val cleanType = mediaType?.trim()?.lowercase()?.ifBlank { null }
        val cleanCategory = categoryName?.trim()?.ifBlank { null }
        val cleanQuery = query.trim()

        val total = providerVodDao.countItemsMatching(
            mediaType = cleanType,
            categoryName = cleanCategory,
            query = cleanQuery,
        )
        val items = providerVodDao.getItemsPage(
            mediaType = cleanType,
            categoryName = cleanCategory,
            query = cleanQuery,
            limit = limit,
            offset = offset,
        ).map { it.toStremioMetaItem() }
        items to total
    }

    suspend fun searchProviderItems(
        query: String,
        mediaType: String? = null,
        limit: Int = 40,
    ): List<StremioMetaItem> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isEmpty()) return@withContext emptyList()
        val cleanType = mediaType?.trim()?.lowercase()?.ifBlank { null }
        providerVodDao.searchItems(
            query = cleanQuery,
            mediaType = cleanType,
            limit = limit,
        ).map { it.toStremioMetaItem() }
    }

    suspend fun getProviderMetaDetails(
        type: String,
        metaId: String,
    ): StremioMetaDetails? = withContext(Dispatchers.IO) {
        val (playlistId, remoteId) = ProviderVodIdUtils.parseAppMetaId(metaId) ?: return@withContext null
        val normalizedType = ProviderVodMatcher.normalizeMediaType(type)
        val entity = providerVodDao.getItem(playlistId, normalizedType, remoteId)
            ?: providerVodDao.getItem(playlistId, ProviderVodMediaType.MOVIE, remoteId)
            ?: providerVodDao.getItem(playlistId, ProviderVodMediaType.SERIES, remoteId)
            ?: return@withContext null

        val playlist = playlistDao.getPlaylistById(playlistId)
        val effectiveType = entity.mediaType

        if (effectiveType == ProviderVodMediaType.SERIES) {
            val seriesInfo = playlist?.let { getCachedSeriesInfo(it, entity.remoteId) }
            val videos = seriesInfo?.episodes.orEmpty().map { ep ->
                StremioMetaVideo(
                    id = "${entity.appMetaId}:${ep.season}:${ep.episodeNum}",
                    title = ep.title,
                    season = ep.season,
                    episode = ep.episodeNum,
                    overview = ep.overview,
                    thumbnailUrl = ep.thumbnailUrl,
                    released = ep.released,
                )
            }
            StremioMetaDetails(
                id = entity.appMetaId,
                type = ProviderVodMediaType.SERIES,
                name = seriesInfo?.title?.ifBlank { null } ?: entity.title,
                posterUrl = seriesInfo?.posterUrl?.ifBlank { null } ?: entity.posterUrl,
                backgroundUrl = seriesInfo?.backdropUrl?.ifBlank { null } ?: entity.backdropUrl,
                year = seriesInfo?.year?.ifBlank { null } ?: entity.year,
                rating = seriesInfo?.rating?.ifBlank { null } ?: entity.rating,
                description = seriesInfo?.plot?.ifBlank { null } ?: entity.plot,
                cast = seriesInfo?.cast?.takeIf { it.isNotEmpty() } ?: splitCsv(entity.cast),
                genres = seriesInfo?.genres?.takeIf { it.isNotEmpty() }
                    ?: splitCsv(entity.genres).ifEmpty { listOfNotNull(entity.categoryName.takeIf { it.isNotBlank() }) },
                videos = videos,
                imdbId = seriesInfo?.imdbId?.ifBlank { null } ?: entity.imdbId,
                tmdbId = seriesInfo?.tmdbId?.ifBlank { null } ?: entity.tmdbId,
                sourceLabel = PROVIDER_SOURCE_LABEL,
            )
        } else {
            val vodInfo = playlist?.let { getCachedVodInfo(it, entity.remoteId) }
            StremioMetaDetails(
                id = entity.appMetaId,
                type = ProviderVodMediaType.MOVIE,
                name = vodInfo?.title?.ifBlank { null } ?: entity.title,
                posterUrl = vodInfo?.posterUrl?.ifBlank { null } ?: entity.posterUrl,
                backgroundUrl = vodInfo?.backdropUrl?.ifBlank { null } ?: entity.backdropUrl,
                year = vodInfo?.year?.ifBlank { null } ?: entity.year,
                rating = vodInfo?.rating?.ifBlank { null } ?: entity.rating,
                description = vodInfo?.plot?.ifBlank { null } ?: entity.plot,
                cast = vodInfo?.cast?.takeIf { it.isNotEmpty() } ?: splitCsv(entity.cast),
                genres = vodInfo?.genres?.takeIf { it.isNotEmpty() }
                    ?: splitCsv(entity.genres).ifEmpty { listOfNotNull(entity.categoryName.takeIf { it.isNotBlank() }) },
                videos = emptyList(),
                imdbId = vodInfo?.imdbId?.ifBlank { null } ?: entity.imdbId,
                tmdbId = vodInfo?.tmdbId?.ifBlank { null } ?: entity.tmdbId,
                sourceLabel = PROVIDER_SOURCE_LABEL,
            )
        }
    }

    suspend fun resolveMatchedProviderStream(
        type: String,
        targetId: String,
        details: StremioMetaDetails?,
    ): AddonStreamsGroup? = withContext(Dispatchers.IO) {
        val parsedDirect = ProviderVodIdUtils.parseAppMetaId(targetId)
            ?: details?.id?.let { ProviderVodIdUtils.parseAppMetaId(it) }

        val normalizedType = ProviderVodMatcher.normalizeMediaType(type)
        val matchedItem: ProviderVodItemEntity = if (parsedDirect != null) {
            val (playlistId, remoteId) = parsedDirect
            providerVodDao.getItem(playlistId, normalizedType, remoteId)
                ?: providerVodDao.getItem(playlistId, ProviderVodMediaType.MOVIE, remoteId)
                ?: providerVodDao.getItem(playlistId, ProviderVodMediaType.SERIES, remoteId)
                ?: return@withContext null
        } else {
            matcher.findMatch(
                mediaType = normalizedType,
                metaId = targetId.substringBefore(':'),
                details = details,
            )?.item ?: return@withContext null
        }

        val playlist = playlistDao.getPlaylistById(matchedItem.playlistId) ?: return@withContext null

        val stream = if (matchedItem.mediaType == ProviderVodMediaType.SERIES) {
            val (season, episode) = parseSeasonEpisode(targetId) ?: return@withContext null
            val seriesInfo = getCachedSeriesInfo(playlist, matchedItem.remoteId) ?: return@withContext null
            val ep = seriesInfo.episodes.firstOrNull {
                it.season == season && it.episodeNum == episode
            } ?: return@withContext null

            val ext = ep.containerExtension.ifBlank { "mp4" }
            val playUrl = XtreamClient.buildSeriesPlayUrl(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                episodeId = ep.episodeId,
                containerExtension = ext,
            )
            val qualityTags = buildList {
                add(ext.uppercase())
                if (ep.qualityLabel.isNotBlank()) {
                    addAll(ep.qualityLabel.split("•").map { it.trim() }.filter { it.isNotBlank() })
                }
            }.distinct()

            StremioStream(
                addonId = PROVIDER_STREAM_ADDON_ID,
                addonName = PROVIDER_STREAM_GROUP_NAME,
                addonManifestId = com.example.core.database.VodLibraryEntity.PROVIDER_SOURCE_MANIFEST_ID,
                name = PROVIDER_STREAM_GROUP_NAME,
                title = "S${ep.season} E${ep.episodeNum} — ${ep.title}",
                description = "Direct provider stream (${ext.uppercase()})",
                url = playUrl,
                qualityTags = qualityTags,
            )
        } else {
            val vodInfo = getCachedVodInfo(playlist, matchedItem.remoteId)
            val streamId = vodInfo?.streamId?.ifBlank { null } ?: matchedItem.remoteId
            val ext = vodInfo?.containerExtension?.ifBlank { null }
                ?: matchedItem.containerExtension.ifBlank { "mp4" }
            val playUrl = XtreamClient.buildVodPlayUrl(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                streamId = streamId,
                containerExtension = ext,
            )
            val qualityTags = buildList {
                add(ext.uppercase())
                val qLabel = vodInfo?.qualityLabel.orEmpty()
                if (qLabel.isNotBlank()) {
                    addAll(qLabel.split("•").map { it.trim() }.filter { it.isNotBlank() })
                }
            }.distinct()

            StremioStream(
                addonId = PROVIDER_STREAM_ADDON_ID,
                addonName = PROVIDER_STREAM_GROUP_NAME,
                addonManifestId = com.example.core.database.VodLibraryEntity.PROVIDER_SOURCE_MANIFEST_ID,
                name = PROVIDER_STREAM_GROUP_NAME,
                title = matchedItem.title,
                description = "Direct provider stream (${ext.uppercase()})",
                url = playUrl,
                qualityTags = qualityTags,
            )
        }

        AddonStreamsGroup(
            addonId = PROVIDER_STREAM_ADDON_ID,
            addonName = PROVIDER_STREAM_GROUP_NAME,
            domain = "provider",
            streams = listOf(stream),
        )
    }

    private suspend fun importForSinglePlaylist(
        playlist: PlaylistEntity,
        nowMs: Long,
        baseMovies: Int,
        baseSeries: Int,
    ): SinglePlaylistImportOutcome {
        var moviesCount = 0
        var seriesCount = 0
        val partErrors = mutableListOf<String>()

        _syncStatus.update { it.copy(currentPhase = "Movies") }
        val vodResult = runCatching {
            database.withTransaction {
                providerVodDao.deleteItemsByPlaylistAndType(playlist.id, ProviderVodMediaType.MOVIE)
                providerVodDao.deleteCategoriesByPlaylistAndType(playlist.id, ProviderVodMediaType.MOVIE)

                val res = xtreamClient.fetchVodStreams(
                    serverUrl = playlist.serverUrl,
                    username = playlist.username,
                    password = playlist.password,
                    playlistId = playlist.id,
                    onCategories = { cats ->
                        providerVodDao.insertCategories(cats)
                    },
                    onBatch = { batch ->
                        providerVodDao.insertItems(batch)
                        moviesCount += batch.size
                        _syncStatus.update {
                            it.copy(moviesImported = baseMovies + moviesCount)
                        }
                    },
                )
                res.itemCount
            }
        }

        vodResult.onFailure { t ->
            partErrors.add(toSafeErrorMessage(t))
        }

        _syncStatus.update { it.copy(currentPhase = "Series") }
        val seriesResult = runCatching {
            database.withTransaction {
                providerVodDao.deleteItemsByPlaylistAndType(playlist.id, ProviderVodMediaType.SERIES)
                providerVodDao.deleteCategoriesByPlaylistAndType(playlist.id, ProviderVodMediaType.SERIES)

                val res = xtreamClient.fetchSeriesCatalog(
                    serverUrl = playlist.serverUrl,
                    username = playlist.username,
                    password = playlist.password,
                    playlistId = playlist.id,
                    onCategories = { cats ->
                        providerVodDao.insertCategories(cats)
                    },
                    onBatch = { batch ->
                        providerVodDao.insertItems(batch)
                        seriesCount += batch.size
                        _syncStatus.update {
                            it.copy(seriesImported = baseSeries + seriesCount)
                        }
                    },
                )
                res.itemCount
            }
        }

        seriesResult.onFailure { t ->
            partErrors.add(toSafeErrorMessage(t))
        }

        val combinedError = partErrors.distinct().takeIf { it.isNotEmpty() }?.joinToString("; ")
        val finalMovies = vodResult.getOrDefault(playlist.vodMovieCount)
        val finalSeries = seriesResult.getOrDefault(playlist.vodSeriesCount)

        playlistDao.updatePlaylistVodStatus(
            id = playlist.id,
            vodLastUpdatedAt = if (vodResult.isSuccess || seriesResult.isSuccess) nowMs else playlist.vodLastUpdatedAt,
            vodMovieCount = finalMovies,
            vodSeriesCount = finalSeries,
            vodLastError = combinedError,
        )

        return SinglePlaylistImportOutcome(
            moviesImported = vodResult.getOrDefault(0),
            seriesImported = seriesResult.getOrDefault(0),
            errorMessage = combinedError,
        )
    }

    private fun getCachedVodInfo(playlist: PlaylistEntity, vodId: String): XtreamVodInfo? {
        val cacheKey = "${playlist.id}:$vodId"
        val now = System.currentTimeMillis()
        vodInfoCache[cacheKey]?.let { entry ->
            if ((now - entry.cachedAtMs) < INFO_CACHE_TTL_MS) {
                return entry.value
            }
        }
        val fetched = runCatching {
            xtreamClient.fetchVodInfo(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                vodId = vodId,
            )
        }.getOrNull()
        if (fetched != null) {
            vodInfoCache[cacheKey] = TimedCacheEntry(fetched, now)
        }
        return fetched
    }

    private fun getCachedSeriesInfo(playlist: PlaylistEntity, seriesId: String): XtreamSeriesInfo? {
        val cacheKey = "${playlist.id}:$seriesId"
        val now = System.currentTimeMillis()
        seriesInfoCache[cacheKey]?.let { entry ->
            if ((now - entry.cachedAtMs) < INFO_CACHE_TTL_MS) {
                return entry.value
            }
        }
        val fetched = runCatching {
            xtreamClient.fetchSeriesInfo(
                serverUrl = playlist.serverUrl,
                username = playlist.username,
                password = playlist.password,
                seriesId = seriesId,
            )
        }.getOrNull()
        if (fetched != null) {
            seriesInfoCache[cacheKey] = TimedCacheEntry(fetched, now)
        }
        return fetched
    }

    private fun parseSeasonEpisode(targetId: String): Pair<Int, Int>? {
        val parts = targetId.trim().split(':')
        if (parts.size < 3) return null
        val ep = parts.lastOrNull()?.toIntOrNull() ?: return null
        val season = parts[parts.size - 2].toIntOrNull() ?: return null
        return season to ep
    }

    private fun ProviderVodItemEntity.toStremioMetaItem(): StremioMetaItem {
        return StremioMetaItem(
            id = appMetaId,
            type = mediaType,
            name = title,
            posterUrl = posterUrl,
            backgroundUrl = backdropUrl,
            year = year,
            rating = rating,
            description = plot,
            genres = splitCsv(genres).ifEmpty { listOfNotNull(categoryName.takeIf { it.isNotBlank() }) },
            imdbId = imdbId,
            tmdbId = tmdbId,
            sourceLabel = PROVIDER_SOURCE_LABEL,
        )
    }

    private fun splitCsv(raw: String): List<String> {
        return raw.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun toSafeErrorMessage(t: Throwable): String {
        val raw = when (t) {
            is PlaylistImportException -> t.message ?: "Provider VOD import failed."
            is UnknownHostException -> "Could not reach provider server."
            is SocketTimeoutException -> "Timed out loading provider library."
            is ConnectException -> "Could not connect to provider server."
            is SSLException -> "HTTPS security error connecting to provider."
            is IOException -> t.message ?: "Network error loading provider library."
            else -> t.message ?: "Failed to load provider library."
        }
        return raw.replace(URL_REDACT_REGEX, "[provider]").trim()
    }

    private data class SinglePlaylistImportOutcome(
        val moviesImported: Int,
        val seriesImported: Int,
        val errorMessage: String?,
    )
}
