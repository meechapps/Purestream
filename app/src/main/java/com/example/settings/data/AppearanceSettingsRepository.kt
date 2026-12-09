package com.example.settings.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

private val Context.appearanceDataStore by preferencesDataStore(name = "appearance_settings")

const val MIN_SIDE_PANEL_OPACITY_PERCENT = 30
const val MAX_SIDE_PANEL_OPACITY_PERCENT = 100
const val STEP_SIDE_PANEL_OPACITY_PERCENT = 5
const val DEFAULT_SIDE_PANEL_OPACITY_PERCENT = 85

fun snapSidePanelOpacityPercent(percent: Int): Int {
    val clamped = percent.coerceIn(MIN_SIDE_PANEL_OPACITY_PERCENT, MAX_SIDE_PANEL_OPACITY_PERCENT)
    val stepsFromMin = ((clamped - MIN_SIDE_PANEL_OPACITY_PERCENT).toFloat() / STEP_SIDE_PANEL_OPACITY_PERCENT).roundToInt()
    return (MIN_SIDE_PANEL_OPACITY_PERCENT + stepsFromMin * STEP_SIDE_PANEL_OPACITY_PERCENT)
        .coerceIn(MIN_SIDE_PANEL_OPACITY_PERCENT, MAX_SIDE_PANEL_OPACITY_PERCENT)
}

data class AppearanceSettings(
    val sidePanelOpacityPercent: Int = DEFAULT_SIDE_PANEL_OPACITY_PERCENT,
) {
    val sidePanelOpacity: Float
        get() = sidePanelOpacityPercent.coerceIn(
            MIN_SIDE_PANEL_OPACITY_PERCENT,
            MAX_SIDE_PANEL_OPACITY_PERCENT,
        ) / 100f
}

class AppearanceSettingsRepository(
    private val context: Context,
) {
    private val keySidePanelOpacityPercent = intPreferencesKey("side_panel_opacity_percent")

    val settings: Flow<AppearanceSettings> = context.appearanceDataStore.data.map { prefs ->
        val rawPercent = prefs[keySidePanelOpacityPercent] ?: DEFAULT_SIDE_PANEL_OPACITY_PERCENT
        AppearanceSettings(
            sidePanelOpacityPercent = snapSidePanelOpacityPercent(rawPercent),
        )
    }

    suspend fun getSettings(): AppearanceSettings = settings.first()

    suspend fun setSidePanelOpacityPercent(percent: Int) {
        val snapped = snapSidePanelOpacityPercent(percent)
        context.appearanceDataStore.edit { prefs ->
            prefs[keySidePanelOpacityPercent] = snapped
        }
    }
}
