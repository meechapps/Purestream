package com.example.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import android.net.Uri
import com.example.AppContainer
import com.example.R
import com.example.addons.AddonsSettingsScreen
import com.example.addons.AddonsSettingsViewModel
import com.example.assistant.AssistantSheet
import com.example.assistant.AssistantViewModel
import com.example.command.AppScreenTarget
import com.example.command.CommandAction
import com.example.live.LiveScreen
import com.example.live.LiveViewModel
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.player.PlayerScreen
import com.example.player.PlayerViewModel
import com.example.playlists.PlaylistsScreen
import com.example.playlists.PlaylistsViewModel
import com.example.settings.PlaybackSettingsScreen
import com.example.settings.PlaybackSettingsViewModel
import com.example.settings.SettingsScreen
import com.example.settings.SettingsViewModel
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.rememberAdaptiveLayoutInfo
import com.example.ui.theme.tvFocusStyle
import com.example.vod.VodDetailsScreen
import com.example.vod.VodDetailsViewModel
import com.example.vod.VodScreen
import com.example.vod.VodViewModel

import com.example.guide.GuideScreen
import com.example.guide.GuideViewModel
import com.example.settings.GuideSettingsScreen
import com.example.settings.GuideSettingsViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PureStreamAppShell(
    appContainer: AppContainer,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val destinations = TopLevelDestination.entries
    val showTopLevelChrome = destinations.any { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    } || currentDestination == null

    val navigateToTab: (TopLevelDestination) -> Unit = { destination ->
        navController.navigate(destination.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(Unit) {
        appContainer.addonRepository.ensureBuiltInAddonsSeeded()
    }

    val pendingAction by appContainer.commandRouter.pendingAction.collectAsStateWithLifecycle()
    LaunchedEffect(pendingAction) {
        val action = pendingAction ?: return@LaunchedEffect
        when (action) {
            is CommandAction.OpenChannel -> {
                navController.navigate(playerRoute(action.channelId, ALL_CHANNELS_GROUP_KEY)) {
                    launchSingleTop = true
                }
            }
            is CommandAction.OpenVodSession -> {
                navController.navigate(vodPlayerRoute(action.sessionId)) {
                    launchSingleTop = true
                }
            }
            is CommandAction.SearchChannels -> {
                navigateToTab(TopLevelDestination.LIVE)
            }
            is CommandAction.NavigateToScreen -> {
                when (action.screen) {
                    AppScreenTarget.LIVE,
                    AppScreenTarget.FAVORITES -> navigateToTab(TopLevelDestination.LIVE)
                    AppScreenTarget.GUIDE -> navigateToTab(TopLevelDestination.GUIDE)
                    AppScreenTarget.VOD -> navigateToTab(TopLevelDestination.VOD)
                    AppScreenTarget.SETTINGS -> navigateToTab(TopLevelDestination.SETTINGS)
                    AppScreenTarget.PLAYLISTS -> navController.navigate(ROUTE_PLAYLISTS) {
                        launchSingleTop = true
                    }
                }
            }
        }
        appContainer.commandRouter.consumePendingAction()
    }

    val assistantViewModel: AssistantViewModel = viewModel(
        factory = AssistantViewModel.provideFactory(
            assistantSettingsRepository = appContainer.assistantSettingsRepository,
            toolRegistry = appContainer.toolRegistry,
        ),
    )
    val assistantUiState by assistantViewModel.uiState.collectAsStateWithLifecycle()
    var isAssistantSheetOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(assistantUiState.isEnabled) {
        if (!assistantUiState.isEnabled) {
            isAssistantSheetOpen = false
        }
    }

    LaunchedEffect(Unit) {
        assistantViewModel.closeSheetEvents.collect {
            isAssistantSheetOpen = false
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val adaptiveInfo = rememberAdaptiveLayoutInfo(
            availableWidth = maxWidth,
            availableHeight = maxHeight,
        )
        val useNavigationRail = adaptiveInfo.isWideScreen

        CompositionLocalProvider(LocalAdaptiveLayoutInfo provides adaptiveInfo) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                floatingActionButton = {
                    if (showTopLevelChrome && assistantUiState.isEnabled) {
                        FloatingActionButton(
                            onClick = { isAssistantSheetOpen = true },
                            shape = CircleShape,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .tvFocusStyle(CircleShape)
                                .testTag("assistant_fab"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = stringResource(R.string.assistant_fab_description),
                            )
                        }
                    }
                },
                topBar = {
                    if (showTopLevelChrome) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(brush = PureStreamThemeTokens.colors.headerGradient),
                        ) {
                            CenterAlignedTopAppBar(
                                title = {
                                    Text(
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                                    containerColor = Color.Transparent,
                                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                                ),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(PureStreamThemeTokens.colors.headerBorder.copy(alpha = 0.45f)),
                            )
                        }
                    }
                },
                bottomBar = {
                    if (showTopLevelChrome && !useNavigationRail) {
                        val navItemColors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.tertiary,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ) {
                                destinations.forEach { destination ->
                                    val selected = currentDestination?.hierarchy?.any {
                                        it.route == destination.route
                                    } == true
                                    val label = stringResource(destination.labelResId)
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateToTab(destination) },
                                        colors = navItemColors,
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) {
                                                    destination.selectedIcon
                                                } else {
                                                    destination.unselectedIcon
                                                },
                                                contentDescription = label,
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier
                                            .tvFocusStyle(RoundedCornerShape(16.dp))
                                            .testTag(destination.testTag),
                                    )
                                }
                            }
                        }
                    }
                },
            ) { innerPadding ->
                val contentModifier = if (showTopLevelChrome) {
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                } else {
                    Modifier.fillMaxSize()
                }

                Row(modifier = contentModifier) {
                    if (showTopLevelChrome && useNavigationRail) {
                        val railItemColors = NavigationRailItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary,
                            unselectedIconColor = MaterialTheme.colorScheme.tertiary,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxHeight()
                                .windowInsetsPadding(
                                    WindowInsets.safeDrawing.only(
                                        WindowInsetsSides.Start + WindowInsetsSides.Vertical,
                                    ),
                                ),
                        ) {
                            Spacer(modifier = Modifier.weight(1f))
                            destinations.forEach { destination ->
                                val selected = currentDestination?.hierarchy?.any {
                                    it.route == destination.route
                                } == true
                                val label = stringResource(destination.labelResId)
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateToTab(destination) },
                                    colors = railItemColors,
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) {
                                                destination.selectedIcon
                                            } else {
                                                destination.unselectedIcon
                                            },
                                            contentDescription = label,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .tvFocusStyle(RoundedCornerShape(16.dp))
                                        .testTag(destination.testTag),
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                        )
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        PureStreamNavHost(
                            navController = navController,
                            appContainer = appContainer,
                        )
                    }
                }
            }

            if (isAssistantSheetOpen && assistantUiState.isEnabled) {
                AssistantSheet(
                    uiState = assistantUiState,
                    onDismiss = { isAssistantSheetOpen = false },
                    onInputChanged = assistantViewModel::onInputChanged,
                    onSendClick = assistantViewModel::sendCurrentInput,
                    onVoiceResult = assistantViewModel::sendVoiceResult,
                    onSetListening = assistantViewModel::setListening,
                    onShowNotice = assistantViewModel::showNotice,
                    onClearNotice = assistantViewModel::clearNotice,
                    onClearChat = assistantViewModel::clearChat,
                    onAcknowledgeDisclosure = assistantViewModel::acknowledgeDisclosure,
                    onChannelChipClick = assistantViewModel::onChannelChipClicked,
                )
            }
        }
    }
}

