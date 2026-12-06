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
        SELECT groupTitle, COUNT(*) AS channelCount
        FROM channels
        WHERE (:query = '' OR groupTitle LIKE '%' || :query || '%')
        GROUP BY groupTitle
        ORDER BY groupTitle COLLATE NOCASE ASC
        """,
    )
    fun observeGroups(query: String = ""): Flow<List<ChannelGroupSummary>>

    @Query(
        """
        SELECT groupTitle, COUNT(*) AS channelCount
        FROM channels
        WHERE (:query = '' OR groupTitle LIKE '%' || :query || '%')
        GROUP BY groupTitle
        ORDER BY groupTitle COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    suspend fun searchGroups(query: String, limit: Int = 50): List<ChannelGroupSummary>

    @Query("SELECT COUNT(*) FROM channels")
    fun observeTotalChannelCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM channels WHERE isFavorite = 1")
    fun observeFavoriteCount(): Flow<Int>

    @Query("SELECT MIN(20, COUNT(*)) FROM channels WHERE lastWatchedAt > 0")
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
        WHERE (:groupTitle IS NULL OR groupTitle = :groupTitle)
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
        WHERE (:groupTitle IS NULL OR groupTitle = :groupTitle)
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
        WHERE isFavorite = 1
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
        WHERE isFavorite = 1
          AND (:query = '' OR name LIKE '%' || :query || '%')
        """,
    )
    suspend fun countFavoritesMatching(query: String): Int

    @Query(
        """
        SELECT * FROM (
            SELECT * FROM channels
            WHERE lastWatchedAt > 0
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

    @Query("UPDATE channels SET lastWatchedAt = :timestamp WHERE id = :channelId")
    suspend fun recordWatched(channelId: Long, timestamp: Long)

    // Fast O(1) indexed zapping queries for regular / all-channels groups
    @Query(
        """
        SELECT id FROM channels
        WHERE (:groupTitle IS NULL OR groupTitle = :groupTitle)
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
        WHERE (:groupTitle IS NULL OR groupTitle = :groupTitle)
        ORDER BY sortOrder ASC, id ASC
        LIMIT 1
        """,
    )
    suspend fun getFirstChannelIdInGroup(groupTitle: String?): Long?

    @Query(
        """
        SELECT id FROM channels
        WHERE (:groupTitle IS NULL OR groupTitle = :groupTitle)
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
        WHERE (:groupTitle IS NULL OR groupTitle = :groupTitle)
        ORDER BY sortOrder DESC, id DESC
        LIMIT 1
        """,
    )
    suspend fun getLastChannelIdInGroup(groupTitle: String?): Long?

    // Fast O(1) zapping within Favorites
    @Query(
        """
        SELECT id FROM channels
        WHERE isFavorite = 1
          AND (sortOrder > :currentSortOrder OR (sortOrder = :currentSortOrder AND id > :currentId))
        ORDER BY sortOrder ASC, id ASC
        LIMIT 1
        """,
    )
    suspend fun getNextFavoriteChannelId(currentSortOrder: Int, currentId: Long): Long?

    @Query("SELECT id FROM channels WHERE isFavorite = 1 ORDER BY sortOrder ASC, id ASC LIMIT 1")
    suspend fun getFirstFavoriteChannelId(): Long?

    @Query(
        """
        SELECT id FROM channels
        WHERE isFavorite = 1
          AND (sortOrder < :currentSortOrder OR (sortOrder = :currentSortOrder AND id < :currentId))
        ORDER BY sortOrder DESC, id DESC
        LIMIT 1
        """,
    )
    suspend fun getPreviousFavoriteChannelId(currentSortOrder: Int, currentId: Long): Long?

    @Query("SELECT id FROM channels WHERE isFavorite = 1 ORDER BY sortOrder DESC, id DESC LIMIT 1")
    suspend fun getLastFavoriteChannelId(): Long?

    @Query("SELECT id FROM channels WHERE lastWatchedAt > 0 ORDER BY lastWatchedAt DESC, id DESC LIMIT 20")
    suspend fun getRecentChannelIds(): List<Long>

    @Query(
        """
        SELECT streamUrl, isFavorite, lastWatchedAt
        FROM channels
        WHERE playlistId = :playlistId AND (isFavorite = 1 OR lastWatchedAt > 0)
        """,
    )
    suspend fun getSavedUserStatesForPlaylist(playlistId: Long): List<ChannelUserStateSnapshot>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChannels(channels: List<ChannelEntity>)

    @Query("DELETE FROM channels WHERE playlistId = :playlistId")
    suspend fun deleteChannelsByPlaylistId(playlistId: Long)
}
