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
)