@Composable
private fun PureStreamNavHost(
    navController: NavHostController,
    appContainer: AppContainer,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = ROUTE_LIVE,
        modifier = modifier.fillMaxSize(),
    ) {
        composable(ROUTE_LIVE) {
            val viewModel: LiveViewModel = viewModel(
                factory = LiveViewModel.provideFactory(
                    channelRepository = appContainer.channelRepository,
                    playlistRepository = appContainer.playlistRepository,
                    guideRepository = appContainer.guideRepository,
                    guideSettingsRepository = appContainer.guideSettingsRepository,
                ),
            )
            val pendingSearch by appContainer.commandRouter.pendingSearchQuery.collectAsStateWithLifecycle()
            LaunchedEffect(pendingSearch) {
                val query = pendingSearch
                if (!query.isNullOrBlank()) {
                    viewModel.applyExternalSearch(query)
                    appContainer.commandRouter.consumePendingSearchQuery()
                }
            }
            val pendingGroupKey by appContainer.commandRouter.pendingLiveGroupKey.collectAsStateWithLifecycle()
            LaunchedEffect(pendingGroupKey) {
                val groupKey = pendingGroupKey
                if (!groupKey.isNullOrBlank()) {
                    viewModel.selectGroup(groupKey)
                    appContainer.commandRouter.consumePendingLiveGroupKey()
                }
            }
            LiveScreen(
                viewModel = viewModel,
                onChannelClick = { channelId, groupKey ->
                    navController.navigate(playerRoute(channelId, groupKey))
                },
                onNavigateToPlaylists = {
                    navController.navigate(ROUTE_PLAYLISTS)
                },
            )
        }
        composable(ROUTE_GUIDE) {
            val viewModel: GuideViewModel = viewModel(
                factory = GuideViewModel.provideFactory(
                    appContext = appContainer.appContext,
                    channelRepository = appContainer.channelRepository,
                    guideRepository = appContainer.guideRepository,
                    guideSettingsRepository = appContainer.guideSettingsRepository,
                ),
            )
            GuideScreen(
                viewModel = viewModel,
                onChannelClick = { channelId ->
                    navController.navigate(playerRoute(channelId, ALL_CHANNELS_GROUP_KEY))
                },
                onNavigateToPlaylists = {
                    navController.navigate(ROUTE_PLAYLISTS)
                },
            )
        }
        composable(ROUTE_VOD) {
            val viewModel: VodViewModel = viewModel(
                factory = VodViewModel.provideFactory(
                    addonRepository = appContainer.addonRepository,
                    vodRepository = appContainer.vodRepository,
                ),
            )
            VodScreen(
                viewModel = viewModel,
                onOpenDetails = { type, metaId ->
                    navController.navigate(vodDetailsRoute(type, metaId))
                },
                onNavigateToAddons = {
                    navController.navigate(ROUTE_ADDONS_SETTINGS)
                },
            )
        }
        composable(
            route = ROUTE_VOD_DETAILS,
            arguments = listOf(
                navArgument("type") { type = NavType.StringType },
                navArgument("metaId") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val type = Uri.decode(backStackEntry.arguments?.getString("type").orEmpty())
            val metaId = Uri.decode(backStackEntry.arguments?.getString("metaId").orEmpty())
            val viewModel: VodDetailsViewModel = viewModel(
                factory = VodDetailsViewModel.provideFactory(
                    type = type,
                    metaId = metaId,
                    vodRepository = appContainer.vodRepository,
                ),
            )
            VodDetailsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onPlaySession = { sessionId ->
                    navController.navigate(vodPlayerRoute(sessionId))
                },
            )
        }
        composable(ROUTE_SETTINGS) {
            val viewModel: SettingsViewModel = viewModel(
                factory = SettingsViewModel.provideFactory(
                    playlistRepository = appContainer.playlistRepository,
                    addonRepository = appContainer.addonRepository,
                    playbackSettingsRepository = appContainer.playbackSettingsRepository,
                    guideSettingsRepository = appContainer.guideSettingsRepository,
                    guideRepository = appContainer.guideRepository,
                    assistantSettingsRepository = appContainer.assistantSettingsRepository,
                ),
            )
            SettingsScreen(
                viewModel = viewModel,
                onNavigateToPlaylists = {
                    navController.navigate(ROUTE_PLAYLISTS)
                },
                onNavigateToAddons = {
                    navController.navigate(ROUTE_ADDONS_SETTINGS)
                },
                onNavigateToPlaybackSettings = {
                    navController.navigate(ROUTE_PLAYBACK_SETTINGS)
                },
                onNavigateToGuideSettings = {
                    navController.navigate(ROUTE_GUIDE_SETTINGS)
                },
            )
        }
        composable(ROUTE_ADDONS_SETTINGS) {
            val viewModel: AddonsSettingsViewModel = viewModel(
                factory = AddonsSettingsViewModel.provideFactory(
                    addonRepository = appContainer.addonRepository,
                ),
            )
            AddonsSettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(ROUTE_PLAYBACK_SETTINGS) {
            val viewModel: PlaybackSettingsViewModel = viewModel(
                factory = PlaybackSettingsViewModel.provideFactory(
                    playbackSettingsRepository = appContainer.playbackSettingsRepository,
                ),
            )
            PlaybackSettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(ROUTE_GUIDE_SETTINGS) {
            val viewModel: GuideSettingsViewModel = viewModel(
                factory = GuideSettingsViewModel.provideFactory(
                    appContext = appContainer.appContext,
                    guideSettingsRepository = appContainer.guideSettingsRepository,
                    guideRepository = appContainer.guideRepository,
                ),
            )
            GuideSettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(ROUTE_PLAYLISTS) {
            val viewModel: PlaylistsViewModel = viewModel(
                factory = PlaylistsViewModel.provideFactory(
                    playlistRepository = appContainer.playlistRepository,
                    guideRepository = appContainer.guideRepository,
                ),
            )
            PlaylistsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(
            route = ROUTE_VOD_PLAYER,
            arguments = listOf(
                navArgument("sessionId") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val sessionId = Uri.decode(backStackEntry.arguments?.getString("sessionId").orEmpty())
            val viewModel: PlayerViewModel = viewModel(
                factory = PlayerViewModel.provideFactory(
                    vodSessionId = sessionId,
                    appContext = appContainer.appContext,
                    okHttpClient = appContainer.okHttpClient,
                    channelRepository = appContainer.channelRepository,
                    playbackSettingsRepository = appContainer.playbackSettingsRepository,
                    guideRepository = appContainer.guideRepository,
                    guideSettingsRepository = appContainer.guideSettingsRepository,
                    vodPlaybackSessionStore = appContainer.vodPlaybackSessionStore,
                    vodRepository = appContainer.vodRepository,
                ),
            )
            PlayerScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(
            route = ROUTE_PLAYER,
            arguments = listOf(
                navArgument("channelId") { type = NavType.LongType },
                navArgument("groupKey") {
                    type = NavType.StringType
                    defaultValue = ALL_CHANNELS_GROUP_KEY
                },
            ),
        ) { backStackEntry ->
            val channelId = backStackEntry.arguments?.getLong("channelId") ?: return@composable
            val groupKey = backStackEntry.arguments?.getString("groupKey") ?: ALL_CHANNELS_GROUP_KEY
            val viewModel: PlayerViewModel = viewModel(
                factory = PlayerViewModel.provideFactory(
                    channelId = channelId,
                    groupKey = groupKey,
                    appContext = appContainer.appContext,
                    okHttpClient = appContainer.okHttpClient,
                    channelRepository = appContainer.channelRepository,
                    playbackSettingsRepository = appContainer.playbackSettingsRepository,
                    guideRepository = appContainer.guideRepository,
                    guideSettingsRepository = appContainer.guideSettingsRepository,
                    vodPlaybackSessionStore = appContainer.vodPlaybackSessionStore,
                    vodRepository = appContainer.vodRepository,
                ),
            )
            PlayerScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
    }
}
