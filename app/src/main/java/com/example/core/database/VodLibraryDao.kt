package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VodLibraryDao {
    @Query("SELECT * FROM vod_library WHERE inMyList = 1 ORDER BY myListAddedAt DESC")
    fun observeMyList(): Flow<List<VodLibraryEntity>>

    @Query(
        """
        SELECT * FROM vod_library
        WHERE lastWatchedAt > 0 AND positionMs > 0
        ORDER BY lastWatchedAt DESC
        LIMIT 20
        """,
    )
    fun observeContinueWatching(): Flow<List<VodLibraryEntity>>

    @Query(
        """
        SELECT * FROM vod_library
        WHERE lastWatchedAt > 0
        ORDER BY lastWatchedAt DESC
        LIMIT :limit
        """,
    )
    fun observeRecentPlaybackHistory(limit: Int = 20): Flow<List<VodLibraryEntity>>

    @Query("SELECT * FROM vod_library WHERE metaKey = :metaKey LIMIT 1")
    fun observeEntry(metaKey: String): Flow<VodLibraryEntity?>

    @Query("SELECT * FROM vod_library WHERE metaKey = :metaKey LIMIT 1")
    suspend fun getEntry(metaKey: String): VodLibraryEntity?

    @Query(
        """
        SELECT * FROM vod_library
        WHERE torrentInfoHash = :infoHash AND torrentFileIdx = :fileIdx
        ORDER BY lastWatchedAt DESC
        LIMIT 1
        """,
    )
    suspend fun getEntryByTorrent(infoHash: String, fileIdx: Int): VodLibraryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: VodLibraryEntity)

    @Query("UPDATE vod_library SET positionMs = 0, durationMs = 0, lastWatchedAt = 0, isCompleted = 0 WHERE metaKey = :metaKey")
    suspend fun clearContinueWatching(metaKey: String)

    @Query("UPDATE vod_library SET positionMs = 0, durationMs = 0, lastWatchedAt = 0, isCompleted = 0 WHERE lastWatchedAt > 0")
    suspend fun clearAllPlaybackHistory()

    @Query("UPDATE vod_library SET positionMs = 0, durationMs = 0, lastWatchedAt = 0, isCompleted = 0 WHERE lastWatchedAt > 0 AND lastWatchedAt < :cutoffMs")
    suspend fun prunePlaybackHistoryOlderThan(cutoffMs: Long)
}
