package com.example.player

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.AppDatabase
import com.example.core.database.ChannelEntity
import com.example.core.database.GuideChannelEntity
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistGroupOverrideEntity
import com.example.core.database.PlaylistType
import com.example.core.database.ProgrammeEntity
import com.example.guide.data.GuideRepository
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.live.data.ChannelRepository
import com.example.live.data.FAVORITES_GROUP_KEY
import com.example.live.data.RECENTS_GROUP_KEY
import com.example.settings.AppearanceSettingsScreen
import com.example.settings.AppearanceSettingsViewModel
import com.example.settings.data.AppearanceSettingsRepository
import com.example.settings.data.DEFAULT_SIDE_PANEL_OPACITY_PERCENT
import com.example.settings.data.GuideRowSize
import com.example.settings.data.GuideSettingsRepository
import com.example.settings.data.PlaybackSettingsRepository
import com.example.settings.data.snapSidePanelOpacityPercent
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalSidePanelAlpha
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h540dp")
class PlayerDoubleSidePanelAndAppearanceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var appearanceSettingsRepository: AppearanceSettingsRepository
    private lateinit var guideSettingsRepository: GuideSettingsRepository
    private lateinit var playbackSettingsRepository: PlaybackSettingsRepository
    private lateinit var channelRepository: ChannelRepository
    private lateinit var guideRepository: GuideRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        appearanceSettingsRepository = AppearanceSettingsRepository(context)
        guideSettingsRepository = GuideSettingsRepository(context)
        playbackSettingsRepository = PlaybackSettingsRepository(context)
        channelRepository = ChannelRepository(database.channelDao())
        guideRepository = GuideRepository(
            database = database,
            okHttpClient = OkHttpClient(),
            guideSettingsRepository = guideSettingsRepository,
        )

        runBlocking {
            appearanceSettingsRepository.setSidePanelOpacityPercent(DEFAULT_SIDE_PANEL_OPACITY_PERCENT)
            val playlistId = database.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Test TV",
                    type = PlaylistType.M3U.name,
                    m3uUrl = "http://example.invalid/playlist.m3u",
                ),
            )
            database.groupOverrideDao().insertOverrides(
                listOf(
                    PlaylistGroupOverrideEntity(
                        playlistId = playlistId,
                        originalGroupName = "Sports Raw",
                        customName = "Sports Renamed",
                        isEnabled = true,
                        sortOrder = 0,
                    ),
                    PlaylistGroupOverrideEntity(
                        playlistId = playlistId,
                        originalGroupName = "News",
                        customName = "News",
                        isEnabled = true,
                        sortOrder = 1,
                    ),
                    PlaylistGroupOverrideEntity(
                        playlistId = playlistId,
                        originalGroupName = "HiddenGroup",
                        customName = "HiddenGroup",
                        isEnabled = false,
                        sortOrder = 2,
                    ),
                ),
            )
            val now = System.currentTimeMillis()
            val c1 = ChannelEntity(
                playlistId = playlistId,
                name = "Sports One",
                groupTitle = "Sports Renamed",
                originalGroupTitle = "Sports Raw",
                streamUrl = "http://example.invalid/s1.ts",
                tvgId = "s1",
                matchedGuidePlaylistId = playlistId,
                matchedGuideChannelId = "s1",
                isFavorite = true,
                lastWatchedAt = now - 5_000L,
                sortOrder = 0,
            )
            val c2 = ChannelEntity(
                playlistId = playlistId,
                name = "News One",
                groupTitle = "News",
                originalGroupTitle = "News",
                streamUrl = "http://example.invalid/n1.ts",
                tvgId = "n1",
                matchedGuidePlaylistId = playlistId,
                matchedGuideChannelId = "n1",
                sortOrder = 1,
            )
            val c3 = ChannelEntity(
                playlistId = playlistId,
                name = "Hidden Ch",
                groupTitle = "HiddenGroup",
                originalGroupTitle = "HiddenGroup",
                streamUrl = "http://example.invalid/h1.ts",
                isGroupHidden = true,
                sortOrder = 2,
            )
            database.channelDao().insertChannels(listOf(c1, c2, c3))
            database.guideDao().insertGuideChannels(
                listOf(
                    GuideChannelEntity(
                        playlistId = playlistId,
                        xmltvId = "s1",
                        displayName = "Sports One",
                        normalizedName = "sportsone",
                    ),
                    GuideChannelEntity(
                        playlistId = playlistId,
                        xmltvId = "n1",
                        displayName = "News One",
                        normalizedName = "newsone",
                    ),
                ),
            )
            database.guideDao().insertProgrammes(
                listOf(
                    ProgrammeEntity(
                        playlistId = playlistId,
                        channelXmltvId = "s1",
                        title = "Live Match",
                        startTimeMs = now - 600_000L,
                        endTimeMs = now + 1_800_000L,
                    ),
                    ProgrammeEntity(
                        playlistId = playlistId,
                        channelXmltvId = "n1",
                        title = "Evening Report",
                        startTimeMs = now - 600_000L,
                        endTimeMs = now + 1_800_000L,
                    ),
                ),
            )
        }
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun snapOpacityPercent_enforcesBoundsAndFivePercentSteps() {
        assertEquals(30, snapSidePanelOpacityPercent(10))
        assertEquals(30, snapSidePanelOpacityPercent(30))
        assertEquals(85, snapSidePanelOpacityPercent(85))
        assertEquals(90, snapSidePanelOpacityPercent(88))
        assertEquals(100, snapSidePanelOpacityPercent(120))
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun appearanceScreen_supportsDpadSliderStepsAndLivePreview() {
        val viewModel = AppearanceSettingsViewModel(appearanceSettingsRepository)
        composeRule.setContent {
            PureStreamTheme(isTvMode = true) {
                val tvModeState = TvModeState(
                    isSystemTv = true,
                    safeHorizontalMargin = 24.dp,
                    safeVerticalMargin = 16.dp,
                )
                val adaptiveInfo = rememberAdaptiveLayoutInfo(960.dp, 540.dp)
                CompositionLocalProvider(
                    LocalTvModeState provides tvModeState,
                    LocalAdaptiveLayoutInfo provides adaptiveInfo,
                    LocalTvFocusMemory provides TvFocusMemory(),
                    LocalTvFocusRegistry provides TvFocusRegistry(),
                ) {
                    AppearanceSettingsScreen(
                        viewModel = viewModel,
                        onNavigateBack = {},
                    )
                }
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("appearance_opacity_value").assertTextEquals("85% opacity")
        composeRule.onNodeWithTag("appearance_preview_swatch").assertIsDisplayed()

        composeRule.onNodeWithTag("appearance_opacity_slider").performSemanticsAction(
            androidx.compose.ui.semantics.SemanticsActions.RequestFocus,
        )
        composeRule.onNodeWithTag("appearance_opacity_slider").assertIsFocused()
        composeRule.onNodeWithTag("appearance_opacity_slider").performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        waitForCondition { viewModel.settings.value.sidePanelOpacityPercent == 80 }
        assertEquals(80, viewModel.settings.value.sidePanelOpacityPercent)
        composeRule.onNodeWithTag("appearance_opacity_value").assertTextEquals("80% opacity")

        composeRule.onNodeWithTag("appearance_opacity_slider").assertIsFocused()
        composeRule.onNodeWithTag("appearance_opacity_slider").performKeyInput {
            pressKey(Key.DirectionRight)
        }
        waitForCondition { viewModel.settings.value.sidePanelOpacityPercent == 85 }
        assertEquals(85, viewModel.settings.value.sidePanelOpacityPercent)
        composeRule.onNodeWithTag("appearance_opacity_value").assertTextEquals("85% opacity")

        composeRule.onNodeWithTag("appearance_opacity_plus_button").performClick()
        waitForCondition { viewModel.settings.value.sidePanelOpacityPercent == 90 }
        assertEquals(90, viewModel.settings.value.sidePanelOpacityPercent)
        composeRule.onNodeWithTag("appearance_opacity_value").assertTextEquals("90% opacity")
    }

    private fun waitForCondition(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            composeRule.waitForIdle()
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            if (condition()) return
            Thread.sleep(50)
        }
        composeRule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
    }

    @Test
    fun playerDoubleSidePanel_honorsGroupOrderAndLoadsVisibleNowPlayingOnly() {
        val channels = runBlocking {
            database.channelDao().getChannelsPage(groupTitle = null, query = "", limit = 10, offset = 0)
        }
        val sportsChannel = channels.first { it.name == "Sports One" }
        val viewModel = PlayerViewModel(
            initialChannelId = sportsChannel.id,
            initialGroupKey = "Sports Renamed",
            initialVodSessionId = null,
            appContext = context,
            okHttpClient = OkHttpClient(),
            channelRepository = channelRepository,
            playbackSettingsRepository = playbackSettingsRepository,
            guideRepository = guideRepository,
            guideSettingsRepository = guideSettingsRepository,
        )

        try {
            val searchedGroups = runBlocking {
                database.channelDao().searchGroups("", 50)
            }
            viewModel.openDialog(PlayerDialogType.CHANNEL_LIST)
            composeRule.setContent {
                PureStreamTheme(isTvMode = true) {
                    val tvModeState = TvModeState(
                        isSystemTv = true,
                        safeHorizontalMargin = 24.dp,
                        safeVerticalMargin = 16.dp,
                    )
                    val adaptiveInfo = rememberAdaptiveLayoutInfo(960.dp, 540.dp)
                    CompositionLocalProvider(
                        LocalTvModeState provides tvModeState,
                        LocalAdaptiveLayoutInfo provides adaptiveInfo,
                        LocalTvFocusMemory provides TvFocusMemory(),
                        LocalTvFocusRegistry provides TvFocusRegistry(),
                        LocalSidePanelAlpha provides 0.85f,
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            val liveUiState by viewModel.uiState.collectAsStateWithLifecycle()
                            PlayerTvDoubleSidePanel(
                                uiState = liveUiState,
                                onGroupFocused = viewModel::onTvPanelGroupFocused,
                                onGroupSelected = viewModel::onTvPanelGroupSelected,
                                onSelectChannel = viewModel::selectChannelFromPanel,
                                onLoadMoreChannels = viewModel::loadMoreGroupChannels,
                                onVisibleChannelIdsChanged = viewModel::loadVisibleChannelNowNext,
                                onUserInteraction = viewModel::resetPanelAutoCloseTimer,
                                onDismiss = { viewModel.closeDialog(hideOverlay = true) },
                            )
                        }
                    }
                }
            }

            composeRule.waitUntil(timeoutMillis = 5_000L) {
                viewModel.uiState.value.channelListNowNext[sportsChannel.id]?.now?.title == "Live Match"
            }
            composeRule.onNodeWithTag("player_groups_panel").assertIsDisplayed()
            composeRule.onNodeWithTag("player_channels_panel").assertIsDisplayed()
            composeRule.onNodeWithTag("player_group_item_$FAVORITES_GROUP_KEY").assertIsDisplayed()
            composeRule.onNodeWithTag("player_group_item_$RECENTS_GROUP_KEY").assertIsDisplayed()
            composeRule.onNodeWithTag("player_group_item_$ALL_CHANNELS_GROUP_KEY").assertIsDisplayed()
            composeRule.onNodeWithTag("player_group_item_Sports Renamed").assertIsDisplayed()
            composeRule.onAllNodesWithText("Sports Renamed").assertCountEquals(2)
            composeRule.onNodeWithText("Live Match").assertIsDisplayed()
            assertTrue(searchedGroups.none { it.groupTitle == "HiddenGroup" })
            assertFalse(searchedGroups.any { it.groupTitle == "Sports Raw" })
        } finally {
            viewModel.player.release()
        }
    }

    @Test
    fun playerDoubleSidePanel_debouncesGroupFocusAndSwitchesChannelOnSelect() {
        val channels = runBlocking {
            database.channelDao().getChannelsPage(groupTitle = null, query = "", limit = 10, offset = 0)
        }
        val sportsChannel = channels.first { it.name == "Sports One" }
        val newsChannel = channels.first { it.name == "News One" }
        val viewModel = PlayerViewModel(
            initialChannelId = sportsChannel.id,
            initialGroupKey = "Sports Renamed",
            initialVodSessionId = null,
            appContext = context,
            okHttpClient = OkHttpClient(),
            channelRepository = channelRepository,
            playbackSettingsRepository = playbackSettingsRepository,
            guideRepository = guideRepository,
            guideSettingsRepository = guideSettingsRepository,
        )

        try {
            viewModel.openDialog(PlayerDialogType.CHANNEL_LIST)
            waitForMainLooperCondition {
                viewModel.uiState.value.groupChannels.any { it.id == sportsChannel.id }
            }

            // Focusing another group debounces ~250ms and updates browsedGroupKey without changing active playback
            viewModel.onTvPanelGroupFocused("News")
            assertEquals("News", viewModel.uiState.value.highlightedGroupKey)
            assertEquals("Sports Renamed", viewModel.uiState.value.browsedGroupKey)
            assertEquals(sportsChannel.id, viewModel.uiState.value.channel?.id)

            waitForMainLooperCondition {
                viewModel.uiState.value.browsedGroupKey == "News" &&
                    viewModel.uiState.value.groupChannels.any { it.id == newsChannel.id }
            }
            assertEquals("News", viewModel.uiState.value.browsedGroupKey)
            assertEquals(sportsChannel.id, viewModel.uiState.value.channel?.id)

            // Selecting a channel updates active channel & group and closes the double panel
            viewModel.selectChannelFromPanel(newsChannel.id)
            waitForMainLooperCondition {
                viewModel.uiState.value.channel?.id == newsChannel.id
            }
            assertEquals("News", viewModel.uiState.value.groupKey)
            assertEquals(PlayerDialogType.NONE, viewModel.uiState.value.activeDialog)
            assertFalse(viewModel.uiState.value.isOverlayVisible)
        } finally {
            viewModel.player.release()
        }
    }

    private fun waitForMainLooperCondition(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
            if (condition()) return
            Thread.sleep(20)
        }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
    }
}
