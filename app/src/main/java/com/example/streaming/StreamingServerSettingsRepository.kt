package com.example.streaming

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.net.URI

private val Context.streamingServerDataStore by preferencesDataStore(name = "streaming_server_settings")

const val DEFAULT_STREAMING_SERVER_PORT = 11470

data class StreamingServerSettings(
    val isEnabled: Boolean = false,
    val serverUrl: String = "",
) {
    val normalizedServerUrl: String
        get() = StreamingServerUrlUtils.normalizeOrEmpty(serverUrl)

    val hostOnly: String
        get() = StreamingServerUrlUtils.extractHostOnly(normalizedServerUrl.ifBlank { serverUrl })
}

object StreamingServerUrlUtils {
    private val SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
    private val ANY_URL_REGEX = Regex("(?:https?|stremio|udp|wss?)://[^/\\s]+(?:/[^\\s]*)?|magnet:\\?\\S+", RegexOption.IGNORE_CASE)

    fun normalizeServerUrl(rawInput: String): String {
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
            scheme == "http" -> DEFAULT_STREAMING_SERVER_PORT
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

    fun normalizeOrEmpty(rawInput: String): String {
        if (rawInput.isBlank()) return ""
        return runCatching { normalizeServerUrl(rawInput) }.getOrDefault("")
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
    private val keyServerUrl = stringPreferencesKey("streaming_server_url")

    val settings: Flow<StreamingServerSettings> = context.streamingServerDataStore.data.map { prefs ->
        StreamingServerSettings(
            isEnabled = prefs[keyEnabled] ?: false,
            serverUrl = prefs[keyServerUrl].orEmpty(),
        )
    }

    suspend fun getSettings(): StreamingServerSettings = settings.first()

    suspend fun setEnabled(enabled: Boolean) {
        context.streamingServerDataStore.edit { prefs ->
            prefs[keyEnabled] = enabled
        }
    }

    suspend fun setServerUrl(rawUrl: String) {
        val cleaned = rawUrl.trim()
        val stored = if (cleaned.isEmpty()) {
            ""
        } else {
            runCatching { StreamingServerUrlUtils.normalizeServerUrl(cleaned) }.getOrDefault(cleaned)
        }
        context.streamingServerDataStore.edit { prefs ->
            prefs[keyServerUrl] = stored
        }
    }
}
