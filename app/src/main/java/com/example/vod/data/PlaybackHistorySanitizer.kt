package com.example.vod.data

import com.example.addons.data.StremioStream
import com.example.addons.data.StremioUrlUtils
import com.example.core.database.ProviderVodIdUtils
import com.example.core.database.VodLibraryEntity
import java.security.MessageDigest

object PlaybackHistorySanitizer {
    private val URL_STRIP_REGEX = Regex(
        "(?:https?|udp|stremio|wss?)://\\S+|magnet:\\?\\S+",
        RegexOption.IGNORE_CASE,
    )
    private val MULTISPACE_REGEX = Regex("\\s{2,}")

    fun sanitizeText(raw: String?): String {
        val input = raw?.trim().orEmpty()
        if (input.isEmpty()) return ""
        val withoutUrls = input.replace(URL_STRIP_REGEX, "").trim()
        val masked = StremioUrlUtils.maskSensitiveText(withoutUrls)
        return masked.replace(MULTISPACE_REGEX, " ").trim()
    }

    fun sanitizeFilename(raw: String?): String {
        val input = raw?.trim().orEmpty()
        if (input.isEmpty()) return ""
        val cleaned = input
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('/')
            .substringAfterLast('\\')
            .trim()
        if (cleaned.isEmpty()) return ""
        if (cleaned.contains("://") || cleaned.startsWith("magnet:", ignoreCase = true)) {
            return ""
        }
        return sanitizeText(cleaned).take(160)
    }

    fun buildStreamKey(
        stream: StremioStream,
        metaId: String,
        episodeId: String,
    ): String {
        val torrentSpec = stream.torrentSpec
        if (torrentSpec != null) {
            return buildTorrentKey(
                infoHash = torrentSpec.infoHash,
                fileIdx = torrentSpec.fileIdx,
            )
        }
        if (stream.addonManifestId == VodLibraryEntity.PROVIDER_SOURCE_MANIFEST_ID ||
            ProviderVodIdUtils.isProviderMetaId(metaId)
        ) {
            return "provider:${metaId.trim()}:${episodeId.trim().ifBlank { metaId.trim() }}"
        }
        val rawUrl = stream.url?.trim().orEmpty()
        val stableSeed = buildString {
            append(stream.addonManifestId.trim())
            append('|')
            append(rawUrl)
            if (rawUrl.isEmpty()) {
                append('|')
                append(sanitizeFilename(stream.filename))
                append('|')
                append(sanitizeText(stream.displayHeadline))
            }
        }
        val digest = sha256Hex(stableSeed).take(24)
        return "stream:$digest"
    }

    fun buildTorrentKey(
        infoHash: String,
        fileIdx: Int?,
    ): String {
        val cleanHash = infoHash.trim().lowercase()
        return if (cleanHash.isEmpty()) {
            ""
        } else {
            "torrent:$cleanHash:${fileIdx ?: -1}"
        }
    }

    private fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
    }
}
