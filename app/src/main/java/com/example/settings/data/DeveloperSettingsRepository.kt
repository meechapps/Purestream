package com.example.settings.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.developerDataStore by preferencesDataStore(name = "developer_settings")

data class DeveloperSettings(
    val forceTvMode: Boolean = false,
)

class DeveloperSettingsRepository(
    private val context: Context,
) {
    private val keyForceTvMode = booleanPreferencesKey("force_tv_mode")

    val settings: Flow<DeveloperSettings> = context.developerDataStore.data.map { prefs ->
        DeveloperSettings(
            forceTvMode = prefs[keyForceTvMode] ?: false,
        )
    }

    suspend fun setForceTvMode(forced: Boolean) {
        context.developerDataStore.edit { prefs ->
            prefs[keyForceTvMode] = forced
        }
    }
}
