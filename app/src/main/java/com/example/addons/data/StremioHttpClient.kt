package com.example.addons.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private const val ADDON_TIMEOUT_SECONDS = 8L
private const val CATALOG_CACHE_TTL_MS = 10 * 60_000L

class StremioHttpClient(
    baseOkHttpClient: OkHttpClient,
) {
    private val addonClient: OkHttpClient = baseOkHttpClient.newBuilder()
        .callTimeout(ADDON_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .connectTimeout(ADDON_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(ADDON_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(ADDON_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private data class CachedCatalogEntry(
        val items: List<StremioMetaItem>,
        val fetchedAtMs: Long,
    )

    private val catalogCache = ConcurrentHashMap<String, CachedCatalogEntry>()

    suspend fun fetchManifest(manifestUrl: String): Pair<String, StremioManifest> {
        val rawBody = executeGet(manifestUrl)
        val manifest = StremioJsonParser.parseManifest(rawBody)
        return rawBody to manifest
    }

    suspend fun fetchCatalog(
        manifestUrl: String,
        type: String,
        catalogId: String,
        extras: Map<String, String> = emptyMap(),
        bypassCache: Boolean = false,
    ): List<StremioMetaItem> {
        val baseUrl = StremioUrlUtils.baseUrlFromManifestUrl(manifestUrl)
        val url = AddonRequestRouter.buildCatalogUrl(
            baseUrl = baseUrl,
            type = type,
            catalogId = catalogId,
            extras = extras,
        )
        val now = System.currentTimeMillis()
        if (!bypassCache) {
            val cached = catalogCache[url]
            if (cached != null && now - cached.fetchedAtMs < CATALOG_CACHE_TTL_MS) {
                return cached.items
            }
        }

        val rawBody = executeGet(url)
        val items = StremioJsonParser.parseCatalog(rawBody, fallbackType = type)
        catalogCache[url] = CachedCatalogEntry(items = items, fetchedAtMs = now)
        return items
    }

    suspend fun fetchMeta(
        manifestUrl: String,
        type: String,
        id: String,
    ): StremioMetaDetails? {
        val baseUrl = StremioUrlUtils.baseUrlFromManifestUrl(manifestUrl)
        val url = AddonRequestRouter.buildMetaUrl(baseUrl = baseUrl, type = type, id = id)
        val rawBody = executeGet(url)
        return StremioJsonParser.parseMetaDetails(rawBody, fallbackType = type, fallbackId = id)
    }

    suspend fun fetchStreams(
        addonId: Long,
        addonName: String,
        manifestUrl: String,
        type: String,
        id: String,
    ): List<StremioStream> {
        val baseUrl = StremioUrlUtils.baseUrlFromManifestUrl(manifestUrl)
        val url = AddonRequestRouter.buildStreamUrl(baseUrl = baseUrl, type = type, id = id)
        val rawBody = executeGet(url)
        return StremioJsonParser.parseStreams(rawBody, addonId = addonId, addonName = addonName)
    }

    suspend fun fetchSubtitles(
        manifestUrl: String,
        type: String,
        id: String,
    ): List<StremioSubtitleTrack> {
        val baseUrl = StremioUrlUtils.baseUrlFromManifestUrl(manifestUrl)
        val url = AddonRequestRouter.buildSubtitlesUrl(baseUrl = baseUrl, type = type, id = id)
        val rawBody = executeGet(url)
        return StremioJsonParser.parseSubtitles(rawBody)
    }

    fun clearCatalogCache() {
        catalogCache.clear()
    }

    private suspend fun executeGet(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()
        addonClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}")
            }
            response.body?.string()
                ?: throw IOException("Empty response body")
        }
    }
}
