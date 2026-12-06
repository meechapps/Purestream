package com.example.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object ProviderVodMediaType {
    const val MOVIE = "movie"
    const val SERIES = "series"
}

object ProviderVodIdUtils {
    private const val PREFIX = "xtream:"

    fun buildAppMetaId(playlistId: Long, remoteId: String): String =
        "$PREFIX$playlistId:${remoteId.trim()}"

    fun isProviderMetaId(metaId: String): Boolean =
        metaId.trim().startsWith(PREFIX)

    /**
     * Parses `xtream:{playlistId}:{remoteId}` (and ignores optional trailing `:season:episode`).
     */
    fun parseAppMetaId(metaId: String): Pair<Long, String>? {
        val trimmed = metaId.trim()
        if (!trimmed.startsWith(PREFIX)) return null
        val rest = trimmed.removePrefix(PREFIX)
        val parts = rest.split(':')
        if (parts.size < 2) return null
        val playlistId = parts[0].toLongOrNull() ?: return null
        val remoteId = parts[1].trim()
        if (remoteId.isEmpty()) return null
        return playlistId to remoteId
    }
}

@Entity(
    tableName = "provider_vod_categories",
    primaryKeys = ["playlistId", "mediaType", "categoryId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["playlistId", "mediaType", "sortOrder"]),
    ],
)
data class ProviderVodCategoryEntity(
    val playlistId: Long,
    val mediaType: String,
    val categoryId: String,
    val categoryName: String,
    val sortOrder: Int = 0,
)

@Entity(
    tableName = "provider_vod_items",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["playlistId", "mediaType", "remoteId"], unique = true),
        Index(value = ["mediaType", "categoryName", "sortOrder"]),
        Index(value = ["playlistId", "mediaType", "sortOrder"]),
        Index(value = ["normalizedTitle", "year"]),
        Index(value = ["imdbId"]),
        Index(value = ["tmdbId"]),
        Index(value = ["title"]),
    ],
)
data class ProviderVodItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val playlistId: Long,
    val mediaType: String,
    val remoteId: String,
    val title: String,
    val normalizedTitle: String,
    val year: String = "",
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val categoryId: String = "",
    val categoryName: String = "Uncategorized",
    val containerExtension: String = "",
    val rating: String = "",
    val plot: String = "",
    val cast: String = "",
    val genres: String = "",
    val imdbId: String = "",
    val tmdbId: String = "",
    val sortOrder: Int = 0,
    val addedAt: Long = 0L,
) {
    val appMetaId: String
        get() = ProviderVodIdUtils.buildAppMetaId(playlistId, remoteId)
}

data class ProviderCategorySummary(
    val mediaType: String,
    val categoryName: String,
    val itemCount: Int,
)
