package com.example.history

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.addons.data.AddonRepository
import com.example.addons.data.StremioHttpClient
import com.example.addons.data.StremioMetaDetails
import com.example.addons.data.StremioStream
import com.example.assistant.AssistantChatModel
import com.example.assistant.AssistantFunctionCall
import com.example.assistant.AssistantModelResponse
import com.example.assistant.AssistantModelSession
import com.example.assistant.GeminiAssistantClient
import com.example.assistant.LiveAssistantToolNames
import com.example.assistant.ToolArguments
import com.example.assistant.ToolRegistry
import com.example.assistant.ToolResult
import com.example.assistant.registerLiveTvTools
import com.example.command.CommandAction
import com.example.command.CommandRouter
import com.example.core.database.AddonEntity
import com.example.core.database.AppDatabase
import com.example.core.database.ChannelEntity
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistType
import com.example.core.database.VodLibraryEntity
import com.example.guide.data.GuideRepository
import com.example.live.data.ChannelRepository
import com.example.settings.HistorySettingsScreen
import com.example.settings.HistorySettingsViewModel
import com.example.settings.data.GuideSettingsRepository
import com.example.settings.data.HistoryRetention
import com.example.settings.data.HistorySettingsRepository
import com.example.settings.data.PlaybackSettingsRepository
import com.example.streaming.TorrentLaunchSessionStore
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamTheme
import com.example.ui.theme.TvModeState
import com.example.vod.VodScreen
import com.example.vod.VodViewModel
import com.example.vod.data.VodHistoryResumeOutcome
import com.example.vod.data.VodPlaybackLaunchSpec
import com.example.vod.data.VodPlaybackSessionStore
import com.example.vod.data.VodRepository
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.TextPart
import com.google.firebase.ai.type.content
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
import org.junit.Assert.assertNotNull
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
class HistoryPolishTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var historySettingsRepository: HistorySettingsRepository
    private lateinit var channelRepository: ChannelRepository
    private lateinit var addonRepository: AddonRepository
    private lateinit var vodPlaybackSessionStore: VodPlaybackSessionStore
    private lateinit var vodRepository: VodRepository
    private lateinit var guideRepository: GuideRepository
    private lateinit var playbackHistoryRepository: PlaybackHistoryRepository
    private lateinit var commandRouter: CommandRouter
    private lateinit var torrentSessionStore: TorrentLaunchSessionStore
    private lateinit var toolRegistry: ToolRegistry

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        historySettingsRepository = HistorySettingsRepository(context)
        runBlocking { historySettingsRepository.clearForTest() }

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val url = req.url.toString()
                val body = when {
                    url.contains("/meta/movie/tt300") -> """
                        {
                          "meta": {
                            "id": "tt300",
                            "type": "movie",
                            "name": "Arrival",
                            "releaseInfo": "2016",
                            "poster": ""
                          }
                        }
                    """.trimIndent()
                    url.contains("/stream/movie/tt300") -> """
                        {
                          "streams": [
                            {
                              "name": "RealDebrid",
                              "title": "Arrival 4K HDR mkv",
                              "url": "https://debrid-cdn.example.net/secret_token_alpha/Arrival.2016.mkv",
                              "behaviorHints": {
                                "filename": "Arrival.2016.2160p.mkv"
                              }
                            },
                            {
                              "name": "RealDebrid",
                              "title": "Arrival 1080p",
                              "url": "https://debrid-cdn.example.net/secret_token_beta/Arrival.1080p.mp4",
                              "behaviorHints": {
                                "filename": "Arrival.2016.1080p.mp4"
                              }
                            }
                          ]
                        }
                    """.trimIndent()
                    else -> """{"metas":[],"streams":[]}"""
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
        channelRepository = ChannelRepository(
            channelDao = database.channelDao(),
            historySettingsRepository = historySettingsRepository,
        )
        addonRepository = AddonRepository(
            addonDao = database.addonDao(),
            httpClient = stremioHttpClient,
            context = context,
        )
        vodPlaybackSessionStore = VodPlaybackSessionStore()
        vodRepository = VodRepository(
            addonRepository = addonRepository,
            httpClient = stremioHttpClient,
            vodLibraryDao = database.vodLibraryDao(),
            playbackSessionStore = vodPlaybackSessionStore,
            playbackSettingsRepository = PlaybackSettingsRepository(context),
            historySettingsRepository = historySettingsRepository,
        )
        guideRepository = GuideRepository(
            database = database,
            okHttpClient = fakeClient,
            guideSettingsRepository = GuideSettingsRepository(context),
        )
        playbackHistoryRepository = PlaybackHistoryRepository(
            channelRepository = channelRepository,
            vodRepository = vodRepository,
            addonDao = database.addonDao(),
            historySettingsRepository = historySettingsRepository,
        )
        commandRouter = CommandRouter(channelRepository)
        torrentSessionStore = TorrentLaunchSessionStore()
        toolRegistry = ToolRegistry().apply {
            registerLiveTvTools(
                toolRegistry = this,
                channelRepository = channelRepository,
                commandRouter = commandRouter,
                guideRepository = guideRepository,
                vodRepository = vodRepository,
                playbackHistoryRepository = playbackHistoryRepository,
                torrentSessionStore = torrentSessionStore,
            )
        }
    }

    @After
    fun tearDown() {
        runBlocking { historySettingsRepository.clearForTest() }
        database.close()
    }

    @Test
    fun historySettings_pausePeriodsRetentionAndClearConfirmation() {
        val nowMs = System.currentTimeMillis()
        val dayMs = 86_400_000L
        var channel1Id = 0L

        runBlocking {
            val playlistId = database.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Test Playlist",
                    type = PlaylistType.M3U.name,
                    m3uUrl = "https://playlist.example/channels.m3u",
                ),
            )
            database.channelDao().insertChannels(
                listOf(
                    ChannelEntity(
                        playlistId = playlistId,
                        name = "Live One",
                        groupTitle = "News",
                        streamUrl = "https://stream.example/live1.m3u8",
                        lastWatchedAt = nowMs - 2_000L,
                        sortOrder = 0,
                    ),
                    ChannelEntity(
                        playlistId = playlistId,
                        name = "Old Channel",
                        groupTitle = "Sports",
                        streamUrl = "https://stream.example/old.m3u8",
                        lastWatchedAt = nowMs - (45L * dayMs),
                        sortOrder = 1,
                    ),
                ),
            )
            channel1Id = channelRepository.searchChannels("Live One", limit = 1).first().id

            // My List item older than 30 days should still stay in My List even when retention prunes history
            database.vodLibraryDao().upsert(
                VodLibraryEntity(
                    metaKey = "movie:tt500",
                    metaId = "tt500",
                    type = "movie",
                    name = "Kept Movie",
                    inMyList = true,
                    myListAddedAt = nowMs - (60L * dayMs),
                    positionMs = 500_000L,
                    durationMs = 3_600_000L,
                    lastWatchedAt = nowMs - (45L * dayMs),
                ),
            )

            // Record a paused-history period covering Old Channel's timestamp -> excluded even under FOREVER
            historySettingsRepository.recordPausedPeriodForTest(
                startMs = nowMs - (3_000L),
                endMs = nowMs - (1_000L),
            )
            val afterPausePeriod = playbackHistoryRepository.getRecentHistory(limit = 10, nowMs = nowMs)
            assertFalse(afterPausePeriod.any { it.channelId == channel1Id })
            assertTrue(afterPausePeriod.any { it.title == "Old Channel" })

            // Clear paused periods, toggle Pause history on -> new live & VOD writes are ignored
            historySettingsRepository.clearForTest()
            historySettingsRepository.setPaused(true, nowMs = nowMs)
            channelRepository.recordWatched(channel1Id)
            vodRepository.savePlaybackProgress(
                spec = VodPlaybackLaunchSpec(
                    sessionId = "s_paused",
                    streamUrl = "https://cdn.example/paused.mp4",
                    title = "Paused Movie",
                    metaId = "tt901",
                    metaType = "movie",
                ),
                positionMs = 300_000L,
                durationMs = 1_800_000L,
            )
            assertFalse(vodRepository.observeRecentPlaybackHistory().first().any { it.metaId == "tt901" })

            // Switching Pause history off preserves the paused period blocking timestamps inside [nowMs, nowMs+...]
            historySettingsRepository.setPaused(false, nowMs = nowMs + 10L)
        }

        val viewModel = HistorySettingsViewModel(
            historySettingsRepository = historySettingsRepository,
            playbackHistoryRepository = playbackHistoryRepository,
        )

        composeRule.setContent {
            PureStreamTheme {
                HistorySettingsScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("history_pause_item").fetchSemanticsNodes().isNotEmpty()
        }

        // Toggle Pause history on via UI
        composeRule.onNodeWithTag("history_pause_item").performClick()
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            if (!viewModel.uiState.value.settings.isPaused) Thread.sleep(15)
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.settings.isPaused
        }

        // Select 30 days retention -> prunes >30d history items while preserving My List
        composeRule.onNodeWithTag("history_retention_thirty_days").performClick()
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            if (viewModel.uiState.value.settings.retention != HistoryRetention.THIRTY_DAYS) Thread.sleep(15)
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.settings.retention == HistoryRetention.THIRTY_DAYS
        }
        var tt500Pruned = false
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            if (!tt500Pruned) {
                tt500Pruned = kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                    vodRepository.observeRecentPlaybackHistory().first().none { it.metaId == "tt500" }
                }
                if (!tt500Pruned) Thread.sleep(15)
                ShadowLooper.idleMainLooper()
            }
            tt500Pruned
        }
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            assertTrue(vodRepository.observeRecentPlaybackHistory().first().none { it.metaId == "tt500" })
            val myList = vodRepository.observeMyList().first()
            assertEquals(1, myList.size)
            assertEquals("tt500", myList.first().metaId)
        }

        // Clear history confirmation dialog -> Cancel keeps Live One, Confirm clears all
        composeRule.onNodeWithTag("history_clear_button").performClick()
        composeRule.onNodeWithTag("history_clear_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("history_clear_cancel_button").performClick()
        assertEquals(0, composeRule.onAllNodesWithTag("history_clear_dialog").fetchSemanticsNodes().size)

        composeRule.onNodeWithTag("history_clear_button").performClick()
        composeRule.onNodeWithTag("history_clear_confirm_button").performClick()
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            val shown = composeRule.onAllNodesWithTag("history_cleared_notice").fetchSemanticsNodes().isNotEmpty()
            if (!shown) Thread.sleep(15)
            ShadowLooper.idleMainLooper()
            shown
        }
        runBlocking {
            assertTrue(playbackHistoryRepository.getRecentHistory().isEmpty())
        }
    }

    @Test
    fun torrentAndDebridHistory_keysWithoutStoringUrlsOrKeys_andResumesMatchingStream() = runBlocking {
        val addonId = database.addonDao().insertAddon(
            AddonEntity(
                manifestUrl = "https://addon.example/user_secret_key/manifest.json",
                domain = "addon.example",
                manifestId = "com.example.debrid",
                name = "Debrid Addon",
                version = "1.0.0",
                manifestJson = """{"id":"com.example.debrid","name":"Debrid Addon","version":"1.0.0","resources":["meta","stream"],"types":["movie"]}""",
                isEnabled = true,
            ),
        )

        val debridStream = StremioStream(
            addonId = addonId,
            addonManifestId = "com.example.debrid",
            addonName = "RealDebrid",
            name = "RealDebrid 1080p",
            title = "Arrival.2016.1080p.mp4",
            url = "https://debrid-cdn.example.net/secret_token_beta/Arrival.1080p.mp4",
            filename = "https://debrid-cdn.example.net/secret_token_beta/Arrival.2016.1080p.mp4?token=abc",
        )
        val details = StremioMetaDetails(
            id = "tt300",
            type = "movie",
            name = "Arrival",
            year = "2016",
        )
        val launchSpec = vodRepository.createPlaybackSession(
            details = details,
            stream = debridStream,
            selectedVideo = null,
            addonSubtitles = emptyList(),
            resumePositionMs = 0L,
        )
        vodRepository.savePlaybackProgress(
            spec = launchSpec,
            positionMs = 900_000L,
            durationMs = 3_600_000L,
        )

        val savedDebrid = database.vodLibraryDao().getEntry("movie:tt300")
        assertNotNull(savedDebrid)
        savedDebrid!!
        assertTrue(savedDebrid.streamKey.startsWith("stream:"))
        assertEquals("Arrival.2016.1080p.mp4", savedDebrid.torrentFilename)
        assertEquals("com.example.debrid", savedDebrid.sourceAddonManifestId)
        assertFalse(savedDebrid.streamKey.contains("http"))
        assertFalse(savedDebrid.streamKey.contains("secret_token"))
        assertFalse(savedDebrid.torrentFilename.contains("http"))
        assertFalse(savedDebrid.torrentFilename.contains("secret_token"))
        assertFalse(savedDebrid.lastStreamName.contains("http"))

        // Verify torrent entry never stores tracker URLs / passkeys in torrentSources
        val torrentSpec = VodPlaybackLaunchSpec(
            sessionId = "t1",
            streamUrl = "http://127.0.0.1:8090/stream/hash",
            title = "Torrent Sample",
            metaId = "magnet:deadbeef:0",
            metaType = VodLibraryEntity.TYPE_TORRENT,
            torrentInfoHash = "deadbeefdeadbeefdeadbeefdeadbeefdeadbeef",
            torrentFileIdx = 0,
            torrentSources = listOf("tracker:https://secret-tracker.example/announce?passkey=999"),
            torrentFilename = "Sample.Video.mkv",
            sourceAddonId = addonId,
            sourceAddonManifestId = "com.example.debrid",
            sourceAddonName = "Debrid Addon",
            streamKey = "torrent:deadbeefdeadbeefdeadbeefdeadbeefdeadbeef:0",
        )
        vodRepository.savePlaybackProgress(torrentSpec, positionMs = 450_000L, durationMs = 2_000_000L)
        val savedTorrent = database.vodLibraryDao().getEntry("${VodLibraryEntity.TYPE_TORRENT}:magnet:deadbeef:0")
        assertNotNull(savedTorrent)
        savedTorrent!!
        assertEquals("", savedTorrent.torrentSources)
        assertEquals("torrent:deadbeefdeadbeefdeadbeefdeadbeefdeadbeef:0", savedTorrent.streamKey)

        // Resuming the keyed debrid entry selects stream 2 (1080p) by streamKey, not stream 1 (4K)
        val resumeOutcome = vodRepository.resumeFromHistoryEntity(savedDebrid)
        assertTrue(resumeOutcome is VodHistoryResumeOutcome.VodSession)
        val sessionId = (resumeOutcome as VodHistoryResumeOutcome.VodSession).sessionId
        val session = vodPlaybackSessionStore.getSession(sessionId)
        assertNotNull(session)
        assertTrue(session!!.streamUrl.contains("Arrival.1080p.mp4"))
        assertEquals(900_000L, session.resumePositionMs)
    }

    @Test
    fun vodScreen_displaysLiveMovieEpisodeEntries_singlePressResumes_andRemovedAddonShowsUnavailableWithRemove() {
        var liveChannelId = 0L
        runBlocking {
            val playlistId = database.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Test TV",
                    type = PlaylistType.M3U.name,
                    m3uUrl = "https://playlist.example/tv.m3u",
                ),
            )
            database.channelDao().insertChannels(
                listOf(
                    ChannelEntity(
                        playlistId = playlistId,
                        name = "BBC News",
                        groupTitle = "World News",
                        streamUrl = "https://stream.example/bbc.m3u8",
                        lastWatchedAt = 30_000L,
                        sortOrder = 0,
                    ),
                ),
            )
            liveChannelId = channelRepository.searchChannels("BBC News", limit = 1).first().id

            // Installed addon for Movie tt300
            database.addonDao().insertAddon(
                AddonEntity(
                    manifestUrl = "https://addon.example/manifest.json",
                    domain = "addon.example",
                    manifestId = "com.example.installed",
                    name = "Installed Addon",
                    version = "1.0.0",
                    manifestJson = """{"id":"com.example.installed","name":"Installed Addon","version":"1.0.0","resources":["meta","stream"],"types":["movie"]}""",
                    isEnabled = true,
                ),
            )
            database.vodLibraryDao().upsert(
                VodLibraryEntity(
                    metaKey = "movie:tt300",
                    metaId = "tt300",
                    type = "movie",
                    name = "Arrival",
                    year = "2016",
                    positionMs = 900_000L,
                    durationMs = 3_600_000L,
                    lastWatchedAt = 20_000L,
                    isCompleted = false,
                    sourceAddonId = 1L,
                    sourceAddonManifestId = "com.example.installed",
                    sourceAddonName = "Installed Addon",
                ),
            )
            // Episode from a removed addon
            database.vodLibraryDao().upsert(
                VodLibraryEntity(
                    metaKey = "series:tt400",
                    metaId = "tt400",
                    type = "series",
                    name = "The Expanse",
                    lastEpisodeId = "tt400:2:4",
                    lastEpisodeTitle = "Orbit",
                    lastSeason = 2,
                    lastEpisodeNumber = 4,
                    positionMs = 600_000L,
                    durationMs = 2_400_000L,
                    lastWatchedAt = 10_000L,
                    isCompleted = false,
                    sourceAddonId = 99L,
                    sourceAddonManifestId = "com.example.removed",
                    sourceAddonName = "Removed Addon",
                ),
            )
        }

        val viewModel = VodViewModel(
            addonRepository = addonRepository,
            vodRepository = vodRepository,
            playbackHistoryRepository = playbackHistoryRepository,
        )
        val playedChannels = mutableListOf<Long>()
        val playedSessions = mutableListOf<String>()
        val openedDetails = mutableListOf<String>()

        composeRule.setContent {
            PureStreamTheme {
                CompositionLocalProvider(LocalTvModeState provides TvModeState(isForcedTvMode = true)) {
                    VodScreen(
                        viewModel = viewModel,
                        onOpenDetails = { type, metaId -> openedDetails += "$type:$metaId" },
                        onNavigateToAddons = {},
                        onPlayVodSession = { sid -> playedSessions += sid },
                        onPlayChannel = { chId -> playedChannels += chId },
                    )
                }
            }
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithTag("vod_history_card_$liveChannelId").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("vod_history_card_tt300").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("vod_history_card_tt400").fetchSemanticsNodes().isNotEmpty()
        }

        // Kind labels: Live, Movie, Episode
        composeRule.onNode(
            hasTestTag("vod_history_kind_badge_$liveChannelId") and hasAnyDescendant(hasText("Live")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("vod_history_kind_badge_tt300") and hasAnyDescendant(hasText("Movie")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNode(
            hasTestTag("vod_history_kind_badge_tt400") and hasAnyDescendant(hasText("Episode")),
            useUnmergedTree = true,
        ).assertIsDisplayed()

        // Movie has thin progress bar; Live channel has no progress bar
        composeRule.onNodeWithTag("vod_history_progress_tt300", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("vod_history_progress_$liveChannelId", useUnmergedTree = true).fetchSemanticsNodes().size)

        // Removed-addon item shows Unavailable and visible Remove button (without progress bar)
        composeRule.onNode(
            hasTestTag("vod_history_resume_badge_tt400") and hasAnyDescendant(hasText("Unavailable")),
            useUnmergedTree = true,
        ).assertIsDisplayed()
        composeRule.onNodeWithTag("vod_history_remove_tt400", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("vod_history_progress_tt400", useUnmergedTree = true).fetchSemanticsNodes().size)

        // Single-press OK/tap on Live card plays channel immediately
        composeRule.onNodeWithTag("vod_history_card_$liveChannelId").performClick()
        assertEquals(listOf(liveChannelId), playedChannels)

        // Single-press OK/tap on available Movie card creates playback session directly (not details screen)
        composeRule.onNodeWithTag("vod_history_card_tt300").performClick()
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            val done = playedSessions.isNotEmpty() || openedDetails.isNotEmpty()
            if (!done) Thread.sleep(15)
            ShadowLooper.idleMainLooper()
            done
        }
        assertTrue("Expected direct resume but openedDetails=$openedDetails", openedDetails.isEmpty())
        assertEquals(1, playedSessions.size)

        // Clicking Remove on unavailable episode deletes it
        composeRule.onNodeWithTag("vod_history_remove_tt400", useUnmergedTree = true).performClick()
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            val removed = composeRule.onAllNodesWithTag("vod_history_card_tt400").fetchSemanticsNodes().isEmpty()
            if (!removed) Thread.sleep(15)
            ShadowLooper.idleMainLooper()
            removed
        }
    }

    @Test
    fun assistantHistoryTools_enforcePrivacyAndLimit_andPlayLastWatchedResumes() = runBlocking {
        val nowMs = System.currentTimeMillis()
        val playlistId = database.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Private List",
                type = PlaylistType.XTREAM.name,
                m3uUrl = "https://secret-iptv.example/get.php?username=bob&password=secretpassword",
            ),
        )
        database.addonDao().insertAddon(
            AddonEntity(
                manifestUrl = "https://secret-addon.example/private_api_key_99/manifest.json",
                domain = "secret-addon.example",
                manifestId = "com.example.installed",
                name = "Installed Addon",
                version = "1.0.0",
                manifestJson = """{"id":"com.example.installed","name":"Installed Addon","version":"1.0.0","resources":["meta","stream"],"types":["movie"]}""",
                isEnabled = true,
            ),
        )

        // Seed 12 watched channels so limit=10 cap is exercised
        val channels = (1..12).map { i ->
            ChannelEntity(
                playlistId = playlistId,
                name = "Channel $i",
                groupTitle = "Group $i",
                streamUrl = "https://secret-iptv.example/live/bob/secretpassword/$i.ts",
                lastWatchedAt = nowMs - (100_000L + i * 1_000L),
                sortOrder = i,
            )
        }
        database.channelDao().insertChannels(channels)

        // Seed a movie watched during a paused period -> must be excluded
        historySettingsRepository.recordPausedPeriodForTest(nowMs - 50_000L, nowMs - 40_000L)
        database.vodLibraryDao().upsert(
            VodLibraryEntity(
                metaKey = "movie:tt999",
                metaId = "tt999",
                type = "movie",
                name = "Excluded Paused Movie",
                lastWatchedAt = nowMs - 45_000L,
                sourceAddonManifestId = "com.example.installed",
            ),
        )

        // Most recent item is an unavailable movie from a removed addon
        database.vodLibraryDao().upsert(
            VodLibraryEntity(
                metaKey = "movie:tt888",
                metaId = "tt888",
                type = "movie",
                name = "Removed Movie",
                lastWatchedAt = nowMs - 5_000L,
                sourceAddonManifestId = "com.example.gone",
                sourceAddonName = "Gone Addon",
            ),
        )

        val historyResult = toolRegistry.execute(
            LiveAssistantToolNames.GET_RECENT_HISTORY,
            ToolArguments(mapOf("limit" to 25L)),
        ) as ToolResult.Success

        assertEquals(10, historyResult.data["count"])
        @Suppress("UNCHECKED_CAST")
        val entries = historyResult.data["history"] as List<Map<String, Any?>>
        assertEquals(10, entries.size)
        assertFalse(entries.any { it["title"] == "Excluded Paused Movie" })
        for (entry in entries) {
            assertEquals(
                setOf("id", "kind", "title", "channel_or_group", "watched_at", "timestamp_ms"),
                entry.keys,
            )
            val serialized = entry.values.joinToString(" ")
            assertFalse(serialized.contains("http", ignoreCase = true))
            assertFalse(serialized.contains("secret", ignoreCase = true))
            assertFalse(serialized.contains("bob", ignoreCase = true))
        }

        // When most recent item is unavailable, play_last_watched reports error cleanly
        val unavailableAttempt = toolRegistry.execute(
            LiveAssistantToolNames.PLAY_LAST_WATCHED,
            ToolArguments(emptyMap()),
        )
        assertTrue(unavailableAttempt is ToolResult.Error)

        // Remove unavailable entry and seed available movie tt300 as most recent
        vodRepository.removeFromPlaybackHistory("movie", "tt888")
        database.vodLibraryDao().upsert(
            VodLibraryEntity(
                metaKey = "movie:tt300",
                metaId = "tt300",
                type = "movie",
                name = "Arrival",
                year = "2016",
                positionMs = 600_000L,
                durationMs = 3_600_000L,
                lastWatchedAt = nowMs - 1_000L,
                sourceAddonManifestId = "com.example.installed",
                sourceAddonName = "Installed Addon",
            ),
        )

        // Verify GeminiAssistantClient executes play_last_watched and closes the sheet
        val fakeModel = object : AssistantChatModel {
            override fun startSession(history: List<Content>): AssistantModelSession {
                return object : AssistantModelSession {
                    private val items = history.toMutableList()
                    private var step = 0
                    override val history: List<Content> get() = items
                    override suspend fun sendMessage(text: String): AssistantModelResponse {
                        items += content("user") { text(text) }
                        step++
                        return AssistantModelResponse(
                            text = null,
                            functionCalls = listOf(
                                AssistantFunctionCall(
                                    name = LiveAssistantToolNames.PLAY_LAST_WATCHED,
                                    args = emptyMap(),
                                ),
                            ),
                        ).also {
                            items += Content("model", listOf(FunctionCallPart(LiveAssistantToolNames.PLAY_LAST_WATCHED, emptyMap())))
                        }
                    }

                    override suspend fun sendMessage(content: Content): AssistantModelResponse {
                        items += content
                        step++
                        return AssistantModelResponse(
                            text = "Resuming Arrival.",
                            functionCalls = emptyList(),
                        ).also {
                            items += Content("model", listOf(TextPart("Resuming Arrival.")))
                        }
                    }
                }
            }
        }
        val assistantClient = GeminiAssistantClient(
            toolRegistry = toolRegistry,
            primaryModelOverride = fakeModel,
            fallbackModelOverride = fakeModel,
        )
        val turn = assistantClient.sendMessage("play what I was watching")
        assertTrue(turn.shouldCloseSheet)
        assertEquals("Resuming Arrival.", turn.replyText)
        assertTrue(commandRouter.pendingAction.value is CommandAction.OpenVodSession)
    }
}
