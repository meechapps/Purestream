package com.example.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class PlaylistType {
    M3U,
    XTREAM,
}

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val m3uUrl: String = "",
    val serverUrl: String = "",
    val username: String = "",
    val password: String = "",
    val channelCount: Int = 0,
    val lastUpdatedAt: Long = 0L,
    val lastError: String? = null,
    val autoEpgUrl: String = "",
    val customEpgUrl: String = "",
    val epgLastUpdatedAt: Long = 0L,
    val epgProgramCount: Int = 0,
    val epgLastError: String? = null,
    val vodLastUpdatedAt: Long = 0L,
    val vodMovieCount: Int = 0,
    val vodSeriesCount: Int = 0,
    val vodLastError: String? = null,
) {
    val effectiveEpgUrl: String
        get() = customEpgUrl.trim().ifBlank { autoEpgUrl.trim() }
}
