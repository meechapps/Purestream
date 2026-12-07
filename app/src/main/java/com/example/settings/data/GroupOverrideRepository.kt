package com.example.settings.data

import androidx.room.withTransaction
import com.example.core.database.AppDatabase
import com.example.core.database.GroupOverrideDao
import com.example.core.database.GroupOverrideWithStats
import com.example.core.database.PlaylistGroupOverrideEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

enum class GroupMoveDirection {
    UP,
    DOWN,
    TOP,
    BOTTOM,
}

class GroupOverrideRepository(
    private val database: AppDatabase,
) {
    private val groupOverrideDao: GroupOverrideDao = database.groupOverrideDao()
    private val channelDao = database.channelDao()

    fun observeGroupsWithStats(playlistId: Long): Flow<List<GroupOverrideWithStats>> {
        return groupOverrideDao.observeGroupsWithStats(playlistId)
    }

    suspend fun getGroupsWithStats(playlistId: Long): List<GroupOverrideWithStats> = withContext(Dispatchers.IO) {
        groupOverrideDao.getGroupsWithStats(playlistId)
    }

    suspend fun getOverridesForPlaylist(playlistId: Long): List<PlaylistGroupOverrideEntity> = withContext(Dispatchers.IO) {
        groupOverrideDao.getOverridesForPlaylist(playlistId)
    }

    suspend fun renameGroup(
        playlistId: Long,
        originalGroupName: String,
        newName: String,
    ) = withContext(Dispatchers.IO) {
        val trimmed = newName.trim()
        val customName = if (trimmed == originalGroupName) "" else trimmed
        database.withTransaction {
            groupOverrideDao.updateCustomName(playlistId, originalGroupName, customName)
            val effectiveName = if (customName.isNotBlank()) customName else originalGroupName
            channelDao.updateGroupTitleForOriginalGroup(playlistId, originalGroupName, effectiveName)
        }
    }

    suspend fun toggleGroupEnabled(
        playlistId: Long,
        originalGroupName: String,
        isEnabled: Boolean,
    ) = withContext(Dispatchers.IO) {
        database.withTransaction {
            groupOverrideDao.updateEnabled(playlistId, originalGroupName, isEnabled)
            channelDao.updateGroupHiddenForOriginalGroup(playlistId, originalGroupName, !isEnabled)
        }
    }

    suspend fun setAllEnabled(
        playlistId: Long,
        isEnabled: Boolean,
    ) = withContext(Dispatchers.IO) {
        database.withTransaction {
            groupOverrideDao.setAllEnabled(playlistId, isEnabled)
            channelDao.setAllChannelsGroupHidden(playlistId, !isEnabled)
        }
    }

    suspend fun moveGroup(
        playlistId: Long,
        originalGroupName: String,
        direction: GroupMoveDirection,
    ) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val list = groupOverrideDao.getOverridesForPlaylist(playlistId).toMutableList()
            val index = list.indexOfFirst { it.originalGroupName == originalGroupName }
            if (index == -1) return@withTransaction

            val item = list.removeAt(index)
            when (direction) {
                GroupMoveDirection.UP -> {
                    val targetIndex = (index - 1).coerceAtLeast(0)
                    list.add(targetIndex, item)
                }
                GroupMoveDirection.DOWN -> {
                    val targetIndex = (index + 1).coerceAtMost(list.size)
                    list.add(targetIndex, item)
                }
                GroupMoveDirection.TOP -> {
                    list.add(0, item)
                }
                GroupMoveDirection.BOTTOM -> {
                    list.add(item)
                }
            }

            val reindexed = list.mapIndexed { i, entity ->
                entity.copy(sortOrder = i)
            }
            groupOverrideDao.updateOverrides(reindexed)
        }
    }

    suspend fun resetToDefaults(playlistId: Long) = withContext(Dispatchers.IO) {
        database.withTransaction {
            val list = groupOverrideDao.getOverridesForPlaylist(playlistId)
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.originalGroupName })
            val resetList = list.mapIndexed { index, entity ->
                entity.copy(
                    customName = "",
                    isEnabled = true,
                    sortOrder = index,
                    isNew = false,
                )
            }
            groupOverrideDao.updateOverrides(resetList)
            channelDao.resetAllChannelsGroupOverrides(playlistId)
        }
    }

    /**
     * Synchronizes discovered original group names with the persistent group overrides.
     * Preserves all user custom names, enabled states, and sort orders.
     * If new groups appear on refresh, they are added at the end, enabled by default, and marked "New".
     */
    suspend fun syncPlaylistGroupsOnImport(
        playlistId: Long,
        foundOriginalGroups: List<String>,
    ): Map<String, PlaylistGroupOverrideEntity> = withContext(Dispatchers.IO) {
        database.withTransaction {
            val existing = groupOverrideDao.getOverridesForPlaylist(playlistId)
            val existingMap = existing.associateBy { it.originalGroupName }
            val distinctFound = foundOriginalGroups.map { it.trim().ifBlank { "Uncategorized" } }.distinct()

            if (existing.isEmpty()) {
                val newOverrides = distinctFound.mapIndexed { index, name ->
                    PlaylistGroupOverrideEntity(
                        playlistId = playlistId,
                        originalGroupName = name,
                        customName = "",
                        isEnabled = true,
                        sortOrder = index,
                        isNew = false,
                    )
                }
                groupOverrideDao.insertOverrides(newOverrides)
                groupOverrideDao.getOverridesForPlaylist(playlistId).associateBy { it.originalGroupName }
            } else {
                val brandNewGroups = distinctFound.filter { !existingMap.containsKey(it) }
                if (brandNewGroups.isNotEmpty()) {
                    val maxOrder = groupOverrideDao.getMaxSortOrder(playlistId) ?: (existing.size - 1)
                    val brandNewOverrides = brandNewGroups.mapIndexed { index, name ->
                        PlaylistGroupOverrideEntity(
                            playlistId = playlistId,
                            originalGroupName = name,
                            customName = "",
                            isEnabled = true,
                            sortOrder = maxOrder + 1 + index,
                            isNew = true,
                        )
                    }
                    groupOverrideDao.insertOverrides(brandNewOverrides)
                }
                groupOverrideDao.getOverridesForPlaylist(playlistId).associateBy { it.originalGroupName }
            }
        }
    }
}
