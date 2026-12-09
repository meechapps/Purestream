package com.example.streaming

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.addons.data.AddonRepository
import com.example.addons.data.StremioHttpClient
import com.example.core.database.AppDatabase
import com.example.vod.data.VodPlaybackSessionStore
import com.example.vod.data.VodRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EmbeddedTorrServerIntegrationTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var playbackStore: VodPlaybackSessionStore
    private lateinit var torrentStore: TorrentLaunchSessionStore
    private lateinit var vodRepository: VodRepository
    private lateinit var repoScope: CoroutineScope

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        playbackStore = VodPlaybackSessionStore()
        torrentStore = TorrentLaunchSessionStore()
        repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        val stubHttp = StremioHttpClient(OkHttpClient())
        val addonRepo = AddonRepository(
            addonDao = database.addonDao(),
            httpClient = stubHttp,
            context = context,
        )
        vodRepository = VodRepository(
            addonRepository = addonRepo,
            httpClient = stubHttp,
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
    fun torrServerClient_parsesEchoAddGetFileStatsAndBuildsPlayUrl() = runTest {
        val hash = "a1b2c3d4e5f60718293a4b5c6d7e8f9012345678"
        val bodies = Collections.synchronizedList(mutableListOf<String>())
        val fakeClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                val path = req.url.encodedPath
                val bodyStr = req.body?.let { body ->
                    Buffer().also { body.writeTo(it) }.readUtf8()
                }.orEmpty()
                bodies += "${req.method} $path $bodyStr"

                val respBody = when {
                    path == "/echo" -> "MatriX.134"
                    path == "/settings" && bodyStr.contains("\"get\"") ->
                        """{"CacheSize":100663296,"ReaderReadAHead":95}"""
                    path == "/settings" && bodyStr.contains("\"set\"") -> "{}"
                    path == "/torrents" && bodyStr.contains("\"add\"") -> """
                        {
                          "hash": "$hash",
                          "title": "Sample Show",
                          "stat": 3,
                          "active_peers": 6,
                          "connected_seeders": 4,
                          "total_peers": 18,
                          "download_speed": 2621440,
                          "preload_size": 1048576,
                          "preloaded_bytes": 524288,
                          "file_stats": [
                            {"id": 1, "path": "Show/Show.S01E01.mkv", "length": 800000000},
                            {"id": 2, "path": "Show/Show.S01E02.mkv", "length": 850000000}
                          ]
                        }
                    """.trimIndent()
                    path == "/torrents" && bodyStr.contains("\"get\"") -> """
                        {
                          "hash": "$hash",
                          "stat": 3,
                          "active_peers": 9,
                          "connected_seeders": 5,
                          "total_peers": 22,
                          "download_speed": 3145728,
                          "preload_size": 1048576,
                          "preloaded_bytes": 1048576
                        }
                    """.trimIndent()
                    else -> "{}"
                }
                val contentType = if (path == "/echo") "text/plain" else "application/json"
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(respBody.toResponseBody(contentType.toMediaType()))
                    .build()
            }
            .build()

        val client = TorrServerClient(fakeClient)
        val info = client.fetchServerInfo(LOCAL_BUILTIN_TORRSERVER_URL)
        assertEquals("MatriX.134", info.serverVersion)

        assertTrue(client.applyCacheSizeMb(LOCAL_BUILTIN_TORRSERVER_URL, 64))
        assertTrue(bodies.any { it.contains("POST /settings") && it.contains("67108864") })

        val created = client.createTorrent(
            baseServerUrl = LOCAL_BUILTIN_TORRSERVER_URL,
            infoHash = hash,
            sources = listOf("dht:$hash", "tracker:udp://tracker.example.org:6969/announce"),
            title = "Sample Show",
        )
        assertEquals(2, created.files.size)
        assertEquals(1, created.files[0].index)
        assertEquals(2, created.files[1].index)
        assertTrue(bodies.any { it.contains("POST /torrents") && it.contains("tracker.example.org") })

        // Mapping 0-based Stremio fileIdx=1 -> 1-based TorrServer file_stats id=2
        val picked = TorrentFileSelector.pickFile(
            files = created.files,
            explicitFileIdx = 1,
            isOneBasedFileIds = true,
        )
        assertEquals(2, picked.index)

        val stats = client.fetchStats(LOCAL_BUILTIN_TORRSERVER_URL, hash)
        assertEquals(9, stats.peers)
        assertEquals(22, stats.swarmSize)
        assertEquals(100, stats.bufferedPercent)
        assertTrue(stats.warmedUp)

        val playUrl = client.buildStreamPlaybackUrl(LOCAL_BUILTIN_TORRSERVER_URL, hash, picked.index)
        assertEquals("$LOCAL_BUILTIN_TORRSERVER_URL/stream?link=$hash&index=2&play", playUrl)
    }

    @Test
    fun builtInTorrServerManager_and_connectingViewModel_acquireAndReleaseForegroundServiceHold() {
        val hash = "fedcba9876543210fedcba9876543210fedcba98"
        val startCount = AtomicInteger(0)
        val stopCount = AtomicInteger(0)
        val serverStarted = AtomicInteger(0)
        val requests = Collections.synchronizedList(mutableListOf<String>())

        val fakeClient = OkHttpClient.Builder()
            .addInterceptor(
                Interceptor { chain ->
                    val req = chain.request()
                    val path = req.url.encodedPath
                    val query = req.url.encodedQuery.orEmpty()
                    val bodyStr = req.body?.let { b ->
                        Buffer().also { b.writeTo(it) }.readUtf8()
                    }.orEmpty()
                    requests += "${req.method} $path?$query $bodyStr"

                    if (path == "/echo" && serverStarted.get() == 0) {
                        return@Interceptor Response.Builder()
                            .request(req)
                            .protocol(Protocol.HTTP_1_1)
                            .code(503)
                            .message("Not started")
                            .body("".toResponseBody(null))
                            .build()
                    }

                    val respBody = when {
                        path == "/echo" -> "MatriX.134"
                        path == "/settings" -> """{"CacheSize":67108864}"""
                        path == "/torrents" && bodyStr.contains("\"add\"") -> """
                            {
                              "hash": "$hash",
                              "file_stats": [
                                {"id": 1, "path": "Feature.Film.2024.mkv", "length": 1500000000}
                              ]
                            }
                        """.trimIndent()
                        path == "/torrents" && bodyStr.contains("\"get\"") -> """
                            {
                              "hash": "$hash",
                              "stat": 3,
                              "active_peers": 5,
                              "total_peers": 14,
                              "download_speed": 1024000,
                              "preload_size": 524288,
                              "preloaded_bytes": 524288
                            }
                        """.trimIndent()
                        else -> "{}"
                    }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(respBody.toResponseBody("application/json".toMediaType()))
                        .build()
                },
            )
            .build()

        val fakeRuntime = object : EmbeddedTorrServerRuntime {
            override fun initContext(context: Context) {}
            override fun startServer(dataDirPath: String) {
                serverStarted.incrementAndGet()
            }
            override fun stopServer() {
                serverStarted.set(0)
            }
        }

        val torrClient = TorrServerClient(fakeClient)
        val manager = EmbeddedTorrServerManager(
            appContext = context,
            torrServerClient = torrClient,
            runtime = fakeRuntime,
            serviceScope = repoScope,
            startForegroundServiceHook = { startCount.incrementAndGet() },
            stopForegroundServiceHook = { stopCount.incrementAndGet() },
        )

        val settingsRepo = StreamingServerSettingsRepository(context)
        val serverRepo = StreamingServerRepository(
            settingsRepository = settingsRepo,
            client = StreamingServerClient(fakeClient),
            torrServerClient = torrClient,
            embeddedTorrServerManager = manager,
            appScope = repoScope,
        )

        waitUntil {
            serverRepo.connectionState.value.isConnected &&
                serverRepo.connectionState.value.backendMode == StreamingServerBackendMode.BUILTIN_TORRSERVER
        }
        assertEquals("Built-in TorrServer", serverRepo.connectionState.value.hostOnly)
        // Engine should stay lazy on app launch until actually needed
        assertEquals(0, serverStarted.get())

        val launchSpec = torrentStore.createSession { id ->
            TorrentLaunchSpec(
                sessionId = id,
                infoHash = hash,
                explicitFileIdx = 0, // 0-based Stremio index -> maps to TorrServer id 1
                title = "Feature Film",
                metaId = "tt11111",
                metaType = "movie",
            )
        }

        val vm = ConnectingToPeersViewModel(
            sessionId = launchSpec.sessionId,
            torrentSessionStore = torrentStore,
            streamingServerRepository = serverRepo,
            vodRepository = vodRepository,
            timeoutMs = 5_000L,
            pollIntervalMs = 25L,
        )

        waitUntil { vm.uiState.value.stage == ConnectingStage.READY }
        assertEquals(1, serverStarted.get())
        assertTrue(startCount.get() >= 1)
        assertTrue(requests.any { it.contains("/stream?link=$hash&index=1&preload") })
        assertEquals("Feature.Film.2024.mkv", vm.uiState.value.selectedFilename)

        val createdVodId = runBlocking { vm.readySessionEvents.first() }
        val createdVodSpec = playbackStore.getSession(createdVodId)
        assertEquals("$LOCAL_BUILTIN_TORRSERVER_URL/stream?link=$hash&index=1&play", createdVodSpec?.streamUrl)

        // Removing torrent after playback ends drops it from TorrServer and stops foreground hold
        serverRepo.removeTorrentAsync(hash)
        waitUntil { stopCount.get() >= 1 }
        assertTrue(requests.any { it.contains("\"action\":\"rem\"") && it.contains(hash) })
        assertFalse(stopCount.get() == 0)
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
