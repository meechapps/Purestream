package com.example.streaming

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.net.URI

private val Context.streamingServerDataStore by preferencesDataStore(name = "streaming_server_settings")

const val DEFAULT_STREAMING_SERVER_PORT = 11470
const val DEFAULT_BUILTIN_CACHE_SIZE_MB = 64

enum class StreamingServerBackendMode(val storageKey: String, val defaultPort: Int) {
    BUILTIN_TORRSERVER("builtin_torrserver", DEFAULT_BUILTIN_TORRSERVER_PORT),
    EXTERNAL_TORRSERVER("external_torrserver", DEFAULT_BUILTIN_TORRSERVER_PORT),
    EXTERNAL_STREMIO("external_stremio", DEFAULT_STREAMING_SERVER_PORT);

    companion object {
        fun fromKey(raw: String?): StreamingServerBackendMode =
            entries.firstOrNull { it.storageKey == raw } ?: BUILTIN_TORRSERVER
    }
}

data class StreamingServerSettings(
    val isEnabled: Boolean = true,
    val backendMode: StreamingServerBackendMode = StreamingServerBackendMode.BUILTIN_TORRSERVER,
    val serverUrl: String = "",
    val builtinCacheSizeMb: Int = DEFAULT_BUILTIN_CACHE_SIZE_MB,
) {
    val normalizedServerUrl: String
        get() = when (backendMode) {
            StreamingServerBackendMode.BUILTIN_TORRSERVER -> LOCAL_BUILTIN_TORRSERVER_URL
            else -> StreamingServerUrlUtils.normalizeOrEmpty(serverUrl, backendMode.defaultPort)
        }

    val hostOnly: String
        get() = when (backendMode) {
            StreamingServerBackendMode.BUILTIN_TORRSERVER -> "Built-in TorrServer"
            else -> StreamingServerUrlUtils.extractHostOnly(normalizedServerUrl.ifBlank { serverUrl })
        }
}

object StreamingServerUrlUtils {
    private val SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
    private val ANY_URL_REGEX = Regex("(?:https?|stremio|udp|wss?)://[^/\\s]+(?:/[^\\s]*)?|magnet:\\?\\S+", RegexOption.IGNORE_CASE)

    fun normalizeServerUrl(
        rawInput: String,
        defaultPort: Int = DEFAULT_STREAMING_SERVER_PORT,
    ): String {
        val trimmed = rawInput.trim()
        require(trimmed.isNotEmpty()) { "Please enter a streaming server address." }

        val withScheme = if (SCHEME_REGEX.containsMatchIn(trimmed)) {
            trimmed
        } else {
            "http://$trimmed"
        }

        val parsed = runCatching { URI(withScheme) }.getOrNull()
            ?: throw IllegalArgumentException("Invalid streaming server address.")

        val scheme = parsed.scheme?.lowercase().orEmpty()
        require(scheme == "http" || scheme == "https") {
            "Streaming server address must use http:// or https://."
        }

        val host = parsed.host?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Streaming server address must include a host or IP.")

        val port = when {
            parsed.port in 1..65535 -> parsed.port
            scheme == "http" -> defaultPort
            else -> -1
        }

        val cleanPath = parsed.rawPath?.trimEnd('/').orEmpty()
        val hostFormatted = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        return buildString {
            append(scheme)
            append("://")
            append(hostFormatted)
            if (port > 0) {
                append(':')
                append(port)
            }
            if (cleanPath.isNotEmpty()) {
                append(cleanPath)
            }
        }
    }

    fun normalizeOrEmpty(
        rawInput: String,
        defaultPort: Int = DEFAULT_STREAMING_SERVER_PORT,
    ): String {
        if (rawInput.isBlank()) return ""
        return runCatching { normalizeServerUrl(rawInput, defaultPort) }.getOrDefault("")
    }

    fun extractHostOnly(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching {
            val withScheme = if (SCHEME_REGEX.containsMatchIn(trimmed)) trimmed else "http://$trimmed"
            URI(withScheme).host?.trim('[', ']')?.takeIf { it.isNotBlank() }.orEmpty()
        }.getOrDefault("")
    }

    fun redactUrls(text: String, serverBaseUrl: String = ""): String {
        var result = text
        val cleanBase = serverBaseUrl.trim().trimEnd('/')
        if (cleanBase.isNotEmpty()) {
            val host = extractHostOnly(cleanBase).ifBlank { "server" }
            result = result.replace(cleanBase, host, ignoreCase = true)
        }
        return result.replace(ANY_URL_REGEX) { match ->
            val token = match.value
            val host = extractHostOnly(token)
            if (host.isNotBlank()) host else "[redacted]"
        }
    }
}

class StreamingServerSettingsRepository(
    private val context: Context,
) {
    private val keyEnabled = booleanPreferencesKey("streaming_server_enabled")
    private val keyBackendMode = stringPreferencesKey("streaming_server_backend_mode")
    private val keyServerUrl = stringPreferencesKey("streaming_server_url")
    private val keyCacheSizeMb = intPreferencesKey("streaming_server_builtin_cache_mb")

    val settings: Flow<StreamingServerSettings> = context.streamingServerDataStore.data.map { prefs ->
        val savedUrl = prefs[keyServerUrl].orEmpty()
        val savedModeRaw = prefs[keyBackendMode]
        // Backward-compatibility: if an external server URL was previously saved without backendMode, keep EXTERNAL_STREMIO
        val resolvedMode = when {
            savedModeRaw != null -> StreamingServerBackendMode.fromKey(savedModeRaw)
            savedUrl.isNotBlank() -> StreamingServerBackendMode.EXTERNAL_STREMIO
            else -> StreamingServerBackendMode.BUILTIN_TORRSERVER
        }
        val resolvedEnabled = prefs[keyEnabled] ?: (resolvedMode == StreamingServerBackendMode.BUILTIN_TORRSERVER)
        val cacheMb = (prefs[keyCacheSizeMb] ?: DEFAULT_BUILTIN_CACHE_SIZE_MB).coerceIn(32, 512)
        StreamingServerSettings(
            isEnabled = resolvedEnabled,
            backendMode = resolvedMode,
            serverUrl = savedUrl,
            builtinCacheSizeMb = cacheMb,
        )
    }

    suspend fun getSettings(): StreamingServerSettings = settings.first()

    suspend fun setEnabled(enabled: Boolean) {
        context.streamingServerDataStore.edit { prefs ->
            prefs[keyEnabled] = enabled
        }
    }

    suspend fun setBackendMode(mode: StreamingServerBackendMode) {
        context.streamingServerDataStore.edit { prefs ->
            prefs[keyBackendMode] = mode.storageKey
        }
    }

    suspend fun setBuiltinCacheSizeMb(cacheSizeMb: Int) {
        context.streamingServerDataStore.edit { prefs ->
            prefs[keyCacheSizeMb] = cacheSizeMb.coerceIn(32, 512)
        }
    }

    suspend fun setServerUrl(
        rawUrl: String,
        defaultPort: Int = DEFAULT_STREAMING_SERVER_PORT,
    ) {
        val cleaned = rawUrl.trim()
        val stored = if (cleaned.isEmpty()) {
            ""
        } else {
            runCatching { StreamingServerUrlUtils.normalizeServerUrl(cleaned, defaultPort) }.getOrDefault(cleaned)
        }
        context.streamingServerDataStore.edit { prefs ->
            prefs[keyServerUrl] = stored
        }
    }
}
