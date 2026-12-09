package com.example.guide

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.AppDatabase
import com.example.core.database.ChannelEntity
import com.example.core.database.GuideChannelEntity
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistType
import com.example.core.database.ProgrammeEntity
import com.example.guide.data.GuideRepository
import com.example.live.data.ChannelRepository
import com.example.settings.data.GuideSettingsRepository
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalTvFocusMemory
import com.example.ui.theme.LocalTvFocusRegistry
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamTheme
import com.example.ui.theme.TvFocusMemory
import com.example.ui.theme.TvFocusRegistry
import com.example.ui.theme.TvModeState
import com.example.ui.theme.rememberAdaptiveLayoutInfo
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h540dp")
class GuideNowPlayingAndTouchSelectionTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var channelRepository: ChannelRepository
    private lateinit var guideSettingsRepository: GuideSettingsRepository
    private lateinit var guideRepository: GuideRepository

    private var ch1Id: Long = 0L
    private var ch2Id: Long = 0L
    private var ch3Id: Long = 0L
    private var prog1NowId: Long = 0L
    private var prog2NowId: Long = 0L
    private var prog2NextId: Long = 0L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        channelRepository = ChannelRepository(database.channelDao())
        guideSettingsRepository = GuideSettingsRepository(context)
        guideRepository = GuideRepository(
            database = database,
            okHttpClient = OkHttpClient(),
            guideSettingsRepository = guideSettingsRepository,
        )

        runBlocking {
            val playlistId = database.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Test TV",
                    type = PlaylistType.M3U.name,
                    m3uUrl = "https://example.invalid/live.m3u",
                ),
            )
            database.channelDao().insertChannels(
                listOf(
                    ChannelEntity(
                        playlistId = playlistId,
                        name = "Alpha News",
                        groupTitle = "News",
                        streamUrl = "https://example.invalid/alpha.m3u8",
                        sortOrder = 0,
                        matchedGuidePlaylistId = playlistId,
                        matchedGuideChannelId = "alpha.news",
                        lastWatchedAt = 1000L,
                    ),
                    ChannelEntity(
                        playlistId = playlistId,
                        name = "Beta Sports",
                        groupTitle = "Sports",
                        streamUrl = "https://example.invalid/beta.m3u8",
                        sortOrder = 1,
                        matchedGuidePlaylistId = playlistId,
                        matchedGuideChannelId = "beta.sports",
                        lastWatchedAt = 5000L,
                    ),
                    ChannelEntity(
                        playlistId = playlistId,
                        name = "Gamma Unmatched",
                        groupTitle = "Movies",
                        streamUrl = "https://example.invalid/gamma.m3u8",
                        sortOrder = 2,
                        lastWatchedAt = 0L,
                    ),
                ),
            )
            val inserted = database.channelDao().getGuideOrderedChannelsPage("", false, limit = 10, offset = 0)
            ch1Id = inserted[0].id
            ch2Id = inserted[1].id
            ch3Id = inserted[2].id

            database.guideDao().insertGuideChannels(
                listOf(
                    GuideChannelEntity(playlistId, "alpha.news", "Alpha News", "alphanews"),
                    GuideChannelEntity(playlistId, "beta.sports", "Beta Sports", "betasports"),
                ),
            )

            val now = System.currentTimeMillis()
            database.guideDao().insertProgrammes(
                listOf(
                    ProgrammeEntity(
                        playlistId = playlistId,
                        channelXmltvId = "alpha.news",
                        title = "Morning Headlines",
                        description = "Live global coverage.",
                        category = "News",
                        startTimeMs = now - 600_000L,
                        endTimeMs = now + 1_200_000L,
                    ),
                    ProgrammeEntity(
                        playlistId = playlistId,
                        channelXmltvId = "beta.sports",
                        title = "Champions Live",
                        description = "Main match broadcast in HD.",
                        category = "Sports",
                        startTimeMs = now - 600_000L,
                        endTimeMs = now + 1_800_000L,
                    ),
                    ProgrammeEntity(
                        playlistId = playlistId,
                        channelXmltvId = "beta.sports",
                        title = "Post-Match Analysis",
                        description = "Highlights and commentary.",
                        category = "Sports",
                        startTimeMs = now + 1_800_000L,
                        endTimeMs = now + 3_600_000L,
                    ),
                ),
            )
            val progs = database.guideDao().getProgrammesForPlaylistChannelsInWindow(
                playlistId = playlistId,
                channelXmltvIds = listOf("alpha.news", "beta.sports"),
                windowStartMs = now - 3_600_000L,
                windowEndMs = now + 7_200_000L,
            )
            prog1NowId = progs.first { it.title == "Morning Headlines" }.id
            prog2NowId = progs.first { it.title == "Champions Live" }.id
            prog2NextId = progs.first { it.title == "Post-Match Analysis" }.id
        }
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun advanceUi() {
        repeat(4) {
            composeRule.mainClock.advanceTimeBy(40)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun touchTaps_setSelectionState_updateInfoPanelAndNowPlayingMarker_andShowNoGuideDetails() {
        composeRule.mainClock.autoAdvance = false
        val viewModel = GuideViewModel(
            appContext = context,
            channelRepository = channelRepository,
            guideRepository = guideRepository,
            guideSettingsRepository = guideSettingsRepository,
        )

        composeRule.setContent {
            PureStreamTheme(isTvMode = false) {
                val wideInfo = rememberAdaptiveLayoutInfo(960.dp, 540.dp)
                val touchState = TvModeState(
                    isSystemTv = false,
                    isForcedTvMode = false,
                    safeHorizontalMargin = 0.dp,
                    safeVerticalMargin = 0.dp,
                )
                CompositionLocalProvider(
                    LocalAdaptiveLayoutInfo provides wideInfo,
                    LocalTvModeState provides touchState,
                    LocalTvFocusRegistry provides TvFocusRegistry(),
                    LocalTvFocusMemory provides TvFocusMemory(),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        GuideScreen(
                            viewModel = viewModel,
                            onChannelClick = {},
                            onNavigateToPlaylists = {},
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.mainClock.advanceTimeByFrame()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("guide_program_cell_$prog1NowId")
                .fetchSemanticsNodes().isNotEmpty()
        }
        advanceUi()

        // Before previewing any channel, no now-playing marker exists
        composeRule.onNodeWithTag("guide_now_playing_bar_$ch1Id", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("guide_now_playing_equalizer_$ch1Id", useUnmergedTree = true).assertDoesNotExist()

        // Tap Alpha News airing programme in touch mode
        composeRule.onNodeWithTag("guide_program_cell_$prog1NowId").performClick()
        advanceUi()

        assertEquals(ch1Id, viewModel.uiState.value.focusedChannelId)
        assertEquals(prog1NowId, viewModel.uiState.value.focusedProgramme?.id)
        assertEquals(GuideSelectionTarget.PROGRAMME_CELL, viewModel.uiState.value.focusedSelectionTarget)
        assertEquals(ch1Id, viewModel.uiState.value.previewChannelId)

        // Info panel immediately reflects Alpha News airing-now programme
        composeRule.onNodeWithTag("guide_info_title").assertTextEquals("Morning Headlines")
        composeRule.onNodeWithTag("guide_info_time").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_info_progress").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_info_remaining").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_info_description").assertTextEquals("Live global coverage.")
        composeRule.onNodeWithTag("guide_info_group_name").assertTextEquals("News")

        // Now-playing marker appears on Alpha News
        composeRule.onNodeWithTag("guide_now_playing_bar_$ch1Id", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guide_now_playing_equalizer_$ch1Id", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guide_focused_row_marker_$ch1Id", useUnmergedTree = true).assertIsDisplayed()

        // Tap unmatched Gamma channel cell in touch mode
        composeRule.onNodeWithTag("guide_channel_cell_$ch3Id").performClick()
        advanceUi()

        assertEquals(ch3Id, viewModel.uiState.value.focusedChannelId)
        assertNull(viewModel.uiState.value.focusedProgramme)
        assertEquals(GuideSelectionTarget.CHANNEL_CELL, viewModel.uiState.value.focusedSelectionTarget)
        assertEquals(ch3Id, viewModel.uiState.value.previewChannelId)

        // Info panel shows channel name, group, Live label, and long-press OK fix-match hint
        composeRule.onNodeWithTag("guide_info_title").assertTextEquals("Gamma Unmatched")
        composeRule.onNodeWithTag("guide_info_group_name").assertTextEquals("Movies")
        composeRule.onNodeWithTag("guide_info_live_label").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_info_description")
            .assertTextEquals("No program info for this channel. Long-press OK to fix the guide match.")

        // Now-playing marker moved from Alpha News to Gamma Unmatched
        composeRule.onNodeWithTag("guide_now_playing_bar_$ch1Id", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("guide_now_playing_equalizer_$ch1Id", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("guide_now_playing_bar_$ch3Id", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guide_now_playing_equalizer_$ch3Id", useUnmergedTree = true).assertIsDisplayed()

        // Stopping preview removes now-playing marker
        composeRule.runOnUiThread { viewModel.releasePreviewPlayer() }
        advanceUi()
        composeRule.onNodeWithTag("guide_now_playing_bar_$ch3Id", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("guide_now_playing_equalizer_$ch3Id", useUnmergedTree = true).assertDoesNotExist()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun dpadActivation_setsAiringNowInfoImmediately_andKeepsNowPlayingMarkerWhenMovingFocus() {
        composeRule.mainClock.autoAdvance = false
        val viewModel = GuideViewModel(
            appContext = context,
            channelRepository = channelRepository,
            guideRepository = guideRepository,
            guideSettingsRepository = guideSettingsRepository,
        )
        lateinit var focusManager: FocusManager

        composeRule.setContent {
            PureStreamTheme(isTvMode = true) {
                val wideInfo = rememberAdaptiveLayoutInfo(960.dp, 540.dp)
                val tvState = TvModeState(
                    isSystemTv = false,
                    isForcedTvMode = true,
                    safeHorizontalMargin = 24.dp,
                    safeVerticalMargin = 16.dp,
                )
                focusManager = LocalFocusManager.current
                CompositionLocalProvider(
                    LocalAdaptiveLayoutInfo provides wideInfo,
                    LocalTvModeState provides tvState,
                    LocalTvFocusRegistry provides TvFocusRegistry(),
                    LocalTvFocusMemory provides TvFocusMemory(),
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        GuideScreen(
                            viewModel = viewModel,
                            onChannelClick = {},
                            onNavigateToPlaylists = {},
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.mainClock.advanceTimeByFrame()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            composeRule.onAllNodesWithTag("guide_program_cell_$prog2NowId")
                .fetchSemanticsNodes().isNotEmpty()
        }
        advanceUi()

        // Initial focus lands on Beta Sports airing-now programme
        composeRule.onNodeWithTag("guide_program_cell_$prog2NowId").assertIsFocused()

        // Move Right to future show "Post-Match Analysis" on Beta Sports
        composeRule.runOnUiThread { focusManager.moveFocus(FocusDirection.Right) }
        advanceUi()
        composeRule.onNodeWithTag("guide_program_cell_$prog2NextId").assertIsFocused()
        composeRule.onNodeWithTag("guide_info_title").assertTextEquals("Post-Match Analysis")

        // First OK on Beta Sports immediately sets info panel to airing-now "Champions Live" & starts preview
        composeRule.onNodeWithTag("guide_program_cell_$prog2NextId").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        advanceUi()

        assertEquals(ch2Id, viewModel.uiState.value.previewChannelId)
        assertEquals(prog2NowId, viewModel.uiState.value.focusedProgramme?.id)
        composeRule.onNodeWithTag("guide_info_title").assertTextEquals("Champions Live")
        composeRule.onNodeWithTag("guide_info_progress").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_now_playing_bar_$ch2Id", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guide_now_playing_equalizer_$ch2Id", useUnmergedTree = true).assertIsDisplayed()

        // Move focus Up to Alpha News -> info panel follows focus, now-playing marker stays on Beta Sports
        composeRule.runOnUiThread { focusManager.moveFocus(FocusDirection.Up) }
        advanceUi()
        composeRule.onNodeWithTag("guide_info_title").assertTextEquals("Morning Headlines")
        composeRule.onNodeWithTag("guide_now_playing_bar_$ch2Id", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guide_now_playing_equalizer_$ch2Id", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guide_now_playing_bar_$ch1Id", useUnmergedTree = true).assertDoesNotExist()

        // Move focus Down twice to Gamma Unmatched -> info panel shows Live & fix-match hint, marker stays on Beta Sports
        composeRule.runOnUiThread { focusManager.moveFocus(FocusDirection.Down) }
        advanceUi()
        composeRule.runOnUiThread { focusManager.moveFocus(FocusDirection.Down) }
        advanceUi()

        composeRule.onNodeWithTag("guide_info_title").assertTextEquals("Gamma Unmatched")
        composeRule.onNodeWithTag("guide_info_group_name").assertTextEquals("Movies")
        composeRule.onNodeWithTag("guide_info_live_label").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_info_description")
            .assertTextEquals("No program info for this channel. Long-press OK to fix the guide match.")
        composeRule.onNodeWithTag("guide_now_playing_bar_$ch2Id", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("guide_now_playing_equalizer_$ch2Id", useUnmergedTree = true).assertIsDisplayed()
    }
}
