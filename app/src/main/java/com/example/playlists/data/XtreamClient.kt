package com.example.playlists.data

import com.example.core.database.ChannelEntity
import com.example.core.database.ProviderVodCategoryEntity
import com.example.core.database.ProviderVodItemEntity
import com.example.core.database.ProviderVodMediaType
import com.example.vod.data.VodTitleNormalizer
import com.squareup.moshi.JsonReader
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

data class XtreamVodImportResult(
    val categoryCount: Int,
    val itemCount: Int,
)

data class XtreamVodInfo(
    val streamId: String,
    val title: String = "",
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val plot: String = "",
    val cast: List<String> = emptyList(),
    val director: String = "",
    val genres: List<String> = emptyList(),
    val releaseDate: String = "",
    val year: String = "",
    val rating: String = "",
    val duration: String = "",
    val imdbId: String = "",
    val tmdbId: String = "",
    val containerExtension: String = "",
    val qualityLabel: String = "",
)

data class XtreamSeriesEpisode(
    val episodeId: String,
    val season: Int,
    val episodeNum: Int,
    val title: String,
    val containerExtension: String = "",
    val overview: String = "",
    val thumbnailUrl: String = "",
    val released: String = "",
    val qualityLabel: String = "",
)

data class XtreamSeriesInfo(
    val seriesId: String,
    val title: String = "",
    val posterUrl: String = "",
    val backdropUrl: String = "",
    val plot: String = "",
    val cast: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
    val releaseDate: String = "",
    val year: String = "",
    val rating: String = "",
    val imdbId: String = "",
    val tmdbId: String = "",
    val episodes: List<XtreamSeriesEpisode> = emptyList(),
)

/**
 * Streaming Xtream Codes API client calling player_api.php for live, VOD, and series endpoints.
 */
