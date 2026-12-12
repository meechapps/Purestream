package com.example.addons

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.addons.data.AddonRepository
import com.example.addons.data.RegisteredAddon
import com.example.addons.data.StremioHttpClient
import com.example.addons.data.StremioManifest
import com.example.addons.data.StremioStream
import com.example.core.database.AddonEntity
import com.example.core.database.AppDatabase
import com.example.settings.PlaybackSettingsScreen
import com.example.settings.PlaybackSettingsViewModel
import com.example.settings.data.PlaybackSettingsRepository
import com.example.settings.data.StreamOrderPreference
import com.example.streaming.EmbeddedTorrServerManager
import com.example.streaming.EmbeddedTorrServerRuntime
import com.example.streaming.StreamingServerClient
import com.example.streaming.StreamingServerRepository
import com.example.streaming.StreamingServerRequestException
import com.example.streaming.StreamingServerSettingsRepository
import com.example.streaming.TorrServerClient
import com.example.ui.theme.PureStreamTheme
import com.example.vod.StreamSortOption
import com.example.vod.buildOrderedStreamRows
import com.example.vod.data.AddonStreamsGroup
import com.example.vod.data.VodPlaybackSessionStore
import com.example.vod.data.VodRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h640dp")
class StreamPreferencesAndTorrentioTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var playbackSettingsRepository: PlaybackSettingsRepository
    private lateinit var repoScope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        playbackSettingsRepository = PlaybackSettingsRepository(context)
        repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    @After
    fun tearDown() {
        repoScope.cancel()
        database.close()
    }

    @Test
    fun playbackSettingsRepository_defaultsAndUpdatesPersist() = runBlocking {
        val initial = playbackSettingsRepository.getSettings()
        assertEquals(StreamOrderPreference.DIRECT_FIRST, initial.streamOrder)
        assertTrue(initial.showTorrentStreams)

        playbackSettingsRepository.setStreamOrder(StreamOrderPreference.MIXED_BY_QUALITY)
        playbackSettingsRepository.setShowTorrentStreams(false)

        val updated = playbackSettingsRepository.getSettings()
        assertEquals(StreamOrderPreference.MIXED_BY_QUALITY, updated.streamOrder)
        assertFalse(updated.showTorrentStreams)

        playbackSettingsRepository.setStreamOrder(StreamOrderPreference.TORRENT_FIRST)
        playbackSettingsRepository.setShowTorrentStreams(true)

        val restored = playbackSettingsRepository.getSettings()
        assertEquals(StreamOrderPreference.TORRENT_FIRST, restored.streamOrder)
        assertTrue(restored.showTorrentStreams)
    }

    @Test
    fun buildOrderedStreamRows_honorsStreamOrderAndHidesTorrents() {
        val debrid1080 = StremioStream(
            addonId = 1L,
            addonName = "Torrentio",
            name = "[RD+] 1080p",
            title = "Movie.1080p.mkv",
            url = "https://debrid.example.invalid/dl/movie1080.mkv",
            resolutionRank = 1080,
        )
        val torrent4k = StremioStream(
            addonId = 1L,
            addonName = "Torrentio",
            name = "4K Torrent",
            title = "Movie.2160p.REMUX.mkv",
            infoHash = "0123456789abcdef0123456789abcdef01234567",
            resolutionRank = 2160,
        )
        val direct720 = StremioStream(
            addonId = 2L,
            addonName = "DirectAddon",
            name = "720p Direct",
            title = "Movie.720p.mp4",
            url = "https://cdn.example.invalid/movie720.mp4",
            resolutionRank = 720,
        )
        val groups = listOf(
            AddonStreamsGroup(
                addonId = 1L,
                addonName = "Torrentio",
                domain = "torrentio.strem.fun",
                streams = listOf(torrent4k, debrid1080),
            ),
            AddonStreamsGroup(
                addonId = 2L,
                addonName = "DirectAddon",
                domain = "direct.example.invalid",
                streams = listOf(direct720),
            ),
        )

        val directFirst = buildOrderedStreamRows(
            groups = groups,
            streamOrderPreference = StreamOrderPreference.DIRECT_FIRST,
            sortOption = StreamSortOption.ADDON_ORDER,
            showTorrentStreams = true,
        )
        assertEquals(listOf("[RD+] 1080p", "720p Direct", "4K Torrent"), directFirst.map { it.stream.name })

        val torrentFirst = buildOrderedStreamRows(
            groups = groups,
            streamOrderPreference = StreamOrderPreference.TORRENT_FIRST,
            sortOption = StreamSortOption.ADDON_ORDER,
            showTorrentStreams = true,
        )
        assertEquals(listOf("4K Torrent", "[RD+] 1080p", "720p Direct"), torrentFirst.map { it.stream.name })

        val mixedByQuality = buildOrderedStreamRows(
            groups = groups,
            streamOrderPreference = StreamOrderPreference.MIXED_BY_QUALITY,
            sortOption = StreamSortOption.ADDON_ORDER,
            showTorrentStreams = true,
        )
        assertEquals(listOf("4K Torrent", "[RD+] 1080p", "720p Direct"), mixedByQuality.map { it.stream.name })

        val hiddenTorrents = buildOrderedStreamRows(
            groups = groups,
            streamOrderPreference = StreamOrderPreference.TORRENT_FIRST,
            sortOption = StreamSortOption.QUALITY,
            showTorrentStreams = false,
        )
        assertEquals(listOf("[RD+] 1080p", "720p Direct"), hiddenTorrents.map { it.stream.name })
        assertTrue(hiddenTorrents.none { it.stream.isTorrentOnly })
    }

    @Test
    fun vodRepository_hidesTorrentsWhenDisabled_andNeverStartsTorrentEngine() = runBlocking {
        val streamsJson = """
            {
              "streams": [
                {
                  "name": "Torrent 4K",
                  "title": "Sample.2160p.mkv",
                  "infoHash": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                },
                {
                  "name": "[RD+] 1080p",
                  "title": "Sample.1080p.mkv",
                  "url": "https://rd.example.invalid/stream.mkv"
                }
              ]
            }
        """.trimIndent()
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(streamsJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val stremioHttp = StremioHttpClient(fakeClient)
        val addonRepo = AddonRepository(
            addonDao = database.addonDao(),
            httpClient = stremioHttp,
            context = context,
        )
        database.addonDao().insertAddon(
            AddonEntity(
                manifestUrl = "https://torrentio.strem.fun/realdebrid=PRIVATE_KEY_999/manifest.json",
                domain = "torrentio.strem.fun",
                manifestId = "com.stremio.torrentio.addon",
                name = "Torrentio",
                version = "0.0.15",
                description = "Torrentio",
                manifestJson = """{"id":"com.stremio.torrentio.addon","name":"Torrentio","version":"0.0.15","types":["movie"],"resources":["stream"]}""",
                isEnabled = true,
                sortOrder = 0,
                addedAt = 1L,
            ),
        )

        val vodRepo = VodRepository(
            addonRepository = addonRepo,
            httpClient = stremioHttp,
            vodLibraryDao = database.vodLibraryDao(),
            playbackSessionStore = VodPlaybackSessionStore(),
            providerVodRepository = null,
            playbackSettingsRepository = playbackSettingsRepository,
        )

        playbackSettingsRepository.setShowTorrentStreams(false)
        val resultHidden = vodRepo.loadStreamsAndSubtitles(type = "movie", targetId = "tt1234567")
        val loadedStreams = resultHidden.groups.flatMap { it.streams }
        assertEquals(1, loadedStreams.size)
        assertEquals("[RD+] 1080p", loadedStreams.first().name)
        assertTrue(loadedStreams.first().isDirectPlayable)

        val engineStarts = AtomicInteger(0)
        val manager = EmbeddedTorrServerManager(
            appContext = context,
            torrServerClient = TorrServerClient(fakeClient),
            runtime = object : EmbeddedTorrServerRuntime {
                override fun initContext(context: Context) {}
                override fun startServer(dataDirPath: String) {
                    engineStarts.incrementAndGet()
                }
                override fun stopServer() {}
            },
            serviceScope = repoScope,
            startForegroundServiceHook = { engineStarts.incrementAndGet() },
            stopForegroundServiceHook = {},
        )
        val serverRepo = StreamingServerRepository(
            settingsRepository = StreamingServerSettingsRepository(context),
            client = StreamingServerClient(fakeClient),
            torrServerClient = TorrServerClient(fakeClient),
            embeddedTorrServerManager = manager,
            appScope = repoScope,
            playbackSettingsRepository = playbackSettingsRepository,
        )

        val testConnResult = serverRepo.testConnection()
        assertTrue(testConnResult.isFailure)

        var createThrew = false
        try {
            serverRepo.createTorrent(
                infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                sources = emptyList(),
            )
        } catch (_: StreamingServerRequestException) {
            createThrew = true
        }
        assertTrue(createThrew)
        assertEquals(0, engineStarts.get())
    }

    @Test
    fun torrentioCard_showsSettingsButtonOnlyForTorrentio_andShowsQrFallbackWhenNoBrowser() {
        runBlocking {
            database.addonDao().insertAddon(
                AddonEntity(
                    manifestUrl = "https://torrentio.strem.fun/realdebrid=SECRET_KEY_12345/manifest.json",
                    domain = "torrentio.strem.fun",
                    manifestId = "com.stremio.torrentio.addon",
                    name = "Torrentio",
                    version = "0.0.15",
                    description = "Provides streams",
                    manifestJson = """{"id":"com.stremio.torrentio.addon","name":"Torrentio","version":"0.0.15","types":["movie"],"resources":["stream"]}""",
                    isEnabled = true,
                    sortOrder = 0,
                    addedAt = 1L,
                ),
            )
            database.addonDao().insertAddon(
                AddonEntity(
                    manifestUrl = "https://v3-cinemeta.strem.io/manifest.json",
                    domain = "v3-cinemeta.strem.io",
                    manifestId = "com.linvo.cinemeta",
                    name = "Cinemeta",
                    version = "3.0.13",
                    description = "Catalog addon",
                    manifestJson = """{"id":"com.linvo.cinemeta","name":"Cinemeta","version":"3.0.13","types":["movie"],"resources":["catalog"]}""",
                    isEnabled = true,
                    sortOrder = 1,
                    addedAt = 2L,
                ),
            )
        }

        val addonRepo = AddonRepository(
            addonDao = database.addonDao(),
            httpClient = StremioHttpClient(OkHttpClient()),
            context = context,
        )
        val viewModel = AddonsSettingsViewModel(addonRepo)

        composeRule.setContent {
            PureStreamTheme {
                AddonsSettingsScreen(
                    viewModel = viewModel,
                    onNavigateBack = {},
                )
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("addon_settings_1").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("addon_settings_1").performScrollTo().assertIsDisplayed()
        composeRule.onAllNodesWithTag("addon_settings_2").fetchSemanticsNodes().let { nodes ->
            assertEquals(0, nodes.size)
        }

        // Private key from manifestUrl must never appear anywhere in UI
        assertEquals(0, composeRule.onAllNodesWithText("SECRET_KEY_12345", substring = true).fetchSemanticsNodes().size)

        // Focus the Settings button and press D-pad OK (DirectionCenter) once
        composeRule.onNodeWithTag("addon_settings_1")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("addon_settings_1").assertIsFocused()
        composeRule.onNodeWithTag("addon_settings_1").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("torrentio_qr_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("torrentio_qr_url_text").assertIsDisplayed()
        composeRule.onNodeWithText("https://torrentio.strem.fun").assertIsDisplayed()
        composeRule.onNodeWithTag("torrentio_qr_image").assertIsDisplayed()

        // Close button closes dialog
        composeRule.onNodeWithTag("torrentio_qr_close_button").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("torrentio_qr_dialog").fetchSemanticsNodes().size)
    }

    @Test
    fun torrentioSettingsButton_launchesBrowserIntentWithFixedPublicUrlOnly() {
        val shadowPm = Shadows.shadowOf(context.packageManager)
        val browserComponent = android.content.ComponentName("com.example.browser", "com.example.browser.BrowserActivity")
        val resolveInfo = android.content.pm.ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = browserComponent.packageName
                name = browserComponent.className
                exported = true
            }
        }
        val filter = IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_BROWSABLE)
            addDataScheme("https")
        }
        @Suppress("DEPRECATION")
        shadowPm.addActivityIfNotPresent(browserComponent)
        @Suppress("DEPRECATION")
        shadowPm.addIntentFilterForActivity(browserComponent, filter)
        shadowPm.addResolveInfoForIntent(
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://torrentio.strem.fun")),
            resolveInfo,
        )

        val opened = tryOpenExternalBrowserUrl(context, TORRENTIO_PUBLIC_URL)
        assertTrue(opened)

        val startedIntent = Shadows.shadowOf(composeRule.activity).nextStartedActivity
            ?: Shadows.shadowOf(context as android.app.Application).nextStartedActivity
        assertNotNull(startedIntent)
        assertEquals(Intent.ACTION_VIEW, startedIntent!!.action)
        assertEquals("https://torrentio.strem.fun", startedIntent.dataString)
        assertFalse(startedIntent.dataString.orEmpty().contains("SECRET"))
    }

    @Test
    fun isTorrentioAddon_detectsByHostOrManifestId() {
        val byHost = RegisteredAddon(
            id = 1L,
            domain = "torrentio.strem.fun",
            manifestId = "custom.id",
            name = "Custom",
            version = "1.0.0",
            description = "",
            isEnabled = true,
            sortOrder = 0,
            manifest = StremioManifest(id = "custom.id", name = "Custom", version = "1.0.0"),
        )
        val byManifestId = byHost.copy(
            domain = "mirror.example.org",
            manifestId = "com.stremio.torrentio.addon",
        )
        val other = byHost.copy(
            domain = "v3-cinemeta.strem.io",
            manifestId = "com.linvo.cinemeta",
        )
        assertTrue(isTorrentioAddon(byHost))
        assertTrue(isTorrentioAddon(byManifestId))
        assertFalse(isTorrentioAddon(other))
    }

    @Test
    fun playbackSettingsScreen_displaysStreamOrderAndTorrentToggle() {
        val vm = PlaybackSettingsViewModel(playbackSettingsRepository)
        composeRule.setContent {
            PureStreamTheme {
                PlaybackSettingsScreen(
                    viewModel = vm,
                    onNavigateBack = {},
                )
            }
        }

        composeRule.onNodeWithTag("stream_order_direct_first").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("stream_order_torrent_first").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("stream_order_mixed_by_quality").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("torrent_streams_show").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("torrent_streams_hide").performScrollTo().assertIsDisplayed()
    }
}
