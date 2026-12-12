package com.example.addons.data

import java.net.URI

data class StremioResourceSpec(
    val name: String,
    val types: List<String>? = null,
    val idPrefixes: List<String>? = null,
)

data class StremioCatalogExtra(
    val name: String,
    val isRequired: Boolean = false,
    val options: List<String> = emptyList(),
    val optionsLimit: Int? = null,
)

data class StremioCatalogSpec(
    val type: String,
    val id: String,
    val name: String,
    val extra: List<StremioCatalogExtra> = emptyList(),
) {
    val supportsSearch: Boolean
        get() = extra.any { it.name.equals("search", ignoreCase = true) }

    val supportsSkip: Boolean
        get() = extra.any { it.name.equals("skip", ignoreCase = true) }

    val genreOptions: List<String>
        get() = extra.firstOrNull { it.name.equals("genre", ignoreCase = true) }?.options.orEmpty()

    val hasRequiredExtra: Boolean
        get() = extra.any { it.isRequired }
}

data class StremioManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String = "",
    val types: List<String> = emptyList(),
    val resources: List<StremioResourceSpec> = emptyList(),
    val catalogs: List<StremioCatalogSpec> = emptyList(),
    val idPrefixes: List<String> = emptyList(),
) {
    val supportedResourceNames: List<String>
        get() = resources.map { it.name.lowercase() }.distinct()
}

data class StremioMetaItem(
    val id: String,
    val type: String,
    val name: String,
    val posterUrl: String = "",
    val backgroundUrl: String = "",
    val year: String = "",
    val rating: String = "",
    val description: String = "",
    val genres: List<String> = emptyList(),
    val imdbId: String = "",
    val tmdbId: String = "",
    val sourceLabel: String = "",
)

data class StremioMetaVideo(
    val id: String,
    val title: String,
    val season: Int,
    val episode: Int,
    val overview: String = "",
    val thumbnailUrl: String = "",
    val released: String = "",
)

data class StremioMetaDetails(
    val id: String,
    val type: String,
    val name: String,
    val posterUrl: String = "",
    val backgroundUrl: String = "",
    val year: String = "",
    val rating: String = "",
    val description: String = "",
    val cast: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val videos: List<StremioMetaVideo> = emptyList(),
    val imdbId: String = "",
    val tmdbId: String = "",
    val sourceLabel: String = "",
)

data class StremioSubtitleTrack(
    val id: String = "",
    val url: String,
    val lang: String = "",
    val label: String = "",
)

data class TorrentStreamSpec(
    val infoHash: String,
    val fileIdx: Int? = null,
    val sources: List<String> = emptyList(),
    val displayName: String? = null,
)

object MagnetUriParser {
    private val HEX_HASH_REGEX = Regex("^[0-9a-fA-F]{40}$")
    private val BASE32_HASH_REGEX = Regex("^[A-Z2-7]{32}$", RegexOption.IGNORE_CASE)
    private val BEP53_SO_REGEX = Regex("(?:^|[?&])so=(\\d+)(?:&|$|#)", RegexOption.IGNORE_CASE)
    private val PATH_HEX_HASH_REGEX = Regex("\\b([0-9a-fA-F]{40})\\b")

    fun normalizeInfoHash(raw: String?): String? {
        val cleaned = raw?.trim()?.removePrefix("urn:btih:")?.removePrefix("URN:BTIH:")?.trim().orEmpty()
        if (cleaned.isEmpty()) return null
        if (HEX_HASH_REGEX.matches(cleaned)) {
            return cleaned.lowercase()
        }
        if (BASE32_HASH_REGEX.matches(cleaned)) {
            val bytes = decodeBase32(cleaned.uppercase()) ?: return null
            if (bytes.size != 20) return null
            return bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        }
        return null
    }

    fun isMagnetUri(url: String?): Boolean =
        url?.trim()?.startsWith("magnet:", ignoreCase = true) == true

    fun hasBep53SelectOnly(url: String?): Boolean {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return false
        val query = raw.substringAfter('?', "").substringBefore('#')
        if (query.isEmpty()) return false
        return BEP53_SO_REGEX.containsMatchIn("?$query")
    }

