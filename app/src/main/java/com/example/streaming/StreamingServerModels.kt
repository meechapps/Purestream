package com.example.streaming

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class StreamingServerStatus {
    DISABLED,
    NOT_CONFIGURED,
    CHECKING,
    CONNECTED,
    ERROR,
}

data class StreamingServerFailure(
    val message: String,
    val rawDetails: String? = null,
    val isUnreachable: Boolean = false,
)

data class StreamingServerInfo(
    val serverVersion: String = "",
    val networkInterfaces: List<String> = emptyList(),
    val hardwareAccelerations: List<String> = emptyList(),
)

data class StreamingServerConnectionState(
    val isEnabled: Boolean = false,
    val backendMode: StreamingServerBackendMode = StreamingServerBackendMode.BUILTIN_TORRSERVER,
    val rawServerUrl: String = "",
    val normalizedServerUrl: String = "",
    val hostOnly: String = "",
    val status: StreamingServerStatus = StreamingServerStatus.DISABLED,
    val serverInfo: StreamingServerInfo? = null,
    val error: StreamingServerFailure? = null,
    val lastCheckedAtMs: Long = 0L,
    val builtinCacheSizeMb: Int = DEFAULT_BUILTIN_CACHE_SIZE_MB,
) {
    val isBuiltIn: Boolean
        get() = backendMode == StreamingServerBackendMode.BUILTIN_TORRSERVER

    val usesTorrServerProtocol: Boolean
        get() = backendMode == StreamingServerBackendMode.BUILTIN_TORRSERVER ||
            backendMode == StreamingServerBackendMode.EXTERNAL_TORRSERVER

    val isConnected: Boolean
        get() = isEnabled && status == StreamingServerStatus.CONNECTED && normalizedServerUrl.isNotBlank()
}

data class TorrentFileEntry(
    val index: Int,
    val name: String,
    val path: String,
    val length: Long,
) {
    val displayName: String
        get() = name.ifBlank { path.substringAfterLast('/') }.ifBlank { "File #$index" }
}

data class TorrentCreateResult(
    val infoHash: String,
    val name: String = "",
    val files: List<TorrentFileEntry>,
)

data class TorrentStatsSnapshot(
    val peers: Int = 0,
    val swarmSize: Int = 0,
    val downloadSpeedBytesPerSec: Long = 0L,
    val uploadSpeedBytesPerSec: Long = 0L,
    val downloadedBytes: Long = 0L,
    val streamLengthBytes: Long = 0L,
    val streamProgress: Double? = null,
    val warmedUp: Boolean = false,
) {
    val bufferedPercent: Int
        get() {
            val fraction = when {
                streamProgress != null -> streamProgress.coerceIn(0.0, 1.0)
                streamLengthBytes > 0L -> (downloadedBytes.toDouble() / streamLengthBytes.toDouble()).coerceIn(0.0, 1.0)
                else -> 0.0
            }
            return (fraction * 100.0).toInt().coerceIn(0, 100)
        }
}

data class TorrentLaunchSpec(
    val sessionId: String,
    val infoHash: String,
    val explicitFileIdx: Int? = null,
    val useExactFileIndex: Boolean = false,
    val sources: List<String> = emptyList(),
    val filenameHint: String? = null,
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
    val resumePositionMs: Long = 0L,
    val isMagnetLaunch: Boolean = false,
    val sourceAddonId: Long = 0L,
    val sourceAddonManifestId: String = "",
    val sourceAddonName: String = "",
    val streamKey: String = "",
)

class TorrentLaunchSessionStore {
    private val sessions = ConcurrentHashMap<String, TorrentLaunchSpec>()

    fun createSession(builder: (sessionId: String) -> TorrentLaunchSpec): TorrentLaunchSpec {
        val id = UUID.randomUUID().toString()
        val spec = builder(id)
        sessions[id] = spec
        if (sessions.size > 32) {
            val oldest = sessions.keys.firstOrNull { it != id }
            if (oldest != null) sessions.remove(oldest)
        }
        return spec
    }

    fun getSession(sessionId: String): TorrentLaunchSpec? = sessions[sessionId]
}
