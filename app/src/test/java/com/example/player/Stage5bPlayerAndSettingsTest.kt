package com.example.player

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.TrackGroup
import androidx.test.core.app.ApplicationProvider
import com.example.R
import com.example.settings.data.BufferSizePreset
import com.example.settings.data.PlaybackSettingsRepository
import com.example.ui.theme.PureStreamTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage5bPlayerAndSettingsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun playbackSettingsPersistsHighBitrateBufferAndSubtitleLanguage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = PlaybackSettingsRepository(context)
        runBlocking {
            repo.setBufferSize(BufferSizePreset.LARGE_HIGH_BITRATE)
            repo.setPreferredSubtitleLanguage("es")
            val loaded = repo.getSettings()
            assertEquals(BufferSizePreset.LARGE_HIGH_BITRATE, loaded.bufferSize)
            assertEquals(60_000, loaded.bufferSize.minBufferMs)
            assertEquals(120_000, loaded.bufferSize.maxBufferMs)
            assertEquals("es", loaded.preferredSubtitleLanguage)
        }
    }

    @Test
    fun audioPickerDisplaysLanguageCodecChannelsAndMarksUnsupportedTracks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dummyFormat = Format.Builder().setSampleMimeType("audio/ac3").setLanguage("en").setChannelCount(6).build()
        val dummyGroup = TrackGroup(dummyFormat)

        val tracks = listOf(
            TrackOption(
                id = "a_0_0",
                label = "English (TrueHD • 7.1)",
                mediaTrackGroup = dummyGroup,
                trackIndex = 0,
                isSelected = false,
                isSupported = false,
                language = "English",
                codec = "TrueHD",
                channelCountText = "7.1",
            ),
            TrackOption(
                id = "a_0_1",
                label = "English (AAC • Stereo)",
                mediaTrackGroup = dummyGroup,
                trackIndex = 0,
                isSelected = true,
                isSupported = true,
                language = "English",
                codec = "AAC",
                channelCountText = "Stereo",
            ),
        )

        composeRule.setContent {
            PureStreamTheme {
                AudioTrackPickerDialog(
                    tracks = tracks,
                    onSelectTrack = {},
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("English • TrueHD • 7.1").assertIsDisplayed()
        composeRule.onNodeWithText("English • AAC • Stereo").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.player_track_unsupported_tag)).assertIsDisplayed()
    }

    @Test
    fun subtitlePickerShowsDelayControlsAndInvokesCallbacks() {
        var currentDelay = 0L
        composeRule.setContent {
            PureStreamTheme {
                SubtitleTrackPickerDialog(
                    tracks = emptyList(),
                    subtitlesDisabled = true,
                    subtitleDelayMs = currentDelay,
                    onSelectTrack = {},
                    onAdjustDelayMs = { delta -> currentDelay += delta },
                    onResetDelay = { currentDelay = 0L },
                    onDismiss = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("subtitle_delay_minus_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("subtitle_delay_plus_button").assertIsDisplayed().performClick()
        assertEquals(0L, currentDelay)
        composeRule.onNodeWithTag("subtitle_delay_plus_button").performClick()
        assertEquals(250L, currentDelay)
    }
}