    fun extractBep53FileIdx(url: String?): Int? {
        val raw = url?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val query = raw.substringAfter('?', "").substringBefore('#')
        if (query.isEmpty()) return null
        return BEP53_SO_REGEX.find("?$query")?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    fun parseMagnet(uri: String): TorrentStreamSpec? {
        val trimmed = uri.trim()
        if (!isMagnetUri(trimmed)) return null
        val query = trimmed.substringAfter('?', "")
        if (query.isEmpty()) return null

        var infoHash: String? = null
        var fileIdx: Int? = null
        var displayName: String? = null
        val trackers = linkedSetOf<String>()

        for (pair in query.split('&')) {
            if (pair.isBlank()) continue
            val eq = pair.indexOf('=')
            val key = (if (eq >= 0) pair.substring(0, eq) else pair).trim().lowercase()
            val rawVal = if (eq >= 0) pair.substring(eq + 1) else ""
            val decoded = runCatching {
                java.net.URLDecoder.decode(rawVal, "UTF-8")
            }.getOrDefault(rawVal).trim()

            when (key) {
                "xt" -> {
                    val candidate = normalizeInfoHash(decoded)
                    if (candidate != null && infoHash == null) {
                        infoHash = candidate
                    }
                }
                "tr" -> {
                    if (decoded.isNotEmpty()) {
                        trackers.add("tracker:$decoded")
                    }
                }
                "dn" -> {
                    if (decoded.isNotEmpty() && displayName == null) {
                        displayName = decoded
                    }
                }
                "so" -> {
                    val idx = decoded.toIntOrNull()
                    if (idx != null && idx >= 0 && fileIdx == null) {
                        fileIdx = idx
                    }
                }
            }
        }

        val resolvedHash = infoHash ?: return null
        return TorrentStreamSpec(
            infoHash = resolvedHash,
            fileIdx = fileIdx,
            sources = trackers.toList(),
            displayName = displayName,
        )
    }

    fun parseStreamTorrentSpec(
        infoHash: String?,
        fileIdx: Int?,
        url: String?,
        sources: List<String>,
        filename: String?,
    ): TorrentStreamSpec? {
        val magnetSpec = if (isMagnetUri(url)) parseMagnet(url.orEmpty()) else null
        val bep53Idx = extractBep53FileIdx(url)
        val urlEmbeddedHash = if (bep53Idx != null && magnetSpec == null && !url.isNullOrBlank()) {
            PATH_HEX_HASH_REGEX.find(url)?.groupValues?.getOrNull(1)?.lowercase()
        } else {
            null
        }
        val normalizedHash = normalizeInfoHash(infoHash)
            ?: magnetSpec?.infoHash
            ?: urlEmbeddedHash
            ?: return null

        val mergedSources = buildList {
            addAll(sources.filter { it.isNotBlank() })
            if (magnetSpec != null) {
                for (src in magnetSpec.sources) {
                    if (src !in this) add(src)
                }
            }
        }

        return TorrentStreamSpec(
            infoHash = normalizedHash,
            fileIdx = fileIdx ?: magnetSpec?.fileIdx ?: bep53Idx,
            sources = mergedSources,
            displayName = filename?.takeIf { it.isNotBlank() } ?: magnetSpec?.displayName,
        )
    }

    private fun decodeBase32(input: String): ByteArray? {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
        val out = ByteArray((input.length * 5) / 8)
        var buffer = 0
        var bitsLeft = 0
        var count = 0
        for (ch in input) {
            val valIdx = alphabet.indexOf(ch)
            if (valIdx < 0) return null
            buffer = (buffer shl 5) or valIdx
            bitsLeft += 5
            if (bitsLeft >= 8) {
                if (count >= out.size) return null
                out[count++] = ((buffer shr (bitsLeft - 8)) and 0xFF).toByte()
                bitsLeft -= 8
            }
        }
        return if (count == out.size) out else null
    }
}

data class StremioStream(
    val addonId: Long = 0L,
    val addonName: String = "",
    val addonManifestId: String = "",
    val name: String = "",
    val title: String = "",
    val description: String = "",
    val url: String? = null,
    val externalUrl: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val sources: List<String> = emptyList(),
    val filename: String? = null,
    val requestHeaders: Map<String, String> = emptyMap(),
    val subtitles: List<StremioSubtitleTrack> = emptyList(),
    val qualityTags: List<String> = emptyList(),
    val parsedSizeBytes: Long? = null,
    val resolutionRank: Int = 0,
) {
    val hasHdrOrDv: Boolean
        get() = qualityTags.any {
            it.contains("HDR", ignoreCase = true) ||
                it.contains("DV", ignoreCase = true) ||
                it.contains("Dolby", ignoreCase = true)
        }

    val isTorrentStream: Boolean
        get() = !infoHash.isNullOrBlank() ||
            MagnetUriParser.isMagnetUri(url) ||
            MagnetUriParser.hasBep53SelectOnly(url)

    val torrentSpec: TorrentStreamSpec?
        get() = if (isTorrentStream) {
            MagnetUriParser.parseStreamTorrentSpec(
                infoHash = infoHash,
                fileIdx = fileIdx,
                url = url,
                sources = sources,
                filename = filename,
            )
        } else {
            null
        }

    val isDirectPlayable: Boolean
        get() = !url.isNullOrBlank() && !isTorrentStream

    val isExternalOnly: Boolean
        get() = !isDirectPlayable && !isTorrentStream && !externalUrl.isNullOrBlank()

    val isTorrentOnly: Boolean
        get() = isTorrentStream

    val streamSortPriority: Int
        get() = when {
            isDirectPlayable -> 0
            isTorrentStream -> 1
            else -> 2
        }

    val displayHeadline: String
        get() = listOf(name, title).firstOrNull { it.isNotBlank() } ?: addonName.ifBlank { "Stream" }

    val displayDetails: String
        get() {
            val parts = buildList {
                if (name.isNotBlank() && title.isNotBlank() && title != name) {
                    add(title)
                }
                if (description.isNotBlank() && description != title && description != name) {
                    add(description)
                }
            }
            return parts.joinToString("\n")
        }

    val assistantSummaryText: String
        get() {
            val raw = listOfNotNull(
                qualityTags.takeIf { it.isNotEmpty() }?.joinToString(" "),
                name.takeIf { it.isNotBlank() },
                title.takeIf { it.isNotBlank() && it != name },
            ).joinToString(" • ")
            return raw.ifBlank { "Stream" }.take(140)
        }
}

data class AddonStatusItem(
    val addonId: Long,
    val addonName: String,
    val domain: String,
    val success: Boolean,
    val resultCount: Int = 0,
    val errorMessage: String? = null,
)

data class RegisteredAddon(
    val id: Long,
    val domain: String,
    val manifestId: String,
    val name: String,
    val version: String,
    val description: String,
    val isEnabled: Boolean,
    val sortOrder: Int,
    val manifest: StremioManifest,
)

private val URL_REDACT_REGEX = Regex("(?:https?|stremio)://\\S+|magnet:\\?\\S+", RegexOption.IGNORE_CASE)
private val SENSITIVE_KEY_VALUE_REGEX = Regex(
    "\\b(api[_-]?key|token|access[_-]?token|auth|secret|password|pass|key|rd_key|realdebrid)=([^\\s&\"',;]+)",
    RegexOption.IGNORE_CASE,
)

object StremioUrlUtils {
    fun normalizeManifestUrl(rawInput: String): String {
        val trimmed = rawInput.trim()
        require(trimmed.isNotEmpty()) { "Please enter an addon URL." }

        val httpConverted = if (trimmed.startsWith("stremio://", ignoreCase = true)) {
            "https://" + trimmed.substring("stremio://".length)
        } else {
            trimmed
        }

        val parsed = runCatching { URI(httpConverted) }.getOrNull()
            ?: throw IllegalArgumentException("Invalid addon URL format.")

        val scheme = parsed.scheme?.lowercase().orEmpty()
        require(scheme == "http" || scheme == "https") {
            "Addon URL must start with https://, http://, or stremio://."
        }
        require(!parsed.host.isNullOrBlank()) {
            "Addon URL must include a valid domain."
        }

        val withoutTrailingSlash = httpConverted.trimEnd('/')
        return if (withoutTrailingSlash.endsWith("/manifest.json", ignoreCase = true) ||
            withoutTrailingSlash.substringBefore('?').endsWith(".json", ignoreCase = true)
        ) {
            withoutTrailingSlash
        } else {
            val queryIdx = withoutTrailingSlash.indexOf('?')
            if (queryIdx >= 0) {
                val basePart = withoutTrailingSlash.substring(0, queryIdx).trimEnd('/')
                val queryPart = withoutTrailingSlash.substring(queryIdx)
                "$basePart/manifest.json$queryPart"
            } else {
                "$withoutTrailingSlash/manifest.json"
            }
        }
    }

