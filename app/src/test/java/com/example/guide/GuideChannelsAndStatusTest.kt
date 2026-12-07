package com.example.guide

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollTo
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
import com.example.playlists.PlaylistsScreen
import com.example.playlists.PlaylistsViewModel
import com.example.playlists.data.M3uStreamParser
import com.example.playlists.data.PlaylistRepository
import com.example.playlists.data.XtreamClient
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
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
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
class GuideChannelsAndStatusTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var channelRepository: ChannelRepository
    private lateinit var guideSettingsRepository: GuideSettingsRepository
    private lateinit var guideRepository: GuideRepository
    private lateinit var playlistRepository: PlaylistRepository
    private val capturedLogs = mutableListOf<Pair<String, String>>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        channelRepository = ChannelRepository(database.channelDao())
        guideSettingsRepository = GuideSettingsRepository(context)
        capturedLogs.clear()

        val now = System.currentTimeMillis()
        val xmltvStart = java.text.SimpleDateFormat("yyyyMMddHHmmss Z", java.util.Locale.US)
            .format(java.util.Date(now - 600_000L))
        val xmltvStop = java.text.SimpleDateFormat("yyyyMMddHHmmss Z", java.util.Locale.US)
            .format(java.util.Date(now + 1_800_000L))

        val mockXmltv = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="alpha.news">
                <display-name>Alpha News</display-name>
              </channel>
              <programme start="$xmltvStart" stop="$xmltvStop" channel="alpha.news">
                <title>Breaking News</title>
                <desc>Live coverage</desc>
              </programme>
            </tv>
        """.trimIndent()

        val okHttpClient = OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(mockXmltv.toResponseBody("application/xml".toMediaType()))
                    .build()
            })
            .build()

        guideRepository = GuideRepository(
            database = database,
            okHttpClient = okHttpClient,
            guideSettingsRepository = guideSettingsRepository,
            guideLogger = { tag, msg -> capturedLogs.add(tag to msg) },
        )
        playlistRepository = PlaylistRepository(
            database = database,
            okHttpClient = okHttpClient,
            m3uStreamParser = M3uStreamParser(),
            xtreamClient = XtreamClient(okHttpClient),
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `guide lists all channels without guide data and reloads automatically after playlist import`() {
        val viewModel = GuideViewModel(
            appContext = context,
            channelRepository = channelRepository,
            guideRepository = guideRepository,
            guideSettingsRepository = guideSettingsRepository,
        )
        assertFalse(viewModel.uiState.value.matchedOnly)

        val tvFocusRegistry = TvFocusRegistry()
        val tvFocusMemory = TvFocusMemory()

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

        // With truly zero channels in DB, No Channels Yet appears initially
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("guide_empty_no_channels_title")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("guide_empty_no_channels_title").assertIsDisplayed()

        // Now insert playlist + channels WITHOUT any guide data/matches
        val chIds = runBlocking {
            val playlistId = database.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "No Guide Playlist",
                    type = PlaylistType.M3U.name,
                    m3uUrl = "https://example.invalid/live.m3u",
                ),
            )
            database.channelDao().insertChannels(
                listOf(
                    ChannelEntity(
                        playlistId = playlistId,
                        name = "Channel One",
                        groupTitle = "General",
                        streamUrl = "https://example.invalid/1.m3u8",
                        sortOrder = 0,
                    ),
                    ChannelEntity(
                        playlistId = playlistId,
                        name = "Channel Two",
                        groupTitle = "General",
                        streamUrl = "https://example.invalid/2.m3u8",
                        sortOrder = 1,
                    ),
                ),
            )
            database.channelDao().getGuideOrderedChannelsPage("", false, limit = 10, offset = 0)
                .map { it.id }
        }

        // Guide automatically detects the imported channels and displays them with "No program info"
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("guide_channel_cell_${chIds[0]}")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("guide_empty_no_channels_title").assertDoesNotExist()
        composeRule.onNodeWithTag("guide_channel_cell_${chIds[0]}").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_channel_cell_${chIds[1]}").assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodesWithText("No program info").fetchSemanticsNodes().isNotEmpty(),
        )

        // Turn ON "Only channels with guide" when nothing matches -> shows turn-off prompt & button
        viewModel.onToggleMatchedOnly()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("guide_turn_off_matched_only_button")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("guide_empty_no_channels_title").assertDoesNotExist()
        composeRule.onNodeWithTag("guide_empty_matched_only_text")
            .assertTextEquals("No channels with guide data yet. Turn this off to see all channels")

        // Click button to switch it off -> all channels return
        composeRule.onNodeWithTag("guide_turn_off_matched_only_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("guide_channel_cell_${chIds[0]}")
                .fetchSemanticsNodes().isNotEmpty()
        }
        assertFalse(viewModel.uiState.value.matchedOnly)
    }

    @Test
    fun `playlists Guide status displays domain only, counts, error, refresh button and manual URL field`() {
        val playlistId = runBlocking {
            val id = database.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Xtream Pack",
                    type = PlaylistType.XTREAM.name,
                    serverUrl = "http://secret-epg-host.example.com:8080",
                    username = "alice_private",
                    password = "super_secret_password",
                    channelCount = 3,
                    autoEpgUrl = "http://secret-epg-host.example.com:8080/xmltv.php?username=alice_private&password=super_secret_password",
                    epgLastUpdatedAt = 1_765_000_000_000L,
                    epgProgramCount = 2,
                    epgLastError = "Timed out downloading TV Guide.",
                ),
            )
            database.channelDao().insertChannels(
                listOf(
                    ChannelEntity(
                        playlistId = id,
                        name = "Alpha News",
                        groupTitle = "News",
                        streamUrl = "http://secret-epg-host.example.com:8080/live/1.m3u8",
                        sortOrder = 0,
                        matchedGuidePlaylistId = id,
                        matchedGuideChannelId = "alpha.news",
                    ),
                    ChannelEntity(
                        playlistId = id,
                        name = "Beta Sports",
                        groupTitle = "Sports",
                        streamUrl = "http://secret-epg-host.example.com:8080/live/2.m3u8",
                        sortOrder = 1,
                        matchedGuidePlaylistId = id,
                        matchedGuideChannelId = "beta.sports",
                    ),
                    ChannelEntity(
                        playlistId = id,
                        name = "Gamma Unmatched",
                        groupTitle = "Movies",
                        streamUrl = "http://secret-epg-host.example.com:8080/live/3.m3u8",
                        sortOrder = 2,
                    ),
                ),
            )
            val now = System.currentTimeMillis()
            database.guideDao().insertProgrammes(
                listOf(
                    ProgrammeEntity(
                        playlistId = id,
                        channelXmltvId = "alpha.news",
                        title = "Show 1",
                        description = "",
                        category = "",
                        startTimeMs = now,
                        endTimeMs = now + 1000L,
                    ),
                    ProgrammeEntity(
                        playlistId = id,
                        channelXmltvId = "beta.sports",
                        title = "Show 2",
                        description = "",
                        category = "",
                        startTimeMs = now,
                        endTimeMs = now + 1000L,
                    ),
                ),
            )
            id
        }

        val viewModel = PlaylistsViewModel(
            playlistRepository = playlistRepository,
            guideRepository = guideRepository,
        )

        composeRule.setContent {
            PureStreamTheme(isTvMode = true) {
                val tvState = TvModeState(
                    isSystemTv = false,
                    isForcedTvMode = true,
                    safeHorizontalMargin = 24.dp,
                    safeVerticalMargin = 16.dp,
                )
                CompositionLocalProvider(LocalTvModeState provides tvState) {
                    PlaylistsScreen(
                        viewModel = viewModel,
                        onNavigateBack = {},
                    )
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("playlist_guide_status_$playlistId")
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("playlist_guide_status_$playlistId").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("playlist_guide_status_dialog")
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("guide_status_url_value")
            .assertTextEquals("Found • secret-epg-host.example.com")
        composeRule.onNodeWithTag("guide_status_programs_value").assertTextEquals("2")
        composeRule.onNodeWithTag("guide_status_matched_value").assertTextEquals("2 / 3")
        composeRule.onNodeWithTag("guide_status_error_value")
            .assertTextContains("Timed out downloading TV Guide.")
        composeRule.onNodeWithTag("guide_status_refresh_button").assertIsDisplayed()
        composeRule.onNodeWithTag("guide_status_manual_url_input")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("guide_status_save_url_button")
            .performScrollTo()
            .assertIsDisplayed()

        // Ensure credentials & full URL path never appear anywhere in the dialog UI
        assertTrue(
            composeRule.onAllNodesWithText("alice_private", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            composeRule.onAllNodesWithText("super_secret_password", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )
        assertTrue(
            composeRule.onAllNodesWithText("xmltv.php", substring = true)
                .fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun `guide import logs PureStreamGuide metrics without URLs or credentials`() = runTest {
        val playlistId = database.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "My Private Provider",
                type = PlaylistType.M3U.name,
                m3uUrl = "https://private-m3u.example.com/list.m3u",
                customEpgUrl = "https://guide-cdn.example.com/private/epg.xml?username=bob_secret&password=secret_pw",
            ),
        )
        database.channelDao().insertChannels(
            listOf(
                ChannelEntity(
                    playlistId = playlistId,
                    tvgId = "alpha.news",
                    name = "Alpha News",
                    groupTitle = "News",
                    streamUrl = "https://stream.example.com/alpha.m3u8",
                    sortOrder = 0,
                ),
                ChannelEntity(
                    playlistId = playlistId,
                    tvgId = "unmatched.ch",
                    name = "Other TV",
                    groupTitle = "News",
                    streamUrl = "https://stream.example.com/other.m3u8",
                    sortOrder = 1,
                ),
            ),
        )

        val result = guideRepository.refreshAllGuides()
        assertTrue(result.isSuccess)
        assertEquals(1, result.getOrNull())

        val pureStreamLogs = capturedLogs.filter { it.first == "PureStreamGuide" }.map { it.second }
        assertTrue("Expected PureStreamGuide logs to be emitted", pureStreamLogs.isNotEmpty())
        assertTrue(pureStreamLogs.any { it.contains("download size=") && it.contains("bytes") })
        assertTrue(pureStreamLogs.any { it.contains("parsed programs=1") })
        assertTrue(pureStreamLogs.any { it.contains("Matched channels: 1 of 2") })

        for (entry in pureStreamLogs) {
            assertFalse("Log must never contain http URLs: $entry", entry.contains("http", ignoreCase = true))
            assertFalse("Log must never contain guide host: $entry", entry.contains("guide-cdn.example.com", ignoreCase = true))
            assertFalse("Log must never contain username: $entry", entry.contains("bob_secret", ignoreCase = true))
            assertFalse("Log must never contain password: $entry", entry.contains("secret_pw", ignoreCase = true))
        }
    }
}
