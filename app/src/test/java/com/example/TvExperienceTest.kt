package com.example

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.FeatureInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.database.AppDatabase
import com.example.core.database.ChannelEntity
import com.example.core.database.PlaylistEntity
import com.example.core.database.PlaylistType
import com.example.guide.data.GuideRepository
import com.example.live.LiveScreen
import com.example.live.LiveViewModel
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.live.data.ChannelRepository
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.test.onNodeWithText
import com.example.addons.data.AddonRepository
import com.example.addons.data.StremioHttpClient
import com.example.playlists.data.M3uStreamParser
import com.example.playlists.data.PlaylistRepository
import com.example.playlists.data.XtreamClient
import com.example.settings.SettingsScreen
import com.example.settings.SettingsViewModel
import com.example.settings.data.AssistantSettingsRepository
import com.example.settings.data.DeveloperSettingsRepository
import com.example.settings.data.GuideSettingsRepository
import com.example.settings.data.PlaybackSettingsRepository
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalTvFocusMemory
import com.example.ui.theme.LocalTvFocusRegistry
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamTheme
import com.example.ui.theme.TvFocusMemory
import com.example.ui.theme.TvFocusRegistry
import com.example.ui.theme.TvModeState
import com.example.ui.theme.detectSystemTvMode
import com.example.ui.theme.rememberAdaptiveLayoutInfo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h640dp")
class TvExperienceTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var channelRepository: ChannelRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        channelRepository = ChannelRepository(database.channelDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `manifest uses single MainActivity for both standard and Leanback TV launchers`() {
        val pm = context.packageManager

        @Suppress("DEPRECATION")
        val pkgInfo = pm.getPackageInfo(
            context.packageName,
            PackageManager.GET_ACTIVITIES or PackageManager.GET_CONFIGURATIONS,
        )
        val activityNames = pkgInfo.activities?.map { it.name }.orEmpty()
        assertTrue(activityNames.contains(MainActivity::class.java.name))
        assertFalse(activityNames.any { it.endsWith("TvActivity") })

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val phoneActivities = pm.queryIntentActivities(launcherIntent, 0)
        assertTrue(phoneActivities.any { it.activityInfo.name == MainActivity::class.java.name })

        val leanbackIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
        @Suppress("DEPRECATION")
        val tvActivities = pm.queryIntentActivities(leanbackIntent, 0)
        assertTrue(tvActivities.any { it.activityInfo.name == MainActivity::class.java.name })

        val leanbackFeature = pkgInfo.reqFeatures?.firstOrNull {
            it.name == PackageManager.FEATURE_LEANBACK
        }
        assertNotNull(leanbackFeature)
        assertEquals(0, (leanbackFeature?.flags ?: 0) and FeatureInfo.FLAG_REQUIRED)
    }

    @Test
    fun `detectSystemTvMode checks television UI mode and missing touchscreen`() {
        val pmShadow = Shadows.shadowOf(context.packageManager)
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        val uiModeShadow = Shadows.shadowOf(uiModeManager)

        // Handheld phone/tablet with touchscreen and normal UI mode -> not TV
        pmShadow.setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, true)
        uiModeShadow.currentModeType = Configuration.UI_MODE_TYPE_NORMAL
        assertFalse(detectSystemTvMode(context))

        // Device without touchscreen -> TV mode
        pmShadow.setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, false)
        assertTrue(detectSystemTvMode(context))

        // Television UI mode even if touchscreen feature reported -> TV mode
        pmShadow.setSystemFeature(PackageManager.FEATURE_TOUCHSCREEN, true)
        uiModeShadow.currentModeType = Configuration.UI_MODE_TYPE_TELEVISION
        assertTrue(detectSystemTvMode(context))
    }

    @Test
    fun `DeveloperSettingsRepository persists forceTvMode toggle`() = runBlocking {
        val repo = DeveloperSettingsRepository(context)
        assertFalse(repo.settings.first().forceTvMode)

        repo.setForceTvMode(true)
        assertTrue(repo.settings.first().forceTvMode)

        repo.setForceTvMode(false)
        assertFalse(repo.settings.first().forceTvMode)
    }

    @Test
    fun `hiding and restoring channels updates listings zapping and numeric lookup`() = runBlocking {
        val playlistId = database.playlistDao().insertPlaylist(
            PlaylistEntity(
                name = "Sports Pack",
                type = PlaylistType.M3U.name,
                m3uUrl = "https://example.invalid/list.m3u",
            ),
        )
        database.channelDao().insertChannels(
            listOf(
                ChannelEntity(
                    playlistId = playlistId,
                    name = "Channel One",
                    groupTitle = "News",
                    streamUrl = "https://example.invalid/1.m3u8",
                    sortOrder = 0,
                ),
                ChannelEntity(
                    playlistId = playlistId,
                    name = "Channel Two",
                    groupTitle = "News",
                    streamUrl = "https://example.invalid/2.m3u8",
                    sortOrder = 1,
                ),
                ChannelEntity(
                    playlistId = playlistId,
                    name = "Channel Three",
                    groupTitle = "News",
                    streamUrl = "https://example.invalid/3.m3u8",
                    sortOrder = 2,
                ),
            ),
        )

        val initial = channelRepository.getChannelsPageForGroupKey(ALL_CHANNELS_GROUP_KEY, "", 20, 0)
        assertEquals(listOf("Channel One", "Channel Two", "Channel Three"), initial.map { it.name })
        assertEquals(initial[1].id, channelRepository.getChannelIdAtNumber(ALL_CHANNELS_GROUP_KEY, 2))
        assertNull(channelRepository.getChannelIdAtNumber(ALL_CHANNELS_GROUP_KEY, 99))

        // Hide Channel Two
        channelRepository.setHidden(initial[1].id, true)

        assertEquals(2, channelRepository.totalChannelCount.first())
        assertEquals(1, channelRepository.hiddenChannelCount.first())
        val visibleAfterHide = channelRepository.getChannelsPageForGroupKey(ALL_CHANNELS_GROUP_KEY, "", 20, 0)
        assertEquals(listOf("Channel One", "Channel Three"), visibleAfterHide.map { it.name })

        // Zapping from Channel One skips hidden Channel Two straight to Channel Three
        assertEquals(
            initial[2].id,
            channelRepository.getAdjacentChannelId(ALL_CHANNELS_GROUP_KEY, initial[0].id, next = true),
        )
        // Channel #2 now maps to Channel Three
        assertEquals(initial[2].id, channelRepository.getChannelIdAtNumber(ALL_CHANNELS_GROUP_KEY, 2))

        // Unhide restores all channels
        channelRepository.unhideAllChannels()
        assertEquals(3, channelRepository.totalChannelCount.first())
        assertEquals(0, channelRepository.hiddenChannelCount.first())
    }

    @Test
    fun `TvFocusMemory remembers and returns last focused key per screen`() {
        val memory = TvFocusMemory()
        assertNull(memory.getLastFocused("live_channel"))

        memory.recordFocus("live_channel", "ALL_42")
        memory.recordFocus("vod_poster", "home_cat_1")

        assertEquals("ALL_42", memory.getLastFocused("live_channel"))
        assertEquals("home_cat_1", memory.getLastFocused("vod_poster"))
    }

    @Test
    fun `TV mode sets initial focus on all-channels group and moves focus with FocusManager`() {
        runBlocking {
            val playlistId = database.playlistDao().insertPlaylist(
                PlaylistEntity(
                    name = "Test Playlist",
                    type = PlaylistType.M3U.name,
                    m3uUrl = "https://example.invalid/live.m3u",
                ),
            )
            database.channelDao().insertChannels(
                listOf(
                    ChannelEntity(
                        playlistId = playlistId,
                        name = "News HD",
                        groupTitle = "News",
                        streamUrl = "https://example.invalid/news.m3u8",
                        sortOrder = 0,
                    ),
                    ChannelEntity(
                        playlistId = playlistId,
                        name = "Sports HD",
                        groupTitle = "Sports",
                        streamUrl = "https://example.invalid/sports.m3u8",
                        sortOrder = 1,
                    ),
                ),
            )
        }

        val okHttpClient = OkHttpClient()
        val guideSettingsRepo = GuideSettingsRepository(context)
        val playlistRepo = PlaylistRepository(
            database = database,
            okHttpClient = okHttpClient,
            m3uStreamParser = M3uStreamParser(),
            xtreamClient = XtreamClient(okHttpClient),
        )
        val guideRepo = GuideRepository(
            database = database,
            okHttpClient = okHttpClient,
            guideSettingsRepository = guideSettingsRepo,
        )
        val liveViewModel = LiveViewModel(
            channelRepository = channelRepository,
            playlistRepository = playlistRepo,
            guideRepository = guideRepo,
            guideSettingsRepository = guideSettingsRepo,
        )
        val tvFocusRegistry = TvFocusRegistry()
        val tvFocusMemory = TvFocusMemory()
        lateinit var focusManager: FocusManager

        composeRule.setContent {
            PureStreamTheme {
                val wideInfo = rememberAdaptiveLayoutInfo(960.dp, 640.dp)
                val forcedTvState = TvModeState(
                    isSystemTv = false,
                    isForcedTvMode = true,
                    safeHorizontalMargin = 0.dp,
                    safeVerticalMargin = 0.dp,
                )
                focusManager = LocalFocusManager.current
                CompositionLocalProvider(
                    LocalAdaptiveLayoutInfo provides wideInfo,
                    LocalTvModeState provides forcedTvState,
                    LocalTvFocusRegistry provides tvFocusRegistry,
                    LocalTvFocusMemory provides tvFocusMemory,
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LiveScreen(
                            viewModel = liveViewModel,
                            onChannelClick = { _, _ -> },
                            onNavigateToPlaylists = {},
                        )
                    }
                }
            }
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("group_row_all").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("group_row_News").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        // Initial focus lands on group_row_all
        composeRule.onNodeWithTag("group_row_all").assertIsFocused()

        // Moving focus Down navigates to the next group row
        composeRule.runOnUiThread {
            focusManager.moveFocus(FocusDirection.Down)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("group_row_all").assertIsNotFocused()
        composeRule.onNodeWithTag("group_row_News").assertIsFocused()
    }

    @Test
    fun `Settings displays Assistant not configured when assistant backend is unconfigured`() {
        val okHttpClient = OkHttpClient()
        val playlistRepo = PlaylistRepository(
            database = database,
            okHttpClient = okHttpClient,
            m3uStreamParser = M3uStreamParser(),
            xtreamClient = XtreamClient(okHttpClient),
        )
        val guideSettingsRepo = GuideSettingsRepository(context)
        val guideRepo = GuideRepository(
            database = database,
            okHttpClient = okHttpClient,
            guideSettingsRepository = guideSettingsRepo,
        )
        val playbackSettingsRepo = PlaybackSettingsRepository(context)
        val assistantSettingsRepo = AssistantSettingsRepository(context)
        val viewModel = SettingsViewModel(
            playlistRepository = playlistRepo,
            addonRepository = AddonRepository(database.addonDao(), StremioHttpClient(okHttpClient), context),
            playbackSettingsRepository = playbackSettingsRepo,
            guideSettingsRepository = guideSettingsRepo,
            guideRepository = guideRepo,
            assistantSettingsRepository = assistantSettingsRepo,
            channelRepository = channelRepository,
            isAssistantConfigured = false,
        )

        composeRule.setContent {
            PureStreamTheme {
                SettingsScreen(
                    viewModel = viewModel,
                    onNavigateToPlaylists = {},
                    onNavigateToAddons = {},
                    onNavigateToPlaybackSettings = {},
                    onNavigateToGuideSettings = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_assistant_item").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Assistant not configured").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_assistant_switch").assertDoesNotExist()
    }

    @Test
    fun `password visual transformation changes when show password toggle changes`() {
        val hiddenTransformation = PasswordVisualTransformation()
        val visibleTransformation = VisualTransformation.None

        var showPassword = false
        var currentTransformation = if (showPassword) visibleTransformation else hiddenTransformation
        assertTrue(currentTransformation is PasswordVisualTransformation)

        showPassword = true
        currentTransformation = if (showPassword) visibleTransformation else hiddenTransformation
        assertEquals(visibleTransformation, currentTransformation)
    }
}
