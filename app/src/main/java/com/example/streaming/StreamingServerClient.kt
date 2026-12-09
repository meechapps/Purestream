package com.example.streaming

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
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
import java.util.concurrent.TimeUnit

class StreamingServerRequestException(
    val summary: String,
    val rawDetails: String,
    val isUnreachable: Boolean = false,
) : IOException(summary)

class StreamingServerClient(
    baseOkHttpClient: OkHttpClient,
) {
    private val httpClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .build()

    private val json = Json {
        ignoreUnknownKeys = false
        isLenient = false
    }

    fun buildCreatePayloadJson(infoHash: String, sources: List<String>): String {
        val cleanHash = infoHash.trim().lowercase()
        val dedupedSources = buildList {
            add("dht:$cleanHash")
            for (src in sources) {
                val trimmed = src.trim()
                if (trimmed.isNotEmpty() && trimmed !in this) {
                    add(trimmed)
                }
            }
        }
        val payload = buildJsonObject {
            put(
                "torrent",
                buildJsonObject {
                    put("infoHash", cleanHash)
                },
            )
            put(
                "peerSearch",
                buildJsonObject {
                    put(
                        "sources",
                        buildJsonArray {
                            dedupedSources.forEach { add(JsonPrimitive(it)) }
                        },
                    )
                    put("min", 40)
                    put("max", 200)
                },
            )
        }
        return payload.toString()
    }

    fun buildStreamPlaybackUrl(baseServerUrl: String, infoHash: String, fileIdx: Int): String {
        val cleanBase = baseServerUrl.trim().trimEnd('/')
        val cleanHash = infoHash.trim().lowercase()
        return "$cleanBase/$cleanHash/$fileIdx"
    }

    suspend fun fetchServerInfo(baseServerUrl: String): StreamingServerInfo {
        val settingsObj = requestJsonObject(
            baseServerUrl = baseServerUrl,
            path = "/settings",
            method = "GET",
        )
        val version = parseSettingsObject(settingsObj)

        val networkObj = requestJsonObject(
            baseServerUrl = baseServerUrl,
            path = "/network-info",
            method = "GET",
        )
        val interfaces = parseNetworkInfoObject(networkObj)

        val deviceObj = requestJsonObject(
            baseServerUrl = baseServerUrl,
            path = "/device-info",
            method = "GET",
        )
        val accelerations = parseDeviceInfoObject(deviceObj)

        return StreamingServerInfo(
            serverVersion = version,
            networkInterfaces = interfaces,
            hardwareAccelerations = accelerations,
        )
    }

    suspend fun createTorrent(
        baseServerUrl: String,
        infoHash: String,
        sources: List<String>,
    ): TorrentCreateResult {
        val cleanHash = infoHash.trim().lowercase()
        val bodyJson = buildCreatePayloadJson(cleanHash, sources)
        val obj = requestJsonObject(
            baseServerUrl = baseServerUrl,
            path = "/$cleanHash/create",
            method = "POST",
            jsonBody = bodyJson,
        )
        return parseCreateResponse(obj, expectedInfoHash = cleanHash)
    }

    suspend fun fetchStats(
        baseServerUrl: String,
        infoHash: String,
        fileIdx: Int,
    ): TorrentStatsSnapshot {
        val cleanHash = infoHash.trim().lowercase()
        val obj = requestJsonObject(
            baseServerUrl = baseServerUrl,
            path = "/$cleanHash/$fileIdx/stats.json",
            method = "GET",
        )
        return parseStatsObject(obj)
    }

    suspend fun removeTorrent(
        baseServerUrl: String,
        infoHash: String,
    ) {
        val cleanHash = infoHash.trim().lowercase()
        if (cleanHash.isEmpty()) return
        val cleanBase = baseServerUrl.trim().trimEnd('/')
        if (cleanBase.isEmpty()) return
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder()
                    .url("$cleanBase/$cleanHash/remove")
                    .get()
                    .build()
                httpClient.newCall(request).execute().use { }
            }
        }
    }

    internal fun parseSettingsObject(obj: JsonObject, rawBody: String = obj.toString()): String {
        checkServerErrorField(obj, "/settings", rawBody)
        val valuesObj = obj["values"] as? JsonObject
        val hasOptions = obj["options"] is JsonArray
        val topVersion = obj.optString("serverVersion")
        val nestedVersion = valuesObj?.optString("serverVersion").orEmpty()
        if (valuesObj == null && !hasOptions && topVersion.isEmpty()) {
            throw StreamingServerRequestException(
                summary = "Streaming server returned an unexpected /settings response.",
                rawDetails = "GET /settings unexpected shape:\n$rawBody",
            )
        }
        return nestedVersion.ifBlank { topVersion }
    }

    internal fun parseNetworkInfoObject(obj: JsonObject, rawBody: String = obj.toString()): List<String> {
        checkServerErrorField(obj, "/network-info", rawBody)
        val interfacesArr = obj["availableInterfaces"] as? JsonArray
            ?: throw StreamingServerRequestException(
                summary = "Streaming server returned an unexpected /network-info response.",
                rawDetails = "GET /network-info missing 'availableInterfaces' array:\n$rawBody",
            )
        return interfacesArr.mapNotNull { elem ->
            (elem as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
        }
    }

    internal fun parseDeviceInfoObject(obj: JsonObject, rawBody: String = obj.toString()): List<String> {
        checkServerErrorField(obj, "/device-info", rawBody)
        val accelArr = obj["availableHardwareAccelerations"] as? JsonArray
            ?: throw StreamingServerRequestException(
                summary = "Streaming server returned an unexpected /device-info response.",
                rawDetails = "GET /device-info missing 'availableHardwareAccelerations' array:\n$rawBody",
            )
        return accelArr.mapNotNull { elem ->
            (elem as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
        }
    }

    internal fun parseCreateResponse(
        obj: JsonObject,
        expectedInfoHash: String,
        rawBody: String = obj.toString(),
    ): TorrentCreateResult {
        val pathLabel = "/$expectedInfoHash/create"
        checkServerErrorField(obj, pathLabel, rawBody)

        val filesElem = obj["files"]
        val filesArr = filesElem as? JsonArray
            ?: throw StreamingServerRequestException(
                summary = "Streaming server did not return a torrent file list.",
                rawDetails = "POST $pathLabel missing 'files' array:\n$rawBody",
            )

        val parsedFiles = filesArr.mapIndexed { arrayIdx, item ->
            val fileObj = item as? JsonObject
                ?: throw StreamingServerRequestException(
                    summary = "Streaming server returned an invalid entry in torrent files.",
                    rawDetails = "POST $pathLabel invalid file item at index $arrayIdx:\n$rawBody",
                )
            val name = fileObj.optString("name")
            val path = fileObj.optString("path").ifBlank { name }
            if (name.isEmpty() && path.isEmpty()) {
                throw StreamingServerRequestException(
                    summary = "Streaming server returned a file entry without a filename.",
                    rawDetails = "POST $pathLabel file missing name/path at index $arrayIdx:\n$rawBody",
                )
            }
            val length = (fileObj["length"] as? JsonPrimitive)?.longOrNull
                ?: throw StreamingServerRequestException(
                    summary = "Streaming server returned a file entry without a valid size.",
                    rawDetails = "POST $pathLabel file missing numeric length at index $arrayIdx:\n$rawBody",
                )
            val explicitIdx = (fileObj["idx"] as? JsonPrimitive)?.intOrNull
            TorrentFileEntry(
                index = explicitIdx ?: arrayIdx,
                name = name.ifBlank { path.substringAfterLast('/') },
                path = path,
                length = length.coerceAtLeast(0L),
            )
        }

        val resolvedHash = obj.optString("infoHash").lowercase().ifBlank { expectedInfoHash }
        val name = obj.optString("name")
        return TorrentCreateResult(
            infoHash = resolvedHash,
            name = name,
            files = parsedFiles,
        )
    }

    internal fun parseStatsObject(obj: JsonObject, rawBody: String = obj.toString()): TorrentStatsSnapshot {
        checkServerErrorField(obj, "/stats.json", rawBody)
        val hasKnownNumeric = obj["peers"] is JsonPrimitive ||
            obj["swarmSize"] is JsonPrimitive ||
            obj["downloadSpeed"] is JsonPrimitive ||
            obj["downloaded"] is JsonPrimitive ||
            obj["streamProgress"] is JsonPrimitive

        if (!hasKnownNumeric) {
            throw StreamingServerRequestException(
                summary = "Streaming server returned unexpected stats data.",
                rawDetails = "GET .../stats.json missing expected stats fields:\n$rawBody",
            )
        }

        val peers = obj.optInt("peers") ?: 0
        val swarmSize = obj.optInt("swarmSize") ?: peers
        val downloadSpeed = obj.optDouble("downloadSpeed")?.toLong()?.coerceAtLeast(0L) ?: 0L
        val uploadSpeed = obj.optDouble("uploadSpeed")?.toLong()?.coerceAtLeast(0L) ?: 0L
        val downloaded = obj.optLong("downloaded")?.coerceAtLeast(0L) ?: 0L
        val streamLen = obj.optLong("streamLen")?.coerceAtLeast(0L) ?: 0L
        val streamProgress = obj.optDouble("streamProgress")?.coerceIn(0.0, 1.0)
        val warmedUp = (obj["warmedUp"] as? JsonPrimitive)?.booleanOrNull ?: false

        return TorrentStatsSnapshot(
            peers = peers.coerceAtLeast(0),
            swarmSize = swarmSize.coerceAtLeast(0),
            downloadSpeedBytesPerSec = downloadSpeed,
            uploadSpeedBytesPerSec = uploadSpeed,
            downloadedBytes = downloaded,
            streamLengthBytes = streamLen,
            streamProgress = streamProgress,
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
                summary = "Could not reach streaming server ($safeReason).",
                rawDetails = "$method $path failed:\n$safeReason",
                isUnreachable = true,
            )
        }

        response.use { resp ->
            val rawBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
            val safeBody = StreamingServerUrlUtils.redactUrls(rawBody, cleanBase)

            if (!resp.isSuccessful) {
                val serverErr = extractServerErrorMessage(rawBody)
                val summary = if (!serverErr.isNullOrBlank()) {
                    "Streaming server rejected $path (HTTP ${resp.code}): $serverErr"
                } else {
                    "Streaming server returned HTTP ${resp.code} for $path."
                }
                throw StreamingServerRequestException(
                    summary = StreamingServerUrlUtils.redactUrls(summary, cleanBase),
                    rawDetails = buildString {
                        append("$method $path -> HTTP ${resp.code}")
                        if (resp.message.isNotBlank()) {
                            append(" ${resp.message}")
                        }
                        if (safeBody.isNotBlank()) {
                            append("\n\n")
                            append(safeBody.take(2000))
                        }
                    },
                    isUnreachable = false,
                )
            }

            val parsed = runCatching { json.parseToJsonElement(rawBody) }.getOrElse { parseErr ->
                throw StreamingServerRequestException(
                    summary = "Streaming server sent non-JSON response from $path.",
                    rawDetails = buildString {
                        append("$method $path -> invalid JSON: ${parseErr.message}\n\n")
                        append(safeBody.take(2000))
                    },
                )
            }

            val obj = parsed as? JsonObject
                ?: throw StreamingServerRequestException(
                    summary = "Streaming server sent an unexpected JSON type from $path.",
                    rawDetails = "$method $path expected JSON object, received:\n${safeBody.take(2000)}",
                )

            obj
        }
    }

    private fun checkServerErrorField(obj: JsonObject, pathLabel: String, rawBody: String) {
        val errElem = obj["error"] ?: return
        val errText = when (errElem) {
            is JsonPrimitive -> if (errElem.isString) errElem.content.trim() else errElem.toString()
            is JsonObject -> errElem.optString("message").ifBlank { errElem.toString() }
            else -> errElem.toString()
        }
        if (errText.isNotBlank() && errText != "null" && errText != "false") {
            throw StreamingServerRequestException(
                summary = "Streaming server error: $errText",
                rawDetails = "$pathLabel returned error:\n${rawBody.take(2000)}",
            )
        }
    }

    private fun extractServerErrorMessage(rawBody: String): String? {
        if (rawBody.isBlank()) return null
        val obj = runCatching { json.parseToJsonElement(rawBody) as? JsonObject }.getOrNull() ?: return null
        val errElem = obj["error"] ?: obj["message"] ?: return null
        return when (errElem) {
            is JsonPrimitive -> errElem.content.trim().takeIf { it.isNotEmpty() && it != "null" }
            is JsonObject -> errElem.optString("message").ifBlank { null }
            else -> null
        }
    }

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
