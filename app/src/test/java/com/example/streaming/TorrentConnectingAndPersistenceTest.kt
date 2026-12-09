package com.example.streaming

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.addons.data.AddonRepository
import com.example.addons.data.StremioHttpClient
import com.example.core.database.AddonEntity
import com.example.core.database.AppDatabase
import com.example.core.database.VodLibraryEntity
import com.example.guide.data.GuideRepository
import com.example.live.data.ChannelRepository
import com.example.playlists.data.M3uStreamParser
import com.example.playlists.data.PlaylistRepository
import com.example.playlists.data.XtreamClient
import com.example.player.PlayerViewModel
import com.example.settings.data.GuideSettingsRepository
import com.example.settings.data.PlaybackSettingsRepository
import com.example.vod.data.VodPlaybackLaunchSpec
import com.example.vod.data.VodPlaybackSessionStore
import com.example.vod.data.VodRepository
import android.os.Looper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.robolectric.Shadows
import java.time.Duration
import java.util.Collections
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class TorrentConnectingAndPersistenceTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var playbackStore: VodPlaybackSessionStore
    private lateinit var torrentStore: TorrentLaunchSessionStore
    private lateinit var vodRepository: VodRepository
    private lateinit var repoScope: CoroutineScope

    private val requestedPaths = Collections.synchronizedList(mutableListOf<String>())

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        requestedPaths.clear()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        playbackStore = VodPlaybackSessionStore()
        torrentStore = TorrentLaunchSessionStore()
        repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        val stubAddonHttp = StremioHttpClient(
            OkHttpClient.Builder().addInterceptor { chain ->
                val url = chain.request().url.toString()
                val json = when {
                    url.contains("/stream/") -> """
                        {
                          "streams": [
                            {
                              "name": "MagnetStream",
                              "title": "Movie 1080p",
                              "infoHash": "0123456789abcdef0123456789abcdef01234567",
                              "fileIdx": 0,
                              "sources": ["tracker:udp://tracker.example.com:6969"]
                            },
                            {
                              "name": "DirectStream",
                              "title": "Web 1080p",
                              "url": "https://cdn.example.com/stream.mp4"
                            }
                          ]
                        }
                    """.trimIndent()
                    url.contains("/meta/") -> """
                        {
                          "meta": {
                            "id": "tt12345",
                            "type": "movie",
                            "name": "Sample Movie",
                            "year": "2024"
                          }
                        }
                    """.trimIndent()
                    else -> """{"id":"org.test","name":"Test","version":"1.0.0","resources":["meta","stream"],"types":["movie"]}"""
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(json.toResponseBody("application/json".toMediaType()))
                    .build()
            }.build(),
        )
        val addonRepo = AddonRepository(
            addonDao = database.addonDao(),
            httpClient = stubAddonHttp,
            context = context,
        )
        vodRepository = VodRepository(
            addonRepository = addonRepo,
            httpClient = stubAddonHttp,
            vodLibraryDao = database.vodLibraryDao(),
            playbackSessionStore = playbackStore,
            providerVodRepository = null,
        )
    }

    @After
    fun tearDown() {
        repoScope.cancel()
        database.close()
    }

    @Test
    fun vodLibraryDao_resumesDistinctTorrentFilesIndependently() = runTest {
        val hash = "a1b2c3d4e5f60718293a4b5c6d7e8f9012345678"
        val specEp1 = VodPlaybackLaunchSpec(
            sessionId = "s1",
            streamUrl = "http://192.168.1.50:11470/$hash/0",
            title = "Pack Episode 1",
            metaId = VodLibraryEntity.buildMagnetMetaId(hash, 0),
            metaType = VodLibraryEntity.TYPE_TORRENT,
            torrentInfoHash = hash,
            torrentFileIdx = 0,
            torrentSources = listOf("tracker:udp://tracker.org:6969"),
            torrentFilename = "Show.S01E01.mkv",
        )
        val specEp2 = VodPlaybackLaunchSpec(
            sessionId = "s2",
            streamUrl = "http://192.168.1.50:11470/$hash/1",
            title = "Pack Episode 2",
            metaId = VodLibraryEntity.buildMagnetMetaId(hash, 1),
            metaType = VodLibraryEntity.TYPE_TORRENT,
            torrentInfoHash = hash,
            torrentFileIdx = 1,
            torrentSources = listOf("tracker:udp://tracker.org:6969"),
            torrentFilename = "Show.S01E02.mkv",
        )

        vodRepository.savePlaybackProgress(specEp1, positionMs = 120_000L, durationMs = 2_400_000L)
        vodRepository.savePlaybackProgress(specEp2, positionMs = 450_000L, durationMs = 2_400_000L)

        assertEquals(120_000L, vodRepository.getTorrentResumePositionMs(hash, 0))
        assertEquals(450_000L, vodRepository.getTorrentResumePositionMs(hash, 1))
        assertEquals(0L, vodRepository.getTorrentResumePositionMs(hash, 2))
    }

    @Test
    fun listStreamsForAssistant_excludesTorrentStreamsForPrivacy() = runTest {
        database.addonDao().insertAddon(
            AddonEntity(
                manifestUrl = "https://addon.example.com/manifest.json",
                domain = "addon.example.com",
                manifestId = "org.test",
                name = "Test",
                version = "1.0.0",
                description = "",
                manifestJson = """{"id":"org.test","name":"Test","version":"1.0.0","resources":["meta","stream"],"types":["movie"]}""",
                isEnabled = true,
                sortOrder = 0,
            ),
        )

        val lookup = vodRepository.loadStreamsAndSubtitles("movie", "tt12345", null)
        assertEquals(2, lookup.groups.first().streams.size)
        assertTrue(lookup.groups.first().streams[0].isDirectPlayable)
        assertTrue(lookup.groups.first().streams[1].isTorrentStream)

        val assistantStreams = vodRepository.listStreamsForAssistant("tt12345")
        assertEquals(1, assistantStreams.size)
        assertTrue(assistantStreams[0].qualityText.contains("DirectStream"))
        assertFalse(assistantStreams[0].qualityText.contains("MagnetStream"))
    }

    @Test
    fun connectingToPeersViewModel_happyPath_noPeersTimeout_unsupported_andCancel() {
        val hash = "0123456789abcdef0123456789abcdef01234567"
        val modeRef = java.util.concurrent.atomic.AtomicReference("HAPPY")
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val path = req.url.encodedPath
                    requestedPaths += "${req.method} $path"
                    val mode = modeRef.get()
                    if (mode == "UNREACHABLE" && path.endsWith("/create")) {
                        throw IOException("Connection refused")
                    }
                    val body = when {
                        path == "/settings" -> """{"values":{"serverVersion":"4.20.8"}}"""
                        path == "/network-info" -> """{"availableInterfaces":["192.168.1.50"]}"""
                        path == "/device-info" -> """{"availableHardwareAccelerations":[]}"""
                        path == "/$hash/create" && mode == "UNSUPPORTED" ->
                            """{"infoHash":"$hash","files":[{"idx":0,"name":"movie.rar","path":"movie.rar","length":1000000}]}"""
                        path == "/$hash/create" ->
                            """{"infoHash":"$hash","files":[{"idx":0,"name":"Movie.mkv","path":"Movie.mkv","length":900000000}]}"""
                        path == "/$hash/0/stats.json" && mode == "NO_PEERS" ->
                            """{"peers":0,"swarmSize":0,"downloadSpeed":0,"downloaded":0,"streamProgress":0.0,"warmedUp":false}"""
                        path == "/$hash/0/stats.json" ->
                            """{"peers":8,"swarmSize":20,"downloadSpeed":1500000,"downloaded":600000,"streamProgress":0.10,"warmedUp":true}"""
                        path == "/$hash/remove" -> """{"removed":true}"""
                        else -> "{}"
                    }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                },
            )
            .build()

        val settingsRepo = StreamingServerSettingsRepository(context)
        runBlocking(Dispatchers.IO) {
            settingsRepo.setServerUrl("http://192.168.1.50:11470")
            settingsRepo.setEnabled(true)
        }
        val serverRepo = StreamingServerRepository(
            settingsRepository = settingsRepo,
            client = StreamingServerClient(fakeClient),
            appScope = repoScope,
        )
        waitUntil { serverRepo.connectionState.value.normalizedServerUrl == "http://192.168.1.50:11470" }

        // 1. Happy path -> creates VOD session at http://192.168.1.50:11470/<hash>/0
        val launchSpec = torrentStore.createSession { id ->
            TorrentLaunchSpec(
                sessionId = id,
                infoHash = hash,
                sources = listOf("tracker:udp://tracker.example.com:6969"),
                title = "Movie",
                metaId = "tt123",
                metaType = "movie",
                resumePositionMs = 55_000L,
            )
        }
        val vmHappy = ConnectingToPeersViewModel(
            sessionId = launchSpec.sessionId,
            torrentSessionStore = torrentStore,
            streamingServerRepository = serverRepo,
            vodRepository = vodRepository,
            timeoutMs = 5_000L,
            pollIntervalMs = 20L,
        )
        waitUntil { vmHappy.uiState.value.stage == ConnectingStage.READY }
        assertEquals(ConnectingStage.READY, vmHappy.uiState.value.stage)
        assertTrue(requestedPaths.any { it == "POST /$hash/create" })
        assertTrue(requestedPaths.any { it == "GET /$hash/0/stats.json" })

        // 2. Cancel while waiting for peers -> triggers /remove
        modeRef.set("NO_PEERS")
        requestedPaths.clear()
        val vmCancel = ConnectingToPeersViewModel(
            sessionId = launchSpec.sessionId,
            torrentSessionStore = torrentStore,
            streamingServerRepository = serverRepo,
            vodRepository = vodRepository,
            timeoutMs = 5_000L,
            pollIntervalMs = 20L,
        )
        waitUntil { requestedPaths.any { it == "GET /$hash/0/stats.json" } }
        vmCancel.cancelAndCleanup()
        waitUntil { requestedPaths.any { it == "GET /$hash/remove" } }
        assertTrue(requestedPaths.any { it == "GET /$hash/remove" })

        // 3. Unsupported files -> UNSUPPORTED_FILES error
        modeRef.set("UNSUPPORTED")
        requestedPaths.clear()
        val vmUnsupported = ConnectingToPeersViewModel(
            sessionId = launchSpec.sessionId,
            torrentSessionStore = torrentStore,
            streamingServerRepository = serverRepo,
            vodRepository = vodRepository,
            timeoutMs = 500L,
            pollIntervalMs = 20L,
        )
        waitUntil { vmUnsupported.uiState.value.stage == ConnectingStage.ERROR }
        assertEquals(ConnectingStage.ERROR, vmUnsupported.uiState.value.stage)
        assertEquals(ConnectingErrorCategory.UNSUPPORTED_FILES, vmUnsupported.uiState.value.errorCategory)
        waitUntil { requestedPaths.any { it == "GET /$hash/remove" } }
        assertTrue(requestedPaths.any { it == "GET /$hash/remove" })

        // 4. Zero peers -> NO_PEERS timeout error
        modeRef.set("NO_PEERS")
        requestedPaths.clear()
        val vmNoPeers = ConnectingToPeersViewModel(
            sessionId = launchSpec.sessionId,
            torrentSessionStore = torrentStore,
            streamingServerRepository = serverRepo,
            vodRepository = vodRepository,
            timeoutMs = 120L,
            pollIntervalMs = 20L,
        )
        waitUntil { vmNoPeers.uiState.value.stage == ConnectingStage.ERROR }
        assertEquals(ConnectingStage.ERROR, vmNoPeers.uiState.value.stage)
        assertEquals(ConnectingErrorCategory.NO_PEERS, vmNoPeers.uiState.value.errorCategory)
        waitUntil { requestedPaths.any { it == "GET /$hash/remove" } }
        assertTrue(requestedPaths.any { it == "GET /$hash/remove" })
    }

    @Test
    fun playerViewModel_removesTorrentWhenCleared() {
        val hash = "fedcba9876543210fedcba9876543210fedcba98"
        val removeCalls = Collections.synchronizedList(mutableListOf<String>())
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val path = chain.request().url.encodedPath
                if (path.endsWith("/remove")) {
                    removeCalls += path
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"values":{"serverVersion":"4.20.8"}}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val settingsRepo = StreamingServerSettingsRepository(context)
        runBlocking(Dispatchers.IO) {
            settingsRepo.setServerUrl("http://192.168.1.50:11470")
            settingsRepo.setEnabled(true)
        }
        val serverRepo = StreamingServerRepository(
            settingsRepository = settingsRepo,
            client = StreamingServerClient(fakeClient),
            appScope = repoScope,
        )
        waitUntil { serverRepo.connectionState.value.normalizedServerUrl == "http://192.168.1.50:11470" }

        val vodSpec = vodRepository.createTorrentPlaybackSession(
            streamUrl = "http://192.168.1.50:11470/$hash/0",
            infoHash = hash,
            fileIdx = 0,
            sources = emptyList(),
            filename = "movie.mkv",
            title = "Movie",
            subtitle = "",
            metaId = "tt999",
            metaType = "movie",
            episodeId = "tt999",
            episodeTitle = "",
            season = null,
            episodeNumber = null,
            posterUrl = "",
            streamName = "Torrent",
            resumePositionMs = 0L,
        )

        val channelRepo = ChannelRepository(database.channelDao())
        val playbackSettingsRepo = PlaybackSettingsRepository(context)
        val guideSettingsRepo = GuideSettingsRepository(context)
        val guideRepo = GuideRepository(database, fakeClient, guideSettingsRepo)

        val playerVm = PlayerViewModel(
            initialChannelId = null,
            initialGroupKey = "",
            initialVodSessionId = vodSpec.sessionId,
            appContext = context,
            okHttpClient = fakeClient,
            channelRepository = channelRepo,
            playbackSettingsRepository = playbackSettingsRepo,
            guideRepository = guideRepo,
            guideSettingsRepository = guideSettingsRepo,
            vodPlaybackSessionStore = playbackStore,
            vodRepository = vodRepository,
            streamingServerRepository = serverRepo,
        )

        val store = androidx.lifecycle.ViewModelStore()
        val holderFactory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = playerVm as T
        }
        androidx.lifecycle.ViewModelProvider(store, holderFactory)[PlayerViewModel::class.java]
        store.clear()

        waitUntil { removeCalls.any { it == "/$hash/remove" } }
        assertTrue(removeCalls.any { it == "/$hash/remove" })
    }

    private fun waitUntil(timeoutMs: Long = 5_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        val shadowLooper = Shadows.shadowOf(Looper.getMainLooper())
        while (System.currentTimeMillis() < deadline && !condition()) {
            shadowLooper.idleFor(Duration.ofMillis(20))
            Thread.sleep(20)
        }
    }
}
