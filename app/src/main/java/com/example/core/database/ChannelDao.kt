package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChannelDao {
    @Query(
        """
        SELECT c.groupTitle, COUNT(*) AS channelCount
        FROM channels c
        LEFT JOIN playlist_group_overrides pgo
          ON c.playlistId = pgo.playlistId AND c.originalGroupTitle = pgo.originalGroupName
        WHERE c.isHidden = 0 AND c.isGroupHidden = 0
          AND (:query = '' OR c.groupTitle LIKE '%' || :query || '%')
        GROUP BY c.groupTitle
        ORDER BY MIN(COALESCE(pgo.sortOrder, 999999)) ASC, c.groupTitle COLLATE NOCASE ASC
        """,
    )
    fun observeGroups(query: String = ""): Flow<List<ChannelGroupSummary>>

    @Query(
        """
        SELECT c.groupTitle, COUNT(*) AS channelCount
        FROM channels c
        LEFT JOIN playlist_group_overrides pgo
          ON c.playlistId = pgo.playlistId AND c.originalGroupTitle = pgo.originalGroupName
        WHERE c.isHidden = 0 AND c.isGroupHidden = 0
          AND (:query = '' OR c.groupTitle LIKE '%' || :query || '%')
        GROUP BY c.groupTitle
        ORDER BY MIN(COALESCE(pgo.sortOrder, 999999)) ASC, c.groupTitle COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    suspend fun searchGroups(query: String, limit: Int = 50): List<ChannelGroupSummary>

    @Query("SELECT COUNT(*) FROM channels WHERE isHidden = 0 AND isGroupHidden = 0")
    fun observeTotalChannelCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM channels WHERE isHidden = 1")
    fun observeHiddenChannelCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM channels WHERE isHidden = 0 AND isGroupHidden = 0 AND matchedGuideChannelId != ''")
    fun observeMatchedChannelCount(): Flow<Int>

    @Query(
        """
        SELECT playlistId,
               COUNT(*) AS totalChannels,
               COALESCE(SUM(CASE WHEN matchedGuideChannelId != '' THEN 1 ELSE 0 END), 0) AS matchedChannels
        FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
        GROUP BY playlistId
        """,
    )
    fun observeChannelMatchStatsByPlaylist(): Flow<List<PlaylistChannelMatchStats>>

    @Query("SELECT COUNT(*) FROM channels WHERE isHidden = 0 AND isGroupHidden = 0 AND isFavorite = 1")
    fun observeFavoriteCount(): Flow<Int>

    @Query("SELECT MIN(20, COUNT(*)) FROM channels WHERE isHidden = 0 AND isGroupHidden = 0 AND lastWatchedAt > 0")
    fun observeRecentCount(): Flow<Int>

    @Query("SELECT * FROM channels WHERE id = :channelId LIMIT 1")
    fun observeChannelById(channelId: Long): Flow<ChannelEntity?>

    @Query(
        """
        SELECT c.*, p.type AS playlistType
        FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE c.id = :channelId
        LIMIT 1
        """,
    )
    fun observePlaybackInfo(channelId: Long): Flow<ChannelPlaybackInfo?>

    @Query(
        """
        SELECT c.*, p.type AS playlistType
        FROM channels c
        INNER JOIN playlists p ON c.playlistId = p.id
        WHERE c.id = :channelId
        LIMIT 1
        """,
    )
    suspend fun getPlaybackInfo(channelId: Long): ChannelPlaybackInfo?

    @Query("SELECT * FROM channels WHERE id = :channelId LIMIT 1")
    suspend fun getChannelById(channelId: Long): ChannelEntity?

    @Query(
        """
        SELECT * FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND (:groupTitle IS NULL OR groupTitle = :groupTitle)
          AND (:query = '' OR name LIKE '%' || :query || '%')
        ORDER BY sortOrder ASC, id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getChannelsPage(
        groupTitle: String?,
        query: String,
        limit: Int,
        offset: Int,
    ): List<ChannelEntity>

    @Query(
        """
        SELECT COUNT(*) FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND (:groupTitle IS NULL OR groupTitle = :groupTitle)
          AND (:query = '' OR name LIKE '%' || :query || '%')
        """,
    )
    suspend fun countChannelsMatching(
        groupTitle: String?,
        query: String,
    ): Int

    @Query(
        """
        SELECT * FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND isFavorite = 1
          AND (:query = '' OR name LIKE '%' || :query || '%')
        ORDER BY sortOrder ASC, id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getFavoriteChannelsPage(
        query: String,
        limit: Int,
        offset: Int,
    ): List<ChannelEntity>

    @Query(
        """
        SELECT COUNT(*) FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND isFavorite = 1
          AND (:query = '' OR name LIKE '%' || :query || '%')
        """,
    )
    suspend fun countFavoritesMatching(query: String): Int

    @Query(
        """
        SELECT * FROM (
            SELECT * FROM channels
            WHERE isHidden = 0 AND isGroupHidden = 0 AND lastWatchedAt > 0
            ORDER BY lastWatchedAt DESC, id DESC
            LIMIT 20
        )
        WHERE (:query = '' OR name LIKE '%' || :query || '%')
        ORDER BY lastWatchedAt DESC, id DESC
        """,
    )
    suspend fun getRecentChannels(query: String): List<ChannelEntity>

    @Query("UPDATE channels SET isFavorite = :isFavorite WHERE id = :channelId")
    suspend fun setFavorite(channelId: Long, isFavorite: Boolean)

    @Query("UPDATE channels SET isHidden = :isHidden WHERE id = :channelId")
    suspend fun setHidden(channelId: Long, isHidden: Boolean)

    @Query("UPDATE channels SET isHidden = 0 WHERE isHidden = 1")
    suspend fun unhideAllChannels()

    @Query("UPDATE channels SET lastWatchedAt = :timestamp WHERE id = :channelId")
    suspend fun recordWatched(channelId: Long, timestamp: Long)

    @Query("SELECT * FROM channels WHERE isHidden = 0 AND isGroupHidden = 0 AND lastWatchedAt > 0 ORDER BY lastWatchedAt DESC, id DESC LIMIT :limit")
    fun observeRecentWatchedChannels(limit: Int = 20): Flow<List<ChannelEntity>>

    @Query("UPDATE channels SET lastWatchedAt = 0 WHERE id = :channelId")
    suspend fun clearChannelWatchHistory(channelId: Long)

    @Query("UPDATE channels SET lastWatchedAt = 0 WHERE lastWatchedAt > 0")
    suspend fun clearAllWatchHistory()

    @Query("UPDATE channels SET lastWatchedAt = 0 WHERE lastWatchedAt > 0 AND lastWatchedAt < :cutoffMs")
    suspend fun pruneWatchHistoryOlderThan(cutoffMs: Long)

    // Fast O(1) indexed zapping queries for regular / all-channels groups
    @Query(
        """
        SELECT id FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND (:groupTitle IS NULL OR groupTitle = :groupTitle)
          AND (sortOrder > :currentSortOrder OR (sortOrder = :currentSortOrder AND id > :currentId))
        ORDER BY sortOrder ASC, id ASC
        LIMIT 1
        """,
    )
    suspend fun getNextChannelIdInGroup(
        groupTitle: String?,
        currentSortOrder: Int,
        currentId: Long,
    ): Long?

    @Query(
        """
        SELECT id FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND (:groupTitle IS NULL OR groupTitle = :groupTitle)
        ORDER BY sortOrder ASC, id ASC
        LIMIT 1
        """,
    )
    suspend fun getFirstChannelIdInGroup(groupTitle: String?): Long?

    @Query(
        """
        SELECT id FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND (:groupTitle IS NULL OR groupTitle = :groupTitle)
          AND (sortOrder < :currentSortOrder OR (sortOrder = :currentSortOrder AND id < :currentId))
        ORDER BY sortOrder DESC, id DESC
        LIMIT 1
        """,
    )
    suspend fun getPreviousChannelIdInGroup(
        groupTitle: String?,
        currentSortOrder: Int,
        currentId: Long,
    ): Long?

    @Query(
        """
        SELECT id FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND (:groupTitle IS NULL OR groupTitle = :groupTitle)
        ORDER BY sortOrder DESC, id DESC
        LIMIT 1
        """,
    )
    suspend fun getLastChannelIdInGroup(groupTitle: String?): Long?

    // Fast O(1) zapping within Favorites
    @Query(
        """
        SELECT id FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND isFavorite = 1
          AND (sortOrder > :currentSortOrder OR (sortOrder = :currentSortOrder AND id > :currentId))
        ORDER BY sortOrder ASC, id ASC
        LIMIT 1
        """,
    )
    suspend fun getNextFavoriteChannelId(currentSortOrder: Int, currentId: Long): Long?

    @Query("SELECT id FROM channels WHERE isHidden = 0 AND isGroupHidden = 0 AND isFavorite = 1 ORDER BY sortOrder ASC, id ASC LIMIT 1")
    suspend fun getFirstFavoriteChannelId(): Long?

    @Query(
        """
        SELECT id FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND isFavorite = 1
          AND (sortOrder < :currentSortOrder OR (sortOrder = :currentSortOrder AND id < :currentId))
        ORDER BY sortOrder DESC, id DESC
        LIMIT 1
        """,
    )
    suspend fun getPreviousFavoriteChannelId(currentSortOrder: Int, currentId: Long): Long?

    @Query("SELECT id FROM channels WHERE isHidden = 0 AND isGroupHidden = 0 AND isFavorite = 1 ORDER BY sortOrder DESC, id DESC LIMIT 1")
    suspend fun getLastFavoriteChannelId(): Long?

    @Query("SELECT id FROM channels WHERE isHidden = 0 AND isGroupHidden = 0 AND lastWatchedAt > 0 ORDER BY lastWatchedAt DESC, id DESC LIMIT 20")
    suspend fun getRecentChannelIds(): List<Long>

    @Query(
        """
        SELECT streamUrl, isFavorite, lastWatchedAt, manualGuideChannelId, isHidden, originalGroupTitle, isGroupHidden
        FROM channels
        WHERE playlistId = :playlistId
          AND (isFavorite = 1 OR lastWatchedAt > 0 OR manualGuideChannelId != '' OR isHidden = 1 OR isGroupHidden = 1)
        """,
    )
    suspend fun getSavedUserStatesForPlaylist(playlistId: Long): List<ChannelUserStateSnapshot>

    @Query(
        """
        SELECT id, playlistId, tvgId, tvgName, name, manualGuideChannelId, matchedGuidePlaylistId, matchedGuideChannelId
        FROM channels
        ORDER BY id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getChannelsForMatchingPage(limit: Int, offset: Int): List<ChannelMatchCandidate>

    @Query(
        """
        UPDATE channels
        SET matchedGuidePlaylistId = :matchedGuidePlaylistId,
            matchedGuideChannelId = :matchedGuideChannelId
        WHERE id = :channelId
        """,
    )
    suspend fun updateResolvedGuideMatch(
        channelId: Long,
        matchedGuidePlaylistId: Long,
        matchedGuideChannelId: String,
    )

    @Query(
        """
        UPDATE channels
        SET manualGuideChannelId = :manualGuideChannelId,
            matchedGuidePlaylistId = :matchedGuidePlaylistId,
            matchedGuideChannelId = :matchedGuideChannelId
        WHERE id = :channelId
        """,
    )
    suspend fun updateManualGuideMatch(
        channelId: Long,
        manualGuideChannelId: String,
        matchedGuidePlaylistId: Long,
        matchedGuideChannelId: String,
    )

    @Query(
        """
        SELECT * FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND (:query = '' OR name LIKE '%' || :query || '%')
          AND (:matchedOnly = 0 OR matchedGuideChannelId != '')
          AND (:favoritesOnly = 0 OR isFavorite = 1)
          AND (:groupTitle IS NULL OR groupTitle = :groupTitle)
        ORDER BY sortOrder ASC, id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getGuideOrderedChannelsPage(
        query: String,
        matchedOnly: Boolean,
        favoritesOnly: Boolean = false,
        groupTitle: String? = null,
        limit: Int,
        offset: Int,
    ): List<ChannelEntity>

    @Query(
        """
        SELECT COUNT(*) FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND (:query = '' OR name LIKE '%' || :query || '%')
          AND (:matchedOnly = 0 OR matchedGuideChannelId != '')
          AND (:favoritesOnly = 0 OR isFavorite = 1)
          AND (:groupTitle IS NULL OR groupTitle = :groupTitle)
        """,
    )
    suspend fun countGuideOrderedChannels(
        query: String,
        matchedOnly: Boolean,
        favoritesOnly: Boolean = false,
        groupTitle: String? = null,
    ): Int

    @Query("SELECT * FROM channels WHERE isHidden = 0 AND isGroupHidden = 0 AND lastWatchedAt > 0 ORDER BY lastWatchedAt DESC, id DESC LIMIT 1")
    suspend fun getLastWatchedChannel(): ChannelEntity?

    @Query("SELECT * FROM channels WHERE id IN (:channelIds)")
    suspend fun getChannelsByIds(channelIds: List<Long>): List<ChannelEntity>

    @Query(
        """
        SELECT * FROM channels
        WHERE isHidden = 0 AND isGroupHidden = 0
          AND name LIKE '%' || :query || '%'
        ORDER BY CASE WHEN matchedGuideChannelId != '' THEN 0 ELSE 1 END, sortOrder ASC, id ASC
        LIMIT :limit
        """,
    )
    suspend fun findChannelsByNamePreferringMatched(
        query: String,
        limit: Int = 10,
    ): List<ChannelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels WHERE playlistId = :playlistId")
    suspend fun deleteChannelsByPlaylistId(playlistId: Long)

    @Query("UPDATE channels SET groupTitle = :newGroupTitle WHERE playlistId = :playlistId AND originalGroupTitle = :originalGroupName")
    suspend fun updateGroupTitleForOriginalGroup(playlistId: Long, originalGroupName: String, newGroupTitle: String)

    @Query("UPDATE channels SET isGroupHidden = :isGroupHidden WHERE playlistId = :playlistId AND originalGroupTitle = :originalGroupName")
    suspend fun updateGroupHiddenForOriginalGroup(playlistId: Long, originalGroupName: String, isGroupHidden: Boolean)

    @Query("UPDATE channels SET isGroupHidden = :isGroupHidden WHERE playlistId = :playlistId")
    suspend fun setAllChannelsGroupHidden(playlistId: Long, isGroupHidden: Boolean)

    @Query("UPDATE channels SET groupTitle = originalGroupTitle, isGroupHidden = 0 WHERE playlistId = :playlistId")
    suspend fun resetAllChannelsGroupOverrides(playlistId: Long)
}
