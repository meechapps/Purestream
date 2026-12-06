package com.example.playlists.data

import com.example.core.database.ChannelEntity
import com.squareup.moshi.JsonReader
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * Streaming Xtream Codes API client calling player_api.php for live categories and live streams.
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
        val categories = fetchLiveCategories(cleanServer, username, password)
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
    ): okhttp3.HttpUrl {
        val base = "$cleanServer/player_api.php".toHttpUrlOrNull()
            ?: throw PlaylistImportException("Invalid Xtream server URL.")
        return base.newBuilder()
            .addQueryParameter("username", username)
            .addQueryParameter("password", password)
            .addQueryParameter("action", action)
            .build()
    }

    private fun fetchLiveCategories(
        cleanServer: String,
        username: String,
        password: String,
    ): Map<String, String> {
        val url = buildApiUrl(cleanServer, username, password, "get_live_categories")
        val request = Request.Builder().url(url).get().build()

        okHttpClient.newCall(request).execute().use { response ->
            validateHttpResponse(response.code)
            val body = response.body
                ?: throw PlaylistImportException("Empty response while loading Xtream categories.")

            val categories = HashMap<String, String>()
            JsonReader.of(body.source()).use { reader ->
                reader.isLenient = true
                when (reader.peek()) {
                    JsonReader.Token.BEGIN_OBJECT -> {
                        inspectAuthObjectAndThrow(reader)
                    }
                    JsonReader.Token.BEGIN_ARRAY -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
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
                    else -> {
                        throw PlaylistImportException(
                            "Unexpected category response from Xtream server.",
                        )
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
                        inspectAuthObjectAndThrow(reader)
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

    private fun inspectAuthObjectAndThrow(reader: JsonReader): Nothing {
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
        throw PlaylistImportException(
            "Invalid Xtream login or server response. Check your server URL, username, and password.",
        )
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
}
