package com.example.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "vod_library",
    indices = [
        Index(value = ["inMyList", "myListAddedAt"]),
        Index(value = ["lastWatchedAt"]),
        Index(value = ["torrentInfoHash", "torrentFileIdx"]),
    ],
)
data class VodLibraryEntity(
    @PrimaryKey
    val metaKey: String,
    val metaId: String,
    val type: String,
    val name: String,
    val posterUrl: String = "",
    val year: String = "",
    val inMyList: Boolean = false,
    val myListAddedAt: Long = 0L,
    val lastEpisodeId: String = "",
    val lastEpisodeTitle: String = "",
    val lastSeason: Int? = null,
    val lastEpisodeNumber: Int? = null,
    val lastStreamName: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastWatchedAt: Long = 0L,
    val torrentInfoHash: String = "",
    val torrentFileIdx: Int? = null,
    val torrentSources: String = "",
    val torrentFilename: String = "",
) {
    companion object {
        const val TYPE_TORRENT = "torrent"

        fun buildMetaKey(type: String, metaId: String): String =
            "${type.trim().lowercase()}:${metaId.trim()}"

        fun buildMagnetMetaId(infoHash: String, fileIdx: Int): String =
            "magnet:${infoHash.trim().lowercase()}:$fileIdx"
    }
}
