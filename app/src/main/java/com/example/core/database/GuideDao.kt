package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class GuideSearchHit(
    val channelId: Long,
    val channelName: String,
    val groupTitle: String,
    val title: String,
    val description: String,
    val category: String,
    val startTimeMs: Long,
    val endTimeMs: Long,
)

data class PlaylistProgrammeCount(
    val playlistId: Long,
    val programCount: Int,
)

@Dao
interface GuideDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertGuideChannels(channels: List<GuideChannelEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProgrammes(programmes: List<ProgrammeEntity>)

    @Query("DELETE FROM epg_channels WHERE playlistId = :playlistId")
    suspend fun deleteGuideChannelsByPlaylistId(playlistId: Long)

    @Query("DELETE FROM epg_programmes WHERE playlistId = :playlistId")
    suspend fun deleteProgrammesByPlaylistId(playlistId: Long)

    @Query("DELETE FROM epg_programmes WHERE endTimeMs < :cutoffMs")
    suspend fun pruneExpiredProgrammes(cutoffMs: Long)

    @Query("SELECT * FROM epg_channels WHERE playlistId = :playlistId")
    suspend fun getGuideChannelsForPlaylist(playlistId: Long): List<GuideChannelEntity>

    @Query("SELECT * FROM epg_channels")
    suspend fun getAllGuideChannels(): List<GuideChannelEntity>

    @Query(
        """
        SELECT * FROM epg_channels
        WHERE (:playlistId IS NULL OR playlistId = :playlistId)
          AND (:query = '' OR displayName LIKE '%' || :query || '%' OR xmltvId LIKE '%' || :query || '%')
        ORDER BY CASE WHEN playlistId = :preferredPlaylistId THEN 0 ELSE 1 END, displayName COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    suspend fun searchGuideChannels(
        playlistId: Long?,
        preferredPlaylistId: Long,
        query: String,
        limit: Int = 100,
    ): List<GuideChannelEntity>

    @Query("SELECT COUNT(*) FROM epg_programmes")
    fun observeTotalProgrammeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM epg_channels")
    fun observeTotalGuideChannelCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM epg_programmes WHERE playlistId = :playlistId")
    suspend fun countProgrammesForPlaylist(playlistId: Long): Int

    @Query("SELECT playlistId, COUNT(*) AS programCount FROM epg_programmes GROUP BY playlistId")
    fun observeProgrammeCountsByPlaylist(): Flow<List<PlaylistProgrammeCount>>

    @Query(
        """
        SELECT * FROM epg_programmes
        WHERE playlistId = :playlistId
          AND channelXmltvId IN (:channelXmltvIds)
          AND endTimeMs > :windowStartMs
          AND startTimeMs < :windowEndMs
        ORDER BY startTimeMs ASC
        """,
    )
    suspend fun getProgrammesForPlaylistChannelsInWindow(
        playlistId: Long,
        channelXmltvIds: List<String>,
        windowStartMs: Long,
        windowEndMs: Long,
    ): List<ProgrammeEntity>

    @Query(
        """
        SELECT * FROM epg_programmes
        WHERE playlistId = :playlistId
          AND channelXmltvId = :channelXmltvId
          AND endTimeMs > :rawNowMs
        ORDER BY startTimeMs ASC
        LIMIT 3
        """,
    )
    suspend fun getUpcomingForChannel(
        playlistId: Long,
        channelXmltvId: String,
        rawNowMs: Long,
    ): List<ProgrammeEntity>

    @Query(
        """
        SELECT c.id AS channelId,
               c.name AS channelName,
               c.groupTitle AS groupTitle,
               p.title AS title,
               p.description AS description,
               p.category AS category,
               p.startTimeMs AS startTimeMs,
               p.endTimeMs AS endTimeMs
        FROM epg_programmes p
        INNER JOIN channels c
          ON c.matchedGuidePlaylistId = p.playlistId
         AND c.matchedGuideChannelId = p.channelXmltvId
        WHERE p.endTimeMs > :windowStartMs
          AND p.startTimeMs <= :windowEndMs
          AND (
              p.title LIKE '%' || :query || '%'
              OR p.description LIKE '%' || :query || '%'
              OR p.category LIKE '%' || :query || '%'
              OR c.name LIKE '%' || :query || '%'
          )
        ORDER BY p.startTimeMs ASC, c.sortOrder ASC
        LIMIT :limit
        """,
    )
    suspend fun searchProgrammes(
        query: String,
        windowStartMs: Long,
        windowEndMs: Long,
        limit: Int = 10,
    ): List<GuideSearchHit>
}
