package com.example.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "playlist_group_overrides",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["playlistId", "originalGroupName"], unique = true),
        Index(value = ["playlistId", "sortOrder"]),
    ],
)
data class PlaylistGroupOverrideEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val originalGroupName: String,
    val customName: String = "",
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    val isNew: Boolean = false,
)

data class GroupOverrideWithStats(
    val playlistId: Long,
    val originalGroupName: String,
    val customName: String,
    val isEnabled: Boolean,
    val sortOrder: Int,
    val isNew: Boolean,
    val channelCount: Int,
) {
    val displayName: String get() = customName.ifBlank { originalGroupName }
    val isRenamed: Boolean get() = customName.isNotBlank() && customName != originalGroupName
}

@Dao
interface GroupOverrideDao {
    @Query(
        """
        SELECT * FROM playlist_group_overrides
        WHERE playlistId = :playlistId
        ORDER BY sortOrder ASC, originalGroupName COLLATE NOCASE ASC
        """,
    )
    fun observeOverridesForPlaylist(playlistId: Long): Flow<List<PlaylistGroupOverrideEntity>>

    @Query(
        """
        SELECT * FROM playlist_group_overrides
        WHERE playlistId = :playlistId
        ORDER BY sortOrder ASC, originalGroupName COLLATE NOCASE ASC
        """,
    )
    suspend fun getOverridesForPlaylist(playlistId: Long): List<PlaylistGroupOverrideEntity>

    @Query(
        """
        SELECT
            pgo.playlistId,
            pgo.originalGroupName,
            pgo.customName,
            pgo.isEnabled,
            pgo.sortOrder,
            pgo.isNew,
            COALESCE(c.cnt, 0) AS channelCount
        FROM playlist_group_overrides pgo
        LEFT JOIN (
            SELECT playlistId, originalGroupTitle, COUNT(*) AS cnt
            FROM channels
            WHERE isHidden = 0
            GROUP BY playlistId, originalGroupTitle
        ) c ON c.playlistId = pgo.playlistId AND c.originalGroupTitle = pgo.originalGroupName
        WHERE pgo.playlistId = :playlistId
        ORDER BY pgo.sortOrder ASC, pgo.originalGroupName COLLATE NOCASE ASC
        """,
    )
    fun observeGroupsWithStats(playlistId: Long): Flow<List<GroupOverrideWithStats>>

    @Query(
        """
        SELECT
            pgo.playlistId,
            pgo.originalGroupName,
            pgo.customName,
            pgo.isEnabled,
            pgo.sortOrder,
            pgo.isNew,
            COALESCE(c.cnt, 0) AS channelCount
        FROM playlist_group_overrides pgo
        LEFT JOIN (
            SELECT playlistId, originalGroupTitle, COUNT(*) AS cnt
            FROM channels
            WHERE isHidden = 0
            GROUP BY playlistId, originalGroupTitle
        ) c ON c.playlistId = pgo.playlistId AND c.originalGroupTitle = pgo.originalGroupName
        WHERE pgo.playlistId = :playlistId
        ORDER BY pgo.sortOrder ASC, pgo.originalGroupName COLLATE NOCASE ASC
        """,
    )
    suspend fun getGroupsWithStats(playlistId: Long): List<GroupOverrideWithStats>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertOverrides(overrides: List<PlaylistGroupOverrideEntity>)

    @Update
    suspend fun updateOverride(override: PlaylistGroupOverrideEntity)

    @Update
    suspend fun updateOverrides(overrides: List<PlaylistGroupOverrideEntity>)

    @Query("UPDATE playlist_group_overrides SET customName = :customName WHERE playlistId = :playlistId AND originalGroupName = :originalGroupName")
    suspend fun updateCustomName(playlistId: Long, originalGroupName: String, customName: String)

    @Query("UPDATE playlist_group_overrides SET isEnabled = :isEnabled WHERE playlistId = :playlistId AND originalGroupName = :originalGroupName")
    suspend fun updateEnabled(playlistId: Long, originalGroupName: String, isEnabled: Boolean)

    @Query("UPDATE playlist_group_overrides SET isEnabled = :isEnabled WHERE playlistId = :playlistId")
    suspend fun setAllEnabled(playlistId: Long, isEnabled: Boolean)

    @Query("UPDATE playlist_group_overrides SET sortOrder = :sortOrder WHERE playlistId = :playlistId AND originalGroupName = :originalGroupName")
    suspend fun updateSortOrder(playlistId: Long, originalGroupName: String, sortOrder: Int)

    @Query("UPDATE playlist_group_overrides SET isNew = 0 WHERE playlistId = :playlistId AND originalGroupName = :originalGroupName")
    suspend fun clearNewBadge(playlistId: Long, originalGroupName: String)

    @Query("DELETE FROM playlist_group_overrides WHERE playlistId = :playlistId")
    suspend fun deleteOverridesForPlaylist(playlistId: Long)

    @Query("SELECT MAX(sortOrder) FROM playlist_group_overrides WHERE playlistId = :playlistId")
    suspend fun getMaxSortOrder(playlistId: Long): Int?
}
