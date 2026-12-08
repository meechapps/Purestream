package com.example.playlists.data

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.core.database.PlaylistDao
import com.example.guide.data.GuideRepository
import com.example.vod.data.ProviderVodRepository
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Temporary development seed for testing without re-entering Xtream playlist credentials.
 * Remove this file and its call in PureStreamApp before final release.
 */
object BuiltInTestPlaylist {
    private const val TAG = "BuiltInTestPlaylist"
    private const val PREFS_NAME = "dev_test_playlist_seed"
    private const val KEY_SEEDED = "seeded_strong_xtream"

    const val NAME = "strong"
    const val SERVER_URL = "http://huvax438.xyz"
    const val USERNAME = "23c550ecec"
    const val PASSWORD = "262b2630c5"

    suspend fun seedIfNeeded(
        context: Context,
        playlistDao: PlaylistDao,
        playlistRepository: PlaylistRepository,
        guideRepository: GuideRepository,
        providerVodRepository: ProviderVodRepository,
    ) {
        if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            return
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SEEDED, false)) {
            return
        }
        if (playlistDao.getAllPlaylists().isNotEmpty()) {
            prefs.edit().putBoolean(KEY_SEEDED, true).apply()
            return
        }

        prefs.edit().putBoolean(KEY_SEEDED, true).apply()
        val result = playlistRepository.addXtreamPlaylist(
            name = NAME,
            serverUrl = SERVER_URL,
            username = USERNAME,
            password = PASSWORD,
        )
        if (result.isSuccess) {
            Log.d(TAG, "Built-in test Xtream playlist imported (${result.getOrNull()} channels)")
            coroutineScope {
                launch { guideRepository.refreshAllGuides() }
                launch { providerVodRepository.refreshIfStale() }
            }
        } else {
            Log.w(TAG, "Built-in test Xtream playlist import failed: ${result.exceptionOrNull()?.message}")
        }
    }
}
