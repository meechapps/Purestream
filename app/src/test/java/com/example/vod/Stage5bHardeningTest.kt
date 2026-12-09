package com.example.vod

import com.example.addons.data.StremioJsonParser
import com.example.addons.data.StremioUrlUtils
import com.example.player.buildPlayerOkHttpClient
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class Stage5bHardeningTest {

    @Test
    fun playerOkHttpClientConfigures15sTimeoutsRedirectsHeadersAndTwoRetries() {
        val attempts = AtomicInteger(0)
        var capturedUa: String? = null
        var capturedReferer: String? = null
        var capturedRange: String? = null

        val mockServerClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                capturedUa = req.header("User-Agent")
                capturedReferer = req.header("Referer")
                capturedRange = req.header("Range")
                val attempt = attempts.incrementAndGet()
                if (attempt <= 2) {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(503)
                        .message("Service Unavailable")
                        .body("retry".toResponseBody(null))
                        .build()
                } else {
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(206)
                        .message("Partial Content")
                        .body("ok-bytes".toResponseBody(null))
                        .build()
                }
            }
            .build()

        val playerClient = buildPlayerOkHttpClient(
            baseClient = mockServerClient,
            headersProvider = {
                mapOf(
                    "Referer" to "https://debrid.example/item",
                    "Range" to "bytes=0-1", // must not override actual seek Range header
                )
            },
            userAgentProvider = { "PureStream-TestAgent/2.0" },
            retryDelayMs = 0L,
        )

        assertEquals(15_000, playerClient.connectTimeoutMillis)
        assertEquals(15_000, playerClient.readTimeoutMillis)
        assertTrue(playerClient.followRedirects)
        assertTrue(playerClient.followSslRedirects)

        val request = Request.Builder()
            .url("https://cdn.example.invalid/movie.mkv")
            .header("Range", "bytes=1048576-")
            .build()

        playerClient.newCall(request).execute().use { response ->
            assertEquals(206, response.code)
            assertEquals("ok-bytes", response.body?.string())
        }

        assertEquals(3, attempts.get())
        assertEquals("PureStream-TestAgent/2.0", capturedUa)
        assertEquals("https://debrid.example/item", capturedReferer)
        assertEquals("bytes=1048576-", capturedRange)
    }

    @Test
    fun playerOkHttpClientRetriesIoExceptionTwiceThenThrows() {
        val attempts = AtomicInteger(0)
        val failingBase = OkHttpClient.Builder()
            .addInterceptor {
                attempts.incrementAndGet()
                throw IOException("Simulated socket reset")
            }
            .build()

        val playerClient = buildPlayerOkHttpClient(
            baseClient = failingBase,
            headersProvider = { emptyMap() },
            userAgentProvider = { "PureStream" },
            retryDelayMs = 0L,
        )

        var threw = false
        try {
            playerClient.newCall(Request.Builder().url("https://cdn.example.invalid/video.mp4").build()).execute()
        } catch (_: IOException) {
            threw = true
        }
        assertTrue(threw)
        assertEquals(3, attempts.get())
    }

    @Test
    fun parsesQualityBadgesSizesHdrAndProxyHeaders() {
        val raw = """
            {
              "streams": [
                {
                  "name": "AddonFast 4K",
                  "title": "Movie.2024.2160p.REMUX.DoVi.HDR10+.HEVC.48.6 GB.mkv",
                  "url": "https://cdn.example.invalid/dl/secret_rd_token/movie.mkv?key=SUPERSECRET",
                  "behaviorHints": {
                    "proxyHeaders": {
                      "Authorization": "Bearer abc123",
                      "Referer": "https://ref.example/"
                    }
                  },
                  "subtitles": [
                    { "id": "s1", "lang": "en", "url": "https://subs.example/en.ass" },
                    { "id": "s2", "lang": "es", "url": "https://subs.example/es.srt" }
                  ]
                },
                {
                  "name": "AddonFast HD",
                  "title": "Movie.2024.1080p.WEB-DL.x264.4.2 GB.mp4",
                  "url": "https://cdn.example.invalid/hd.mp4"
                }
              ]
            }
        """.trimIndent()

        val streams = StremioJsonParser.parseStreams(rawJson = raw, addonId = 1L, addonName = "FastAddon")
        assertEquals(2, streams.size)

        val remux = streams[0]
        assertTrue("2160p" in remux.qualityTags)
        assertTrue("Dolby Vision" in remux.qualityTags)
        assertTrue("HEVC" in remux.qualityTags)
        assertTrue("REMUX" in remux.qualityTags)
        assertTrue(remux.qualityTags.any { it.contains("48.6 GB") })
        assertTrue(remux.resolutionRank >= 2160)
        assertTrue(remux.hasHdrOrDv)
        assertTrue((remux.parsedSizeBytes ?: 0L) > 40_000_000_000L)
        assertEquals("Bearer abc123", remux.requestHeaders["Authorization"])
        assertEquals("https://ref.example/", remux.requestHeaders["Referer"])
        assertEquals(2, remux.subtitles.size)

        val hd = streams[1]
        assertTrue("1080p" in hd.qualityTags)
        assertTrue("WEB-DL" in hd.qualityTags)
        assertTrue("AVC" in hd.qualityTags)
        assertEquals(1080, hd.resolutionRank)
        assertTrue(remux.resolutionRank > hd.resolutionRank)
    }

    @Test
    fun masksUrlsAndApiKeysEverywhere() {
        val leak = "Failed https://torrentio.strem.fun/realdebrid=MYSECRET/manifest.json?apikey=XYZ123&token=TOK999 magnet:?xt=urn:btih:1234"
        val masked = StremioUrlUtils.maskSensitiveText(leak)
        assertFalse(masked.contains("torrentio.strem.fun"))
        assertFalse(masked.contains("MYSECRET"))
        assertFalse(masked.contains("XYZ123"))
        assertFalse(masked.contains("TOK999"))
        assertFalse(masked.contains("urn:btih:1234"))

        val errorSanitized = StremioUrlUtils.sanitizeErrorMessage(
            IOException("GET https://private-addon.example/rd_key=ABCD/stream.json failed"),
            domain = "private-addon.example",
        )
        assertFalse(errorSanitized.contains("ABCD"))
        assertFalse(errorSanitized.contains("https://"))
    }
}
