package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY id DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT COUNT(*) FROM playlists")
    fun observePlaylistCount(): Flow<Int>

    @Query("SELECT * FROM playlists WHERE id = :id LIMIT 1")
    suspend fun getPlaylistById(id: Long): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun updatePlaylistName(id: Long, name: String)

    @Query(
        """
        UPDATE playlists
        SET channelCount = :channelCount,
            lastUpdatedAt = :lastUpdatedAt,
            lastError = :lastError
        WHERE id = :id
        """,
    )
    suspend fun updatePlaylistStatus(
        id: Long,
        channelCount: Int,
        lastUpdatedAt: Long,
        lastError: String?,
    )

    @Query("SELECT * FROM playlists ORDER BY id DESC")
    suspend fun getAllPlaylists(): List<PlaylistEntity>

    @Query("UPDATE playlists SET autoEpgUrl = :autoEpgUrl WHERE id = :id")
    suspend fun updateAutoEpgUrl(id: Long, autoEpgUrl: String)

    @Query("UPDATE playlists SET customEpgUrl = :customEpgUrl WHERE id = :id")
    suspend fun updateCustomEpgUrl(id: Long, customEpgUrl: String)

    @Query(
        """
        UPDATE playlists
        SET epgLastUpdatedAt = :epgLastUpdatedAt,
            epgProgramCount = :epgProgramCount,
            epgLastError = :epgLastError
        WHERE id = :id
        """,
    )
    suspend fun updatePlaylistEpgStatus(
        id: Long,
        epgLastUpdatedAt: Long,
        epgProgramCount: Int,
        epgLastError: String?,
    )

    @Query("SELECT COUNT(*) FROM playlists WHERE type = 'XTREAM'")
    fun observeXtreamPlaylistCount(): Flow<Int>

    @Query("SELECT * FROM playlists WHERE type = 'XTREAM' ORDER BY id DESC")
    suspend fun getXtreamPlaylists(): List<PlaylistEntity>

    @Query(
        """
        UPDATE playlists
        SET vodLastUpdatedAt = :vodLastUpdatedAt,
            vodMovieCount = :vodMovieCount,
            vodSeriesCount = :vodSeriesCount,
            vodLastError = :vodLastError
        WHERE id = :id
        """,
    )
    suspend fun updatePlaylistVodStatus(
        id: Long,
        vodLastUpdatedAt: Long,
        vodMovieCount: Int,
        vodSeriesCount: Int,
        vodLastError: String?,
    )

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistById(id: Long)
}
