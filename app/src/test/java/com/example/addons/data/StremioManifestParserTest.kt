package com.example.addons.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StremioManifestParserTest {

    @Test
    fun parsesManifestWithMixedResourcesAndCatalogExtras() {
        val raw = """
            {
              "id": "org.example.catalogaddon",
              "version": "2.4.1",
              "name": "Example Media Addon",
              "description": "Provides catalogs, details, streams and subtitles",
              "types": ["movie", "series"],
              "idPrefixes": ["tt", "kitsu:"],
              "resources": [
                "catalog",
                {
                  "name": "meta",
                  "types": ["movie", "series"],
                  "idPrefixes": ["tt"]
                },
                {
                  "name": "stream",
                  "types": ["movie", "series"]
                },
                "subtitles"
              ],
              "catalogs": [
                {
                  "type": "movie",
                  "id": "top",
                  "name": "Top Movies",
                  "extra": [
                    { "name": "genre", "options": ["Action", "Comedy"], "isRequired": false },
                    { "name": "search", "isRequired": false },
                    { "name": "skip", "isRequired": false }
                  ]
                },
                {
                  "type": "series",
                  "id": "search_only",
                  "name": "Search Series",
                  "extra": [
                    { "name": "search", "isRequired": true }
                  ]
                }
              ]
            }
        """.trimIndent()

        val manifest = StremioJsonParser.parseManifest(raw)

        assertEquals("org.example.catalogaddon", manifest.id)
        assertEquals("Example Media Addon", manifest.name)
        assertEquals("2.4.1", manifest.version)
        assertEquals(listOf("movie", "series"), manifest.types)
        assertEquals(listOf("tt", "kitsu:"), manifest.idPrefixes)
        assertEquals(listOf("catalog", "meta", "stream", "subtitles"), manifest.supportedResourceNames)

        assertEquals(2, manifest.catalogs.size)
        val topMovies = manifest.catalogs[0]
        assertTrue(topMovies.supportsSearch)
        assertTrue(topMovies.supportsSkip)
        assertFalse(topMovies.hasRequiredExtra)
        assertEquals(listOf("Action", "Comedy"), topMovies.genreOptions)

        val searchOnly = manifest.catalogs[1]
        assertTrue(searchOnly.hasRequiredExtra)
        assertTrue(searchOnly.supportsSearch)
    }

    @Test
    fun parsesStreamsWithProxyHeadersSubtitlesAndTorrents() {
        val raw = """
            {
              "streams": [
                {
                  "name": "AddonFast",
                  "title": "Sample.Movie.2024.1080p.WEB-DL.HEVC",
                  "url": "https://cdn.example.net/video/1080.mp4",
                  "behaviorHints": {
                    "proxyHeaders": {
                      "request": {
                        "Referer": "https://referer.example.net/",
                        "User-Agent": "CustomAgent/1.0"
                      }
                    }
                  },
                  "subtitles": [
                    { "id": "en", "lang": "eng", "url": "https://subs.example.net/en.vtt" }
                  ]
                },
                {
                  "name": "WebPage",
                  "title": "Open in browser",
                  "externalUrl": "https://watch.example.net/item/1"
                },
                {
                  "name": "P2P",
                  "title": "Sample 4K HDR",
                  "infoHash": "0123456789abcdef0123456789abcdef01234567",
                  "fileIdx": 0
                }
              ]
            }
        """.trimIndent()

        val streams = StremioJsonParser.parseStreams(rawJson = raw, addonId = 7L, addonName = "TestAddon")
        assertEquals(3, streams.size)

        val direct = streams[0]
        assertTrue(direct.isDirectPlayable)
        assertFalse(direct.isTorrentOnly)
        assertEquals("https://referer.example.net/", direct.requestHeaders["Referer"])
        assertEquals("CustomAgent/1.0", direct.requestHeaders["User-Agent"])
        assertEquals(1, direct.subtitles.size)
        assertTrue("1080p" in direct.qualityTags)
        assertTrue("HEVC" in direct.qualityTags)
        assertTrue("WEB-DL" in direct.qualityTags)

        val external = streams[1]
        assertTrue(external.isExternalOnly)
        assertFalse(external.isDirectPlayable)

        val torrent = streams[2]
        assertTrue(torrent.isTorrentOnly)
        assertFalse(torrent.isDirectPlayable)
        assertEquals(0, torrent.fileIdx)
    }

    @Test
    fun normalizesStremioLinksAndExtractsDomainOnly() {
        assertEquals(
            "https://my-addon.example.org/secret-token-abc/manifest.json",
            StremioUrlUtils.normalizeManifestUrl("stremio://my-addon.example.org/secret-token-abc/manifest.json"),
        )
        assertEquals(
            "https://my-addon.example.org/manifest.json",
            StremioUrlUtils.normalizeManifestUrl("https://my-addon.example.org/"),
        )
        assertEquals(
            "my-addon.example.org",
            StremioUrlUtils.extractDomainOnly("stremio://www.my-addon.example.org/very-secret-key-999/manifest.json"),
        )
        assertEquals(
            "https://v3-cinemeta.strem.io/manifest.json",
            StremioUrlUtils.normalizeManifestUrl(AddonRepository.BUILTIN_CINEMETA_MANIFEST_URL),
        )
        assertEquals(
            "v3-cinemeta.strem.io",
            StremioUrlUtils.extractDomainOnly(AddonRepository.BUILTIN_CINEMETA_MANIFEST_URL),
        )
    }
}
