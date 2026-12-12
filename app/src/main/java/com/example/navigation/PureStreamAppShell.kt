package com.example.navigation

import android.net.Uri
import com.example.settings.GroupsSettingsScreen
import com.example.settings.GroupsSettingsViewModel
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Shield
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.example.AppContainer
import com.example.R
import com.example.addons.AddonsSettingsScreen
import com.example.addons.AddonsSettingsViewModel
import com.example.assistant.AssistantSheet
import com.example.assistant.AssistantViewModel
import com.example.command.AppScreenTarget
import com.example.command.CommandAction
import com.example.guide.GuideScreen
import com.example.guide.GuideViewModel
import com.example.live.LiveScreen
import com.example.live.LiveViewModel
import com.example.live.data.ALL_CHANNELS_GROUP_KEY
import com.example.player.PlayerScreen
import com.example.player.PlayerViewModel
import com.example.playlists.PlaylistsScreen
import com.example.playlists.PlaylistsViewModel
import com.example.search.SearchScreen
import com.example.search.SearchViewModel
import com.example.settings.AppearanceSettingsScreen
import com.example.settings.AppearanceSettingsViewModel
import com.example.settings.GuideSettingsScreen
import com.example.settings.GuideSettingsViewModel
import com.example.settings.HistorySettingsScreen
import com.example.settings.HistorySettingsViewModel
import com.example.settings.PlaybackSettingsScreen
import com.example.settings.PlaybackSettingsViewModel
import com.example.settings.SettingsScreen
import com.example.settings.SettingsViewModel
import com.example.settings.StreamingServerSettingsScreen
import com.example.settings.StreamingServerSettingsViewModel
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.zIndex
import com.example.settings.data.AppearanceSettings
import com.example.settings.data.DeveloperSettings
import com.example.ui.theme.LocalAdaptiveLayoutInfo
import com.example.ui.theme.LocalSidePanelAlpha
import com.example.ui.theme.LocalTvFocusMemory
import com.example.ui.theme.LocalTvFocusRegistry
import com.example.ui.theme.LocalTvModeState
import com.example.ui.theme.PureStreamThemeTokens
import com.example.ui.theme.TvFocusMemory
import com.example.ui.theme.TvFocusRegistry
import com.example.ui.theme.pureStreamPanelTextShadow
import com.example.ui.theme.rememberAdaptiveLayoutInfo
import com.example.ui.theme.tvFocusStyle
import com.example.vod.VodDetailsScreen
import com.example.vod.VodDetailsViewModel
import com.example.vod.VodScreen
import com.example.vod.VodViewModel
import com.example.vpn.WarpSettingsScreen
import com.example.vpn.WarpSettingsViewModel
import com.example.vpn.WarpVpnState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PureStreamAppShell(
    appContainer: AppContainer,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
) {
    val tvModeState = LocalTvModeState.current
    val appearanceSettings by appContainer.appearanceSettingsRepository.settings.collectAsStateWithLifecycle(
        initialValue = AppearanceSettings(),
    )
    val developerSettings by appContainer.developerSettingsRepository.settings.collectAsStateWithLifecycle(
        initialValue = DeveloperSettings(),
    )
    val warpVpnState by appContainer.warpVpnRepository.vpnState.collectAsStateWithLifecycle(
        initialValue = WarpVpnState(),
    )
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route
    val isPlayerRoute = currentRoute == ROUTE_PLAYER || currentRoute == ROUTE_VOD_PLAYER
    val destinations = TopLevelDestination.entries
    val activeTopLevelDestination = destinations.firstOrNull { dest ->
        currentDestination?.hierarchy?.any { it.route == dest.route } == true
    }
    val showTopLevelChrome = activeTopLevelDestination != null || currentDestination == null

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
            is CommandAction.OpenTorrentConnect -> {
                navController.navigate(torrentConnectRoute(action.torrentSessionId)) {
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
            isConfigured = appContainer.isAssistantAvailable,
        ),
    )
    val assistantUiState by assistantViewModel.uiState.collectAsStateWithLifecycle()
    val latestAssistantEnabled by rememberUpdatedState(assistantUiState.isEnabled && assistantUiState.isConfigured)
    var isAssistantSheetOpen by rememberSaveable { mutableStateOf(false) }
    var autoStartVoiceSignal by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(assistantUiState.isEnabled) {
        if (!assistantUiState.isEnabled) {
            isAssistantSheetOpen = false
        }
    }

    LaunchedEffect(Unit) {
        appContainer.assistKeyEvents.collect {
            if (latestAssistantEnabled) {
                isAssistantSheetOpen = true
                autoStartVoiceSignal++
            }
        }
    }

    LaunchedEffect(Unit) {
        assistantViewModel.closeSheetEvents.collect {
            isAssistantSheetOpen = false
        }
    }

    val tvFocusMemory = remember { TvFocusMemory() }
    val tvFocusRegistry = remember { TvFocusRegistry() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown) {
                    val nativeKeyCode = keyEvent.nativeKeyEvent.keyCode
                    val isDpad = when (nativeKeyCode) {
                        AndroidKeyEvent.KEYCODE_DPAD_UP,
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
                        AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                        AndroidKeyEvent.KEYCODE_ENTER,
                        AndroidKeyEvent.KEYCODE_NUMPAD_ENTER,
                        AndroidKeyEvent.KEYCODE_BACK,
                        AndroidKeyEvent.KEYCODE_MENU -> true
                        else -> false
                    }
                    if (isDpad) {
                        tvFocusRegistry.notifyUserMovedFocus()
                        android.util.Log.d(
                            "PureStreamTV",
                            "D-pad key press: ${AndroidKeyEvent.keyCodeToString(nativeKeyCode)}"
                        )
                    }
                }
                false
            },
    ) {
        val safeHorizontalMargin = if (tvModeState.isTvMode) maxWidth * 0.05f else 0.dp
        val safeVerticalMargin = if (tvModeState.isTvMode) maxHeight * 0.05f else 0.dp
        val resolvedTvModeState = remember(tvModeState, safeHorizontalMargin, safeVerticalMargin) {
            tvModeState.copy(
                safeHorizontalMargin = safeHorizontalMargin,
                safeVerticalMargin = safeVerticalMargin,
            )
        }
        val adaptiveInfo = rememberAdaptiveLayoutInfo(
            availableWidth = maxWidth - (safeHorizontalMargin * 2),
            availableHeight = maxHeight - (safeVerticalMargin * 2),
        )
        val useStandardNavigationRail = !resolvedTvModeState.isTvMode && adaptiveInfo.isWideScreen
        val isCurrentImmersiveOnTv = resolvedTvModeState.isTvMode &&
            (activeTopLevelDestination?.isImmersiveOnTv == true)
        var isImmersiveSidebarRevealed by rememberSaveable(activeTopLevelDestination?.route) {
            mutableStateOf(false)
        }
        val railFocusRequesters = remember {
            TopLevelDestination.entries.associateWith { FocusRequester() }
        }
        val showTvNavRail = showTopLevelChrome &&
            resolvedTvModeState.isTvMode &&
            (!isCurrentImmersiveOnTv || isImmersiveSidebarRevealed)

        LaunchedEffect(activeTopLevelDestination, railFocusRequesters[activeTopLevelDestination]) {
            tvFocusRegistry.activeRailFocusRequester = railFocusRequesters[activeTopLevelDestination]
        }

        CompositionLocalProvider(
            LocalAdaptiveLayoutInfo provides adaptiveInfo,
            LocalTvModeState provides resolvedTvModeState,
            LocalTvFocusMemory provides tvFocusMemory,
            LocalTvFocusRegistry provides tvFocusRegistry,
            LocalSidePanelAlpha provides appearanceSettings.sidePanelOpacity,
        ) {
            val safeAreaModifier = if (resolvedTvModeState.isTvMode && !isPlayerRoute) {
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = safeHorizontalMargin, vertical = safeVerticalMargin)
            } else {
                Modifier.fillMaxSize()
            }

            Scaffold(
                modifier = safeAreaModifier,
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = if (resolvedTvModeState.isTvMode) {
                    WindowInsets(0, 0, 0, 0)
                } else {
                    WindowInsets.safeDrawing
                },
                floatingActionButton = {
                    if (showTopLevelChrome && assistantUiState.isEnabled && !resolvedTvModeState.isTvMode) {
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
                    if (showTopLevelChrome && !resolvedTvModeState.isTvMode) {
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
                                actions = {
                                    if (warpVpnState.isConnected) {
                                        Surface(
                                            onClick = { navController.navigate(ROUTE_WARP_SETTINGS) },
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            border = BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f),
                                            ),
                                            modifier = Modifier
                                                .padding(end = 12.dp)
                                                .testTag("warp_topbar_badge"),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Shield,
                                                    contentDescription = stringResource(R.string.warp_nav_badge),
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                                Text(
                                                    text = stringResource(R.string.warp_nav_badge),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                        }
                                    }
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
                    if (showTopLevelChrome && !useStandardNavigationRail && !resolvedTvModeState.isTvMode) {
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
                val contentModifier = if (showTopLevelChrome && !resolvedTvModeState.isTvMode) {
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                } else {
                    Modifier.fillMaxSize()
                }

                Row(modifier = contentModifier) {
                    if (showTopLevelChrome && resolvedTvModeState.isTvMode) {
                        AnimatedVisibility(
                            visible = showTvNavRail,
                            enter = slideInHorizontally(initialOffsetX = { -it }) + fadeIn(),
                            exit = slideOutHorizontally(targetOffsetX = { -it }) + fadeOut(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxHeight(),
                            ) {
                                TvCollapsingNavRail(
                                    destinations = destinations,
                                    railFocusRequesters = railFocusRequesters,
                                    focusOnRevealDestination = if (isCurrentImmersiveOnTv && isImmersiveSidebarRevealed) {
                                        activeTopLevelDestination
                                    } else {
                                        null
                                    },
                                    isDestinationSelected = { destination ->
                                        currentDestination?.hierarchy?.any { it.route == destination.route } == true
                                    },
                                    showAssistantItem = assistantUiState.isEnabled,
                                    isWarpConnected = warpVpnState.isConnected,
                                    onDestinationClick = { destination ->
                                        if (destination == activeTopLevelDestination &&
                                            destination.isImmersiveOnTv &&
                                            resolvedTvModeState.isTvMode
                                        ) {
                                            isImmersiveSidebarRevealed = false
                                        } else {
                                            navigateToTab(destination)
                                        }
                                    },
                                    onAssistantClick = { isAssistantSheetOpen = true },
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                            }
                        }
                    } else if (showTopLevelChrome && useStandardNavigationRail) {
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
                            onRequestOpenSidebar = { isImmersiveSidebarRevealed = true },
                            isSidebarRevealed = isImmersiveSidebarRevealed,
                        )
                        BackHandler(enabled = isCurrentImmersiveOnTv && !isImmersiveSidebarRevealed) {
                            isImmersiveSidebarRevealed = true
                        }
                    }
                }
            }

            if (isAssistantSheetOpen && assistantUiState.isEnabled) {
                AssistantSheet(
                    uiState = assistantUiState,
                    autoStartListeningSignal = autoStartVoiceSignal,
                    onConsumeAutoStartListening = { autoStartVoiceSignal = 0 },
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

            if (developerSettings.showFocusDebug) {
                FocusDebugOverlay(focusedItemName = tvFocusRegistry.focusedItemName)
            }
        }
    }
}

@Composable
private fun FocusDebugOverlay(
    focusedItemName: String?,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 16.dp, start = 16.dp)
            .zIndex(9999f),
        contentAlignment = Alignment.TopStart,
    ) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color.Black.copy(alpha = 0.85f),
            border = BorderStroke(1.dp, Color(0xFF76FF03)),
        ) {
            Text(
                text = "Focus: ${focusedItemName ?: "(none)"}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color(0xFF76FF03),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun TvCollapsingNavRail(
    destinations: List<TopLevelDestination>,
    railFocusRequesters: Map<TopLevelDestination, FocusRequester>,
    focusOnRevealDestination: TopLevelDestination?,
    isDestinationSelected: (TopLevelDestination) -> Boolean,
    showAssistantItem: Boolean,
    isWarpConnected: Boolean,
    onDestinationClick: (TopLevelDestination) -> Unit,
    onAssistantClick: () -> Unit,
) {
    var isExpanded by remember { mutableStateOf(false) }
    val tvFocusRegistry = LocalTvFocusRegistry.current
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    val inputModeManager = androidx.compose.ui.platform.LocalInputModeManager.current
    LaunchedEffect(focusOnRevealDestination) {
        val target = focusOnRevealDestination ?: return@LaunchedEffect
        val requester = railFocusRequesters[target] ?: return@LaunchedEffect
        @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
        inputModeManager.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)
        repeat(30) {
            withFrameNanos { }
            @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
            inputModeManager.requestInputMode(androidx.compose.ui.input.InputMode.Keyboard)
            runCatching { requester.requestFocus() }
            if (isExpanded) return@LaunchedEffect
        }
    }
    val railWidth by animateDpAsState(
        targetValue = if (isExpanded) 232.dp else 76.dp,
        animationSpec = spring(),
        label = "tv_collapsing_rail_width",
    )

    val railAlpha = LocalSidePanelAlpha.current
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = railAlpha),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
        modifier = Modifier
            .width(railWidth)
            .fillMaxHeight()
            .onFocusChanged { isExpanded = it.hasFocus }
            .focusGroup()
            .testTag("tv_collapsing_nav_rail"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Spacer(modifier = Modifier.weight(1f))

            destinations.forEach { destination ->
                val selected = isDestinationSelected(destination)
                val label = stringResource(destination.labelResId)
                val requester = railFocusRequesters[destination]
                val itemModifier = Modifier
                    .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                    .focusProperties {
                        tvFocusRegistry.contentEntryFocusRequester?.let { entryRequester ->
                            right = entryRequester
                        }
                    }
                TvNavRailItem(
                    icon = if (selected) destination.selectedIcon else destination.unselectedIcon,
                    label = label,
                    selected = selected,
                    expanded = isExpanded,
                    onClick = { onDestinationClick(destination) },
                    testTag = destination.testTag,
                    modifier = itemModifier,
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            if (showAssistantItem) {
                TvNavRailItem(
                    icon = Icons.Outlined.AutoAwesome,
                    label = stringResource(R.string.tv_nav_assistant),
                    selected = false,
                    expanded = isExpanded,
                    onClick = onAssistantClick,
                    testTag = "tv_nav_assistant",
                    modifier = Modifier.focusProperties {
                        tvFocusRegistry.contentEntryFocusRequester?.let { entryRequester ->
                            right = entryRequester
                        }
                    },
                )
            }

            if (isWarpConnected) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .testTag("tv_nav_warp_badge"),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = stringResource(R.string.warp_nav_badge),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    AnimatedVisibility(visible = isExpanded) {
                        Row {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.warp_nav_badge),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvNavRailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    expanded: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val itemShape = RoundedCornerShape(14.dp)
    val primaryColor = MaterialTheme.colorScheme.primary
    val barWidth = 3.dp

    Surface(
        onClick = onClick,
        shape = itemShape,
        color = Color.Transparent,
        border = null,
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .drawBehind {
                if (selected) {
                    drawRect(
                        color = primaryColor,
                        topLeft = androidx.compose.ui.geometry.Offset.Zero,
                        size = androidx.compose.ui.geometry.Size(barWidth.toPx(), size.height),
                    )
                }
            }
            .tvFocusStyle(shape = itemShape, focusLabel = testTag)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.tertiary
                },
                modifier = Modifier.size(26.dp),
            )
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn() + expandHorizontally(),
                exit = fadeOut() + shrinkHorizontally(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val textShadow = remember { pureStreamPanelTextShadow() }
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall.copy(shadow = textShadow),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun PureStreamNavHost(
    navController: NavHostController,
    appContainer: AppContainer,
    onRequestOpenSidebar: () -> Unit = {},
    isSidebarRevealed: Boolean = false,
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
                    okHttpClient = appContainer.okHttpClient,
                    playbackSettingsRepository = appContainer.playbackSettingsRepository,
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
                onRequestOpenSidebar = onRequestOpenSidebar,
                isSidebarRevealed = isSidebarRevealed,
            )
        }
        composable(ROUTE_VOD) {
            val viewModel: VodViewModel = viewModel(
                factory = VodViewModel.provideFactory(
                    addonRepository = appContainer.addonRepository,
                    vodRepository = appContainer.vodRepository,
                    providerVodRepository = appContainer.providerVodRepository,
                    streamingServerRepository = appContainer.streamingServerRepository,
                    torrentSessionStore = appContainer.torrentLaunchSessionStore,
                    playbackHistoryRepository = appContainer.playbackHistoryRepository,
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
                onNavigateToStreamingServer = {
                    navController.navigate(ROUTE_STREAMING_SERVER_SETTINGS)
                },
                onLaunchTorrentConnect = { torrentSessionId ->
                    navController.navigate(torrentConnectRoute(torrentSessionId))
                },
                onPlayVodSession = { sessionId ->
                    navController.navigate(vodPlayerRoute(sessionId))
                },
                onPlayChannel = { channelId ->
                    navController.navigate(playerRoute(channelId, ALL_CHANNELS_GROUP_KEY))
                },
            )
        }
        composable(ROUTE_SEARCH) {
            val viewModel: SearchViewModel = viewModel(
                factory = SearchViewModel.provideFactory(
                    channelRepository = appContainer.channelRepository,
                    guideRepository = appContainer.guideRepository,
                    guideSettingsRepository = appContainer.guideSettingsRepository,
                    vodRepository = appContainer.vodRepository,
                ),
            )
            SearchScreen(
                viewModel = viewModel,
                onChannelClick = { channelId ->
                    navController.navigate(playerRoute(channelId, ALL_CHANNELS_GROUP_KEY))
                },
                onOpenVodDetails = { type, metaId ->
                    navController.navigate(vodDetailsRoute(type, metaId))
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
                    streamingServerRepository = appContainer.streamingServerRepository,
                    torrentSessionStore = appContainer.torrentLaunchSessionStore,
                    playbackSettingsRepository = appContainer.playbackSettingsRepository,
                ),
            )
            VodDetailsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onPlaySession = { sessionId ->
                    navController.navigate(vodPlayerRoute(sessionId))
                },
                onLaunchTorrentConnect = { torrentSessionId ->
                    navController.navigate(torrentConnectRoute(torrentSessionId))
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
                    developerSettingsRepository = appContainer.developerSettingsRepository,
                    channelRepository = appContainer.channelRepository,
                    appearanceSettingsRepository = appContainer.appearanceSettingsRepository,
                    streamingServerRepository = appContainer.streamingServerRepository,
                    warpVpnRepository = appContainer.warpVpnRepository,
                    historySettingsRepository = appContainer.historySettingsRepository,
                    isAssistantConfigured = appContainer.isAssistantAvailable,
                ),
            )
            SettingsScreen(
                viewModel = viewModel,
                onNavigateToPlaylists = {
                    navController.navigate(ROUTE_PLAYLISTS)
                },
                onNavigateToGroups = {
                    navController.navigate(ROUTE_GROUPS_SETTINGS)
                },
                onNavigateToAddons = {
                    navController.navigate(ROUTE_ADDONS_SETTINGS)
                },
                onNavigateToStreamingServer = {
                    navController.navigate(ROUTE_STREAMING_SERVER_SETTINGS)
                },
                onNavigateToWarpSettings = {
                    navController.navigate(ROUTE_WARP_SETTINGS)
                },
                onNavigateToPlaybackSettings = {
                    navController.navigate(ROUTE_PLAYBACK_SETTINGS)
                },
                onNavigateToGuideSettings = {
                    navController.navigate(ROUTE_GUIDE_SETTINGS)
                },
                onNavigateToAppearanceSettings = {
                    navController.navigate(ROUTE_APPEARANCE_SETTINGS)
                },
                onNavigateToHistorySettings = {
                    navController.navigate(ROUTE_HISTORY_SETTINGS)
                },
            )
        }
        composable(ROUTE_GROUPS_SETTINGS) {
            val viewModel: GroupsSettingsViewModel = viewModel(
                factory = GroupsSettingsViewModel.provideFactory(
                    playlistRepository = appContainer.playlistRepository,
                    groupOverrideRepository = appContainer.groupOverrideRepository,
                ),
            )
            GroupsSettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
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
        composable(ROUTE_APPEARANCE_SETTINGS) {
            val viewModel: AppearanceSettingsViewModel = viewModel(
                factory = AppearanceSettingsViewModel.provideFactory(
                    appearanceSettingsRepository = appContainer.appearanceSettingsRepository,
                ),
            )
            AppearanceSettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(ROUTE_HISTORY_SETTINGS) {
            val viewModel: HistorySettingsViewModel = viewModel(
                factory = HistorySettingsViewModel.provideFactory(
                    historySettingsRepository = appContainer.historySettingsRepository,
                    playbackHistoryRepository = appContainer.playbackHistoryRepository,
                ),
            )
            HistorySettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(ROUTE_PLAYLISTS) {
            val viewModel: PlaylistsViewModel = viewModel(
                factory = PlaylistsViewModel.provideFactory(
                    playlistRepository = appContainer.playlistRepository,
                    guideRepository = appContainer.guideRepository,
                    providerVodRepository = appContainer.providerVodRepository,
                ),
            )
            PlaylistsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(ROUTE_STREAMING_SERVER_SETTINGS) {
            val viewModel: StreamingServerSettingsViewModel = viewModel(
                factory = StreamingServerSettingsViewModel.provideFactory(
                    settingsRepository = appContainer.streamingServerSettingsRepository,
                    streamingServerRepository = appContainer.streamingServerRepository,
                ),
            )
            StreamingServerSettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(ROUTE_WARP_SETTINGS) {
            val viewModel: WarpSettingsViewModel = viewModel(
                factory = WarpSettingsViewModel.provideFactory(
                    warpVpnRepository = appContainer.warpVpnRepository,
                ),
            )
            WarpSettingsScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
            )
        }
        composable(
            route = ROUTE_TORRENT_CONNECT,
            arguments = listOf(
                navArgument("sessionId") { type = NavType.StringType },
            ),
        ) { backStackEntry ->
            val sessionId = Uri.decode(backStackEntry.arguments?.getString("sessionId").orEmpty())
            val viewModel: com.example.streaming.ConnectingToPeersViewModel = viewModel(
                factory = com.example.streaming.ConnectingToPeersViewModel.provideFactory(
                    sessionId = sessionId,
                    torrentSessionStore = appContainer.torrentLaunchSessionStore,
                    streamingServerRepository = appContainer.streamingServerRepository,
                    vodRepository = appContainer.vodRepository,
                ),
            )
            com.example.streaming.ConnectingToPeersScreen(
                viewModel = viewModel,
                onReadyToPlay = { vodSessionId ->
                    navController.navigate(vodPlayerRoute(vodSessionId)) {
                        popUpTo(ROUTE_TORRENT_CONNECT) { inclusive = true }
                    }
                },
                onCancel = { navController.popBackStack() },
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
                    streamingServerRepository = appContainer.streamingServerRepository,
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
