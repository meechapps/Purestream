package com.example.vod

import com.example.core.database.VodLibraryEntity
import java.util.Locale

data class PlaybackHistoryProgressInfo(
    val progressFraction: Float,
    val percentWatched: Int,
    val isInProgress: Boolean,
    val isCompleted: Boolean,
    val remainingLabel: String,
    val positionAndDurationLabel: String,
)

fun buildPlaybackHistoryProgressInfo(entry: VodLibraryEntity): PlaybackHistoryProgressInfo =
    buildPlaybackHistoryProgressInfo(
        positionMs = entry.positionMs,
        durationMs = entry.durationMs,
        isCompleted = entry.isCompleted,
    )

fun buildPlaybackHistoryProgressInfo(
    positionMs: Long,
    durationMs: Long,
    isCompleted: Boolean,
): PlaybackHistoryProgressInfo {
    val safePos = positionMs.coerceAtLeast(0L)
    val safeDur = durationMs.coerceAtLeast(0L)

    if (isCompleted) {
        return PlaybackHistoryProgressInfo(
            progressFraction = 1f,
            percentWatched = 100,
            isInProgress = false,
            isCompleted = true,
            remainingLabel = "",
            positionAndDurationLabel = if (safeDur > 0L) formatVodClockTime(safeDur) else "",
        )
    }

    if (safePos > 0L && safeDur > 0L) {
        val rawFraction = (safePos.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
        val percent = (rawFraction * 100f).toInt().coerceIn(1, 99)
        val remainingMs = (safeDur - safePos).coerceAtLeast(0L)
        return PlaybackHistoryProgressInfo(
            progressFraction = rawFraction.coerceIn(0.02f, 1f),
            percentWatched = percent,
            isInProgress = true,
            isCompleted = false,
            remainingLabel = formatVodRemainingDuration(remainingMs),
            positionAndDurationLabel = "${formatVodClockTime(safePos)} / ${formatVodClockTime(safeDur)}",
        )
    }

    if (safePos > 0L) {
        return PlaybackHistoryProgressInfo(
            progressFraction = 0.08f,
            percentWatched = 0,
            isInProgress = true,
            isCompleted = false,
            remainingLabel = "",
            positionAndDurationLabel = formatVodClockTime(safePos),
        )
    }

    return PlaybackHistoryProgressInfo(
        progressFraction = 0f,
        percentWatched = 0,
        isInProgress = false,
        isCompleted = false,
        remainingLabel = "",
        positionAndDurationLabel = if (safeDur > 0L) formatVodClockTime(safeDur) else "",
    )
}

fun formatVodClockTime(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1_000L)
    val hours = totalSeconds / 3_600L
    val minutes = (totalSeconds % 3_600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

fun formatVodRemainingDuration(remainingMs: Long): String {
    val safeMs = remainingMs.coerceAtLeast(0L)
    val totalMinutes = (safeMs / 60_000L)
    if (totalMinutes <= 0L) return "<1m left"
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0L && mins > 0L -> "${hours}h ${mins}m left"
        hours > 0L -> "${hours}h left"
        else -> "${totalMinutes}m left"
    }
}

fun formatHistoryWhenLabel(
    watchedAtMs: Long,
    nowMs: Long = System.currentTimeMillis(),
): String {
    if (watchedAtMs <= 0L) return ""
    val diffMs = (nowMs - watchedAtMs).coerceAtLeast(0L)
    val minuteMs = 60_000L
    val hourMs = 3_600_000L
    val dayMs = 86_400_000L
    return when {
        diffMs < minuteMs -> "Just now"
        diffMs < hourMs -> "${diffMs / minuteMs}m ago"
        diffMs < dayMs -> "${diffMs / hourMs}h ago"
        diffMs < 2 * dayMs -> "Yesterday"
        else -> java.text.DateFormat.getDateInstance(
            java.text.DateFormat.MEDIUM,
            Locale.getDefault(),
        ).format(java.util.Date(watchedAtMs))
    }
}
