package com.example.vod.data

import com.example.addons.data.StremioSubtitleTrack
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class VodPlaybackLaunchSpec(
    val sessionId: String,
    val streamUrl: String,
    val requestHeaders: Map<String, String> = emptyMap(),
    val title: String,
    val subtitle: String = "",
    val metaId: String,
    val metaType: String,
    val episodeId: String = "",
    val episodeTitle: String = "",
    val season: Int? = null,
    val episodeNumber: Int? = null,
    val posterUrl: String = "",
    val streamName: String = "",
    val subtitles: List<StremioSubtitleTrack> = emptyList(),
    val resumePositionMs: Long = 0L,
    val torrentInfoHash: String? = null,
    val torrentFileIdx: Int? = null,
    val torrentSources: List<String> = emptyList(),
    val torrentFilename: String = "",
    val alternateStreamSessionIds: List<String> = emptyList(),
    val sourceAddonId: Long = 0L,
    val sourceAddonManifestId: String = "",
    val sourceAddonName: String = "",
    val streamKey: String = "",
)

class VodPlaybackSessionStore {
    private val sessions = ConcurrentHashMap<String, VodPlaybackLaunchSpec>()

    fun createSession(specBuilder: (sessionId: String) -> VodPlaybackLaunchSpec): VodPlaybackLaunchSpec {
        val id = UUID.randomUUID().toString()
        val spec = specBuilder(id)
        sessions[id] = spec
        if (sessions.size > 32) {
            val oldest = sessions.keys.firstOrNull { it != id }
            if (oldest != null) sessions.remove(oldest)
        }
        return spec
    }

    fun getSession(sessionId: String): VodPlaybackLaunchSpec? = sessions[sessionId]
}
