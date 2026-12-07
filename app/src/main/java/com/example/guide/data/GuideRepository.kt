package com.example.guide.data

import android.util.Log
import androidx.room.withTransaction
import com.example.core.database.AppDatabase
import com.example.core.database.ChannelEntity
import com.example.core.database.GuideChannelEntity
import com.example.core.database.PlaylistEntity
import com.example.core.database.ProgrammeEntity
import com.example.settings.data.GuideSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

private const val GUIDE_LOG_TAG = "PureStreamGuide"
private const val HOURS_RETENTION_PAST = 12L
private const val HOUR_MS = 3_600_000L
private const val SQLITE_IN_CHUNK_SIZE = 450
private const val MATCH_BATCH_SIZE = 1000
private val URL_STRIP_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
private val CREDENTIAL_STRIP_REGEX = Regex("([?&](?:username|password|token|api_key)=)[^&\\s]+", RegexOption.IGNORE_CASE)
private val USERINFO_STRIP_REGEX = Regex("[^\\s/@]+:[^\\s/@]+@")

fun extractGuideDomain(rawUrl: String): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty()) return null
    return trimmed.toHttpUrlOrNull()?.host?.takeIf { it.isNotBlank() }
}

data class GuideSyncStatus(
    val isSyncing: Boolean = false,
    val activePlaylistName: String? = null,
    val completedPlaylists: Int = 0,
    val totalPlaylists: Int = 0,
    val channelsParsed: Int = 0,
    val programmesImported: Int = 0,
    val lastSyncedAt: Long = 0L,
    val lastErrorMessage: String? = null,
)

data class DisplayProgramme(
    val id: Long,
    val channelId: Long,
    val playlistId: Long,
    val channelXmltvId: String,
    val title: String,
    val description: String,
    val category: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
) {
    fun progressFraction(nowMs: Long): Float {
        val duration = endTimeMs - startTimeMs
        if (duration <= 0L) return 0f
        return ((nowMs - startTimeMs).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    }
}

data class ChannelNowNext(
    val now: DisplayProgramme?,
    val next: DisplayProgramme?,
)

data class GuideSearchProgrammeResult(
    val channelId: Long,
    val channelName: String,
    val title: String,
    val description: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
)

data class GuideChannelProgramSummary(
    val channelId: Long,
    val channelName: String,
    val groupTitle: String,
    val now: DisplayProgramme?,
    val next: DisplayProgramme?,
)

data class PlaylistGuideStats(
    val playlistId: Long,
    val programCount: Int = 0,
    val matchedChannels: Int = 0,
    val totalChannels: Int = 0,
)

private data class ChannelMatchSummary(
    val totalChannels: Int,
    val matchedChannels: Int,
    val updatedChannels: Int,
)

private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
    var bytesRead: Long = 0L
        private set

    override fun read(): Int {
        val b = super.read()
        if (b != -1) bytesRead++
        return b
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val count = super.read(b, off, len)
        if (count > 0) bytesRead += count
        return count
    }
}

