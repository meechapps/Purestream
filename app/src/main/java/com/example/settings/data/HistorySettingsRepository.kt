package com.example.settings.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.historySettingsDataStore by preferencesDataStore(name = "history_settings")

private const val DAY_MILLIS = 86_400_000L
private const val MAX_PAUSED_PERIODS = 100

enum class HistoryRetention(val days: Int?) {
    THIRTY_DAYS(30),
    NINETY_DAYS(90),
    FOREVER(null),
    ;

    fun cutoffTimestampMs(nowMs: Long = System.currentTimeMillis()): Long? {
        val d = days ?: return null
        return (nowMs - d.toLong() * DAY_MILLIS).coerceAtLeast(0L)
    }
}

data class PausedHistoryPeriod(
    val startMs: Long,
    val endMs: Long? = null,
) {
    fun contains(timestampMs: Long): Boolean {
        if (timestampMs < startMs) return false
        return endMs == null || timestampMs <= endMs
    }
}

data class HistorySettings(
    val isPaused: Boolean = false,
    val retention: HistoryRetention = HistoryRetention.FOREVER,
    val pausedPeriods: List<PausedHistoryPeriod> = emptyList(),
) {
    fun isTimestampExcluded(
        timestampMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (timestampMs <= 0L) return true
        val cutoff = retention.cutoffTimestampMs(nowMs)
        if (cutoff != null && timestampMs < cutoff) {
            return true
        }
        return pausedPeriods.any { it.contains(timestampMs) }
    }
}

class HistorySettingsRepository(
    private val context: Context,
) {
    private val keyPaused = booleanPreferencesKey("history_paused")
    private val keyRetention = stringPreferencesKey("history_retention")
    private val keyPausedPeriods = stringPreferencesKey("history_paused_periods")

    val settings: Flow<HistorySettings> = context.historySettingsDataStore.data.map { prefs ->
        val retentionName = prefs[keyRetention]
        val retention = HistoryRetention.entries.firstOrNull { it.name == retentionName }
            ?: HistoryRetention.FOREVER
        val periods = decodePausedPeriods(prefs[keyPausedPeriods].orEmpty())
        val isPaused = prefs[keyPaused] ?: false
        HistorySettings(
            isPaused = isPaused,
            retention = retention,
            pausedPeriods = periods,
        )
    }

    suspend fun getSettings(): HistorySettings = settings.first()

    suspend fun isHistoryPaused(): Boolean = getSettings().isPaused

    suspend fun setPaused(
        paused: Boolean,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        context.historySettingsDataStore.edit { prefs ->
            val currentPaused = prefs[keyPaused] ?: false
            val periods = decodePausedPeriods(prefs[keyPausedPeriods].orEmpty()).toMutableList()

            if (paused && !currentPaused) {
                if (periods.none { it.endMs == null }) {
                    periods.add(PausedHistoryPeriod(startMs = nowMs, endMs = null))
                }
            } else if (!paused) {
                for (index in periods.indices) {
                    if (periods[index].endMs == null) {
                        val closedEnd = maxOf(nowMs, periods[index].startMs)
                        periods[index] = periods[index].copy(endMs = closedEnd)
                    }
                }
            }

            prefs[keyPaused] = paused
            prefs[keyPausedPeriods] = encodePausedPeriods(periods.takeLast(MAX_PAUSED_PERIODS))
        }
    }

    suspend fun setRetention(retention: HistoryRetention) {
        context.historySettingsDataStore.edit { prefs ->
            prefs[keyRetention] = retention.name
        }
    }

    suspend fun recordPausedPeriodForTest(startMs: Long, endMs: Long?) {
        context.historySettingsDataStore.edit { prefs ->
            val periods = decodePausedPeriods(prefs[keyPausedPeriods].orEmpty()).toMutableList()
            periods.add(PausedHistoryPeriod(startMs = startMs, endMs = endMs))
            prefs[keyPausedPeriods] = encodePausedPeriods(periods.takeLast(MAX_PAUSED_PERIODS))
        }
    }

    internal suspend fun clearForTest() {
        context.historySettingsDataStore.edit { prefs ->
            prefs.clear()
        }
    }

    private fun decodePausedPeriods(raw: String): List<PausedHistoryPeriod> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val startMs = obj.optLong("startMs", -1L)
                    if (startMs <= 0L) continue
                    val endMs = if (obj.has("endMs") && !obj.isNull("endMs")) {
                        obj.optLong("endMs", -1L).takeIf { it >= startMs }
                    } else {
                        null
                    }
                    add(PausedHistoryPeriod(startMs = startMs, endMs = endMs))
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodePausedPeriods(periods: List<PausedHistoryPeriod>): String {
        val arr = JSONArray()
        for (period in periods) {
            val obj = JSONObject()
            obj.put("startMs", period.startMs)
            if (period.endMs != null) {
                obj.put("endMs", period.endMs)
            } else {
                obj.put("endMs", JSONObject.NULL)
            }
            arr.put(obj)
        }
        return arr.toString()
    }
}
