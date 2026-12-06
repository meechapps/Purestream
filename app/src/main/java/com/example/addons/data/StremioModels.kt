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

data class StremioStream(
    val addonId: Long = 0L,
    val addonName: String = "",
    val name: String = "",
    val title: String = "",
    val description: String = "",
    val url: String? = null,
    val externalUrl: String? = null,
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val requestHeaders: Map<String, String> = emptyMap(),
    val subtitles: List<StremioSubtitleTrack> = emptyList(),
    val qualityTags: List<String> = emptyList(),
) {
    val isDirectPlayable: Boolean
        get() = !url.isNullOrBlank()

    val isExternalOnly: Boolean
        get() = url.isNullOrBlank() && !externalUrl.isNullOrBlank()

    val isTorrentOnly: Boolean
        get() = url.isNullOrBlank() && externalUrl.isNullOrBlank() && !infoHash.isNullOrBlank()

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

private val URL_REDACT_REGEX = Regex("(?:https?|stremio)://\\S+", RegexOption.IGNORE_CASE)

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

    fun sanitizeErrorMessage(throwable: Throwable, domain: String): String {
        val raw = throwable.message?.replace(URL_REDACT_REGEX, "[addon]")?.trim().orEmpty()
        return when {
            raw.contains("timeout", ignoreCase = true) || raw.contains("timed out", ignoreCase = true) ->
                "$domain timed out (8s limit)."
            raw.contains("HTTP ", ignoreCase = true) -> raw
            raw.isNotBlank() && !raw.contains("://") -> "$domain: $raw"
            else -> "$domain could not be reached."
        }
    }
}
