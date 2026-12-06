package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderVodDao {
    @Query("SELECT COUNT(*) FROM provider_vod_items")
    fun observeTotalItemCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM provider_vod_items")
    suspend fun getTotalItemCount(): Int

    @Query(
        """
        SELECT mediaType, categoryName, COUNT(*) AS itemCount
        FROM provider_vod_items
        WHERE (:mediaType IS NULL OR mediaType = :mediaType)
        GROUP BY mediaType, categoryName
        ORDER BY MIN(sortOrder) ASC, categoryName COLLATE NOCASE ASC
        """,
    )
    suspend fun getCategories(mediaType: String? = null): List<ProviderCategorySummary>

    @Query(
        """
        SELECT mediaType, categoryName, COUNT(*) AS itemCount
        FROM provider_vod_items
        GROUP BY mediaType, categoryName
        ORDER BY MIN(sortOrder) ASC, categoryName COLLATE NOCASE ASC
        LIMIT :limit
        """,
    )
    suspend fun getTopCategories(limit: Int = 20): List<ProviderCategorySummary>

    @Query(
        """
        SELECT * FROM provider_vod_items
        WHERE mediaType = :mediaType
          AND categoryName = :categoryName
        ORDER BY sortOrder ASC, id ASC
        LIMIT :limit
        """,
    )
    suspend fun getCategoryItemsPreview(
        mediaType: String,
        categoryName: String,
        limit: Int = 20,
    ): List<ProviderVodItemEntity>

    @Query(
        """
        SELECT * FROM provider_vod_items
        WHERE (:mediaType IS NULL OR mediaType = :mediaType)
          AND (:categoryName IS NULL OR categoryName = :categoryName)
          AND (:query = '' OR title LIKE '%' || :query || '%')
        ORDER BY sortOrder ASC, id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getItemsPage(
        mediaType: String?,
        categoryName: String?,
        query: String,
        limit: Int,
        offset: Int,
    ): List<ProviderVodItemEntity>

    @Query(
        """
        SELECT COUNT(*) FROM provider_vod_items
        WHERE (:mediaType IS NULL OR mediaType = :mediaType)
          AND (:categoryName IS NULL OR categoryName = :categoryName)
          AND (:query = '' OR title LIKE '%' || :query || '%')
        """,
    )
    suspend fun countItemsMatching(
        mediaType: String?,
        categoryName: String?,
        query: String,
    ): Int

    @Query(
        """
        SELECT * FROM provider_vod_items
        WHERE (:mediaType IS NULL OR mediaType = :mediaType)
          AND title LIKE '%' || :query || '%'
        ORDER BY sortOrder ASC, id ASC
        LIMIT :limit
        """,
    )
    suspend fun searchItems(
        query: String,
        mediaType: String? = null,
        limit: Int = 40,
    ): List<ProviderVodItemEntity>

    @Query(
        """
        SELECT * FROM provider_vod_items
        WHERE playlistId = :playlistId
          AND mediaType = :mediaType
          AND remoteId = :remoteId
        LIMIT 1
        """,
    )
    suspend fun getItem(
        playlistId: Long,
        mediaType: String,
        remoteId: String,
    ): ProviderVodItemEntity?

    @Query(
        """
        SELECT * FROM provider_vod_items
        WHERE mediaType = :mediaType
          AND imdbId = :imdbId
        ORDER BY id ASC
        LIMIT 10
        """,
    )
    suspend fun findByImdbId(
        mediaType: String,
        imdbId: String,
    ): List<ProviderVodItemEntity>

    @Query(
        """
        SELECT * FROM provider_vod_items
        WHERE mediaType = :mediaType
          AND tmdbId = :tmdbId
        ORDER BY id ASC
        LIMIT 10
        """,
    )
    suspend fun findByTmdbId(
        mediaType: String,
        tmdbId: String,
    ): List<ProviderVodItemEntity>

    @Query(
        """
        SELECT * FROM provider_vod_items
        WHERE mediaType = :mediaType
          AND normalizedTitle = :normalizedTitle
        ORDER BY id ASC
        LIMIT 20
        """,
    )
    suspend fun findByNormalizedTitle(
        mediaType: String,
        normalizedTitle: String,
    ): List<ProviderVodItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCategories(categories: List<ProviderVodCategoryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertItems(items: List<ProviderVodItemEntity>)

    @Query("DELETE FROM provider_vod_categories WHERE playlistId = :playlistId")
    suspend fun deleteCategoriesByPlaylistId(playlistId: Long)

    @Query("DELETE FROM provider_vod_items WHERE playlistId = :playlistId")
    suspend fun deleteItemsByPlaylistId(playlistId: Long)

    @Query("DELETE FROM provider_vod_categories WHERE playlistId = :playlistId AND mediaType = :mediaType")
    suspend fun deleteCategoriesByPlaylistAndType(playlistId: Long, mediaType: String)

    @Query("DELETE FROM provider_vod_items WHERE playlistId = :playlistId AND mediaType = :mediaType")
    suspend fun deleteItemsByPlaylistAndType(playlistId: Long, mediaType: String)
}
