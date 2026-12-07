package com.example.core.database

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "channels",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["playlistId"]),
        Index(value = ["groupTitle", "sortOrder"]),
        Index(value = ["name"]),
        Index(value = ["isFavorite"]),
        Index(value = ["lastWatchedAt"]),
        Index(value = ["tvgId"]),
        Index(value = ["matchedGuideChannelId"]),
        Index(value = ["isHidden"]),
        Index(value = ["originalGroupTitle"]),
        Index(value = ["isGroupHidden"]),
    ],
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val tvgId: String = "",
    val tvgName: String = "",
    val name: String,
    val logoUrl: String = "",
    val groupTitle: String,
    val streamUrl: String,
    val sortOrder: Int,
    val isFavorite: Boolean = false,
    val lastWatchedAt: Long = 0L,
    val manualGuideChannelId: String = "",
    val matchedGuidePlaylistId: Long = 0L,
    val matchedGuideChannelId: String = "",
    val isHidden: Boolean = false,
    val originalGroupTitle: String = "",
    val isGroupHidden: Boolean = false,
)

data class ChannelGroupSummary(
    val groupTitle: String,
    val channelCount: Int,
)

data class ChannelPlaybackInfo(
    @Embedded val channel: ChannelEntity,
    val playlistType: String,
)

data class ChannelUserStateSnapshot(
    val streamUrl: String,
    val isFavorite: Boolean,
    val lastWatchedAt: Long,
    val manualGuideChannelId: String = "",
    val isHidden: Boolean = false,
    val originalGroupTitle: String = "",
    val isGroupHidden: Boolean = false,
)

data class ChannelMatchCandidate(
    val id: Long,
    val playlistId: Long,
    val tvgId: String,
    val tvgName: String,
    val name: String,
    val manualGuideChannelId: String,
    val matchedGuidePlaylistId: Long,
    val matchedGuideChannelId: String,
)

data class PlaylistChannelMatchStats(
    val playlistId: Long,
    val totalChannels: Int,
    val matchedChannels: Int,
)
