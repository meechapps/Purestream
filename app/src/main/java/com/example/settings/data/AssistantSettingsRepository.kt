package com.example.settings.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.assistantDataStore by preferencesDataStore(name = "assistant_settings")

data class AssistantSettings(
    val isEnabled: Boolean = true,
    val hasAcknowledgedDisclosure: Boolean = false,
)

class AssistantSettingsRepository(
    private val context: Context,
) {
    private val keyEnabled = booleanPreferencesKey("assistant_enabled")
    private val keyDisclosureAcknowledged = booleanPreferencesKey("assistant_disclosure_acknowledged")

    val settings: Flow<AssistantSettings> = context.assistantDataStore.data.map { prefs ->
        AssistantSettings(
            isEnabled = prefs[keyEnabled] ?: true,
            hasAcknowledgedDisclosure = prefs[keyDisclosureAcknowledged] ?: false,
        )
    }

    suspend fun getSettings(): AssistantSettings = settings.first()

    suspend fun setEnabled(enabled: Boolean) {
        context.assistantDataStore.edit { prefs ->
            prefs[keyEnabled] = enabled
        }
    }

    suspend fun acknowledgeDisclosure() {
        context.assistantDataStore.edit { prefs ->
            prefs[keyDisclosureAcknowledged] = true
        }
    }
}