    fun baseUrlFromManifestUrl(manifestUrl: String): String {
        val trimmed = manifestUrl.trim().trimEnd('/')
        val queryIdx = trimmed.indexOf('?')
        val pathPart = if (queryIdx >= 0) trimmed.substring(0, queryIdx) else trimmed
        val cleanBase = when {
            pathPart.endsWith("/manifest.json", ignoreCase = true) ->
                pathPart.dropLast("/manifest.json".length)
            else -> pathPart.trimEnd('/')
        }
        return cleanBase
    }

    fun extractDomainOnly(url: String): String {
        return runCatching {
            val normalized = if (url.startsWith("stremio://", ignoreCase = true)) {
                "https://" + url.substring("stremio://".length)
            } else {
                url
            }
            URI(normalized).host?.lowercase()?.removePrefix("www.").orEmpty()
        }.getOrDefault("").ifBlank { "unknown" }
    }

    fun maskSensitiveText(text: String): String {
        if (text.isBlank()) return text
        return text
            .replace(URL_REDACT_REGEX, "[redacted]")
            .replace(SENSITIVE_KEY_VALUE_REGEX) { match ->
                "${match.groupValues[1]}=[redacted]"
            }
    }

    fun sanitizeErrorMessage(throwable: Throwable, domain: String): String {
        val raw = throwable.message?.let { maskSensitiveText(it) }?.trim().orEmpty()
        return when {
            raw.contains("timeout", ignoreCase = true) || raw.contains("timed out", ignoreCase = true) ->
                "$domain timed out (8s limit)."
            raw.contains("HTTP ", ignoreCase = true) -> raw
            raw.isNotBlank() && !raw.contains("://") -> "$domain: $raw"
            else -> "$domain could not be reached."
        }
    }
}
