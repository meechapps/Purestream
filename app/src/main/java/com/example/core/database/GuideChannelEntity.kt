package com.example.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "epg_channels",
    primaryKeys = ["playlistId", "xmltvId"],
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
        Index(value = ["xmltvId"]),
        Index(value = ["normalizedName"]),
        Index(value = ["displayName"]),
    ],
)
data class GuideChannelEntity(
    val playlistId: Long,
    val xmltvId: String,
    val displayName: String,
    val normalizedName: String,
    val iconUrl: String = "",
)
