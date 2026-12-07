package com.example.guide

import android.app.Application
import android.content.Context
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.PureStreamApp
import com.example.addons.data.AddonRepository
import com.example.addons.data.StremioHttpClient
import com.example.core.database.AppDatabase
import com.example.core.database.ChannelEntity
import com.example.core.database.GuideChannelEntity
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistType
import com.example.core.database.ProgrammeEntity
import com.example.guide.data.GuideRepository
import com.example.live.data.ChannelRepository
import com.example.navigation.PureStreamAppShell
import com.example.navigation.TopLevelDestination
import com.example.search.SearchFilter
import com.example.search.SearchScreen
import com.example.search.SearchViewModel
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
import com.example.vod.data.VodPlaybackSessionStore
import com.example.vod.data.VodRepository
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
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h540dp")
class GuideTvRedesignTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var channelRepository: ChannelRepository
    private lateinit var guideSettingsRepository: GuideSettingsRepository
    private lateinit var guideRepository: GuideRepository
    private lateinit var vodRepository: VodRepository

    private var ch1Id: Long = 0L
    private var ch2Id: Long = 0L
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
        val okHttpClient = OkHttpClient()
        guideRepository = GuideRepository(
            database = database,
            okHttpClient = okHttpClient,
            guideSettingsRepository = guideSettingsRepository,
        )
        val stremioClient = StremioHttpClient(okHttpClient)
        val addonRepo = AddonRepository(database.addonDao(), stremioClient, context)
        vodRepository = VodRepository(
            addonRepository = addonRepo,
            httpClient = stremioClient,
            vodLibraryDao = database.vodLibraryDao(),
            playbackSessionStore = VodPlaybackSessionStore(),
            providerVodRepository = null,
        )

        runBlocking {
            val playlistId = database.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "TV Pack",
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
                        isFavorite = false,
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
                        isFavorite = true,
                        lastWatchedAt = 5000L, // Last watched!
                    ),
                ),
            )
            val inserted = database.channelDao().getGuideOrderedChannelsPage("", false, limit = 10, offset = 0)
            ch1Id = inserted[0].id
            ch2Id = inserted[1].id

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

    @Test
    fun `top level destinations include Search and mark only Guide as immersive`() {
        assertTrue(TopLevelDestination.entries.contains(TopLevelDestination.SEARCH))
        assertTrue(TopLevelDestination.GUIDE.isImmersiveOnTv)
        assertFalse(TopLevelDestination.LIVE.isImmersiveOnTv)
        assertFalse(TopLevelDestination.VOD.isImmersiveOnTv)
        assertFalse(TopLevelDestination.SEARCH.isImmersiveOnTv)
        assertFalse(TopLevelDestination.SETTINGS.isImmersiveOnTv)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `TV Guide hides removed toolbar, focuses last-watched current show, and opens Options panel on Menu`() {
        val viewModel = GuideViewModel(
            appContext = context,
            channelRepository = channelRepository,
            guideRepository = guideRepository,
            guideSettingsRepository = guideSettingsRepository,
        )
        val tvFocusRegistry = TvFocusRegistry()
        val tvFocusMemory = TvFocusMemory()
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
                    LocalTvFocusRegistry provides tvFocusRegistry,
                    LocalTvFocusMemory provides tvFocusMemory,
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
            composeRule.onAllNodesWithTag("guide_program_cell_$prog2NowId")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // Removed toolbar controls must not exist
        composeRule.onNodeWithTag("guide_search_input").assertDoesNotExist()
        composeRule.onNodeWithTag("guide_filter_matched_chip").assertDoesNotExist()
        composeRule.onNodeWithTag("guide_prev_window_button").assertDoesNotExist()
        composeRule.onNodeWithTag("guide_jump_to_now_button").assertDoesNotExist()
        composeRule.onNodeWithTag("guide_next_window_button").assertDoesNotExist()
        composeRule.onNodeWithTag("guide_refresh_button").assertDoesNotExist()

        // Top hero preview & info panel are displayed
        composeRule.onNodeWithTag("guide_preview_window").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_info_title").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_info_favorite_star").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_info_group_name").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_focused_datetime").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_now_line").assertIsDisplayed()

        // Initial focus lands on last-watched channel's (Beta Sports) currently airing show
        composeRule.onNodeWithTag("guide_program_cell_$prog2NowId").assertIsFocused()
        composeRule.onNodeWithTag("guide_info_title").assertTextEquals("Champions Live")
        composeRule.onNodeWithTag("guide_focused_row_marker_$ch2Id", useUnmergedTree = true)
            .assertIsDisplayed()

        // Move Right to next programme on Beta Sports
        composeRule.runOnUiThread {
            focusManager.moveFocus(FocusDirection.Right)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guide_program_cell_$prog2NextId").assertIsFocused()

        // Press Menu key to open Options panel
        composeRule.onNodeWithTag("guide_program_cell_$prog2NextId").performKeyInput {
            pressKey(Key.Menu)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("guide_options_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_option_jump_to_now").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_option_refresh").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_option_group").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_option_matched_only").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_option_favorite").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_option_fix_match").assertIsDisplayed()

        // Open group picker and select Favorites
        composeRule.onNodeWithTag("guide_option_group").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guide_group_choice_favorites").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("guide_channel_cell_$ch2Id")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // Alpha News (non-favorite) is filtered out; Beta Sports (favorite) remains
        composeRule.onNodeWithTag("guide_channel_row_$ch1Id").assertDoesNotExist()
        composeRule.onNodeWithTag("guide_channel_cell_$ch2Id").assertIsDisplayed()
    }

    @Test
    fun `immersive Guide slides sidebar out, reveals sidebar on Back with Guide focused, and navigates to Search`() {
        val appContainer = ApplicationProvider.getApplicationContext<PureStreamApp>().container
        composeRule.setContent {
            PureStreamTheme(isTvMode = true) {
                val wideInfo = rememberAdaptiveLayoutInfo(960.dp, 540.dp)
                val tvState = TvModeState(
                    isSystemTv = false,
                    isForcedTvMode = true,
                    safeHorizontalMargin = 24.dp,
                    safeVerticalMargin = 16.dp,
                )
                CompositionLocalProvider(
                    LocalAdaptiveLayoutInfo provides wideInfo,
                    LocalTvModeState provides tvState,
                ) {
                    PureStreamAppShell(appContainer = appContainer)
                }
            }
        }
        composeRule.waitForIdle()

        // Sidebar is initially visible on Live TV with Guide & Search items
        composeRule.onNodeWithTag("tv_collapsing_nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_guide").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_search").assertIsDisplayed()

        // Select Guide -> sidebar slides out of view
        composeRule.onNodeWithTag("nav_tab_guide").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("guide_open_playlists_button")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guide_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_collapsing_nav_rail").assertDoesNotExist()

        // Press Back -> sidebar returns with focus on Guide item
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("tv_collapsing_nav_rail").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("guide_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_collapsing_nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("nav_tab_guide").assertIsFocused()

        // Select Search -> navigates to Search screen and keeps sidebar visible
        composeRule.onNodeWithTag("nav_tab_search").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("search_screen").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search_screen").assertIsDisplayed()
        composeRule.onNodeWithTag("tv_collapsing_nav_rail").assertIsDisplayed()
    }

    @Test
    fun `SearchScreen searches channels and guide with filter chips`() {
        val searchViewModel = SearchViewModel(
            channelRepository = channelRepository,
            guideRepository = guideRepository,
            guideSettingsRepository = guideSettingsRepository,
            vodRepository = vodRepository,
        )
        var clickedChannelId: Long? = null

        composeRule.setContent {
            PureStreamTheme(isTvMode = true) {
                SearchScreen(
                    viewModel = searchViewModel,
                    onChannelClick = { clickedChannelId = it },
                    onOpenVodDetails = { _, _ -> },
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("search_filter_all").assertIsDisplayed()
        composeRule.onNodeWithTag("search_filter_channels").assertIsDisplayed()
        composeRule.onNodeWithTag("search_filter_guide").assertIsDisplayed()
        composeRule.onNodeWithTag("search_filter_vod").assertIsDisplayed()

        // Query matching "Champions" (programme) and "Beta" (channel) via ViewModel query update
        searchViewModel.onQueryChange("Beta")
        searchViewModel.submitSearch()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("search_result_channel_$ch2Id").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("search_result_channel_$ch2Id").assertIsDisplayed()

        // Clicking the channel result launches player callback
        composeRule.onNodeWithTag("search_result_channel_$ch2Id").performClick()
        assertEquals(ch2Id, clickedChannelId)

        // Filter to Guide only hides channel cards
        searchViewModel.selectFilter(SearchFilter.GUIDE)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("search_result_channel_$ch2Id").assertDoesNotExist()
    }
}