class GuideRepository(
    private val database: AppDatabase,
    private val okHttpClient: OkHttpClient,
    private val guideSettingsRepository: GuideSettingsRepository,
    private val xmltvStreamParser: XmltvStreamParser = XmltvStreamParser(),
    private val guideLogger: (String, String) -> Unit = { tag, msg -> runCatching { Log.i(tag, msg) } },
) {
    private val playlistDao = database.playlistDao()
    private val channelDao = database.channelDao()
    private val guideDao = database.guideDao()
    private val syncMutex = Mutex()

    private val _syncStatus = MutableStateFlow(GuideSyncStatus())
    val syncStatus: StateFlow<GuideSyncStatus> = _syncStatus.asStateFlow()

    val totalProgrammeCount: Flow<Int> = guideDao.observeTotalProgrammeCount()
    val totalGuideChannelCount: Flow<Int> = guideDao.observeTotalGuideChannelCount()

    fun observePlaylistGuideStats(): Flow<Map<Long, PlaylistGuideStats>> {
        return combine(
            guideDao.observeProgrammeCountsByPlaylist(),
            channelDao.observeChannelMatchStatsByPlaylist(),
        ) { programmeCounts, channelStats ->
            val progByPlaylist = programmeCounts.associateBy { it.playlistId }
            val chanByPlaylist = channelStats.associateBy { it.playlistId }
            val allIds = progByPlaylist.keys + chanByPlaylist.keys
            allIds.associateWith { playlistId ->
                val p = progByPlaylist[playlistId]
                val c = chanByPlaylist[playlistId]
                PlaylistGuideStats(
                    playlistId = playlistId,
                    programCount = p?.programCount ?: 0,
                    matchedChannels = c?.matchedChannels ?: 0,
                    totalChannels = c?.totalChannels ?: 0,
                )
            }
        }
    }

    fun clearSyncError() {
        _syncStatus.update { it.copy(lastErrorMessage = null) }
    }

    suspend fun refreshAllGuides(nowMs: Long = System.currentTimeMillis()): Result<Int> {
        if (!syncMutex.tryLock()) {
            return Result.success(0)
        }
        return try {
            withContext(Dispatchers.IO) {
                val allPlaylists = playlistDao.getAllPlaylists()
                val playlistsWithGuide = allPlaylists.filter { it.effectiveEpgUrl.isNotBlank() }

                if (playlistsWithGuide.isEmpty()) {
                    logGuide("No playlists with guide URL configured; recomputing channel matches")
                    val matchSummary = recomputeAllChannelMatchesInternal()
                    logGuide(
                        "Matched channels: ${matchSummary.matchedChannels} of ${matchSummary.totalChannels} channels matched",
                    )
                    _syncStatus.update {
                        it.copy(
                            isSyncing = false,
                            activePlaylistName = null,
                            completedPlaylists = 0,
                            totalPlaylists = 0,
                            lastErrorMessage = null,
                        )
                    }
                    return@withContext Result.success(0)
                }

                logGuide("Starting guide refresh for ${playlistsWithGuide.size} playlist(s)")
                _syncStatus.update {
                    it.copy(
                        isSyncing = true,
                        activePlaylistName = playlistsWithGuide.first().name,
                        completedPlaylists = 0,
                        totalPlaylists = playlistsWithGuide.size,
                        channelsParsed = 0,
                        programmesImported = 0,
                        lastErrorMessage = null,
                    )
                }

                var totalImportedProgrammes = 0
                var totalParsedChannels = 0
                val errors = mutableListOf<String>()

                for ((index, playlist) in playlistsWithGuide.withIndex()) {
                    _syncStatus.update {
                        it.copy(
                            activePlaylistName = playlist.name,
                            completedPlaylists = index,
                        )
                    }

                    val playlistResult = runCatching {
                        importGuideForPlaylist(
                            playlist = playlist,
                            nowMs = nowMs,
                            baseChannels = totalParsedChannels,
                            baseProgrammes = totalImportedProgrammes,
                        )
                    }

                    playlistResult.onSuccess { stats ->
                        totalParsedChannels += stats.channelCount
                        totalImportedProgrammes += stats.programmeCount
                        playlistDao.updatePlaylistEpgStatus(
                            id = playlist.id,
                            epgLastUpdatedAt = nowMs,
                            epgProgramCount = stats.programmeCount,
                            epgLastError = null,
                        )
                    }.onFailure { throwable ->
                        val message = toFriendlyError(throwable)
                        logGuide("Guide import failed for playlist #${playlist.id}: ${sanitizeForLog(message)}")
                        errors.add("${playlist.name}: $message")
                        playlistDao.updatePlaylistEpgStatus(
                            id = playlist.id,
                            epgLastUpdatedAt = playlist.epgLastUpdatedAt,
                            epgProgramCount = playlist.epgProgramCount,
                            epgLastError = message,
                        )
                    }
                }

                guideDao.pruneExpiredProgrammes(nowMs - HOURS_RETENTION_PAST * HOUR_MS)
                val matchSummary = recomputeAllChannelMatchesInternal()
                logGuide(
                    "Matched channels: ${matchSummary.matchedChannels} of ${matchSummary.totalChannels} channels matched (${matchSummary.updatedChannels} updated)",
                )

                val combinedError = errors.takeIf { it.isNotEmpty() }?.joinToString(separator = "\n")
                _syncStatus.update {
                    it.copy(
                        isSyncing = false,
                        activePlaylistName = null,
                        completedPlaylists = playlistsWithGuide.size,
                        totalPlaylists = playlistsWithGuide.size,
                        channelsParsed = totalParsedChannels,
                        programmesImported = totalImportedProgrammes,
                        lastSyncedAt = if (errors.isEmpty() || totalImportedProgrammes > 0) nowMs else it.lastSyncedAt,
                        lastErrorMessage = combinedError,
                    )
                }

                if (errors.isNotEmpty() && totalImportedProgrammes == 0) {
                    Result.failure(XmltvParseException(combinedError.orEmpty()))
                } else {
                    Result.success(totalImportedProgrammes)
                }
            }
        } finally {
            syncMutex.unlock()
        }
    }

    suspend fun refreshGuideForPlaylist(
        playlistId: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Result<Int> {
        if (!syncMutex.tryLock()) {
            return Result.success(0)
        }
        return try {
            withContext(Dispatchers.IO) {
                val playlist = playlistDao.getPlaylistById(playlistId)
                    ?: return@withContext Result.failure(XmltvParseException("Playlist not found."))
                if (playlist.effectiveEpgUrl.isBlank()) {
                    logGuide("Skipping guide download for playlist #${playlist.id}: no guide URL configured")
                    val matchSummary = recomputeAllChannelMatchesInternal()
                    logGuide(
                        "Matched channels: ${matchSummary.matchedChannels} of ${matchSummary.totalChannels} channels matched",
                    )
                    return@withContext Result.success(0)
                }

                logGuide("Starting guide refresh for playlist #${playlist.id}")
                _syncStatus.update {
                    it.copy(
                        isSyncing = true,
                        activePlaylistName = playlist.name,
                        completedPlaylists = 0,
                        totalPlaylists = 1,
                        channelsParsed = 0,
                        programmesImported = 0,
                        lastErrorMessage = null,
                    )
                }

                val statsResult = runCatching {
                    importGuideForPlaylist(
                        playlist = playlist,
                        nowMs = nowMs,
                        baseChannels = 0,
                        baseProgrammes = 0,
                    )
                }

                statsResult.onSuccess { stats ->
                    playlistDao.updatePlaylistEpgStatus(
                        id = playlist.id,
                        epgLastUpdatedAt = nowMs,
                        epgProgramCount = stats.programmeCount,
                        epgLastError = null,
                    )
                    guideDao.pruneExpiredProgrammes(nowMs - HOURS_RETENTION_PAST * HOUR_MS)
                    val matchSummary = recomputeAllChannelMatchesInternal()
                    logGuide(
                        "Matched channels: ${matchSummary.matchedChannels} of ${matchSummary.totalChannels} channels matched (${matchSummary.updatedChannels} updated)",
                    )
                    _syncStatus.update {
                        it.copy(
                            isSyncing = false,
                            activePlaylistName = null,
                            completedPlaylists = 1,
                            totalPlaylists = 1,
                            channelsParsed = stats.channelCount,
                            programmesImported = stats.programmeCount,
                            lastSyncedAt = nowMs,
                            lastErrorMessage = null,
                        )
                    }
                }.onFailure { throwable ->
                    val message = toFriendlyError(throwable)
                    logGuide("Guide import failed for playlist #${playlist.id}: ${sanitizeForLog(message)}")
                    playlistDao.updatePlaylistEpgStatus(
                        id = playlist.id,
                        epgLastUpdatedAt = playlist.epgLastUpdatedAt,
                        epgProgramCount = playlist.epgProgramCount,
                        epgLastError = message,
                    )
                    _syncStatus.update {
                        it.copy(
                            isSyncing = false,
                            activePlaylistName = null,
                            lastErrorMessage = message,
                        )
                    }
                }

                statsResult.map { it.programmeCount }
            }
        } finally {
            syncMutex.unlock()
        }
    }

    suspend fun recomputeAllChannelMatches() = withContext(Dispatchers.IO) {
        val summary = recomputeAllChannelMatchesInternal()
        logGuide("Matched channels: ${summary.matchedChannels} of ${summary.totalChannels} channels matched")
    }

    suspend fun setManualChannelMatch(
        channelId: Long,
        guideChannel: GuideChannelEntity?,
    ) = withContext(Dispatchers.IO) {
        val channel = channelDao.getChannelById(channelId) ?: return@withContext
        if (guideChannel == null) {
            val allGuides = guideDao.getAllGuideChannels()
            val matcher = ChannelMatcher(allGuides)
            val clearedCandidate = com.example.core.database.ChannelMatchCandidate(
                id = channel.id,
                playlistId = channel.playlistId,
                tvgId = channel.tvgId,
                tvgName = channel.tvgName,
                name = channel.name,
                manualGuideChannelId = "",
                matchedGuidePlaylistId = channel.matchedGuidePlaylistId,
                matchedGuideChannelId = channel.matchedGuideChannelId,
            )
            val resolved = matcher.resolve(clearedCandidate)
            channelDao.updateManualGuideMatch(
                channelId = channel.id,
                manualGuideChannelId = "",
                matchedGuidePlaylistId = resolved?.guidePlaylistId ?: 0L,
                matchedGuideChannelId = resolved?.guideChannelId.orEmpty(),
            )
        } else {
            channelDao.updateManualGuideMatch(
                channelId = channel.id,
                manualGuideChannelId = guideChannel.xmltvId,
                matchedGuidePlaylistId = guideChannel.playlistId,
                matchedGuideChannelId = guideChannel.xmltvId,
            )
        }
    }

    suspend fun searchGuideChannelsForPicker(
        preferredPlaylistId: Long,
        query: String,
        limit: Int = 100,
    ): List<GuideChannelEntity> = withContext(Dispatchers.IO) {
        guideDao.searchGuideChannels(
            playlistId = null,
            preferredPlaylistId = preferredPlaylistId,
            query = query.trim(),
            limit = limit,
        )
    }

    suspend fun getGuideOrderedChannelsPage(
        query: String,
        matchedOnly: Boolean,
        limit: Int,
        offset: Int,
        groupKey: String = com.example.live.data.ALL_CHANNELS_GROUP_KEY,
    ): List<ChannelEntity> = withContext(Dispatchers.IO) {
        val favoritesOnly = groupKey == com.example.live.data.FAVORITES_GROUP_KEY
        val groupTitle = if (
            groupKey == com.example.live.data.ALL_CHANNELS_GROUP_KEY ||
            favoritesOnly
        ) {
            null
        } else {
            groupKey
        }
        channelDao.getGuideOrderedChannelsPage(
            query = query.trim(),
            matchedOnly = matchedOnly,
            favoritesOnly = favoritesOnly,
            groupTitle = groupTitle,
            limit = limit,
            offset = offset,
        )
    }

    suspend fun countGuideOrderedChannels(
        query: String,
        matchedOnly: Boolean,
        groupKey: String = com.example.live.data.ALL_CHANNELS_GROUP_KEY,
    ): Int = withContext(Dispatchers.IO) {
        val favoritesOnly = groupKey == com.example.live.data.FAVORITES_GROUP_KEY
        val groupTitle = if (
            groupKey == com.example.live.data.ALL_CHANNELS_GROUP_KEY ||
            favoritesOnly
        ) {
            null
        } else {
            groupKey
        }
        channelDao.countGuideOrderedChannels(
            query = query.trim(),
            matchedOnly = matchedOnly,
            favoritesOnly = favoritesOnly,
            groupTitle = groupTitle,
        )
    }

    suspend fun getProgrammesForChannelsInWindow(
        channels: List<ChannelEntity>,
        windowStartMs: Long,
        windowEndMs: Long,
        timeShiftHours: Int,
    ): Map<Long, List<DisplayProgramme>> = withContext(Dispatchers.IO) {
        val matchedChannels = channels.filter {
            it.matchedGuidePlaylistId > 0L && it.matchedGuideChannelId.isNotBlank()
        }
        if (matchedChannels.isEmpty()) return@withContext emptyMap()

        val shiftMs = timeShiftHours * HOUR_MS
        val rawWindowStart = windowStartMs - shiftMs
        val rawWindowEnd = windowEndMs - shiftMs

        val fetchedByKey = HashMap<Pair<Long, String>, List<ProgrammeEntity>>()
        val groupedByPlaylist = matchedChannels.groupBy { it.matchedGuidePlaylistId }

        for ((guidePlaylistId, playlistChannels) in groupedByPlaylist) {
            val xmltvIds = playlistChannels.map { it.matchedGuideChannelId }.distinct()
            for (chunk in xmltvIds.chunked(SQLITE_IN_CHUNK_SIZE)) {
                val rows = guideDao.getProgrammesForPlaylistChannelsInWindow(
                    playlistId = guidePlaylistId,
                    channelXmltvIds = chunk,
                    windowStartMs = rawWindowStart,
                    windowEndMs = rawWindowEnd,
                )
                for ((xmltvId, items) in rows.groupBy { it.channelXmltvId }) {
                    fetchedByKey[guidePlaylistId to xmltvId] = items
                }
            }
        }

        val result = HashMap<Long, List<DisplayProgramme>>(matchedChannels.size)
        for (channel in matchedChannels) {
            val rawProgrammes = fetchedByKey[channel.matchedGuidePlaylistId to channel.matchedGuideChannelId]
                .orEmpty()
            result[channel.id] = rawProgrammes.map { entity ->
                entity.toDisplayProgramme(channelId = channel.id, shiftMs = shiftMs)
            }
        }
        result
    }

    suspend fun getNowNextForChannels(
        channels: List<ChannelEntity>,
        nowMs: Long = System.currentTimeMillis(),
        timeShiftHours: Int,
    ): Map<Long, ChannelNowNext> = withContext(Dispatchers.IO) {
        val windowMap = getProgrammesForChannelsInWindow(
            channels = channels,
            windowStartMs = nowMs,
            windowEndMs = nowMs + 12L * HOUR_MS,
            timeShiftHours = timeShiftHours,
        )
        windowMap.mapValues { (_, programmes) ->
            val current = programmes.firstOrNull { it.startTimeMs <= nowMs && it.endTimeMs > nowMs }
            val next = if (current != null) {
                programmes.firstOrNull { it.id != current.id && it.startTimeMs >= current.endTimeMs }
                    ?: programmes.firstOrNull { it.id != current.id && it.startTimeMs > current.startTimeMs }
            } else {
                programmes.firstOrNull { it.startTimeMs >= nowMs }
            }
            ChannelNowNext(now = current, next = next)
        }
    }

    suspend fun getNowNextForChannel(
        channel: ChannelEntity,
        nowMs: Long = System.currentTimeMillis(),
        timeShiftHours: Int,
    ): ChannelNowNext = withContext(Dispatchers.IO) {
        if (channel.matchedGuidePlaylistId <= 0L || channel.matchedGuideChannelId.isBlank()) {
            return@withContext ChannelNowNext(now = null, next = null)
        }
        val shiftMs = timeShiftHours * HOUR_MS
        val rawNowMs = nowMs - shiftMs
        val upcoming = guideDao.getUpcomingForChannel(
            playlistId = channel.matchedGuidePlaylistId,
            channelXmltvId = channel.matchedGuideChannelId,
            rawNowMs = rawNowMs,
        ).map { it.toDisplayProgramme(channelId = channel.id, shiftMs = shiftMs) }

        val current = upcoming.firstOrNull { it.startTimeMs <= nowMs && it.endTimeMs > nowMs }
        val next = if (current != null) {
            upcoming.firstOrNull { it.id != current.id && it.startTimeMs >= current.endTimeMs }
                ?: upcoming.firstOrNull { it.id != current.id && it.startTimeMs > current.startTimeMs }
        } else {
            upcoming.firstOrNull { it.startTimeMs >= nowMs }
        }
        ChannelNowNext(now = current, next = next)
    }

    suspend fun searchGuide(
        query: String,
        hoursAhead: Int = 24,
        nowMs: Long = System.currentTimeMillis(),
        limit: Int = 10,
    ): List<GuideSearchProgrammeResult> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext emptyList()

        val shiftMs = guideSettingsRepository.getSettings().timeShiftMillis
        val effectiveHours = hoursAhead.coerceIn(1, 168)
        val rawWindowStart = nowMs - shiftMs
        val rawWindowEnd = rawWindowStart + effectiveHours * HOUR_MS

        guideDao.searchProgrammes(
            query = cleanQuery,
            windowStartMs = rawWindowStart,
            windowEndMs = rawWindowEnd,
            limit = limit,
        ).map { hit ->
            GuideSearchProgrammeResult(
                channelId = hit.channelId,
                channelName = stripUrls(hit.channelName),
                title = stripUrls(hit.title),
                description = stripUrls(hit.description).take(180),
                startTimeMs = hit.startTimeMs + shiftMs,
                endTimeMs = hit.endTimeMs + shiftMs,
            )
        }
    }

    suspend fun whatsOnNow(
        channelId: Long? = null,
        channelName: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): List<GuideChannelProgramSummary> = withContext(Dispatchers.IO) {
        val shiftHours = guideSettingsRepository.getSettings().timeShiftHours
        val targetChannels = when {
            channelId != null -> listOfNotNull(channelDao.getChannelById(channelId))
            !channelName.isNullOrBlank() -> channelDao.findChannelsByNamePreferringMatched(
                query = channelName.trim(),
                limit = 5,
            )
            else -> channelDao.getGuideOrderedChannelsPage(
                query = "",
                matchedOnly = false,
                limit = 10,
                offset = 0,
            )
        }

        if (targetChannels.isEmpty()) return@withContext emptyList()

        val nowNextMap = getNowNextForChannels(
            channels = targetChannels,
            nowMs = nowMs,
            timeShiftHours = shiftHours,
        )

        targetChannels.map { channel ->
            val nowNext = nowNextMap[channel.id]
            GuideChannelProgramSummary(
                channelId = channel.id,
                channelName = stripUrls(channel.name),
                groupTitle = stripUrls(channel.groupTitle),
                now = nowNext?.now?.sanitizedForAssistant(),
                next = nowNext?.next?.sanitizedForAssistant(),
            )
        }
    }

    private suspend fun importGuideForPlaylist(
        playlist: PlaylistEntity,
        nowMs: Long,
        baseChannels: Int,
        baseProgrammes: Int,
    ): XmltvParseStats {
        val epgUrl = playlist.effectiveEpgUrl
        val httpUrl = epgUrl.toHttpUrlOrNull()
            ?: throw XmltvParseException("Invalid TV Guide URL for ${playlist.name}.")

        logGuide("Downloading guide for playlist #${playlist.id}")
        val request = Request.Builder().url(httpUrl).get().build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val message = when (response.code) {
                    401, 403 -> "Access denied downloading TV Guide (HTTP ${response.code})."
                    404 -> "TV Guide XMLTV file not found (HTTP 404)."
                    in 500..599 -> "TV Guide server error (HTTP ${response.code})."
                    else -> "TV Guide download failed with HTTP ${response.code}."
                }
                throw XmltvParseException(message)
            }

            val body = response.body
                ?: throw XmltvParseException("Server returned an empty TV Guide file.")

            val countingStream = CountingInputStream(body.byteStream())
            val stats = database.withTransaction {
                guideDao.deleteProgrammesByPlaylistId(playlist.id)
                guideDao.deleteGuideChannelsByPlaylistId(playlist.id)

                xmltvStreamParser.parse(
                    inputStream = countingStream,
                    playlistId = playlist.id,
                    nowMs = nowMs,
                    onChannelsBatch = { batch ->
                        guideDao.insertGuideChannels(batch)
                    },
                    onProgrammesBatch = { batch ->
                        guideDao.insertProgrammes(batch)
                    },
                    onProgress = { channelsParsed, programmesImported ->
                        _syncStatus.update {
                            it.copy(
                                channelsParsed = baseChannels + channelsParsed,
                                programmesImported = baseProgrammes + programmesImported,
                            )
                        }
                    },
                )
            }
            logGuide(
                "Downloaded guide for playlist #${playlist.id}: download size=${countingStream.bytesRead} bytes",
            )
            logGuide(
                "Parsed guide for playlist #${playlist.id}: ${stats.channelCount} guide channels, parsed programs=${stats.programmeCount}, skipped=${stats.skippedOutOfWindowCount}",
            )
            return stats
        }
    }

    private suspend fun recomputeAllChannelMatchesInternal(): ChannelMatchSummary {
        val allGuides = guideDao.getAllGuideChannels()
        val matcher = ChannelMatcher(allGuides)
        var totalChannels = 0
        var matchedChannels = 0
        var updatedChannels = 0

        database.withTransaction {
            var offset = 0
            while (true) {
                val batch = channelDao.getChannelsForMatchingPage(
                    limit = MATCH_BATCH_SIZE,
                    offset = offset,
                )
                if (batch.isEmpty()) break

                for (candidate in batch) {
                    totalChannels++
                    val resolved = matcher.resolve(candidate)
                    val targetPlaylistId = resolved?.guidePlaylistId ?: 0L
                    val targetGuideId = resolved?.guideChannelId.orEmpty()
                    if (targetGuideId.isNotBlank()) {
                        matchedChannels++
                    }
                    if (candidate.matchedGuidePlaylistId != targetPlaylistId ||
                        candidate.matchedGuideChannelId != targetGuideId
                    ) {
                        channelDao.updateResolvedGuideMatch(
                            channelId = candidate.id,
                            matchedGuidePlaylistId = targetPlaylistId,
                            matchedGuideChannelId = targetGuideId,
                        )
                        updatedChannels++
                    }
                }
                offset += batch.size
            }
        }
        return ChannelMatchSummary(
            totalChannels = totalChannels,
            matchedChannels = matchedChannels,
            updatedChannels = updatedChannels,
        )
    }

    private fun ProgrammeEntity.toDisplayProgramme(
        channelId: Long,
        shiftMs: Long,
    ): DisplayProgramme {
        return DisplayProgramme(
            id = id,
            channelId = channelId,
            playlistId = playlistId,
            channelXmltvId = channelXmltvId,
            title = title,
            description = description,
            category = category,
            startTimeMs = startTimeMs + shiftMs,
            endTimeMs = endTimeMs + shiftMs,
        )
    }

    private fun DisplayProgramme.sanitizedForAssistant(): DisplayProgramme {
        return copy(
            title = stripUrls(title),
            description = stripUrls(description).take(180),
            category = stripUrls(category),
        )
    }

    private fun logGuide(message: String) {
        guideLogger(GUIDE_LOG_TAG, sanitizeForLog(message))
    }

    private fun sanitizeForLog(value: String): String {
        return value
            .replace(URL_STRIP_REGEX, "[redacted]")
            .replace(CREDENTIAL_STRIP_REGEX, "$1[redacted]")
            .replace(USERINFO_STRIP_REGEX, "[redacted]@")
            .trim()
    }

    private fun stripUrls(value: String): String {
        return sanitizeForLog(value)
    }

    private fun toFriendlyError(t: Throwable): String {
        val raw = when (t) {
            is XmltvParseException -> t.message ?: "Failed to parse TV Guide XMLTV."
            is UnknownHostException -> "Could not reach TV Guide server. Check the URL and internet connection."
            is SocketTimeoutException -> "Timed out downloading TV Guide."
            is ConnectException -> "Could not connect to TV Guide server."
            is SSLException -> "HTTPS security error downloading TV Guide."
            is IOException -> t.message?.takeIf { it.isNotBlank() } ?: "Network error downloading TV Guide."
            else -> t.message?.takeIf { it.isNotBlank() } ?: "Unexpected error refreshing TV Guide."
        }
        return sanitizeForLog(raw)
    }
}
