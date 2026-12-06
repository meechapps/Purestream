package com.example.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "stremio_addons",
    indices = [
        Index(value = ["manifestUrl"], unique = true),
        Index(value = ["sortOrder"]),
    ],
)
data class AddonEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val manifestUrl: String,
    val domain: String,
    val manifestId: String,
    val name: String,
    val version: String,
    val description: String = "",
    val manifestJson: String,
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
)
