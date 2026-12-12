package com.example.live.data

import com.example.core.database.ChannelDao
import com.example.core.database.ChannelEntity
import com.example.core.database.ChannelGroupSummary
import com.example.core.database.ChannelPlaybackInfo
import com.example.settings.data.HistorySettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

const val FAVORITES_GROUP_KEY = "__FAVORITES__"
const val RECENTS_GROUP_KEY = "__RECENTS__"
const val ALL_CHANNELS_GROUP_KEY = "__ALL_CHANNELS__"

/**
 * Privacy-safe channel metadata shared with UI summaries and future AI assistant tools.
 * Intentionally omits streamUrl so credentials or tokens embedded in stream URLs are never leaked.
 */
data class ChannelMetadata(
    val id: Long,
    val name: String,
    val groupTitle: String,
    val tvgId: String,
    val isFavorite: Boolean = false,
)

class ChannelRepository(
    private val channelDao: ChannelDao,
    private val historySettingsRepository: HistorySettingsRepository? = null,
) {
    val groups: Flow<List<ChannelGroupSummary>> = channelDao.observeGroups()
    val totalChannelCount: Flow<Int> = channelDao.observeTotalChannelCount()
    val matchedChannelCount: Flow<Int> = channelDao.observeMatchedChannelCount()
    val hiddenChannelCount: Flow<Int> = channelDao.observeHiddenChannelCount()
    val favoriteCount: Flow<Int> = channelDao.observeFavoriteCount()
    val recentCount: Flow<Int> = channelDao.observeRecentCount()

    fun observeGroups(query: String = ""): Flow<List<ChannelGroupSummary>> {
        return channelDao.observeGroups(query.trim())
    }

    fun observeChannelById(channelId: Long): Flow<ChannelEntity?> {
        return channelDao.observeChannelById(channelId)
    }

    fun observePlaybackInfo(channelId: Long): Flow<ChannelPlaybackInfo?> {
        return channelDao.observePlaybackInfo(channelId)
    }

    suspend fun getPlaybackInfo(channelId: Long): ChannelPlaybackInfo? = withContext(Dispatchers.IO) {
        channelDao.getPlaybackInfo(channelId)
    }

    suspend fun getChannelMetadata(channelId: Long): ChannelMetadata? = withContext(Dispatchers.IO) {
        channelDao.getChannelById(channelId)?.toMetadata()
    }

    suspend fun getChannelById(channelId: Long): ChannelEntity? = withContext(Dispatchers.IO) {
        channelDao.getChannelById(channelId)
    }

    suspend fun getLastWatchedChannel(): ChannelEntity? = withContext(Dispatchers.IO) {
        channelDao.getLastWatchedChannel()
    }

    suspend fun getChannelsByIds(channelIds: List<Long>): Map<Long, ChannelEntity> = withContext(Dispatchers.IO) {
        if (channelIds.isEmpty()) return@withContext emptyMap()
        channelIds.distinct().chunked(450).flatMap { chunk ->
            channelDao.getChannelsByIds(chunk)
        }.associateBy { it.id }
    }

    suspend fun searchChannelEntities(
        query: String,
        limit: Int = 30,
    ): List<ChannelEntity> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) return@withContext emptyList()
        channelDao.getChannelsPage(
            groupTitle = null,
            query = clean,
            limit = limit,
            offset = 0,
        )
    }

    suspend fun searchGroups(
        query: String,
        limit: Int = 50,
    ): List<ChannelGroupSummary> = withContext(Dispatchers.IO) {
        channelDao.searchGroups(query = query.trim(), limit = limit)
    }

    suspend fun searchChannels(
        query: String,
        groupTitle: String? = null,
        limit: Int = 25,
    ): List<ChannelMetadata> = withContext(Dispatchers.IO) {
        channelDao.getChannelsPage(
            groupTitle = groupTitle?.trim()?.ifBlank { null },
            query = query.trim(),
            limit = limit,
            offset = 0,
        ).map { it.toMetadata() }
    }

    suspend fun searchFavorites(
        query: String,
        limit: Int = 10,
    ): List<ChannelMetadata> = withContext(Dispatchers.IO) {
        channelDao.getFavoriteChannelsPage(
            query = query.trim(),
            limit = limit,
            offset = 0,
        ).map { it.toMetadata() }
    }

    suspend fun getChannelsPageForGroupKey(
        groupKey: String,
        query: String,
        limit: Int,
        offset: Int,
    ): List<ChannelEntity> = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        when (groupKey) {
            FAVORITES_GROUP_KEY -> channelDao.getFavoriteChannelsPage(cleanQuery, limit, offset)
            RECENTS_GROUP_KEY -> if (offset == 0) {
                val raw = channelDao.getRecentChannels(cleanQuery)
                val settings = historySettingsRepository?.getSettings()
                if (settings == null) raw else raw.filterNot { settings.isTimestampExcluded(it.lastWatchedAt) }
            } else {
                emptyList()
            }
            ALL_CHANNELS_GROUP_KEY -> channelDao.getChannelsPage(null, cleanQuery, limit, offset)
            else -> channelDao.getChannelsPage(groupKey, cleanQuery, limit, offset)
        }
    }

    suspend fun countChannelsMatchingForGroupKey(
        groupKey: String,
        query: String,
    ): Int = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        when (groupKey) {
            FAVORITES_GROUP_KEY -> channelDao.countFavoritesMatching(cleanQuery)
            RECENTS_GROUP_KEY -> {
                val raw = channelDao.getRecentChannels(cleanQuery)
                val settings = historySettingsRepository?.getSettings()
                if (settings == null) raw.size else raw.count { !settings.isTimestampExcluded(it.lastWatchedAt) }
            }
            ALL_CHANNELS_GROUP_KEY -> channelDao.countChannelsMatching(null, cleanQuery)
            else -> channelDao.countChannelsMatching(groupKey, cleanQuery)
        }
    }

    suspend fun setFavorite(channelId: Long, isFavorite: Boolean) = withContext(Dispatchers.IO) {
        channelDao.setFavorite(channelId, isFavorite)
    }

    suspend fun toggleFavorite(channelId: Long): Boolean = withContext(Dispatchers.IO) {
        val existing = channelDao.getChannelById(channelId) ?: return@withContext false
        val newValue = !existing.isFavorite
        channelDao.setFavorite(channelId, newValue)
        newValue
    }

    suspend fun setHidden(channelId: Long, isHidden: Boolean) = withContext(Dispatchers.IO) {
        channelDao.setHidden(channelId, isHidden)
    }

    suspend fun unhideAllChannels() = withContext(Dispatchers.IO) {
        channelDao.unhideAllChannels()
    }

    suspend fun getChannelIdAtNumber(
        groupKey: String,
        oneBasedNumber: Int,
    ): Long? = withContext(Dispatchers.IO) {
        if (oneBasedNumber <= 0) return@withContext null
        val offset = oneBasedNumber - 1
        when (groupKey) {
            FAVORITES_GROUP_KEY -> channelDao.getFavoriteChannelsPage("", limit = 1, offset = offset)
                .firstOrNull()?.id
            RECENTS_GROUP_KEY -> channelDao.getRecentChannels("")
                .getOrNull(offset)?.id
            ALL_CHANNELS_GROUP_KEY -> channelDao.getChannelsPage(null, "", limit = 1, offset = offset)
                .firstOrNull()?.id
            else -> channelDao.getChannelsPage(groupKey, "", limit = 1, offset = offset)
                .firstOrNull()?.id
        }
    }

    fun observeRecentWatchedChannels(limit: Int = 20): Flow<List<ChannelEntity>> =
        channelDao.observeRecentWatchedChannels(limit)

    suspend fun clearChannelWatchHistory(channelId: Long) = withContext(Dispatchers.IO) {
        channelDao.clearChannelWatchHistory(channelId)
    }

    suspend fun clearAllWatchHistory() = withContext(Dispatchers.IO) {
        channelDao.clearAllWatchHistory()
    }

    suspend fun pruneWatchHistoryOlderThan(cutoffMs: Long) = withContext(Dispatchers.IO) {
        channelDao.pruneWatchHistoryOlderThan(cutoffMs)
    }

    suspend fun recordWatched(channelId: Long) = withContext(Dispatchers.IO) {
        if (historySettingsRepository?.isHistoryPaused() == true) {
            return@withContext
        }
        channelDao.recordWatched(channelId, System.currentTimeMillis())
    }

    suspend fun getAdjacentChannelId(
        groupKey: String,
        currentChannelId: Long,
        next: Boolean,
    ): Long? = withContext(Dispatchers.IO) {
        val current = channelDao.getChannelById(currentChannelId) ?: return@withContext null

        when (groupKey) {
            FAVORITES_GROUP_KEY -> {
                if (next) {
                    channelDao.getNextFavoriteChannelId(current.sortOrder, current.id)
                        ?: channelDao.getFirstFavoriteChannelId()
                } else {
                    channelDao.getPreviousFavoriteChannelId(current.sortOrder, current.id)
                        ?: channelDao.getLastFavoriteChannelId()
                }
            }
            RECENTS_GROUP_KEY -> {
                val ids = channelDao.getRecentChannelIds()
                if (ids.isEmpty()) return@withContext null
                val index = ids.indexOf(currentChannelId)
                if (index < 0) {
                    ids.first()
                } else if (next) {
                    ids[(index + 1) % ids.size]
                } else {
                    ids[(index - 1 + ids.size) % ids.size]
                }
            }
            else -> {
                val dbGroup = if (groupKey == ALL_CHANNELS_GROUP_KEY) null else groupKey
                if (next) {
                    channelDao.getNextChannelIdInGroup(dbGroup, current.sortOrder, current.id)
                        ?: channelDao.getFirstChannelIdInGroup(dbGroup)
                } else {
                    channelDao.getPreviousChannelIdInGroup(dbGroup, current.sortOrder, current.id)
                        ?: channelDao.getLastChannelIdInGroup(dbGroup)
                }
            }
        }
    }

    private fun ChannelEntity.toMetadata(): ChannelMetadata {
        return ChannelMetadata(
            id = id,
            name = name,
            groupTitle = groupTitle,
            tvgId = tvgId,
            isFavorite = isFavorite,
        )
    }
}
