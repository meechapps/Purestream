package com.example.command

import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CommandParserTest {

    private val parser = CommandParser()

    @Test
    fun parseUri_supportsPlaySearchOpenAndFavorites() {
        val play = parser.parseUriString("iptvplayer://play/channel?name=ESPN")
        assertEquals(
            ParseOutcome.Parsed(AppCommand.PlayChannel(channelName = "ESPN")),
            play,
        )

        val search = parser.parseUriString("iptvplayer://search?q=hockey")
        assertEquals(
            ParseOutcome.Parsed(AppCommand.Search(query = "hockey")),
            search,
        )

        val guide = parser.parseUriString("iptvplayer://open/guide")
        assertEquals(
            ParseOutcome.Parsed(AppCommand.OpenScreen(AppScreenTarget.GUIDE)),
            guide,
        )

        val favorites = parser.parseUriString("iptvplayer://favorites")
        assertEquals(
            ParseOutcome.Parsed(AppCommand.OpenScreen(AppScreenTarget.FAVORITES)),
            favorites,
        )
    }

    @Test
    fun parseUri_rejectsCredentialsInUriOrIntentExtras() {
        val userInfoUri = parser.parseUriString("iptvplayer://user:pass@play/channel?name=ESPN")
        assertTrue(userInfoUri is ParseOutcome.Rejected)

        val queryCreds = parser.parseUriString("iptvplayer://open/live?password=secret")
        assertTrue(queryCreds is ParseOutcome.Rejected)

        val intentWithCreds = Intent(Intent.ACTION_VIEW, Uri.parse("iptvplayer://open/live")).apply {
            putExtra("token", "abc123")
        }
        assertTrue(parser.parseIntent(intentWithCreds) is ParseOutcome.Rejected)
    }

    @Test
    fun parseUri_failsSafelyOnUnknownCommands() {
        val unknownHost = parser.parseUriString("iptvplayer://unknown/path")
        assertTrue(unknownHost is ParseOutcome.Unsupported)

        val unknownScheme = parser.parseUriString("https://example.com/live")
        assertTrue(unknownScheme is ParseOutcome.Unsupported)

        val missingQuery = parser.parseUriString("iptvplayer://search")
        assertTrue(missingQuery is ParseOutcome.Unsupported)
    }
}
