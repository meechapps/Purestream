package com.example.addons.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

object StremioJsonParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val QUALITY_REGEXES = listOf(
        Regex("\\b(4K|2160p)\\b", RegexOption.IGNORE_CASE) to "4K",
        Regex("\\b1080p\\b", RegexOption.IGNORE_CASE) to "1080p",
        Regex("\\b720p\\b", RegexOption.IGNORE_CASE) to "720p",
        Regex("\\b480p\\b", RegexOption.IGNORE_CASE) to "480p",
        Regex("\\b(Dolby\\s*Vision|DoVi|\\bDV\\b)\\b", RegexOption.IGNORE_CASE) to "DV",
        Regex("\\bHDR10\\+?\\b", RegexOption.IGNORE_CASE) to "HDR10",
        Regex("\\bHDR\\b", RegexOption.IGNORE_CASE) to "HDR",
        Regex("\\b(HEVC|H\\.?265|x265)\\b", RegexOption.IGNORE_CASE) to "HEVC",
        Regex("\\bREMUX\\b", RegexOption.IGNORE_CASE) to "REMUX",
        Regex("\\bWEB-?DL\\b", RegexOption.IGNORE_CASE) to "WEB-DL",
    )

    fun parseManifest(rawJson: String): StremioManifest {
        val root = parseObject(rawJson)
            ?: throw IllegalArgumentException("Manifest is not a valid JSON object.")
        val id = root.str("id").ifBlank {
            throw IllegalArgumentException("Manifest is missing required field 'id'.")
        }
        val name = root.str("name").ifBlank {
            throw IllegalArgumentException("Manifest is missing required field 'name'.")
        }
        val version = root.str("version").ifBlank { "1.0.0" }
        val description = root.str("description")
        val types = root.strList("types")
        val idPrefixes = root.strList("idPrefixes")
        val resources = parseResources(root["resources"])
        val catalogs = parseCatalogs(root["catalogs"])

        return StremioManifest(
            id = id,
            name = name,
            version = version,
            description = description,
            types = types,
            resources = resources,
            catalogs = catalogs,
            idPrefixes = idPrefixes,
        )
    }

    fun parseCatalog(rawJson: String, fallbackType: String = "movie"): List<StremioMetaItem> {
        val root = parseObject(rawJson) ?: return emptyList()
        val metas = root["metas"] as? JsonArray ?: return emptyList()
        return metas.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val id = obj.str("id").ifBlank { return@mapNotNull null }
            val name = obj.str("name").ifBlank { return@mapNotNull null }
            val type = obj.str("type").ifBlank { fallbackType }
            val year = obj.str("releaseInfo").ifBlank { obj.str("year") }
            val (imdbId, tmdbId) = extractExternalIds(obj, id)
            StremioMetaItem(
                id = id,
                type = type,
                name = name,
                posterUrl = obj.str("poster"),
                backgroundUrl = obj.str("background"),
                year = year,
                rating = obj.str("imdbRating"),
                description = obj.str("description"),
                genres = obj.strList("genres").ifEmpty { obj.strList("genre") },
                imdbId = imdbId,
                tmdbId = tmdbId,
            )
        }
    }

    fun parseMetaDetails(rawJson: String, fallbackType: String, fallbackId: String): StremioMetaDetails? {
        val root = parseObject(rawJson) ?: return null
        val metaObj = root["meta"] as? JsonObject ?: return null
        val id = metaObj.str("id").ifBlank { fallbackId }
        val name = metaObj.str("name").ifBlank { return null }
        val type = metaObj.str("type").ifBlank { fallbackType }
        val year = metaObj.str("releaseInfo").ifBlank { metaObj.str("year") }
        val cast = metaObj.strList("cast").ifEmpty { metaObj.strList("actors") }
        val genres = metaObj.strList("genres").ifEmpty { metaObj.strList("genre") }
        val videos = parseVideos(metaObj["videos"])
        val (imdbId, tmdbId) = extractExternalIds(metaObj, id)

        return StremioMetaDetails(
            id = id,
            type = type,
            name = name,
            posterUrl = metaObj.str("poster"),
            backgroundUrl = metaObj.str("background"),
            year = year,
            rating = metaObj.str("imdbRating"),
            description = metaObj.str("description"),
            cast = cast,
            genres = genres,
            videos = videos,
            imdbId = imdbId,
            tmdbId = tmdbId,
        )
    }

    private fun extractExternalIds(obj: JsonObject, primaryId: String): Pair<String, String> {
        val idsObj = obj["ids"] as? JsonObject
        val rawImdb = obj.str("imdb_id")
            .ifBlank { idsObj?.str("imdb").orEmpty() }
            .ifBlank { if (primaryId.startsWith("tt", ignoreCase = true)) primaryId else "" }
        val rawTmdb = obj.str("tmdb_id")
            .ifBlank { obj.str("moviedb_id") }
            .ifBlank { obj.str("tmdb") }
            .ifBlank { idsObj?.str("tmdb").orEmpty() }
            .ifBlank { if (primaryId.startsWith("tmdb:", ignoreCase = true)) primaryId.substringAfter(':') else "" }
        return rawImdb.trim() to rawTmdb.trim()
    }

    fun parseStreams(
        rawJson: String,
        addonId: Long,
        addonName: String,
    ): List<StremioStream> {
        val root = parseObject(rawJson) ?: return emptyList()
        val streamsArray = root["streams"] as? JsonArray ?: return emptyList()
        return streamsArray.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val name = obj.str("name")
            val title = obj.str("title")
            val description = obj.str("description")
            val url = obj.str("url").ifBlank { null }
            val externalUrl = obj.str("externalUrl").ifBlank { null }
            val infoHash = obj.str("infoHash").ifBlank { null }
            val fileIdx = (obj["fileIdx"] as? JsonPrimitive)?.intOrNull
            val sources = obj.strList("sources")

            if (url == null && externalUrl == null && infoHash == null) {
                return@mapNotNull null
            }

            val behaviorHintsObj = obj["behaviorHints"] as? JsonObject
            val requestHeaders = parseRequestHeaders(behaviorHintsObj)
            val filename = behaviorHintsObj?.str("filename")?.ifBlank { null }
            val subtitles = parseSubtitleArray(obj["subtitles"] as? JsonArray)
            val combinedText = "$name $title $description"
            val qualityTags = extractQualityTags(combinedText)

            StremioStream(
                addonId = addonId,
                addonName = addonName,
                name = name,
                title = title,
                description = description,
                url = url,
                externalUrl = externalUrl,
                infoHash = infoHash,
                fileIdx = fileIdx,
                sources = sources,
                filename = filename,
                requestHeaders = requestHeaders,
                subtitles = subtitles,
                qualityTags = qualityTags,
            )
        }
    }

    fun parseSubtitles(rawJson: String): List<StremioSubtitleTrack> {
        val root = parseObject(rawJson) ?: return emptyList()
        return parseSubtitleArray(root["subtitles"] as? JsonArray)
    }

    fun extractQualityTags(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        val tags = mutableListOf<String>()
        for ((regex, label) in QUALITY_REGEXES) {
            if (regex.containsMatchIn(text) && label !in tags) {
                if (label == "HDR" && "HDR10" in tags) continue
                tags.add(label)
            }
        }
        return tags
    }

    private fun parseResources(element: JsonElement?): List<StremioResourceSpec> {
        val arr = element as? JsonArray ?: return emptyList()
        return arr.mapNotNull { item ->
            when (item) {
                is JsonPrimitive -> {
                    val name = item.content.trim()
                    if (name.isEmpty()) null else StremioResourceSpec(name = name)
                }
                is JsonObject -> {
                    val name = item.str("name")
                    if (name.isBlank()) {
                        null
                    } else {
                        val types = if ("types" in item) item.strList("types") else null
                        val idPrefixes = if ("idPrefixes" in item) item.strList("idPrefixes") else null
                        StremioResourceSpec(
                            name = name,
                            types = types,
                            idPrefixes = idPrefixes,
                        )
                    }
                }
                else -> null
            }
        }
    }

    private fun parseCatalogs(element: JsonElement?): List<StremioCatalogSpec> {
        val arr = element as? JsonArray ?: return emptyList()
        return arr.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val type = obj.str("type").ifBlank { return@mapNotNull null }
            val id = obj.str("id").ifBlank { return@mapNotNull null }
            val name = obj.str("name").ifBlank { id }
            val extras = parseCatalogExtras(obj)
            StremioCatalogSpec(
                type = type,
                id = id,
                name = name,
                extra = extras,
            )
        }
    }

    private fun parseCatalogExtras(catalogObj: JsonObject): List<StremioCatalogExtra> {
        val extraArray = catalogObj["extra"] as? JsonArray
        val extras = mutableListOf<StremioCatalogExtra>()
        if (extraArray != null) {
            for (item in extraArray) {
                val obj = item as? JsonObject ?: continue
                val name = obj.str("name").ifBlank { continue }
                val isRequired = (obj["isRequired"] as? JsonPrimitive)?.booleanOrNull ?: false
                val options = obj.strList("options")
                val optionsLimit = (obj["optionsLimit"] as? JsonPrimitive)?.intOrNull
                extras.add(
                    StremioCatalogExtra(
                        name = name,
                        isRequired = isRequired,
                        options = options,
                        optionsLimit = optionsLimit,
                    ),
                )
            }
        }

        // Legacy Stremio manifest support: extraSupported / extraRequired / genres
        val supportedLegacy = catalogObj.strList("extraSupported")
        val requiredLegacy = catalogObj.strList("extraRequired").toSet()
        val legacyGenres = catalogObj.strList("genres")
        for (legacyName in supportedLegacy) {
            if (extras.none { it.name.equals(legacyName, ignoreCase = true) }) {
                extras.add(
                    StremioCatalogExtra(
                        name = legacyName,
                        isRequired = legacyName in requiredLegacy,
                        options = if (legacyName.equals("genre", ignoreCase = true)) legacyGenres else emptyList(),
                    ),
                )
            }
        }
        return extras
    }

    private fun parseVideos(element: JsonElement?): List<StremioMetaVideo> {
        val arr = element as? JsonArray ?: return emptyList()
        return arr.mapNotNull { item ->
            val obj = item as? JsonObject ?: return@mapNotNull null
            val id = obj.str("id").ifBlank { return@mapNotNull null }
            val season = (obj["season"] as? JsonPrimitive)?.intOrNull ?: 1
            val episode = (obj["episode"] as? JsonPrimitive)?.intOrNull
                ?: (obj["number"] as? JsonPrimitive)?.intOrNull
                ?: 1
            val title = obj.str("title").ifBlank { obj.str("name") }.ifBlank { "Episode $episode" }
            StremioMetaVideo(
                id = id,
                title = title,
                season = season,
                episode = episode,
                overview = obj.str("overview").ifBlank { obj.str("description") },
                thumbnailUrl = obj.str("thumbnail"),
                released = obj.str("released"),
            )
        }.sortedWith(compareBy<StremioMetaVideo> { it.season }.thenBy { it.episode })
    }

    private fun parseRequestHeaders(behaviorHints: JsonObject?): Map<String, String> {
        if (behaviorHints == null) return emptyMap()
        val proxyHeaders = behaviorHints["proxyHeaders"] as? JsonObject ?: return emptyMap()
        val requestObj = proxyHeaders["request"] as? JsonObject ?: return emptyMap()
        return requestObj.entries.mapNotNull { (key, value) ->
            val prim = value as? JsonPrimitive ?: return@mapNotNull null
            val str = prim.content.trim()
            if (key.isBlank() || str.isBlank()) null else key.trim() to str
        }.toMap()
    }

    private fun parseSubtitleArray(arr: JsonArray?): List<StremioSubtitleTrack> {
        if (arr == null) return emptyList()
        return arr.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val url = obj.str("url").ifBlank { return@mapNotNull null }
            val lang = obj.str("lang")
            val label = obj.str("label").ifBlank { obj.str("title") }.ifBlank { lang.ifBlank { "Subtitles" } }
            StremioSubtitleTrack(
                id = obj.str("id"),
                url = url,
                lang = lang,
                label = label,
            )
        }
    }

    private fun parseObject(rawJson: String): JsonObject? {
        return runCatching {
            json.parseToJsonElement(rawJson) as? JsonObject
        }.getOrNull()
    }

    private fun JsonObject.str(key: String): String {
        val prim = this[key] as? JsonPrimitive ?: return ""
        return if (prim.content == "null") "" else prim.content.trim()
    }

    private fun JsonObject.strList(key: String): List<String> {
        val arr = this[key] as? JsonArray ?: return emptyList()
        return arr.mapNotNull { item ->
            val prim = item as? JsonPrimitive ?: return@mapNotNull null
            prim.content.trim().takeIf { it.isNotEmpty() && it != "null" }
        }
    }
}
