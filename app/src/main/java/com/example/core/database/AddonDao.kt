package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface AddonDao {
    @Query("SELECT * FROM stremio_addons ORDER BY sortOrder ASC, id ASC")
    fun observeAllAddons(): Flow<List<AddonEntity>>

    @Query("SELECT * FROM stremio_addons WHERE isEnabled = 1 ORDER BY sortOrder ASC, id ASC")
    fun observeEnabledAddons(): Flow<List<AddonEntity>>

    @Query("SELECT COUNT(*) FROM stremio_addons")
    fun observeAddonCount(): Flow<Int>

    @Query("SELECT * FROM stremio_addons ORDER BY sortOrder ASC, id ASC")
    suspend fun getAllAddonsOrdered(): List<AddonEntity>

    @Query("SELECT * FROM stremio_addons WHERE isEnabled = 1 ORDER BY sortOrder ASC, id ASC")
    suspend fun getEnabledAddonsOrdered(): List<AddonEntity>

    @Query("SELECT * FROM stremio_addons WHERE manifestUrl = :manifestUrl LIMIT 1")
    suspend fun getByManifestUrl(manifestUrl: String): AddonEntity?

    @Query("SELECT MAX(sortOrder) FROM stremio_addons")
    suspend fun getMaxSortOrder(): Int?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAddon(entity: AddonEntity): Long

    @Update
    suspend fun updateAddon(entity: AddonEntity)

    @Query("UPDATE stremio_addons SET isEnabled = :enabled WHERE id = :id")
    suspend fun setAddonEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE stremio_addons SET sortOrder = :sortOrder WHERE id = :id")
    suspend fun updateSortOrder(id: Long, sortOrder: Int)

    @Transaction
    suspend fun updateSortOrders(orderedIds: List<Long>) {
        orderedIds.forEachIndexed { index, id ->
            updateSortOrder(id = id, sortOrder = index)
        }
    }

    @Query("DELETE FROM stremio_addons WHERE id = :id")
    suspend fun deleteById(id: Long)
}
