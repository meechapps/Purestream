package com.example.guide.data

import com.example.core.database.ChannelMatchCandidate
import com.example.core.database.GuideChannelEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChannelMatcherTest {

    @Test
    fun resolve_matchesByTvgIdExactAndCaseInsensitive() {
        val guideChannels = listOf(
            GuideChannelEntity(
                playlistId = 1L,
                xmltvId = "espn.us",
                displayName = "ESPN",
                normalizedName = normalizeChannelName("ESPN"),
            ),
            GuideChannelEntity(
                playlistId = 1L,
                xmltvId = "bbc1.uk",
                displayName = "BBC One",
                normalizedName = normalizeChannelName("BBC One"),
            ),
        )
        val matcher = ChannelMatcher(guideChannels)

        // Exact match
        val candidate1 = ChannelMatchCandidate(
            id = 101L,
            playlistId = 1L,
            tvgId = "espn.us",
            tvgName = "",
            name = "My Custom ESPN Name",
            manualGuideChannelId = "",
            matchedGuidePlaylistId = 0L,
            matchedGuideChannelId = "",
        )
        val match1 = matcher.resolve(candidate1)
        assertNotNull(match1)
        assertEquals("espn.us", match1?.guideChannelId)

        // Case-insensitive tvg-id match
        val candidate2 = ChannelMatchCandidate(
            id = 102L,
            playlistId = 1L,
            tvgId = "BBC1.UK",
            tvgName = "",
            name = "BBC 1",
            manualGuideChannelId = "",
            matchedGuidePlaylistId = 0L,
            matchedGuideChannelId = "",
        )
        val match2 = matcher.resolve(candidate2)
        assertNotNull(match2)
        assertEquals("bbc1.uk", match2?.guideChannelId)
    }

    @Test
    fun resolve_prefersSamePlaylistWhenTvgIdMatchesAcrossPlaylists() {
        val guideChannels = listOf(
            GuideChannelEntity(
                playlistId = 1L,
                xmltvId = "discovery.global",
                displayName = "Discovery Playlist 1",
                normalizedName = "discovery",
            ),
            GuideChannelEntity(
                playlistId = 2L,
                xmltvId = "discovery.global",
                displayName = "Discovery Playlist 2",
                normalizedName = "discovery",
            ),
        )
        val matcher = ChannelMatcher(guideChannels)

        val candidatePlaylist2 = ChannelMatchCandidate(
            id = 200L,
            playlistId = 2L,
            tvgId = "discovery.global",
            tvgName = "",
            name = "Discovery Channel",
            manualGuideChannelId = "",
            matchedGuidePlaylistId = 0L,
            matchedGuideChannelId = "",
        )
        val resolved = matcher.resolve(candidatePlaylist2)
        assertNotNull(resolved)
        assertEquals(2L, resolved?.guidePlaylistId)
        assertEquals("discovery.global", resolved?.guideChannelId)
    }

    @Test
    fun resolve_manualOverrideTakesPrecedenceOverTvgId() {
        val guideChannels = listOf(
            GuideChannelEntity(
                playlistId = 1L,
                xmltvId = "auto.channel",
                displayName = "Auto Channel",
                normalizedName = "auto channel",
            ),
            GuideChannelEntity(
                playlistId = 1L,
                xmltvId = "manual.override",
                displayName = "Manual Picked Channel",
                normalizedName = "manual picked channel",
            ),
        )
        val matcher = ChannelMatcher(guideChannels)

        val candidate = ChannelMatchCandidate(
            id = 300L,
            playlistId = 1L,
            tvgId = "auto.channel",
            tvgName = "",
            name = "Some Channel",
            manualGuideChannelId = "manual.override",
            matchedGuidePlaylistId = 0L,
            matchedGuideChannelId = "",
        )
        val resolved = matcher.resolve(candidate)
        assertNotNull(resolved)
        assertEquals("manual.override", resolved?.guideChannelId)
    }

    @Test
    fun resolve_fallsBackToNormalizedNameWhenTvgIdMissing() {
        val guideChannels = listOf(
            GuideChannelEntity(
                playlistId = 1L,
                xmltvId = "cnn.hd",
                displayName = "CNN International",
                normalizedName = normalizeChannelName("CNN International"),
            ),
        )
        val matcher = ChannelMatcher(guideChannels)

        // Candidate with country prefix and resolution tags in brackets
        val candidate = ChannelMatchCandidate(
            id = 400L,
            playlistId = 1L,
            tvgId = "",
            tvgName = "",
            name = "US: CNN International [FHD]",
            manualGuideChannelId = "",
            matchedGuidePlaylistId = 0L,
            matchedGuideChannelId = "",
        )
        val resolved = matcher.resolve(candidate)
        assertNotNull(resolved)
        assertEquals("cnn.hd", resolved?.guideChannelId)
    }

    @Test
    fun resolve_returnsNullWhenNoMatch() {
        val guideChannels = listOf(
            GuideChannelEntity(
                playlistId = 1L,
                xmltvId = "sport.golf",
                displayName = "Golf Channel",
                normalizedName = "golf channel",
            ),
        )
        val matcher = ChannelMatcher(guideChannels)

        val candidate = ChannelMatchCandidate(
            id = 500L,
            playlistId = 1L,
            tvgId = "unknown.id",
            tvgName = "",
            name = "Cooking Network",
            manualGuideChannelId = "",
            matchedGuidePlaylistId = 0L,
            matchedGuideChannelId = "",
        )
        val resolved = matcher.resolve(candidate)
        assertNull(resolved)
    }
}
