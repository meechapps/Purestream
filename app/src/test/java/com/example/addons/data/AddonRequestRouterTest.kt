package com.example.addons.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddonRequestRouterTest {

    private val manifest = StremioManifest(
        id = "com.example.router",
        name = "Router Test Addon",
        version = "1.0.0",
        types = listOf("movie", "series"),
        idPrefixes = listOf("tt"),
        resources = listOf(
            StremioResourceSpec(name = "catalog"),
            StremioResourceSpec(name = "meta", types = listOf("movie"), idPrefixes = listOf("tt")),
            StremioResourceSpec(name = "stream", types = listOf("movie", "series"), idPrefixes = listOf("tt", "custom:")),
            StremioResourceSpec(name = "subtitles", types = listOf("movie", "series"), idPrefixes = listOf("tt")),
        ),
        catalogs = listOf(
            StremioCatalogSpec(type = "movie", id = "popular", name = "Popular"),
            StremioCatalogSpec(type = "series", id = "shows", name = "Shows"),
        ),
    )

    @Test
    fun routesByResourceTypeAndIdPrefix() {
        assertTrue(AddonRequestRouter.supportsResource(manifest, "stream", "series", "tt1234567:1:2"))
        assertTrue(AddonRequestRouter.supportsResource(manifest, "stream", "movie", "custom:99"))
        assertFalse(AddonRequestRouter.supportsResource(manifest, "stream", "anime", "tt1234567"))
        assertFalse(AddonRequestRouter.supportsResource(manifest, "stream", "movie", "tmdb:555"))

        // Meta explicitly overrides types to ["movie"], so series should not route to this addon
        assertTrue(AddonRequestRouter.supportsResource(manifest, "meta", "movie", "tt1234567"))
        assertFalse(AddonRequestRouter.supportsResource(manifest, "meta", "series", "tt1234567"))

        assertTrue(AddonRequestRouter.supportsCatalog(manifest, "movie", "popular"))
        assertFalse(AddonRequestRouter.supportsCatalog(manifest, "movie", "nonexistent"))
    }

    @Test
    fun buildsStremioProtocolUrlsCorrectly() {
        val base = "https://addon.example.com/tok123"
        assertEquals(
            "https://addon.example.com/tok123/catalog/movie/popular.json",
            AddonRequestRouter.buildCatalogUrl(base, "movie", "popular"),
        )
        assertEquals(
            "https://addon.example.com/tok123/catalog/movie/popular/genre=Sci-Fi&skip=20.json",
            AddonRequestRouter.buildCatalogUrl(
                base,
                "movie",
                "popular",
                linkedMapOf("genre" to "Sci-Fi", "skip" to "20"),
            ),
        )
        assertEquals(
            "https://addon.example.com/tok123/meta/movie/tt1234567.json",
            AddonRequestRouter.buildMetaUrl(base, "movie", "tt1234567"),
        )
        assertEquals(
            "https://addon.example.com/tok123/stream/series/tt1234567%3A1%3A2.json",
            AddonRequestRouter.buildStreamUrl(base, "series", "tt1234567:1:2"),
        )
        assertEquals(
            "https://addon.example.com/tok123/subtitles/series/tt1234567%3A1%3A2.json",
            AddonRequestRouter.buildSubtitlesUrl(base, "series", "tt1234567:1:2"),
        )
    }
}
