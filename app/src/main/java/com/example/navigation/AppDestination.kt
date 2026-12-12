package com.example.navigation

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.LiveTv
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.R
import com.example.live.data.ALL_CHANNELS_GROUP_KEY

const val ROUTE_LIVE = "live"
const val ROUTE_GUIDE = "guide"
const val ROUTE_VOD = "vod"
const val ROUTE_SEARCH = "search"
const val ROUTE_SETTINGS = "settings"
const val ROUTE_PLAYLISTS = "playlists"
const val ROUTE_GROUPS_SETTINGS = "groups_settings"
const val ROUTE_ADDONS_SETTINGS = "addons_settings"
const val ROUTE_STREAMING_SERVER_SETTINGS = "streaming_server_settings"
const val ROUTE_WARP_SETTINGS = "warp_settings"
const val ROUTE_PLAYBACK_SETTINGS = "playback_settings"
const val ROUTE_GUIDE_SETTINGS = "guide_settings"
const val ROUTE_APPEARANCE_SETTINGS = "appearance_settings"
const val ROUTE_HISTORY_SETTINGS = "history_settings"
const val ROUTE_VOD_DETAILS = "vod_details/{type}/{metaId}"
const val ROUTE_VOD_PLAYER = "vod_player/{sessionId}"
const val ROUTE_TORRENT_CONNECT = "torrent_connect/{sessionId}"
const val ROUTE_PLAYER = "player/{channelId}?groupKey={groupKey}"

fun playerRoute(
    channelId: Long,
    groupKey: String = ALL_CHANNELS_GROUP_KEY,
): String = "player/$channelId?groupKey=${Uri.encode(groupKey)}"

fun vodDetailsRoute(
    type: String,
    metaId: String,
): String = "vod_details/${Uri.encode(type)}/${Uri.encode(metaId)}"

fun vodPlayerRoute(
    sessionId: String,
): String = "vod_player/${Uri.encode(sessionId)}"

fun torrentConnectRoute(
    sessionId: String,
): String = "torrent_connect/${Uri.encode(sessionId)}"

enum class TopLevelDestination(
    val route: String,
    @StringRes val labelResId: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
    val isImmersiveOnTv: Boolean = false,
) {
    LIVE(
        route = ROUTE_LIVE,
        labelResId = R.string.nav_live_tv,
        selectedIcon = Icons.Filled.LiveTv,
        unselectedIcon = Icons.Outlined.LiveTv,
        testTag = "nav_tab_live",
    ),
    GUIDE(
        route = ROUTE_GUIDE,
        labelResId = R.string.nav_guide,
        selectedIcon = Icons.Filled.CalendarMonth,
        unselectedIcon = Icons.Outlined.CalendarMonth,
        testTag = "nav_tab_guide",
        isImmersiveOnTv = true,
    ),
    VOD(
        route = ROUTE_VOD,
        labelResId = R.string.nav_movies_series,
        selectedIcon = Icons.Filled.Movie,
        unselectedIcon = Icons.Outlined.Movie,
        testTag = "nav_tab_vod",
    ),
    SEARCH(
        route = ROUTE_SEARCH,
        labelResId = R.string.nav_search,
        selectedIcon = Icons.Filled.Search,
        unselectedIcon = Icons.Outlined.Search,
        testTag = "nav_tab_search",
    ),
    SETTINGS(
        route = ROUTE_SETTINGS,
        labelResId = R.string.nav_settings,
        selectedIcon = Icons.Filled.Settings,
        unselectedIcon = Icons.Outlined.Settings,
        testTag = "nav_tab_settings",
    ),
}
