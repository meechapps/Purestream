package com.example.history

import com.example.addons.data.AddonRepository
import com.example.core.database.AddonDao
import com.example.core.database.AddonEntity
import com.example.core.database.ChannelEntity
import com.example.core.database.VodLibraryEntity
import com.example.live.data.ChannelRepository
import com.example.settings.data.HistorySettings
import com.example.settings.data.HistorySettingsRepository
import com.example.vod.data.VodRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

enum class PlaybackHistoryKind {
    LIVE,
    MOVIE,
    EPISODE,
}

data class PlaybackHistoryItem(
    val key: String,
    val tagId: String,
    val kind: PlaybackHistoryKind,
    val title: String,
    val channelOrGroup: String,
    val artworkUrl: String,
    val watchedAtMs: Long,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isCompleted: Boolean = false,
    val isUnavailable: Boolean = false,
    val unavailableAddonName: String = "",
    val channelId: Long? = null,
    val vodEntity: VodLibraryEntity? = null,
) {
    val isLive: Boolean
        get() = kind == PlaybackHistoryKind.LIVE

    val idForAssistant: String
        get() = channelId?.toString() ?: vodEntity?.metaId.orEmpty()
}

class PlaybackHistoryRepository(
    private val channelRepository: ChannelRepository,
    private val vodRepository: VodRepository,
    private val addonDao: AddonDao? = null,
    private val addonRepository: AddonRepository? = null,
    private val historySettingsRepository: HistorySettingsRepository? = null,
) {
    private val installedAddonKeysFlow: Flow<Set<AddonKey>> = when {
        addonDao != null -> addonDao.observeAllAddons().combine(flowOf(Unit)) { list, _ ->
            list.map { AddonKey(id = it.id, manifestId = it.manifestId) }.toSet()
        }
        addonRepository != null -> addonRepository.addons.combine(flowOf(Unit)) { list, _ ->
            list.map { AddonKey(id = it.id, manifestId = it.manifestId) }.toSet()
        }
        else -> flowOf(emptySet())
    }

    fun observeHistory(
        limit: Int = 30,
        nowProvider: () -> Long = { System.currentTimeMillis() },
    ): Flow<List<PlaybackHistoryItem>> {
        val channelsFlow = channelRepository.observeRecentWatchedChannels(limit)
        val vodFlow = vodRepository.observeRecentPlaybackHistory(limit)
        val settingsFlow = historySettingsRepository?.settings ?: flowOf(HistorySettings())

        return combine(
            channelsFlow,
            vodFlow,
            installedAddonKeysFlow,
            settingsFlow,
        ) { channels, vodEntries, installedKeys, settings ->
            val nowMs = nowProvider()
            mergeAndFilter(
                channels = channels,
                vodEntries = vodEntries,
                installedKeys = installedKeys,
                settings = settings,
                limit = limit,
                nowMs = nowMs,
            )
        }
    }

    suspend fun getRecentHistory(
        limit: Int = 10,
        nowMs: Long = System.currentTimeMillis(),
    ): List<PlaybackHistoryItem> {
        val capped = limit.coerceIn(1, 30)
        val channels = channelRepository.observeRecentWatchedChannels(capped).first()
        val vodEntries = vodRepository.observeRecentPlaybackHistory(capped).first()
        val installedKeys = installedAddonKeysFlow.first()
        val settings = historySettingsRepository?.getSettings() ?: HistorySettings()
        return mergeAndFilter(
            channels = channels,
            vodEntries = vodEntries,
            installedKeys = installedKeys,
            settings = settings,
            limit = capped,
            nowMs = nowMs,
        )
    }

    suspend fun removeHistoryItem(item: PlaybackHistoryItem) {
        val chId = item.channelId
        val vod = item.vodEntity
        if (chId != null) {
            channelRepository.clearChannelWatchHistory(chId)
        } else if (vod != null) {
            vodRepository.removeFromPlaybackHistory(type = vod.type, metaId = vod.metaId)
        }
    }

    suspend fun clearAllHistory() {
        channelRepository.clearAllWatchHistory()
        vodRepository.clearPlaybackHistory()
    }

    suspend fun applyRetentionPolicy(nowMs: Long = System.currentTimeMillis()) {
        val settings = historySettingsRepository?.getSettings() ?: return
        val cutoff = settings.retention.cutoffTimestampMs(nowMs) ?: return
        channelRepository.pruneWatchHistoryOlderThan(cutoff)
        vodRepository.prunePlaybackHistoryOlderThan(cutoff)
    }

    private fun mergeAndFilter(
        channels: List<ChannelEntity>,
        vodEntries: List<VodLibraryEntity>,
        installedKeys: Set<AddonKey>,
        settings: HistorySettings,
        limit: Int,
        nowMs: Long,
    ): List<PlaybackHistoryItem> {
        val liveItems = channels
            .filterNot { settings.isTimestampExcluded(it.lastWatchedAt, nowMs) }
            .map { channel -> mapChannelToItem(channel) }

        val vodItems = vodEntries
            .filterNot { settings.isTimestampExcluded(it.lastWatchedAt, nowMs) }
            .map { entity -> mapVodToItem(entity = entity, installedKeys = installedKeys) }

        return (liveItems + vodItems)
            .sortedByDescending { it.watchedAtMs }
            .take(limit)
    }

    data class AddonKey(
        val id: Long,
        val manifestId: String,
    )

    companion object {
        fun mapChannelToItem(channel: ChannelEntity): PlaybackHistoryItem {
            return PlaybackHistoryItem(
                key = "live_${channel.id}",
                tagId = channel.id.toString(),
                kind = PlaybackHistoryKind.LIVE,
                title = channel.name,
                channelOrGroup = channel.groupTitle,
                artworkUrl = channel.logoUrl,
                watchedAtMs = channel.lastWatchedAt,
                positionMs = 0L,
                durationMs = 0L,
                isCompleted = false,
                isUnavailable = false,
                channelId = channel.id,
                vodEntity = null,
            )
        }

        fun mapVodToItem(
            entity: VodLibraryEntity,
            installedKeys: Set<AddonKey>,
        ): PlaybackHistoryItem {
            val isEpisode = entity.type.equals("series", ignoreCase = true) ||
                (entity.lastSeason != null && entity.lastEpisodeNumber != null)
            val kind = if (isEpisode) PlaybackHistoryKind.EPISODE else PlaybackHistoryKind.MOVIE

            val manifestId = entity.sourceAddonManifestId.trim()
            val requiresAddon = manifestId.isNotEmpty() &&
                manifestId != VodLibraryEntity.PROVIDER_SOURCE_MANIFEST_ID
            val addonInstalled = !requiresAddon || installedKeys.any { key ->
                key.manifestId == manifestId ||
                    (entity.sourceAddonId > 0L && key.id == entity.sourceAddonId)
            }

            val groupOrSubtitle = buildString {
                if (entity.lastSeason != null && entity.lastEpisodeNumber != null) {
                    append("S${entity.lastSeason} E${entity.lastEpisodeNumber}")
                    if (entity.lastEpisodeTitle.isNotBlank()) {
                        append(" • ${entity.lastEpisodeTitle}")
                    }
                } else if (entity.year.isNotBlank()) {
                    append(entity.year)
                } else {
                    append(
                        when (kind) {
                            PlaybackHistoryKind.LIVE -> "Live"
                            PlaybackHistoryKind.MOVIE -> "Movie"
                            PlaybackHistoryKind.EPISODE -> "Episode"
                        },
                    )
                }
            }

            return PlaybackHistoryItem(
                key = "vod_${entity.metaKey}",
                tagId = entity.metaId,
                kind = kind,
                title = entity.name,
                channelOrGroup = groupOrSubtitle,
                artworkUrl = entity.posterUrl,
                watchedAtMs = entity.lastWatchedAt,
                positionMs = entity.positionMs,
                durationMs = entity.durationMs,
                isCompleted = entity.isCompleted,
                isUnavailable = !addonInstalled,
                unavailableAddonName = if (!addonInstalled) entity.sourceAddonName else "",
                channelId = null,
                vodEntity = entity,
            )
        }
    }
}
