package com.example

import android.app.Application
import android.content.Context
import com.example.addons.data.AddonRepository
import com.example.addons.data.StremioHttpClient
import com.example.assistant.ToolRegistry
import com.example.assistant.registerLiveTvTools
import com.example.command.CommandRouter
import com.example.core.database.AppDatabase
import com.example.guide.data.GuideRepository
import com.example.guide.data.GuideWorkScheduler
import com.example.history.PlaybackHistoryRepository
import com.example.live.data.ChannelRepository
import com.example.playlists.data.M3uStreamParser
import com.example.playlists.data.PlaylistRepository
import com.example.playlists.data.XtreamClient
import com.example.settings.data.AppearanceSettingsRepository
import com.example.settings.data.AssistantSettingsRepository
import com.example.settings.data.DeveloperSettingsRepository
import com.example.settings.data.GuideSettingsRepository
import com.example.settings.data.HistorySettingsRepository
import com.example.settings.data.PlaybackSettingsRepository
import com.example.playlists.data.BuiltInTestPlaylist
import com.example.vod.data.ProviderVodRepository
import com.example.vod.data.ProviderVodWorkScheduler
import com.example.vod.data.VodPlaybackSessionStore
import com.example.vod.data.VodRepository
import com.example.vpn.WarpRegistrationClient
import com.example.vpn.WarpSettingsRepository
import com.example.vpn.WarpVpnRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class AppContainer(application: Application) {
    val appContext: Context = application.applicationContext

    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    val database: AppDatabase by lazy {
        AppDatabase.create(application)
    }

    private val m3uStreamParser: M3uStreamParser by lazy { M3uStreamParser() }
    private val xtreamClient: XtreamClient by lazy { XtreamClient(okHttpClient) }

    val groupOverrideRepository: com.example.settings.data.GroupOverrideRepository by lazy {
        com.example.settings.data.GroupOverrideRepository(database)
    }

    val playlistRepository: PlaylistRepository by lazy {
        PlaylistRepository(
            database = database,
            okHttpClient = okHttpClient,
            m3uStreamParser = m3uStreamParser,
            xtreamClient = xtreamClient,
            groupOverrideRepository = groupOverrideRepository,
        )
    }

    val historySettingsRepository: HistorySettingsRepository by lazy {
        HistorySettingsRepository(application)
    }

    val channelRepository: ChannelRepository by lazy {
        ChannelRepository(
            channelDao = database.channelDao(),
            historySettingsRepository = historySettingsRepository,
        )
    }

    val playbackSettingsRepository: PlaybackSettingsRepository by lazy {
        PlaybackSettingsRepository(application)
    }

    val streamingServerSettingsRepository: com.example.streaming.StreamingServerSettingsRepository by lazy {
        com.example.streaming.StreamingServerSettingsRepository(application)
    }

    val streamingServerClient: com.example.streaming.StreamingServerClient by lazy {
        com.example.streaming.StreamingServerClient(okHttpClient)
    }

    val torrServerClient: com.example.streaming.TorrServerClient by lazy {
        com.example.streaming.TorrServerClient(okHttpClient)
    }

    val embeddedTorrServerManager: com.example.streaming.EmbeddedTorrServerManager by lazy {
        com.example.streaming.EmbeddedTorrServerManager(
            appContext = appContext,
            torrServerClient = torrServerClient,
        )
    }

    val streamingServerRepository: com.example.streaming.StreamingServerRepository by lazy {
        com.example.streaming.StreamingServerRepository(
            settingsRepository = streamingServerSettingsRepository,
            client = streamingServerClient,
            torrServerClient = torrServerClient,
            embeddedTorrServerManager = embeddedTorrServerManager,
            playbackSettingsRepository = playbackSettingsRepository,
        )
    }

    val torrentLaunchSessionStore: com.example.streaming.TorrentLaunchSessionStore by lazy {
        com.example.streaming.TorrentLaunchSessionStore()
    }

    val guideSettingsRepository: GuideSettingsRepository by lazy {
        GuideSettingsRepository(application)
    }

    val appearanceSettingsRepository: AppearanceSettingsRepository by lazy {
        AppearanceSettingsRepository(application)
    }

    val guideRepository: GuideRepository by lazy {
        GuideRepository(
            database = database,
            okHttpClient = okHttpClient,
            guideSettingsRepository = guideSettingsRepository,
        )
    }

    val stremioHttpClient: StremioHttpClient by lazy {
        StremioHttpClient(baseOkHttpClient = okHttpClient)
    }

    val addonRepository: AddonRepository by lazy {
        AddonRepository(
            addonDao = database.addonDao(),
            httpClient = stremioHttpClient,
            context = appContext,
        )
    }

    val providerVodRepository: ProviderVodRepository by lazy {
        ProviderVodRepository(
            database = database,
            xtreamClient = xtreamClient,
        )
    }

    val vodPlaybackSessionStore: VodPlaybackSessionStore by lazy {
        VodPlaybackSessionStore()
    }

    val vodRepository: VodRepository by lazy {
        VodRepository(
            addonRepository = addonRepository,
            httpClient = stremioHttpClient,
            vodLibraryDao = database.vodLibraryDao(),
            playbackSessionStore = vodPlaybackSessionStore,
            providerVodRepository = providerVodRepository,
            playbackSettingsRepository = playbackSettingsRepository,
            historySettingsRepository = historySettingsRepository,
        )
    }

    val playbackHistoryRepository: PlaybackHistoryRepository by lazy {
        PlaybackHistoryRepository(
            channelRepository = channelRepository,
            vodRepository = vodRepository,
            addonDao = database.addonDao(),
            historySettingsRepository = historySettingsRepository,
        )
    }

    val isAssistantAvailable: Boolean by lazy {
        com.example.assistant.AssistantAvailability.isConfigured(appContext)
    }

    val assistantSettingsRepository: AssistantSettingsRepository by lazy {
        AssistantSettingsRepository(application)
    }

    val developerSettingsRepository: DeveloperSettingsRepository by lazy {
        DeveloperSettingsRepository(application)
    }

    val warpSettingsRepository: WarpSettingsRepository by lazy {
        WarpSettingsRepository(application)
    }

    val warpRegistrationClient: WarpRegistrationClient by lazy {
        WarpRegistrationClient(okHttpClient)
    }

    val warpVpnRepository: WarpVpnRepository by lazy {
        WarpVpnRepository(
            appContext = appContext,
            settingsRepository = warpSettingsRepository,
            registrationClient = warpRegistrationClient,
        )
    }

    val assistKeyEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    val commandRouter: CommandRouter by lazy {
        CommandRouter(channelRepository = channelRepository)
    }

    val toolRegistry: ToolRegistry by lazy {
        ToolRegistry().apply {
            registerLiveTvTools(
                toolRegistry = this,
                channelRepository = channelRepository,
                commandRouter = commandRouter,
                guideRepository = guideRepository,
                vodRepository = vodRepository,
                playbackHistoryRepository = playbackHistoryRepository,
                streamingServerRepository = streamingServerRepository,
                torrentSessionStore = torrentLaunchSessionStore,
            )
        }
    }
}

class PureStreamApp : Application() {
    lateinit var container: AppContainer
        private set

    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        runCatching {
            GuideWorkScheduler.schedulePeriodicSync(this)
            ProviderVodWorkScheduler.schedulePeriodicSync(this)
        }
        applicationScope.launch {
            runCatching {
                container.playbackHistoryRepository.applyRetentionPolicy()
            }
            runCatching {
                BuiltInTestPlaylist.seedIfNeeded(
                    context = this@PureStreamApp,
                    playlistDao = container.database.playlistDao(),
                    playlistRepository = container.playlistRepository,
                    guideRepository = container.guideRepository,
                    providerVodRepository = container.providerVodRepository,
                )
            }
            runCatching {
                container.warpVpnRepository.autoConnectIfConfigured()
            }
        }
    }
}
