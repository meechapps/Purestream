package com.example.streaming

import com.example.addons.data.MagnetUriParser
import com.example.addons.data.StremioJsonParser
import com.example.addons.data.StremioStream
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class TorrentStreamingUnitTest {

    // ---- StreamingServerUrlUtils ----

    @Test
    fun normalizeServerUrl_addsSchemeAndDefaultPort11470() {
        assertEquals(
            "http://192.168.1.50:11470",
            StreamingServerUrlUtils.normalizeServerUrl("192.168.1.50"),
        )
        assertEquals(
            "http://192.168.1.50:11470",
            StreamingServerUrlUtils.normalizeServerUrl("http://192.168.1.50/"),
        )
        assertEquals(
            "http://192.168.1.50:12470",
            StreamingServerUrlUtils.normalizeServerUrl("http://192.168.1.50:12470/"),
        )
        assertEquals(
            "https://media.local",
            StreamingServerUrlUtils.normalizeServerUrl("https://media.local/"),
        )
    }

    @Test
    fun extractHostOnly_and_redactUrls_hideSchemePortAndMagnet() {
        assertEquals(
            "192.168.1.50",
            StreamingServerUrlUtils.extractHostOnly("http://192.168.1.50:11470"),
        )
        val raw = "Failed connecting to http://192.168.1.50:11470/abc/create for magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567"
        val redacted = StreamingServerUrlUtils.redactUrls(raw, "http://192.168.1.50:11470")
        assertFalse(redacted.contains("11470"))
        assertFalse(redacted.contains("magnet:?"))
        assertTrue(redacted.contains("192.168.1.50"))
    }

    // ---- MagnetUriParser & StremioJsonParser & Stream Ordering ----

    @Test
    fun parseMagnet_supportsHexAndBase32TrackersAndSelectOnly() {
        val hexHash = "a1b2c3d4e5f60718293a4b5c6d7e8f9012345678"
        val hexUri = "magnet:?xt=urn:btih:$hexHash&dn=Big%20Buck%20Bunny&tr=udp%3A%2F%2Ftracker.example.org%3A6969%2Fannounce&tr=https%3A%2F%2Ftr.example.com%2Fannounce&so=2"
        val parsedHex = MagnetUriParser.parseMagnet(hexUri)
        assertNotNull(parsedHex)
        assertEquals(hexHash, parsedHex!!.infoHash)
        assertEquals(2, parsedHex.fileIdx)
        assertEquals("Big Buck Bunny", parsedHex.displayName)
        assertEquals(
            listOf(
                "tracker:udp://tracker.example.org:6969/announce",
                "tracker:https://tr.example.com/announce",
            ),
            parsedHex.sources,
        )

        // Base32 encoded "0123456789abcdef0123456789abcdef01234567" -> GAYTEMZUGU3DOOBZHA4DMMZUGAZTEMZUGU3DOOBZ (wait use standard base32 for 20 bytes of '0'..'19' or ABCDEFGHIJKLMNOPQRSTUVWXYZ234567)
        val base32Uri = "magnet:?xt=urn:btih:MFRGGZDFMZTWQ2LKNNWG23TPOBYXE43UOV3HO3LOMRSQ====".replace("=", "")
        // 32 Base32 chars: 32 * 5 = 160 bits = 20 bytes
        val valid32 = "magnet:?xt=urn:btih:JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP"
        val parsedB32 = MagnetUriParser.parseMagnet(valid32)
        assertNotNull(parsedB32)
        assertEquals(40, parsedB32!!.infoHash.length)
        assertTrue(parsedB32.infoHash.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun parseStreams_detectsTorrentVariantsAndOrdersDirectFirst() {
        val rawJson = """
            {
              "streams": [
                {
                  "name": "Torrentio\n4K",
                  "title": "Movie.2024.2160p.mkv",
                  "infoHash": "0123456789abcdef0123456789abcdef01234567",
                  "fileIdx": 1,
                  "sources": ["tracker:udp://tracker.opentrackr.org:1337/announce"],
                  "behaviorHints": {
                    "filename": "Movie.2024.2160p.mkv"
                  }
                },
                {
                  "name": "BEP53",
                  "title": "Sample HTTP with so",
                  "url": "http://127.0.0.1:11470/fedcba9876543210fedcba9876543210fedcba98/stream?so=3"
                },
                {
                  "name": "Direct CDN",
                  "title": "Direct 1080p",
                  "url": "https://cdn.example.com/movie.mp4"
                },
                {
                  "name": "Browser",
                  "title": "Watch externally",
                  "externalUrl": "https://example.org/watch"
                }
              ]
            }
        """.trimIndent()

        val parsed = StremioJsonParser.parseStreams(rawJson, addonId = 7L, addonName = "TestAddon")
        assertEquals(4, parsed.size)

        val torrentByHash = parsed[0]
        assertTrue(torrentByHash.isTorrentStream)
        assertFalse(torrentByHash.isDirectPlayable)
        assertEquals("Movie.2024.2160p.mkv", torrentByHash.filename)
        assertEquals(listOf("tracker:udp://tracker.opentrackr.org:1337/announce"), torrentByHash.sources)
        assertEquals(1, torrentByHash.streamSortPriority)

        val bep53Stream = parsed[1]
        assertTrue(bep53Stream.isTorrentStream)
        assertFalse(bep53Stream.isDirectPlayable)
        assertEquals("fedcba9876543210fedcba9876543210fedcba98", bep53Stream.torrentSpec?.infoHash)
        assertEquals(3, bep53Stream.torrentSpec?.fileIdx)
        assertEquals(1, bep53Stream.streamSortPriority)

        val directStream = parsed[2]
        assertTrue(directStream.isDirectPlayable)
        assertFalse(directStream.isTorrentStream)
        assertEquals(0, directStream.streamSortPriority)

        val externalStream = parsed[3]
        assertTrue(externalStream.isExternalOnly)
        assertEquals(2, externalStream.streamSortPriority)

        val sorted = parsed.sortedBy { it.streamSortPriority }
        assertEquals("Direct CDN", sorted[0].name)
        assertEquals("Torrentio\n4K", sorted[1].name)
        assertEquals("BEP53", sorted[2].name)
        assertEquals("Browser", sorted[3].name)
    }

    // ---- StreamingServerClient payload, URL building & strict schema/error handling ----

    @Test
    fun buildCreatePayloadJson_matchesStremioCoreSchema() {
        val client = StreamingServerClient(OkHttpClient())
        val hash = "0123456789ABCDEF0123456789ABCDEF01234567"
        val jsonStr = client.buildCreatePayloadJson(
            infoHash = hash,
            sources = listOf(
                "dht:${hash.lowercase()}",
                "tracker:udp://tracker.opentrackr.org:1337/announce",
                "tracker:https://example.org/announce",
            ),
        )
        val obj = Json.parseToJsonElement(jsonStr).jsonObject
        val torrent = obj["torrent"]!!.jsonObject
        val peerSearch = obj["peerSearch"]!!.jsonObject
        val sources = peerSearch["sources"]!!.jsonArray.map { it.jsonPrimitive.content }

        assertEquals(hash.lowercase(), torrent["infoHash"]!!.jsonPrimitive.content)
        assertEquals(40, peerSearch["min"]!!.jsonPrimitive.intOrNull)
        assertEquals(200, peerSearch["max"]!!.jsonPrimitive.intOrNull)
        assertEquals(
            listOf(
                "dht:${hash.lowercase()}",
                "tracker:udp://tracker.opentrackr.org:1337/announce",
                "tracker:https://example.org/announce",
            ),
            sources,
        )
        assertEquals(
            "http://192.168.1.50:11470/${hash.lowercase()}/2",
            client.buildStreamPlaybackUrl("http://192.168.1.50:11470/", hash, 2),
        )
    }

    @Test
    fun clientEndpoints_happyPath_settingsNetworkDeviceCreateStatsRemove() = runTest {
        val requests = mutableListOf<Pair<String, String>>()
        val fakeOkHttp = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val path = req.url.encodedPath
                    val method = req.method
                    val bodyText = req.body?.let { body ->
                        val buffer = Buffer()
                        body.writeTo(buffer)
                        buffer.readUtf8()
                    }.orEmpty()
                    requests += "$method $path" to bodyText

                    val jsonBody = when {
                        method == "GET" && path == "/settings" ->
                            """{"options":[],"values":{"serverVersion":"4.20.8"}}"""
                        method == "GET" && path == "/network-info" ->
                            """{"availableInterfaces":["192.168.1.50","127.0.0.1"]}"""
                        method == "GET" && path == "/device-info" ->
                            """{"availableHardwareAccelerations":["vaapi","nvenc"]}"""
                        method == "POST" && path == "/0123456789abcdef0123456789abcdef01234567/create" ->
                            """{"infoHash":"0123456789abcdef0123456789abcdef01234567","name":"Show","files":[{"idx":0,"name":"ep1.mkv","path":"Show/ep1.mkv","length":104857600}]}"""
                        method == "GET" && path == "/0123456789abcdef0123456789abcdef01234567/0/stats.json" ->
                            """{"peers":12,"swarmSize":45,"downloadSpeed":2048000,"uploadSpeed":10000,"downloaded":5242880,"streamLen":104857600,"streamProgress":0.05,"warmedUp":true}"""
                        method == "GET" && path == "/0123456789abcdef0123456789abcdef01234567/remove" ->
                            """{"removed":true}"""
                        else -> "{}"
                    }
                    jsonResponse(req, 200, jsonBody)
                },
            )
            .build()

        val client = StreamingServerClient(fakeOkHttp)
        val base = "http://192.168.1.50:11470"

        val info = client.fetchServerInfo(base)
        assertEquals("4.20.8", info.serverVersion)
        assertEquals(listOf("192.168.1.50", "127.0.0.1"), info.networkInterfaces)
        assertEquals(listOf("vaapi", "nvenc"), info.hardwareAccelerations)

        val hash = "0123456789abcdef0123456789abcdef01234567"
        val created = client.createTorrent(base, hash, listOf("tracker:udp://t.org:6969"))
        assertEquals(1, created.files.size)
        assertEquals(0, created.files[0].index)
        assertEquals("ep1.mkv", created.files[0].name)

        val stats = client.fetchStats(base, hash, 0)
        assertEquals(12, stats.peers)
        assertEquals(45, stats.swarmSize)
        assertEquals(2048000L, stats.downloadSpeedBytesPerSec)
        assertEquals(5, stats.bufferedPercent)
        assertTrue(stats.warmedUp)

        client.removeTorrent(base, hash)

        assertTrue(requests.any { it.first == "GET /settings" })
        assertTrue(requests.any { it.first == "GET /network-info" })
        assertTrue(requests.any { it.first == "GET /device-info" })
        assertTrue(requests.any { it.first == "POST /$hash/create" && it.second.contains("\"min\":40") })
        assertTrue(requests.any { it.first == "GET /$hash/0/stats.json" })
        assertTrue(requests.any { it.first == "GET /$hash/remove" })
    }

    @Test
    fun client_surfacesHttpErrorAndUnexpectedJsonShapeWithoutGuessing() = runTest {
        var nextCode = 500
        var nextBody = """{"error":"Engine failed to init"}"""
        val fakeOkHttp = OkHttpClient.Builder()
            .addInterceptor { chain -> jsonResponse(chain.request(), nextCode, nextBody) }
            .build()
        val client = StreamingServerClient(fakeOkHttp)
        val base = "http://192.168.1.50:11470"

        // 1. HTTP 500 with error message
        try {
            client.fetchServerInfo(base)
            fail("Expected HTTP error exception")
        } catch (ex: StreamingServerRequestException) {
            assertTrue(ex.summary.contains("HTTP 500"))
            assertTrue(ex.rawDetails.contains("Engine failed to init"))
        }

        // 2. Unexpected /settings shape (HTTP 200)
        nextCode = 200
        nextBody = """{"unexpectedKey":"abc"}"""
        try {
            client.fetchServerInfo(base)
            fail("Expected unexpected shape exception for /settings")
        } catch (ex: StreamingServerRequestException) {
            assertTrue(ex.summary.contains("/settings"))
            assertTrue(ex.rawDetails.contains("unexpectedKey"))
        }

        // 3. Unexpected /create missing files array
        nextBody = """{"infoHash":"0123456789abcdef0123456789abcdef01234567","items":[]}"""
        try {
            client.createTorrent(base, "0123456789abcdef0123456789abcdef01234567", emptyList())
            fail("Expected missing files array exception")
        } catch (ex: StreamingServerRequestException) {
            assertTrue(ex.rawDetails.contains("missing 'files' array"))
        }

        // 4. Unreachable IOException
        val failingOkHttp = OkHttpClient.Builder()
            .addInterceptor { throw IOException("Connection refused to $base") }
            .build()
        val unreachableClient = StreamingServerClient(failingOkHttp)
        try {
            unreachableClient.fetchServerInfo(base)
            fail("Expected unreachable exception")
        } catch (ex: StreamingServerRequestException) {
            assertTrue(ex.isUnreachable)
            assertFalse(ex.summary.contains("11470"))
        }
    }

    // ---- TorrentFileSelector ----

    @Test
    fun torrentFileSelector_picksExplicitHintEpisodeOrLargestNonSample() {
        val files = listOf(
            TorrentFileEntry(0, "README.txt", "README.txt", 1_024L),
            TorrentFileEntry(1, "sample.mkv", "Show/sample.mkv", 25_000_000L),
            TorrentFileEntry(2, "Show.S01E01.mkv", "Show/Show.S01E01.mkv", 450_000_000L),
            TorrentFileEntry(3, "Show.S01E02.mp4", "Show/Show.S01E02.mp4", 390_000_000L),
            TorrentFileEntry(4, "BonusFeature.mkv", "Show/BonusFeature.mkv", 600_000_000L),
        )

        // Explicit fileIdx wins
        assertEquals(2, TorrentFileSelector.pickFile(files, explicitFileIdx = 2).index)

        // Filename hint wins when explicitFileIdx is null
        assertEquals(3, TorrentFileSelector.pickFile(files, filenameHint = "Show.S01E02.mp4").index)

        // Series season + episode picks matching episode even though BonusFeature is larger
        assertEquals(3, TorrentFileSelector.pickFile(files, season = 1, episode = 2).index)

        // Movie (no season/episode) picks largest non-sample video file
        val movieFiles = listOf(
            TorrentFileEntry(0, "sample.mkv", "sample.mkv", 30_000_000L),
            TorrentFileEntry(1, "extras.mkv", "extras.mkv", 120_000_000L),
            TorrentFileEntry(2, "MainFeature.mkv", "MainFeature.mkv", 1_800_000_000L),
            TorrentFileEntry(3, "poster.jpg", "poster.jpg", 500_000L),
        )
        assertEquals(2, TorrentFileSelector.pickFile(movieFiles).index)

        // Unsupported archive-only torrent throws UnsupportedTorrentFilesException
        val archiveOnly = listOf(
            TorrentFileEntry(0, "movie.rar", "movie.rar", 1_000_000_000L),
            TorrentFileEntry(1, "movie.r00", "movie.r00", 1_000_000_000L),
        )
        try {
            TorrentFileSelector.pickFile(archiveOnly)
            fail("Expected UnsupportedTorrentFilesException")
        } catch (_: UnsupportedTorrentFilesException) {
            // expected
        }
    }

    private fun jsonResponse(request: Request, code: Int, body: String): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }
}