class XtreamClient(
    private val okHttpClient: OkHttpClient,
) {

    suspend fun fetchLiveStreams(
        serverUrl: String,
        username: String,
        password: String,
        playlistId: Long,
        batchSize: Int = 1000,
        onBatch: suspend (List<ChannelEntity>) -> Unit,
    ): Int {
        val cleanServer = normalizeServerUrl(serverUrl)
        val categories = fetchCategories(
            cleanServer = cleanServer,
            username = username,
            password = password,
            action = "get_live_categories",
            allowEmptyOrNotFound = false,
        )
        return streamLiveChannels(
            cleanServer = cleanServer,
            username = username,
            password = password,
            playlistId = playlistId,
            categories = categories,
            batchSize = batchSize,
            onBatch = onBatch,
        )
    }

    suspend fun fetchVodStreams(
        serverUrl: String,
        username: String,
        password: String,
        playlistId: Long,
        batchSize: Int = 500,
        onCategories: suspend (List<ProviderVodCategoryEntity>) -> Unit,
        onBatch: suspend (List<ProviderVodItemEntity>) -> Unit,
    ): XtreamVodImportResult {
        val cleanServer = normalizeServerUrl(serverUrl)
        val categories = fetchCategories(
            cleanServer = cleanServer,
            username = username,
            password = password,
            action = "get_vod_categories",
            allowEmptyOrNotFound = true,
        )
        if (categories.isNotEmpty()) {
            onCategories(
                categories.entries.mapIndexed { idx, (catId, catName) ->
                    ProviderVodCategoryEntity(
                        playlistId = playlistId,
                        mediaType = ProviderVodMediaType.MOVIE,
                        categoryId = catId,
                        categoryName = catName,
                        sortOrder = idx,
                    )
                },
            )
        }
        val count = streamVodItems(
            cleanServer = cleanServer,
            username = username,
            password = password,
            playlistId = playlistId,
            categories = categories,
            batchSize = batchSize,
            onBatch = onBatch,
        )
        return XtreamVodImportResult(categoryCount = categories.size, itemCount = count)
    }

    suspend fun fetchSeriesCatalog(
        serverUrl: String,
        username: String,
        password: String,
        playlistId: Long,
        batchSize: Int = 500,
        onCategories: suspend (List<ProviderVodCategoryEntity>) -> Unit,
        onBatch: suspend (List<ProviderVodItemEntity>) -> Unit,
    ): XtreamVodImportResult {
        val cleanServer = normalizeServerUrl(serverUrl)
        val categories = fetchCategories(
            cleanServer = cleanServer,
            username = username,
            password = password,
            action = "get_series_categories",
            allowEmptyOrNotFound = true,
        )
        if (categories.isNotEmpty()) {
            onCategories(
                categories.entries.mapIndexed { idx, (catId, catName) ->
                    ProviderVodCategoryEntity(
                        playlistId = playlistId,
                        mediaType = ProviderVodMediaType.SERIES,
                        categoryId = catId,
                        categoryName = catName,
                        sortOrder = idx,
                    )
                },
            )
        }
        val count = streamSeriesItems(
            cleanServer = cleanServer,
            username = username,
            password = password,
            playlistId = playlistId,
            categories = categories,
            batchSize = batchSize,
            onBatch = onBatch,
        )
        return XtreamVodImportResult(categoryCount = categories.size, itemCount = count)
    }

    fun fetchVodInfo(
        serverUrl: String,
        username: String,
        password: String,
        vodId: String,
    ): XtreamVodInfo? {
        val cleanServer = normalizeServerUrl(serverUrl)
        val url = buildApiUrl(
            cleanServer = cleanServer,
            username = username,
            password = password,
            action = "get_vod_info",
            extraParams = mapOf("vod_id" to vodId),
        )
        val request = Request.Builder().url(url).get().build()
        okHttpClient.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            validateHttpResponse(response.code)
            val body = response.body ?: return null

            var title = ""
            var posterUrl = ""
            var backdropUrl = ""
            var plot = ""
            var castRaw = ""
            var director = ""
            var genreRaw = ""
            var releaseDate = ""
            var rating = ""
            var duration = ""
            var imdbId = ""
            var tmdbId = ""
            var streamId = vodId
            var containerExtension = ""
            var qualityLabel = ""

            JsonReader.of(body.source()).use { reader ->
                reader.isLenient = true
                if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                    return null
                }
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "info" -> {
                            if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "name" -> title = readScalarAsString(reader).ifBlank { title }
                                        "o_name" -> if (title.isBlank()) title = readScalarAsString(reader) else reader.skipValue()
                                        "movie_image", "cover_big" -> posterUrl = readScalarAsString(reader).ifBlank { posterUrl }
                                        "backdrop_path" -> backdropUrl = readBackdropPath(reader).ifBlank { backdropUrl }
                                        "plot", "description" -> plot = readScalarAsString(reader).ifBlank { plot }
                                        "cast", "actors" -> castRaw = readScalarAsString(reader).ifBlank { castRaw }
                                        "director" -> director = readScalarAsString(reader).ifBlank { director }
                                        "genre" -> genreRaw = readScalarAsString(reader).ifBlank { genreRaw }
                                        "releasedate", "release_date" -> releaseDate = readScalarAsString(reader).ifBlank { releaseDate }
                                        "rating" -> rating = readScalarAsString(reader).ifBlank { rating }
                                        "duration" -> duration = readScalarAsString(reader).ifBlank { duration }
                                        "imdb_id" -> imdbId = VodTitleNormalizer.normalizeImdbId(readScalarAsString(reader)).ifBlank { imdbId }
                                        "tmdb_id" -> tmdbId = VodTitleNormalizer.normalizeTmdbId(readScalarAsString(reader)).ifBlank { tmdbId }
                                        "video" -> qualityLabel = readVideoQuality(reader).ifBlank { qualityLabel }
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()
                            } else {
                                reader.skipValue()
                            }
                        }
                        "movie_data" -> {
                            if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "stream_id" -> streamId = readScalarAsString(reader).ifBlank { streamId }
                                        "name" -> if (title.isBlank()) title = readScalarAsString(reader) else reader.skipValue()
                                        "container_extension" -> containerExtension = readScalarAsString(reader).ifBlank { containerExtension }
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()
                            } else {
                                reader.skipValue()
                            }
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }

            if (title.isBlank() && posterUrl.isBlank() && plot.isBlank() && containerExtension.isBlank()) {
                return null
            }

            return XtreamVodInfo(
                streamId = streamId,
                title = title.trim(),
                posterUrl = posterUrl.trim(),
                backdropUrl = backdropUrl.trim(),
                plot = plot.trim(),
                cast = splitCommaList(castRaw),
                director = director.trim(),
                genres = splitCommaList(genreRaw),
                releaseDate = releaseDate.trim(),
                year = VodTitleNormalizer.extractYear(releaseDate, title),
                rating = normalizeRating(rating),
                duration = duration.trim(),
                imdbId = imdbId,
                tmdbId = tmdbId,
                containerExtension = containerExtension.trim().lowercase(),
                qualityLabel = qualityLabel,
            )
        }
    }

    fun fetchSeriesInfo(
        serverUrl: String,
        username: String,
        password: String,
        seriesId: String,
    ): XtreamSeriesInfo? {
        val cleanServer = normalizeServerUrl(serverUrl)
        val url = buildApiUrl(
            cleanServer = cleanServer,
            username = username,
            password = password,
            action = "get_series_info",
            extraParams = mapOf("series_id" to seriesId),
        )
        val request = Request.Builder().url(url).get().build()
        okHttpClient.newCall(request).execute().use { response ->
            if (response.code == 404) return null
            validateHttpResponse(response.code)
            val body = response.body ?: return null

            var title = ""
            var posterUrl = ""
            var backdropUrl = ""
            var plot = ""
            var castRaw = ""
            var genreRaw = ""
            var releaseDate = ""
            var rating = ""
            var imdbId = ""
            var tmdbId = ""
            val episodes = mutableListOf<XtreamSeriesEpisode>()

            JsonReader.of(body.source()).use { reader ->
                reader.isLenient = true
                if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                    return null
                }
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "info" -> {
                            if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "name" -> title = readScalarAsString(reader).ifBlank { title }
                                        "cover" -> posterUrl = readScalarAsString(reader).ifBlank { posterUrl }
                                        "backdrop_path" -> backdropUrl = readBackdropPath(reader).ifBlank { backdropUrl }
                                        "plot", "description" -> plot = readScalarAsString(reader).ifBlank { plot }
                                        "cast", "actors" -> castRaw = readScalarAsString(reader).ifBlank { castRaw }
                                        "genre" -> genreRaw = readScalarAsString(reader).ifBlank { genreRaw }
                                        "releaseDate", "releasedate" -> releaseDate = readScalarAsString(reader).ifBlank { releaseDate }
                                        "rating", "rating_5based" -> rating = readScalarAsString(reader).ifBlank { rating }
                                        "imdb_id" -> imdbId = VodTitleNormalizer.normalizeImdbId(readScalarAsString(reader)).ifBlank { imdbId }
                                        "tmdb", "tmdb_id" -> tmdbId = VodTitleNormalizer.normalizeTmdbId(readScalarAsString(reader)).ifBlank { tmdbId }
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()
                            } else {
                                reader.skipValue()
                            }
                        }
                        "episodes" -> {
                            when (reader.peek()) {
                                JsonReader.Token.BEGIN_OBJECT -> {
                                    reader.beginObject()
                                    while (reader.hasNext()) {
                                        val seasonKey = reader.nextName()
                                        val seasonFallback = seasonKey.toIntOrNull() ?: 1
                                        if (reader.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                            readEpisodeArray(reader, seasonFallback, episodes)
                                        } else {
                                            reader.skipValue()
                                        }
                                    }
                                    reader.endObject()
                                }
                                JsonReader.Token.BEGIN_ARRAY -> {
                                    readEpisodeArray(reader, 1, episodes)
                                }
                                else -> reader.skipValue()
                            }
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }

            if (title.isBlank() && episodes.isEmpty() && plot.isBlank()) {
                return null
            }

            return XtreamSeriesInfo(
                seriesId = seriesId,
                title = title.trim(),
                posterUrl = posterUrl.trim(),
                backdropUrl = backdropUrl.trim(),
                plot = plot.trim(),
                cast = splitCommaList(castRaw),
                genres = splitCommaList(genreRaw),
                releaseDate = releaseDate.trim(),
                year = VodTitleNormalizer.extractYear(releaseDate, title),
                rating = normalizeRating(rating),
                imdbId = imdbId,
                tmdbId = tmdbId,
                episodes = episodes.sortedWith(compareBy<XtreamSeriesEpisode> { it.season }.thenBy { it.episodeNum }),
            )
        }
    }

    private fun readEpisodeArray(
        reader: JsonReader,
        seasonFallback: Int,
        out: MutableList<XtreamSeriesEpisode>,
    ) {
        reader.beginArray()
        while (reader.hasNext()) {
            if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                reader.skipValue()
                continue
            }
            var epId = ""
            var seasonNum = seasonFallback
            var epNum = 0
            var title = ""
            var containerExt = ""
            var overview = ""
            var thumbnail = ""
            var released = ""
            var qualityLabel = ""

            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "id" -> epId = readScalarAsString(reader)
                    "episode_num" -> epNum = readScalarAsString(reader).toIntOrNull() ?: epNum
                    "season" -> seasonNum = readScalarAsString(reader).toIntOrNull() ?: seasonNum
                    "title" -> title = readScalarAsString(reader)
                    "container_extension" -> containerExt = readScalarAsString(reader)
                    "info" -> {
                        if (reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "plot", "overview" -> overview = readScalarAsString(reader).ifBlank { overview }
                                    "movie_image" -> thumbnail = readScalarAsString(reader).ifBlank { thumbnail }
                                    "releasedate", "air_date" -> released = readScalarAsString(reader).ifBlank { released }
                                    "video" -> qualityLabel = readVideoQuality(reader).ifBlank { qualityLabel }
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                        } else {
                            reader.skipValue()
                        }
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()

            if (epId.isNotBlank()) {
                val safeEpNum = if (epNum > 0) epNum else out.count { it.season == seasonNum } + 1
                val cleanTitle = title.trim().ifBlank { "Episode $safeEpNum" }
                out.add(
                    XtreamSeriesEpisode(
                        episodeId = epId.trim(),
                        season = seasonNum,
                        episodeNum = safeEpNum,
                        title = cleanTitle,
                        containerExtension = containerExt.trim().lowercase(),
                        overview = overview.trim(),
                        thumbnailUrl = thumbnail.trim(),
                        released = released.trim(),
                        qualityLabel = qualityLabel,
                    ),
                )
            }
        }
        reader.endArray()
    }

    private fun normalizeServerUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            throw PlaylistImportException("Server URL must start with http:// or https://")
        }
        if (trimmed.toHttpUrlOrNull() == null) {
            throw PlaylistImportException("Invalid server URL format.")
        }
        return trimmed
    }

    private fun buildApiUrl(
        cleanServer: String,
        username: String,
        password: String,
        action: String,
        extraParams: Map<String, String> = emptyMap(),
    ): okhttp3.HttpUrl {
        val base = "$cleanServer/player_api.php".toHttpUrlOrNull()
            ?: throw PlaylistImportException("Invalid Xtream server URL.")
        val builder = base.newBuilder()
            .addQueryParameter("username", username)
            .addQueryParameter("password", password)
            .addQueryParameter("action", action)
        for ((k, v) in extraParams) {
            builder.addQueryParameter(k, v)
        }
        return builder.build()
    }

    private fun fetchCategories(
        cleanServer: String,
        username: String,
        password: String,
        action: String,
        allowEmptyOrNotFound: Boolean,
    ): Map<String, String> {
        val url = buildApiUrl(cleanServer, username, password, action)
        val request = Request.Builder().url(url).get().build()

        okHttpClient.newCall(request).execute().use { response ->
            if (allowEmptyOrNotFound && response.code == 404) {
                return emptyMap()
            }
            validateHttpResponse(response.code)
            val body = response.body
                ?: if (allowEmptyOrNotFound) return emptyMap() else throw PlaylistImportException(
                    "Empty response while loading Xtream categories.",
                )

            val categories = LinkedHashMap<String, String>()
            JsonReader.of(body.source()).use { reader ->
                reader.isLenient = true
                when (reader.peek()) {
                    JsonReader.Token.BEGIN_OBJECT -> {
                        inspectAuthObjectAndThrow(reader, allowEmptyNonAuth = allowEmptyOrNotFound)
                        return emptyMap()
                    }
                    JsonReader.Token.BEGIN_ARRAY -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                                reader.skipValue()
                                continue
                            }
                            var categoryId = ""
                            var categoryName = ""
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "category_id" -> categoryId = readScalarAsString(reader)
                                    "category_name" -> categoryName = readScalarAsString(reader)
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                            if (categoryId.isNotBlank() && categoryName.isNotBlank()) {
                                categories[categoryId] = categoryName.trim()
                            }
                        }
                        reader.endArray()
                    }
                    JsonReader.Token.NULL, JsonReader.Token.END_DOCUMENT -> {
                        if (!allowEmptyOrNotFound) {
                            throw PlaylistImportException("Unexpected category response from Xtream server.")
                        }
                    }
                    else -> {
                        if (!allowEmptyOrNotFound) {
                            throw PlaylistImportException("Unexpected category response from Xtream server.")
                        }
                    }
                }
            }
            return categories
        }
    }

    private suspend fun streamLiveChannels(
        cleanServer: String,
        username: String,
        password: String,
        playlistId: Long,
        categories: Map<String, String>,
        batchSize: Int,
        onBatch: suspend (List<ChannelEntity>) -> Unit,
    ): Int {
        val url = buildApiUrl(cleanServer, username, password, "get_live_streams")
        val request = Request.Builder().url(url).get().build()

        okHttpClient.newCall(request).execute().use { response ->
            validateHttpResponse(response.code)
            val body = response.body
                ?: throw PlaylistImportException("Empty response while loading Xtream live streams.")

            val batch = ArrayList<ChannelEntity>(batchSize)
            var totalCount = 0

            JsonReader.of(body.source()).use { reader ->
                reader.isLenient = true
                when (reader.peek()) {
                    JsonReader.Token.BEGIN_OBJECT -> {
                        inspectAuthObjectAndThrow(reader, allowEmptyNonAuth = false)
                    }
                    JsonReader.Token.BEGIN_ARRAY -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            var streamId = ""
                            var name = ""
                            var logo = ""
                            var epgChannelId = ""
                            var categoryId = ""

                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "stream_id" -> streamId = readScalarAsString(reader)
                                    "name" -> name = readScalarAsString(reader)
                                    "stream_icon" -> logo = readScalarAsString(reader)
                                    "epg_channel_id" -> epgChannelId = readScalarAsString(reader)
                                    "category_id" -> categoryId = readScalarAsString(reader)
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()

                            if (streamId.isNotBlank()) {
                                val streamUrl =
                                    "$cleanServer/live/$username/$password/$streamId.m3u8"
                                val groupName = categories[categoryId]?.ifBlank { null }
                                    ?: "Uncategorized"
                                val channelName = name.trim().ifBlank { "Channel $streamId" }

                                batch.add(
                                    ChannelEntity(
                                        playlistId = playlistId,
                                        tvgId = epgChannelId.trim(),
                                        tvgName = channelName,
                                        name = channelName,
                                        logoUrl = logo.trim(),
                                        groupTitle = groupName,
                                        streamUrl = streamUrl,
                                        sortOrder = totalCount,
                                    ),
                                )
                                totalCount++

                                if (batch.size >= batchSize) {
                                    onBatch(batch.toList())
                                    batch.clear()
                                }
                            }
                        }
                        reader.endArray()
                    }
                    else -> {
                        throw PlaylistImportException(
                            "Unexpected stream list response from Xtream server.",
                        )
                    }
                }
            }

            if (batch.isNotEmpty()) {
                onBatch(batch.toList())
                batch.clear()
            }

            if (totalCount == 0) {
                throw PlaylistImportException(
                    "No live channels found for this Xtream account.",
                )
            }

            return totalCount
        }
    }

    private suspend fun streamVodItems(
        cleanServer: String,
        username: String,
        password: String,
        playlistId: Long,
        categories: Map<String, String>,
        batchSize: Int,
        onBatch: suspend (List<ProviderVodItemEntity>) -> Unit,
    ): Int {
        val url = buildApiUrl(cleanServer, username, password, "get_vod_streams")
        val request = Request.Builder().url(url).get().build()

        okHttpClient.newCall(request).execute().use { response ->
            if (response.code == 404) return 0
            validateHttpResponse(response.code)
            val body = response.body ?: return 0

            val batch = ArrayList<ProviderVodItemEntity>(batchSize)
            var totalCount = 0

            JsonReader.of(body.source()).use { reader ->
                reader.isLenient = true
                when (reader.peek()) {
                    JsonReader.Token.BEGIN_OBJECT -> {
                        inspectAuthObjectAndThrow(reader, allowEmptyNonAuth = true)
                        return 0
                    }
                    JsonReader.Token.BEGIN_ARRAY -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                                reader.skipValue()
                                continue
                            }
                            var streamId = ""
                            var name = ""
                            var streamIcon = ""
                            var categoryId = ""
                            var containerExtension = ""
                            var rating = ""
                            var rating5 = ""
                            var tmdbId = ""
                            var imdbId = ""
                            var year = ""
                            var addedAt = 0L

                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "stream_id" -> streamId = readScalarAsString(reader)
                                    "name" -> name = readScalarAsString(reader)
                                    "stream_icon" -> streamIcon = readScalarAsString(reader)
                                    "category_id" -> categoryId = readScalarAsString(reader)
                                    "container_extension" -> containerExtension = readScalarAsString(reader)
                                    "rating" -> rating = readScalarAsString(reader)
                                    "rating_5based" -> rating5 = readScalarAsString(reader)
                                    "tmdb", "tmdb_id" -> tmdbId = VodTitleNormalizer.normalizeTmdbId(readScalarAsString(reader))
                                    "imdb_id" -> imdbId = VodTitleNormalizer.normalizeImdbId(readScalarAsString(reader))
                                    "year", "releasedate", "release_date" -> year = readScalarAsString(reader).ifBlank { year }
                                    "added" -> addedAt = readScalarAsString(reader).toLongOrNull() ?: addedAt
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()

                            if (streamId.isNotBlank()) {
                                val cleanTitle = name.trim().ifBlank { "Movie $streamId" }
                                val extractedYear = VodTitleNormalizer.extractYear(year, cleanTitle)
                                val catName = categories[categoryId]?.ifBlank { null } ?: "Uncategorized"
                                batch.add(
                                    ProviderVodItemEntity(
                                        playlistId = playlistId,
                                        mediaType = ProviderVodMediaType.MOVIE,
                                        remoteId = streamId.trim(),
                                        title = cleanTitle,
                                        normalizedTitle = VodTitleNormalizer.normalizeTitle(cleanTitle),
                                        year = extractedYear,
                                        posterUrl = streamIcon.trim(),
                                        categoryId = categoryId.trim(),
                                        categoryName = catName,
                                        containerExtension = containerExtension.trim().lowercase(),
                                        rating = normalizeRating(rating.ifBlank { rating5 }),
                                        imdbId = imdbId,
                                        tmdbId = tmdbId,
                                        sortOrder = totalCount,
                                        addedAt = addedAt,
                                    ),
                                )
                                totalCount++
                                if (batch.size >= batchSize) {
                                    onBatch(batch.toList())
                                    batch.clear()
                                }
                            }
                        }
                        reader.endArray()
                    }
                    else -> return 0
                }
            }

            if (batch.isNotEmpty()) {
                onBatch(batch.toList())
                batch.clear()
            }
            return totalCount
        }
    }

    private suspend fun streamSeriesItems(
        cleanServer: String,
        username: String,
        password: String,
        playlistId: Long,
        categories: Map<String, String>,
        batchSize: Int,
        onBatch: suspend (List<ProviderVodItemEntity>) -> Unit,
    ): Int {
        val url = buildApiUrl(cleanServer, username, password, "get_series")
        val request = Request.Builder().url(url).get().build()

        okHttpClient.newCall(request).execute().use { response ->
            if (response.code == 404) return 0
            validateHttpResponse(response.code)
            val body = response.body ?: return 0

            val batch = ArrayList<ProviderVodItemEntity>(batchSize)
            var totalCount = 0

            JsonReader.of(body.source()).use { reader ->
                reader.isLenient = true
                when (reader.peek()) {
                    JsonReader.Token.BEGIN_OBJECT -> {
                        inspectAuthObjectAndThrow(reader, allowEmptyNonAuth = true)
                        return 0
                    }
                    JsonReader.Token.BEGIN_ARRAY -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                                reader.skipValue()
                                continue
                            }
                            var seriesId = ""
                            var name = ""
                            var cover = ""
                            var backdrop = ""
                            var plot = ""
                            var cast = ""
                            var genre = ""
                            var releaseDate = ""
                            var rating = ""
                            var rating5 = ""
                            var categoryId = ""
                            var tmdbId = ""
                            var imdbId = ""
                            var addedAt = 0L

                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "series_id" -> seriesId = readScalarAsString(reader)
                                    "name" -> name = readScalarAsString(reader)
                                    "cover" -> cover = readScalarAsString(reader)
                                    "backdrop_path" -> backdrop = readBackdropPath(reader).ifBlank { backdrop }
                                    "plot" -> plot = readScalarAsString(reader)
                                    "cast" -> cast = readScalarAsString(reader)
                                    "genre" -> genre = readScalarAsString(reader)
                                    "releaseDate", "releasedate", "year" -> releaseDate = readScalarAsString(reader).ifBlank { releaseDate }
                                    "rating" -> rating = readScalarAsString(reader)
                                    "rating_5based" -> rating5 = readScalarAsString(reader)
                                    "category_id" -> categoryId = readScalarAsString(reader)
                                    "tmdb", "tmdb_id" -> tmdbId = VodTitleNormalizer.normalizeTmdbId(readScalarAsString(reader))
                                    "imdb_id" -> imdbId = VodTitleNormalizer.normalizeImdbId(readScalarAsString(reader))
                                    "last_modified" -> addedAt = readScalarAsString(reader).toLongOrNull() ?: addedAt
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()

                            if (seriesId.isNotBlank()) {
                                val cleanTitle = name.trim().ifBlank { "Series $seriesId" }
                                val extractedYear = VodTitleNormalizer.extractYear(releaseDate, cleanTitle)
                                val catName = categories[categoryId]?.ifBlank { null } ?: "Uncategorized"
                                batch.add(
                                    ProviderVodItemEntity(
                                        playlistId = playlistId,
                                        mediaType = ProviderVodMediaType.SERIES,
                                        remoteId = seriesId.trim(),
                                        title = cleanTitle,
                                        normalizedTitle = VodTitleNormalizer.normalizeTitle(cleanTitle),
                                        year = extractedYear,
                                        posterUrl = cover.trim(),
                                        backdropUrl = backdrop.trim(),
                                        categoryId = categoryId.trim(),
                                        categoryName = catName,
                                        rating = normalizeRating(rating.ifBlank { rating5 }),
                                        plot = plot.trim(),
                                        cast = cast.trim(),
                                        genres = genre.trim(),
                                        imdbId = imdbId,
                                        tmdbId = tmdbId,
                                        sortOrder = totalCount,
                                        addedAt = addedAt,
                                    ),
                                )
                                totalCount++
                                if (batch.size >= batchSize) {
                                    onBatch(batch.toList())
                                    batch.clear()
                                }
                            }
                        }
                        reader.endArray()
                    }
                    else -> return 0
                }
            }

            if (batch.isNotEmpty()) {
                onBatch(batch.toList())
                batch.clear()
            }
            return totalCount
        }
    }

    private fun validateHttpResponse(code: Int) {
        when (code) {
            in 200..299 -> return
            401, 403 -> throw PlaylistImportException(
                "Invalid Xtream username or password (HTTP $code).",
            )
            404 -> throw PlaylistImportException(
                "Xtream endpoint not found (HTTP 404). Check the server URL.",
            )
            in 500..599 -> throw PlaylistImportException(
                "Xtream server error (HTTP $code). Please try again later.",
            )
            else -> throw PlaylistImportException("Server returned HTTP $code.")
        }
    }

    private fun inspectAuthObjectAndThrow(reader: JsonReader, allowEmptyNonAuth: Boolean) {
        var authZero = false
        try {
            reader.beginObject()
            while (reader.hasNext()) {
                val key = reader.nextName()
                if (key == "user_info" && reader.peek() == JsonReader.Token.BEGIN_OBJECT) {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        val subKey = reader.nextName()
                        if (subKey == "auth") {
                            if (readScalarAsString(reader) == "0") {
                                authZero = true
                            }
                        } else {
                            reader.skipValue()
                        }
                    }
                    reader.endObject()
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
        } catch (_: IOException) {
            // Fall through to generic login/response message
        }

        if (authZero) {
            throw PlaylistImportException(
                "Invalid Xtream username or password (authentication failed).",
            )
        }
        if (!allowEmptyNonAuth) {
            throw PlaylistImportException(
                "Invalid Xtream login or server response. Check your server URL, username, and password.",
            )
        }
    }

    private fun readBackdropPath(reader: JsonReader): String {
        return when (reader.peek()) {
            JsonReader.Token.BEGIN_ARRAY -> {
                var first = ""
                reader.beginArray()
                while (reader.hasNext()) {
                    val v = readScalarAsString(reader)
                    if (first.isBlank() && v.isNotBlank()) {
                        first = v
                    }
                }
                reader.endArray()
                first
            }
            else -> readScalarAsString(reader)
        }
    }

    private fun readVideoQuality(reader: JsonReader): String {
        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            reader.skipValue()
            return ""
        }
        var width = 0
        var codec = ""
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "width" -> width = readScalarAsString(reader).toIntOrNull() ?: width
                "codec_name" -> codec = readScalarAsString(reader).uppercase()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        val res = when {
            width >= 3800 -> "4K"
            width >= 1900 -> "1080p"
            width >= 1200 -> "720p"
            width > 0 -> "SD"
            else -> ""
        }
        return listOfNotNull(
            res.takeIf { it.isNotBlank() },
            codec.takeIf { it.isNotBlank() },
        ).joinToString(" • ")
    }

    private fun splitCommaList(raw: String): List<String> {
        return raw.split(',', '/')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun normalizeRating(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isEmpty() || cleaned == "0" || cleaned == "0.0") return ""
        return cleaned
    }

    private fun readScalarAsString(reader: JsonReader): String {
        return when (reader.peek()) {
            JsonReader.Token.NULL -> {
                reader.nextNull<Any>()
                ""
            }
            JsonReader.Token.STRING -> reader.nextString()
            JsonReader.Token.NUMBER -> reader.nextString()
            JsonReader.Token.BOOLEAN -> reader.nextBoolean().toString()
            else -> {
                reader.skipValue()
                ""
            }
        }
    }

    companion object {
        fun buildVodPlayUrl(
            serverUrl: String,
            username: String,
            password: String,
            streamId: String,
            containerExtension: String,
        ): String {
            val cleanServer = serverUrl.trim().trimEnd('/')
            val cleanExt = containerExtension.trim().trimStart('.').ifBlank { "mp4" }
            val parsed = cleanServer.toHttpUrlOrNull()
                ?: return "$cleanServer/movie/$username/$password/${streamId.trim()}.$cleanExt"
            return parsed.newBuilder()
                .addPathSegment("movie")
                .addPathSegment(username.trim())
                .addPathSegment(password.trim())
                .addPathSegment("${streamId.trim()}.$cleanExt")
                .build()
                .toString()
        }

        fun buildSeriesPlayUrl(
            serverUrl: String,
            username: String,
            password: String,
            episodeId: String,
            containerExtension: String,
        ): String {
            val cleanServer = serverUrl.trim().trimEnd('/')
            val cleanExt = containerExtension.trim().trimStart('.').ifBlank { "mp4" }
            val parsed = cleanServer.toHttpUrlOrNull()
                ?: return "$cleanServer/series/$username/$password/${episodeId.trim()}.$cleanExt"
            return parsed.newBuilder()
                .addPathSegment("series")
                .addPathSegment(username.trim())
                .addPathSegment(password.trim())
                .addPathSegment("${episodeId.trim()}.$cleanExt")
                .build()
                .toString()
        }
    }
}

