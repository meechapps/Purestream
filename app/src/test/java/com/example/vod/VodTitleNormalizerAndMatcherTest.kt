package com.example.vod

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.addons.data.StremioMetaDetails
import com.example.core.database.AppDatabase
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistType
import com.example.core.database.ProviderVodItemEntity
import com.example.core.database.ProviderVodMediaType
import com.example.vod.data.ProviderVodMatcher
import com.example.vod.data.VodMatchStrategy
import com.example.vod.data.VodTitleNormalizer
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VodTitleNormalizerAndMatcherTest {
    private lateinit var database: AppDatabase
    private lateinit var matcher: ProviderVodMatcher
    private var playlistId: Long = 0L

    @Before
    fun setUp() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        matcher = ProviderVodMatcher(database.providerVodDao())
        playlistId = database.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Test Xtream",
                type = PlaylistType.XTREAM.name,
                serverUrl = "http://provider.example.com:8080",
                username = "u",
                password = "p",
            ),
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun normalizerStripsAccentsTagsAndYear() {
        assertEquals(
            "amelie",
            VodTitleNormalizer.normalizeTitle("Amélie (2001) [1080p]"),
        )
        assertEquals(
            "duneparttwo",
            VodTitleNormalizer.normalizeTitle("Dune: Part Two [4K HDR] (2024)"),
        )
        assertEquals("2024", VodTitleNormalizer.extractYear("2024-03-01", "Dune"))
        assertEquals("1999", VodTitleNormalizer.extractYear("", "The Matrix (1999)"))
        assertEquals("tt15239678", VodTitleNormalizer.normalizeImdbId("TT15239678"))
        assertEquals("693134", VodTitleNormalizer.normalizeTmdbId("tmdb:693134"))
    }

    @Test
    fun matcherPrioritizesImdbThenTmdbThenNormalizedTitleAndYear() = runTest {
        database.providerVodDao().insertItems(
            listOf(
                ProviderVodItemEntity(
                    playlistId = playlistId,
                    mediaType = ProviderVodMediaType.MOVIE,
                    remoteId = "101",
                    title = "Dune Parte Dos [4K] (2024)",
                    normalizedTitle = VodTitleNormalizer.normalizeTitle("Dune Parte Dos [4K] (2024)"),
                    year = "2024",
                    imdbId = "tt15239678",
                    tmdbId = "693134",
                ),
                ProviderVodItemEntity(
                    playlistId = playlistId,
                    mediaType = ProviderVodMediaType.MOVIE,
                    remoteId = "102",
                    title = "The Batman [HD]",
                    normalizedTitle = VodTitleNormalizer.normalizeTitle("The Batman [HD]"),
                    year = "2022",
                    tmdbId = "414906",
                ),
                ProviderVodItemEntity(
                    playlistId = playlistId,
                    mediaType = ProviderVodMediaType.MOVIE,
                    remoteId = "103",
                    title = "Dune (1984)",
                    normalizedTitle = VodTitleNormalizer.normalizeTitle("Dune (1984)"),
                    year = "1984",
                ),
            ),
        )

        val imdbMatch = matcher.findMatch(
            mediaType = "movie",
            metaId = "tt15239678",
            details = StremioMetaDetails(
                id = "tt15239678",
                type = "movie",
                name = "Dune: Part Two",
                year = "2024",
                imdbId = "tt15239678",
            ),
        )
        assertNotNull(imdbMatch)
        assertEquals("101", imdbMatch!!.item.remoteId)
        assertEquals(VodMatchStrategy.IMDB_ID, imdbMatch.strategy)

        val tmdbMatch = matcher.findMatch(
            mediaType = "movie",
            metaId = "tmdb:414906",
            details = StremioMetaDetails(
                id = "tmdb:414906",
                type = "movie",
                name = "Different Localized Title",
                tmdbId = "414906",
            ),
        )
        assertNotNull(tmdbMatch)
        assertEquals("102", tmdbMatch!!.item.remoteId)
        assertEquals(VodMatchStrategy.TMDB_ID, tmdbMatch.strategy)

        val titleYearMatch = matcher.findMatch(
            mediaType = "movie",
            metaId = "other:999",
            details = StremioMetaDetails(
                id = "other:999",
                type = "movie",
                name = "Dune",
                year = "1984",
            ),
        )
        assertNotNull(titleYearMatch)
        assertEquals("103", titleYearMatch!!.item.remoteId)
        assertEquals(VodMatchStrategy.TITLE_AND_YEAR, titleYearMatch.strategy)

        val conflictingYearMatch = matcher.findMatch(
            mediaType = "movie",
            metaId = "other:1000",
            details = StremioMetaDetails(
                id = "other:1000",
                type = "movie",
                name = "Dune",
                year = "2021",
            ),
        )
        assertNull(conflictingYearMatch)
    }
}
