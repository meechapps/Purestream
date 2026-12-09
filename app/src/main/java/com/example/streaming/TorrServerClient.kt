package com.example.streaming

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

private const val TORRSERVER_READY_BYTES = 256L * 1024L
private const val TORRSERVER_METADATA_POLL_MS = 500L
private const val TORRSERVER_METADATA_WAIT_MS = 20_000L

class TorrServerClient(
    baseOkHttpClient: OkHttpClient,
) {
    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    private val preloadHttpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun buildMagnetLink(
        infoHash: String,
        sources: List<String>,
        title: String? = null,
    ): String {
        val cleanHash = infoHash.trim().lowercase()
        val sb = StringBuilder("magnet:?xt=urn:btih:$cleanHash")
        val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanTitle != null) {
            sb.append("&dn=").append(urlEncode(cleanTitle))
        }
        val addedTrackers = linkedSetOf<String>()
        for (src in sources) {
            val trimmed = src.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("dht:", ignoreCase = true)) continue
            val tracker = if (trimmed.startsWith("tracker:", ignoreCase = true)) {
                trimmed.substringAfter(':').trim()
            } else {
                trimmed
            }
            if (tracker.isNotEmpty() && addedTrackers.add(tracker)) {
                sb.append("&tr=").append(urlEncode(tracker))
            }
        }
        return sb.toString()
    }

    fun buildStreamPlaybackUrl(baseServerUrl: String, infoHash: String, fileId: Int): String {
        val cleanBase = baseServerUrl.trim().trimEnd('/')
        val cleanHash = infoHash.trim().lowercase()
        return "$cleanBase/stream?link=$cleanHash&index=$fileId&play"
    }

    fun buildPreloadUrl(baseServerUrl: String, infoHash: String, fileId: Int): String {
        val cleanBase = baseServerUrl.trim().trimEnd('/')
        val cleanHash = infoHash.trim().lowercase()
        return "$cleanBase/stream?link=$cleanHash&index=$fileId&preload"
    }

    suspend fun pingEchoOrNull(baseServerUrl: String): String? = withContext(Dispatchers.IO) {
        val cleanBase = baseServerUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) return@withContext null
        runCatching {
            val request = Request.Builder()
                .url("$cleanBase/echo")
                .get()
                .build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.string()?.trim()?.takeIf { it.isNotEmpty() } ?: "TorrServer"
            }
        }.getOrNull()
    }

    suspend fun fetchServerInfo(baseServerUrl: String): StreamingServerInfo = withContext(Dispatchers.IO) {
        val cleanBase = baseServerUrl.trim().trimEnd('/')
        val request = Request.Builder()
            .url("$cleanBase/echo")
            .get()
            .build()

        val response = try {
            httpClient.newCall(request).execute()
        } catch (t: IOException) {
            val safeReason = StreamingServerUrlUtils.redactUrls(
                text = t.message ?: t.javaClass.simpleName,
                serverBaseUrl = cleanBase,
            )
            throw StreamingServerRequestException(
                summary = "Could not reach TorrServer ($safeReason).",
                rawDetails = "GET /echo failed:\n$safeReason",
                isUnreachable = true,
            )
        }

        val version = response.use { resp ->
            val rawBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("").trim()
            if (!resp.isSuccessful) {
                throw StreamingServerRequestException(
                    summary = "TorrServer returned HTTP ${resp.code} for /echo.",
                    rawDetails = "GET /echo -> HTTP ${resp.code}\n${StreamingServerUrlUtils.redactUrls(rawBody, cleanBase)}",
                    isUnreachable = false,
                )
            }
            rawBody.ifBlank { "TorrServer" }
        }

        val host = StreamingServerUrlUtils.extractHostOnly(cleanBase).ifBlank { "127.0.0.1" }
        StreamingServerInfo(
            serverVersion = version,
            networkInterfaces = listOf(host),
            hardwareAccelerations = emptyList(),
        )
    }

    suspend fun applyCacheSizeMb(baseServerUrl: String, cacheSizeMb: Int): Boolean = withContext(Dispatchers.IO) {
        val cleanBase = baseServerUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) return@withContext false
        val cacheBytes = cacheSizeMb.coerceIn(32, 1024).toLong() * 1024L * 1024L

        runCatching {
            val currentObj = requestJsonObject(
                baseServerUrl = cleanBase,
                path = "/settings",
                method = "POST",
                jsonBody = """{"action":"get"}""",
            )
            val currentSets = (currentObj["sets"] as? JsonObject) ?: currentObj
            val updatedSets = JsonObject(
                currentSets.toMutableMap().apply {
                    put("CacheSize", JsonPrimitive(cacheBytes))
                    put("RemoveCacheOnDrop", JsonPrimitive(true))
                },
            )
            val setPayload = buildJsonObject {
                put("action", "set")
                put("sets", updatedSets)
            }.toString()
            val req = Request.Builder()
                .url("$cleanBase/settings")
                .post(setPayload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { it.isSuccessful }
        }.getOrDefault(false)
    }

    suspend fun createTorrent(
        baseServerUrl: String,
        infoHash: String,
        sources: List<String>,
        title: String = "",
        waitForMetadataMs: Long = TORRSERVER_METADATA_WAIT_MS,
    ): TorrentCreateResult {
        val cleanHash = infoHash.trim().lowercase()
        val magnetUri = buildMagnetLink(cleanHash, sources, title.ifBlank { null })
        val addPayload = buildJsonObject {
            put("action", "add")
            put("link", magnetUri)
            if (title.isNotBlank()) {
                put("title", title)
            }
            put("save_to_db", false)
        }.toString()

        var obj = requestJsonObject(
            baseServerUrl = baseServerUrl,
            path = "/torrents",
            method = "POST",
            jsonBody = addPayload,
        )
        var parsed = parseTorrServerTorrentObject(obj, expectedInfoHash = cleanHash)

        if (parsed.files.isEmpty() && waitForMetadataMs > 0L) {
            val deadline = System.currentTimeMillis() + waitForMetadataMs
            val getPayload = buildJsonObject {
                put("action", "get")
                put("hash", cleanHash)
            }.toString()
            while (System.currentTimeMillis() < deadline) {
                delay(TORRSERVER_METADATA_POLL_MS)
                obj = requestJsonObject(
                    baseServerUrl = baseServerUrl,
                    path = "/torrents",
                    method = "POST",
                    jsonBody = getPayload,
                )
                parsed = parseTorrServerTorrentObject(obj, expectedInfoHash = cleanHash)
                if (parsed.files.isNotEmpty()) break
            }
        }

        if (parsed.files.isEmpty()) {
            val stats = parseTorrServerStatsObject(obj)
            if (stats.peers == 0) {
                throw StreamingServerRequestException(
                    summary = "No peers found to download torrent metadata.",
                    rawDetails = "TorrServer added hash=$cleanHash but file_stats stayed empty with 0 peers.",
                    isUnreachable = false,
                )
            }
        }

        return TorrentCreateResult(
            infoHash = parsed.infoHash,
            name = parsed.name,
            files = parsed.files,
        )
    }

    suspend fun fetchStats(
        baseServerUrl: String,
        infoHash: String,
    ): TorrentStatsSnapshot {
        val cleanHash = infoHash.trim().lowercase()
        val payload = buildJsonObject {
            put("action", "get")
            put("hash", cleanHash)
        }.toString()
        val obj = requestJsonObject(
            baseServerUrl = baseServerUrl,
            path = "/torrents",
            method = "POST",
            jsonBody = payload,
        )
        return parseTorrServerStatsObject(obj)
    }

    suspend fun triggerPreload(
        baseServerUrl: String,
        infoHash: String,
        fileId: Int,
    ) = withContext(Dispatchers.IO) {
        val url = buildPreloadUrl(baseServerUrl, infoHash, fileId)
        try {
            val request = Request.Builder()
                .url(url)
                .get()
                .build()
            preloadHttpClient.newCall(request).execute().use { resp ->
                resp.body?.source()?.let { src ->
                    val buf = ByteArray(1024)
                    runCatching { src.read(buf) }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Best effort preload; stats polling tracks buffer readiness
        }
    }

    suspend fun removeTorrent(
        baseServerUrl: String,
        infoHash: String,
    ) {
        val cleanHash = infoHash.trim().lowercase()
        if (cleanHash.isEmpty()) return
        val cleanBase = baseServerUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) return
        val payload = buildJsonObject {
            put("action", "rem")
            put("hash", cleanHash)
        }.toString()
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$cleanBase/torrents")
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                httpClient.newCall(request).execute().use { }
            }
        }
    }

    internal data class ParsedTorrServerStatus(
        val infoHash: String,
        val name: String,
        val files: List<TorrentFileEntry>,
    )

    internal fun parseTorrServerTorrentObject(
        obj: JsonObject,
        expectedInfoHash: String,
    ): ParsedTorrServerStatus {
        val resolvedHash = obj.optString("hash")
            .ifBlank { obj.optString("infoHash") }
            .lowercase()
            .ifBlank { expectedInfoHash }
        val name = obj.optString("title").ifBlank { obj.optString("name") }
        val fileStats = obj["file_stats"] as? JsonArray
        val files = fileStats?.mapIndexedNotNull { idx, item ->
            val fileObj = item as? JsonObject ?: return@mapIndexedNotNull null
            val path = fileObj.optString("path").ifBlank { fileObj.optString("name") }
            if (path.isBlank()) return@mapIndexedNotNull null
            val length = (fileObj["length"] as? JsonPrimitive)?.longOrNull?.coerceAtLeast(0L) ?: 0L
            val fileId = (fileObj["id"] as? JsonPrimitive)?.intOrNull ?: (idx + 1)
            TorrentFileEntry(
                index = fileId,
                name = path.substringAfterLast('/'),
                path = path,
                length = length,
            )
        }.orEmpty()
        return ParsedTorrServerStatus(
            infoHash = resolvedHash,
            name = name,
            files = files,
        )
    }

    internal fun parseTorrServerStatsObject(obj: JsonObject): TorrentStatsSnapshot {
        val activePeers = obj.optInt("active_peers") ?: 0
        val seeders = obj.optInt("connected_seeders") ?: 0
        val totalPeers = obj.optInt("total_peers") ?: 0
        val pendingPeers = obj.optInt("pending_peers") ?: 0
        val peers = maxOf(activePeers, seeders).coerceAtLeast(0)
        val swarm = maxOf(peers, totalPeers, pendingPeers).coerceAtLeast(0)

        val downloadSpeed = obj.optDouble("download_speed")?.toLong()?.coerceAtLeast(0L) ?: 0L
        val uploadSpeed = obj.optDouble("upload_speed")?.toLong()?.coerceAtLeast(0L) ?: 0L
        val preloadedBytes = obj.optLong("preloaded_bytes")?.coerceAtLeast(0L) ?: 0L
        val preloadSize = obj.optLong("preload_size")?.coerceAtLeast(0L) ?: 0L
        val usefulBytes = obj.optLong("bytes_read_useful_data")?.coerceAtLeast(0L) ?: 0L
        val downloaded = maxOf(preloadedBytes, usefulBytes)
        val statCode = obj.optInt("stat") ?: 0

        val progress = when {
            preloadSize > 0L -> (preloadedBytes.toDouble() / preloadSize.toDouble()).coerceIn(0.0, 1.0)
            downloaded > 0L -> (downloaded.toDouble() / (TORRSERVER_READY_BYTES * 4L).toDouble()).coerceIn(0.0, 1.0)
            else -> 0.0
        }
        val warmedUp = (statCode == 3 && downloaded >= TORRSERVER_READY_BYTES) ||
            (preloadSize > 0L && preloadedBytes >= preloadSize) ||
            (peers > 0 && downloaded >= TORRSERVER_READY_BYTES)

        return TorrentStatsSnapshot(
            peers = peers,
            swarmSize = swarm,
            downloadSpeedBytesPerSec = downloadSpeed,
            uploadSpeedBytesPerSec = uploadSpeed,
            downloadedBytes = downloaded,
            streamLengthBytes = preloadSize,
            streamProgress = progress,
            warmedUp = warmedUp,
        )
    }

    private suspend fun requestJsonObject(
        baseServerUrl: String,
        path: String,
        method: String,
        jsonBody: String? = null,
    ): JsonObject = withContext(Dispatchers.IO) {
        val cleanBase = baseServerUrl.trim().trimEnd('/')
        val fullUrl = "$cleanBase$path"
        val reqBuilder = Request.Builder()
            .url(fullUrl)
            .header("Accept", "application/json")

        if (method == "POST") {
            val body = (jsonBody ?: "{}").toRequestBody("application/json; charset=utf-8".toMediaType())
            reqBuilder.post(body)
        } else {
            reqBuilder.get()
        }

        val response = try {
            httpClient.newCall(reqBuilder.build()).execute()
        } catch (t: IOException) {
            val safeReason = StreamingServerUrlUtils.redactUrls(
                text = t.message ?: t.javaClass.simpleName,
                serverBaseUrl = cleanBase,
            )
            throw StreamingServerRequestException(
                summary = "Could not reach TorrServer ($safeReason).",
                rawDetails = "$method $path failed:\n$safeReason",
                isUnreachable = true,
            )
        }

        response.use { resp ->
            val rawBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
            val safeBody = StreamingServerUrlUtils.redactUrls(rawBody, cleanBase)

            if (!resp.isSuccessful) {
                throw StreamingServerRequestException(
                    summary = "TorrServer returned HTTP ${resp.code} for $path.",
                    rawDetails = buildString {
                        append("$method $path -> HTTP ${resp.code}")
                        if (safeBody.isNotBlank()) {
                            append("\n\n")
                            append(safeBody.take(2000))
                        }
                    },
                    isUnreachable = false,
                )
            }

            if (rawBody.isBlank()) return@use JsonObject(emptyMap())

            val parsed = runCatching { json.parseToJsonElement(rawBody) }.getOrElse { parseErr ->
                throw StreamingServerRequestException(
                    summary = "TorrServer sent non-JSON response from $path.",
                    rawDetails = "$method $path -> invalid JSON: ${parseErr.message}\n\n${safeBody.take(2000)}",
                )
            }

            parsed as? JsonObject
                ?: throw StreamingServerRequestException(
                    summary = "TorrServer sent an unexpected JSON type from $path.",
                    rawDetails = "$method $path expected JSON object, received:\n${safeBody.take(2000)}",
                )
        }
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun JsonObject.optString(key: String): String {
        val prim = this[key] as? JsonPrimitive ?: return ""
        return if (prim.content == "null") "" else prim.content.trim()
    }

    private fun JsonObject.optInt(key: String): Int? =
        (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.optLong(key: String): Long? =
        (this[key] as? JsonPrimitive)?.longOrNull

    private fun JsonObject.optDouble(key: String): Double? =
        (this[key] as? JsonPrimitive)?.doubleOrNull
}
