package com.example.settings.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.guideDataStore by preferencesDataStore(name = "guide_settings")

const val MIN_GUIDE_TIME_SHIFT_HOURS = -12
const val MAX_GUIDE_TIME_SHIFT_HOURS = 12
const val DEFAULT_GUIDE_REFRESH_INTERVAL_HOURS = 12L

enum class GuideRowSize(val heightDp: Int, val id: Int) {
    COMPACT(26, 0),
    MEDIUM(36, 1),
    COMFORTABLE(52, 2);

    companion object {
        fun fromId(id: Int): GuideRowSize {
            return entries.find { it.id == id } ?: COMPACT
        }
    }
}

data class GuideSettings(
    val timeShiftHours: Int = 0,
    val rowSize: GuideRowSize = GuideRowSize.COMPACT,
) {
    val timeShiftMillis: Long
        get() = timeShiftHours * 3_600_000L
}

class GuideSettingsRepository(
    private val context: Context,
) {
    private val keyTimeShiftHours = intPreferencesKey("guide_time_shift_hours")
    private val keyRowSizeId = intPreferencesKey("guide_row_size_id")

    val settings: Flow<GuideSettings> = context.guideDataStore.data.map { prefs ->
        val shift = (prefs[keyTimeShiftHours] ?: 0)
            .coerceIn(MIN_GUIDE_TIME_SHIFT_HOURS, MAX_GUIDE_TIME_SHIFT_HOURS)
        val rowSizeId = prefs[keyRowSizeId] ?: GuideRowSize.COMPACT.id
        GuideSettings(
            timeShiftHours = shift,
            rowSize = GuideRowSize.fromId(rowSizeId),
        )
    }

    suspend fun getSettings(): GuideSettings = settings.first()

    suspend fun setTimeShiftHours(hours: Int) {
        val clamped = hours.coerceIn(MIN_GUIDE_TIME_SHIFT_HOURS, MAX_GUIDE_TIME_SHIFT_HOURS)
        context.guideDataStore.edit { prefs ->
            prefs[keyTimeShiftHours] = clamped
        }
    }

    suspend fun setRowSize(rowSize: GuideRowSize) {
        context.guideDataStore.edit { prefs ->
            prefs[keyRowSizeId] = rowSize.id
        }
    }
}
