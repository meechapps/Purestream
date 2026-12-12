package com.example.settings.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.playbackDataStore by preferencesDataStore(name = "playback_settings")

enum class BufferSizePreset(
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
) {
    SMALL(
        minBufferMs = 2_500,
        maxBufferMs = 10_000,
        bufferForPlaybackMs = 1_000,
        bufferForPlaybackAfterRebufferMs = 2_000,
    ),
    MEDIUM(
        minBufferMs = 10_000,
        maxBufferMs = 30_000,
        bufferForPlaybackMs = 2_500,
        bufferForPlaybackAfterRebufferMs = 5_000,
    ),
    LARGE(
        minBufferMs = 25_000,
        maxBufferMs = 60_000,
        bufferForPlaybackMs = 5_000,
        bufferForPlaybackAfterRebufferMs = 10_000,
    ),
    LARGE_HIGH_BITRATE(
        minBufferMs = 60_000,
        maxBufferMs = 120_000,
        bufferForPlaybackMs = 10_000,
        bufferForPlaybackAfterRebufferMs = 15_000,
    ),
}

enum class StreamOrderPreference {
    DIRECT_FIRST,
    TORRENT_FIRST,
    MIXED_BY_QUALITY,
}

data class PlaybackSettings(
    val customUserAgent: String = "",
    val bufferSize: BufferSizePreset = BufferSizePreset.MEDIUM,
    val preferredSubtitleLanguage: String = "",
    val streamOrder: StreamOrderPreference = StreamOrderPreference.DIRECT_FIRST,
    val showTorrentStreams: Boolean = true,
)

class PlaybackSettingsRepository(
    private val context: Context,
) {
    private val keyUserAgent = stringPreferencesKey("custom_user_agent")
    private val keyBufferSize = stringPreferencesKey("buffer_size")
    private val keySubtitleLang = stringPreferencesKey("preferred_subtitle_lang")
    private val keyStreamOrder = stringPreferencesKey("stream_order")
    private val keyShowTorrentStreams = booleanPreferencesKey("show_torrent_streams")

    val settings: Flow<PlaybackSettings> = context.playbackDataStore.data.map { prefs ->
        val bufferName = prefs[keyBufferSize]
        val preset = BufferSizePreset.entries.firstOrNull { it.name == bufferName }
            ?: BufferSizePreset.MEDIUM
        val streamOrderName = prefs[keyStreamOrder]
        val streamOrder = StreamOrderPreference.entries.firstOrNull { it.name == streamOrderName }
            ?: StreamOrderPreference.DIRECT_FIRST
        PlaybackSettings(
            customUserAgent = prefs[keyUserAgent].orEmpty(),
            bufferSize = preset,
            preferredSubtitleLanguage = prefs[keySubtitleLang].orEmpty(),
            streamOrder = streamOrder,
            showTorrentStreams = prefs[keyShowTorrentStreams] ?: true,
        )
    }

    suspend fun getSettings(): PlaybackSettings = settings.first()

    suspend fun setCustomUserAgent(userAgent: String) {
        val clean = userAgent.trim()
        context.playbackDataStore.edit { prefs ->
            prefs[keyUserAgent] = clean
        }
    }

    suspend fun setBufferSize(preset: BufferSizePreset) {
        context.playbackDataStore.edit { prefs ->
            prefs[keyBufferSize] = preset.name
        }
    }

    suspend fun setPreferredSubtitleLanguage(lang: String) {
        val clean = lang.trim().lowercase()
        context.playbackDataStore.edit { prefs ->
            prefs[keySubtitleLang] = clean
        }
    }

    suspend fun setStreamOrder(order: StreamOrderPreference) {
        context.playbackDataStore.edit { prefs ->
            prefs[keyStreamOrder] = order.name
        }
    }

    suspend fun setShowTorrentStreams(show: Boolean) {
        context.playbackDataStore.edit { prefs ->
            prefs[keyShowTorrentStreams] = show
        }
    }
}
