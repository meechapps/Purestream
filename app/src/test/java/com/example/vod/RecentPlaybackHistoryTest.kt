package com.example.vod

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.addons.data.AddonRepository
import com.example.addons.data.StremioHttpClient
import com.example.core.database.AddonEntity
import com.example.core.database.AppDatabase
import com.example.core.database.VodLibraryEntity
import com.example.ui.theme.PureStreamTheme
import com.example.vod.data.VodPlaybackLaunchSpec
import com.example.vod.data.VodPlaybackSessionStore
import com.example.vod.data.VodRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h640dp")
class RecentPlaybackHistoryTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var vodRepository: VodRepository
    private lateinit var addonRepository: AddonRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                val body = when {
                    url.contains("/catalog/") -> """{"metas":[{"id":"tt999","type":"movie","name":"Catalog Movie","poster":""}]}"""
                    url.contains("/meta/series/tt777") -> {
                        """
                        {
                          "meta": {
                            "id": "tt777",
                            "type": "series",
                            "name": "Deep Space Nine",
                            "year": "1993",
                            "videos": [
                              {"id": "tt777:1:1", "title": "Emissary", "season": 1, "episode": 1},
                              {"id": "tt777:1:3", "title": "Past Prologue", "season": 1, "episode": 3}
                            ]
                          }
                        }
                        """.trimIndent()
                    }
                    else -> """{"streams":[]}"""
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val stremioHttpClient = StremioHttpClient(fakeClient)
        addonRepository = AddonRepository(
            addonDao = database.addonDao(),
            httpClient = stremioHttpClient,
            context = context,
        )
        vodRepository = VodRepository(
            addonRepository = addonRepository,
            httpClient = stremioHttpClient,
            vodLibraryDao = database.vodLibraryDao(),
            playbackSessionStore = VodPlaybackSessionStore(),
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun progressFormatter_computesInProgressCompletedAndUnknownDuration() {
        val inProgress = buildPlaybackHistoryProgressInfo(
            positionMs = 900_000L, // 15m
            durationMs = 3_600_000L, // 60m
            isCompleted = false,
        )
        assertTrue(inProgress.isInProgress)
        assertFalse(inProgress.isCompleted)
        assertEquals(25, inProgress.percentWatched)
        assertEquals(0.25f, inProgress.progressFraction, 0.01f)
        assertEquals("45m left", inProgress.remainingLabel)
        assertEquals("15:00 / 1:00:00", inProgress.positionAndDurationLabel)

        val completed = buildPlaybackHistoryProgressInfo(
            positionMs = 0L,
            durationMs = 5_400_000L,
            isCompleted = true,
        )
        assertFalse(completed.isInProgress)
        assertTrue(completed.isCompleted)
        assertEquals(100, completed.percentWatched)
        assertEquals(1f, completed.progressFraction, 0.001f)
        assertEquals("1:30:00", completed.positionAndDurationLabel)

        val unknownDur = buildPlaybackHistoryProgressInfo(
            positionMs = 120_000L,
            durationMs = 0L,
            isCompleted = false,
        )
        assertTrue(unknownDur.isInProgress)
        assertEquals(0.08f, unknownDur.progressFraction, 0.001f)
        assertEquals("2:00", unknownDur.positionAndDurationLabel)
    }

    @Test
    fun repository_retainsCompletedHistory_andPreservesMyListWhenClearingHistory() = runBlocking {
        val spec = VodPlaybackLaunchSpec(
            sessionId = "s1",
            streamUrl = "https://cdn.example/movie.mp4",
            title = "Blade Runner",
            metaId = "tt0083658",
            metaType = "movie",
        )
        // Put in My List first
        database.vodLibraryDao().upsert(
            VodLibraryEntity(
                metaKey = VodLibraryEntity.buildMetaKey("movie", "tt0083658"),
                metaId = "tt0083658",
                type = "movie",
                name = "Blade Runner",
                inMyList = true,
                myListAddedAt = 100L,
            ),
        )

        // Partial progress -> in both continueWatching and recentPlaybackHistory
        vodRepository.savePlaybackProgress(spec, positionMs = 1_800_000L, durationMs = 7_200_000L)
        assertEquals(1, vodRepository.observeContinueWatching().first().size)
        val partialHistory = vodRepository.observeRecentPlaybackHistory().first()
        assertEquals(1, partialHistory.size)
        assertFalse(partialHistory.first().isCompleted)
        assertEquals(1_800_000L, partialHistory.first().positionMs)

        // Finished (>= 96%) -> removed from continueWatching, retained in recentPlaybackHistory as completed
        vodRepository.savePlaybackProgress(spec, positionMs = 7_000_000L, durationMs = 7_200_000L)
        assertEquals(0, vodRepository.observeContinueWatching().first().size)
        val finishedHistory = vodRepository.observeRecentPlaybackHistory().first()
        assertEquals(1, finishedHistory.size)
        assertTrue(finishedHistory.first().isCompleted)
        assertEquals(7_200_000L, finishedHistory.first().durationMs)
        assertEquals(0L, finishedHistory.first().positionMs)

        // Clearing history preserves My List
        vodRepository.clearPlaybackHistory()
        assertEquals(0, vodRepository.observeRecentPlaybackHistory().first().size)
        val myList = vodRepository.observeMyList().first()
        assertEquals(1, myList.size)
        assertEquals("tt0083658", myList.first().metaId)
    }

    @Test
    fun vodScreen_displaysRecentPlaybackHistorySection_withResumeIndicatorsAndClearActions() {
        runBlocking {
            database.addonDao().insertAddon(
                AddonEntity(
                    manifestUrl = "https://addon.example/manifest.json",
                    domain = "addon.example",
                    manifestId = "org.example.catalog",
                    name = "Catalog",
                    version = "1.0.0",
                    manifestJson = """{"id":"org.example.catalog","name":"Catalog","version":"1.0.0","resources":["catalog"],"types":["movie"],"catalogs":[{"type":"movie","id":"top","name":"Top"}]}""",
                    isEnabled = true,
                ),
            )
            database.vodLibraryDao().upsert(
                VodLibraryEntity(
                    metaKey = "movie:tt100",
                    metaId = "tt100",
                    type = "movie",
                    name = "Dune: Part Two",
                    year = "2024",
                    positionMs = 900_000L,
                    durationMs = 3_600_000L,
                    lastWatchedAt = 2_000L,
                    isCompleted = false,
                ),
            )
            database.vodLibraryDao().upsert(
                VodLibraryEntity(
                    metaKey = "series:tt200",
                    metaId = "tt200",
                    type = "series",
                    name = "Andor",
                    lastSeason = 1,
                    lastEpisodeNumber = 6,
                    lastEpisodeTitle = "The Eye",
                    positionMs = 0L,
                    durationMs = 3_000_000L,
                    lastWatchedAt = 1_000L,
                    isCompleted = true,
                ),
            )
        }

        val viewModel = VodViewModel(
            addonRepository = addonRepository,
            vodRepository = vodRepository,
        )
        var openedType: String? = null
        var openedMetaId: String? = null

        composeRule.setContent {
            PureStreamTheme {
                VodScreen(
                    viewModel = viewModel,
                    onOpenDetails = { type, metaId ->
                        openedType = type
                        openedMetaId = metaId
                    },
                    onNavigateToAddons = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("vod_history_card_tt100").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("vod_history_section").assertIsDisplayed()
        composeRule.onNodeWithTag("vod_history_card_tt100").assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("vod_history_resume_badge_tt100") and hasAnyDescendant(hasText("Resume · 25%")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("vod_history_progress_tt100", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("vod_history_time_tt100", useUnmergedTree = true).assertTextContains("15:00 / 1:00:00")
        composeRule.onNodeWithText("45m left", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("vod_history_card_tt200").assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("vod_history_resume_badge_tt200") and hasAnyDescendant(hasText("Watched")),
            useUnmergedTree = true,
        ).assertIsDisplayed()

        // Clicking card falls back to item details when no streams are available
        composeRule.onNodeWithTag("vod_history_card_tt100").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            if (openedType == null) Thread.sleep(15)
            ShadowLooper.idleMainLooper()
            openedType != null
        }
        assertEquals("movie", openedType)
        assertEquals("tt100", openedMetaId)

        // Removing single entry keeps the other
        composeRule.onNodeWithTag("vod_history_remove_tt100").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("vod_history_card_tt100").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("vod_history_card_tt200").assertIsDisplayed()

        // Clearing all shows empty state card
        composeRule.onNodeWithTag("vod_history_clear_button").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("vod_history_empty_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("vod_history_empty_card").assertIsDisplayed()
    }

    @Test
    fun vodDetailsScreen_displaysResumeButtonAndProgressIndicators() {
        runBlocking {
            database.addonDao().insertAddon(
                AddonEntity(
                    manifestUrl = "https://addon.example/manifest.json",
                    domain = "addon.example",
                    manifestId = "org.example.meta",
                    name = "Meta",
                    version = "1.0.0",
                    manifestJson = """{"id":"org.example.meta","name":"Meta","version":"1.0.0","resources":["meta"],"types":["series"]}""",
                    isEnabled = true,
                ),
            )
            database.vodLibraryDao().upsert(
                VodLibraryEntity(
                    metaKey = "series:tt777",
                    metaId = "tt777",
                    type = "series",
                    name = "Deep Space Nine",
                    lastEpisodeId = "tt777:1:3",
                    lastEpisodeTitle = "Past Prologue",
                    lastSeason = 1,
                    lastEpisodeNumber = 3,
                    positionMs = 1_200_000L, // 20m
                    durationMs = 2_400_000L, // 40m
                    lastWatchedAt = 5_000L,
                    isCompleted = false,
                ),
            )
        }

        val detailsVm = VodDetailsViewModel(
            type = "series",
            metaId = "tt777",
            vodRepository = vodRepository,
        )

        composeRule.setContent {
            PureStreamTheme {
                VodDetailsScreen(
                    viewModel = detailsVm,
                    onNavigateBack = {},
                    onPlaySession = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("vod_details_resume_indicator").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("vod_watch_button").assertTextContains("Resume S1 E3")
        composeRule.onNodeWithTag("vod_details_resume_indicator").assertIsDisplayed()
        composeRule.onNodeWithText("20:00 / 40:00").assertIsDisplayed()
        composeRule.onNodeWithTag("vod_details_phone_list").performScrollToNode(hasTestTag("vod_episode_1_3"))
        composeRule.onNode(
            hasTestTag("vod_episode_resume_1_3") and hasAnyDescendant(hasText("Resume · 50%")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
    }
}
