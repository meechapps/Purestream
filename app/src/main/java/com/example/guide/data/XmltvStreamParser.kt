package com.example.guide.data

import com.example.core.database.GuideChannelEntity
import com.example.core.database.ProgrammeEntity
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.PushbackInputStream
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import java.util.zip.GZIPInputStream

data class XmltvParseStats(
    val channelCount: Int,
    val programmeCount: Int,
    val skippedOutOfWindowCount: Int,
)

class XmltvParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

private const val HOURS_PAST_WINDOW = 12L
private const val DAYS_FUTURE_WINDOW = 7L
private const val HOUR_MS = 3_600_000L
private const val DAY_MS = 24L * HOUR_MS
private const val DEFAULT_MISSING_DURATION_MS = 30L * 60_000L

/**
 * Streaming XMLTV parser backed by [XmlPullParser] with automatic GZIP detection.
 * Streams `<channel>` and `<programme>` elements in batches so multi-megabyte XMLTV guides
 * never reside fully in memory, and filters programmes outside [nowMs - 12h, nowMs + 7d].
 */
class XmltvStreamParser {

    suspend fun parse(
        inputStream: InputStream,
        playlistId: Long,
        nowMs: Long = System.currentTimeMillis(),
        channelBatchSize: Int = 500,
        programmeBatchSize: Int = 1000,
        onChannelsBatch: suspend (List<GuideChannelEntity>) -> Unit,
        onProgrammesBatch: suspend (List<ProgrammeEntity>) -> Unit,
        onProgress: (channelsParsed: Int, programmesImported: Int) -> Unit = { _, _ -> },
    ): XmltvParseStats {
        val minWindowStartMs = nowMs - HOURS_PAST_WINDOW * HOUR_MS
        val maxWindowEndMs = nowMs + DAYS_FUTURE_WINDOW * DAY_MS

        val decompressedStream = openSupportedStream(inputStream)
        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
        }
        val parser = factory.newPullParser()

        val channelBatch = ArrayList<GuideChannelEntity>(channelBatchSize)
        val programmeBatch = ArrayList<ProgrammeEntity>(programmeBatchSize)

        var channelsParsed = 0
        var programmesImported = 0
        var skippedOutOfWindow = 0

        // Current <channel> state
        var inChannel = false
        var currentChannelId = ""
        var currentChannelDisplayName = ""
        var currentChannelIcon = ""

        // Current <programme> state
        var inProgramme = false
        var progChannelId = ""
        var progStartMs = 0L
        var progStopMs = 0L
        var progTitle = ""
        var progSubTitle = ""
        var progDesc = ""
        var progCategory = ""

        decompressedStream.use { stream ->
            parser.setInput(stream, null)

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        when (parser.name.lowercase()) {
                            "channel" -> {
                                inChannel = true
                                currentChannelId = parser.getAttributeValue(null, "id")?.trim().orEmpty()
                                currentChannelDisplayName = ""
                                currentChannelIcon = ""
                            }
                            "display-name" -> {
                                if (inChannel) {
                                    val text = readElementTextSafe(parser)
                                    if (currentChannelDisplayName.isBlank() && text.isNotBlank()) {
                                        currentChannelDisplayName = text
                                    }
                                }
                            }
                            "icon" -> {
                                if (inChannel && currentChannelIcon.isBlank()) {
                                    currentChannelIcon = parser.getAttributeValue(null, "src")?.trim().orEmpty()
                                }
                            }
                            "programme", "program" -> {
                                inProgramme = true
                                progChannelId = parser.getAttributeValue(null, "channel")?.trim().orEmpty()
                                progStartMs = parseXmltvTimeMillis(
                                    parser.getAttributeValue(null, "start").orEmpty(),
                                ) ?: -1L
                                val rawStop = parser.getAttributeValue(null, "stop").orEmpty()
                                progStopMs = if (rawStop.isBlank() && progStartMs > 0L) {
                                    progStartMs + DEFAULT_MISSING_DURATION_MS
                                } else {
                                    parseXmltvTimeMillis(rawStop) ?: -1L
                                }
                                progTitle = ""
                                progSubTitle = ""
                                progDesc = ""
                                progCategory = ""
                            }
                            "title" -> {
                                if (inProgramme) {
                                    val text = readElementTextSafe(parser)
                                    if (progTitle.isBlank() && text.isNotBlank()) {
                                        progTitle = text
                                    }
                                }
                            }
                            "sub-title" -> {
                                if (inProgramme) {
                                    val text = readElementTextSafe(parser)
                                    if (progSubTitle.isBlank() && text.isNotBlank()) {
                                        progSubTitle = text
                                    }
                                }
                            }
                            "desc" -> {
                                if (inProgramme) {
                                    val text = readElementTextSafe(parser)
                                    if (progDesc.isBlank() && text.isNotBlank()) {
                                        progDesc = text
                                    }
                                }
                            }
                            "category" -> {
                                if (inProgramme) {
                                    val text = readElementTextSafe(parser)
                                    if (progCategory.isBlank() && text.isNotBlank()) {
                                        progCategory = text
                                    }
                                }
                            }
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        when (parser.name.lowercase()) {
                            "channel" -> {
                                if (inChannel && currentChannelId.isNotBlank()) {
                                    val displayName = currentChannelDisplayName.ifBlank { currentChannelId }
                                    channelBatch.add(
                                        GuideChannelEntity(
                                            playlistId = playlistId,
                                            xmltvId = currentChannelId,
                                            displayName = displayName,
                                            normalizedName = normalizeChannelName(displayName),
                                            iconUrl = currentChannelIcon,
                                        ),
                                    )
                                    channelsParsed++
                                    if (channelBatch.size >= channelBatchSize) {
                                        onChannelsBatch(channelBatch.toList())
                                        channelBatch.clear()
                                        onProgress(channelsParsed, programmesImported)
                                    }
                                }
                                inChannel = false
                            }

                            "programme", "program" -> {
                                if (inProgramme &&
                                    progChannelId.isNotBlank() &&
                                    progStartMs > 0L &&
                                    progStopMs > progStartMs
                                ) {
                                    val inWindow = progStopMs > minWindowStartMs &&
                                        progStartMs < maxWindowEndMs
                                    if (inWindow) {
                                        val finalDesc = when {
                                            progDesc.isNotBlank() && progSubTitle.isNotBlank() &&
                                                !progDesc.startsWith(progSubTitle) ->
                                                "$progSubTitle — $progDesc"
                                            progDesc.isNotBlank() -> progDesc
                                            progSubTitle.isNotBlank() -> progSubTitle
                                            else -> ""
                                        }
                                        programmeBatch.add(
                                            ProgrammeEntity(
                                                playlistId = playlistId,
                                                channelXmltvId = progChannelId,
                                                title = progTitle.ifBlank { "Untitled program" },
                                                description = finalDesc,
                                                category = progCategory,
                                                startTimeMs = progStartMs,
                                                endTimeMs = progStopMs,
                                            ),
                                        )
                                        programmesImported++
                                        if (programmeBatch.size >= programmeBatchSize) {
                                            onProgrammesBatch(programmeBatch.toList())
                                            programmeBatch.clear()
                                            onProgress(channelsParsed, programmesImported)
                                        }
                                    } else {
                                        skippedOutOfWindow++
                                    }
                                }
                                inProgramme = false
                            }
                        }
                    }
                }
                eventType = parser.next()
            }
        }

        if (channelBatch.isNotEmpty()) {
            onChannelsBatch(channelBatch.toList())
            channelBatch.clear()
        }
        if (programmeBatch.isNotEmpty()) {
            onProgrammesBatch(programmeBatch.toList())
            programmeBatch.clear()
        }
        onProgress(channelsParsed, programmesImported)

        if (channelsParsed == 0 && programmesImported == 0 && skippedOutOfWindow == 0) {
            throw XmltvParseException("No TV guide channels or programmes were found in this XMLTV file.")
        }

        return XmltvParseStats(
            channelCount = channelsParsed,
            programmeCount = programmesImported,
            skippedOutOfWindowCount = skippedOutOfWindow,
        )
    }

    private fun readElementTextSafe(parser: XmlPullParser): String {
        val sb = StringBuilder()
        while (true) {
            val nextType = parser.next()
            when (nextType) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> sb.append(parser.text.orEmpty())
                XmlPullParser.END_TAG -> return sb.toString().trim()
                XmlPullParser.END_DOCUMENT -> return sb.toString().trim()
                XmlPullParser.START_TAG -> {
                    // Skip nested formatting tags safely by draining until matching end tag
                    sb.append(readElementTextSafe(parser))
                }
            }
        }
    }

    private fun openSupportedStream(rawStream: InputStream): InputStream {
        val buffered = if (rawStream is BufferedInputStream) rawStream else BufferedInputStream(rawStream, 64 * 1024)
        val pushback = PushbackInputStream(buffered, 2)
        val header = ByteArray(2)
        val read = pushback.read(header, 0, 2)
        if (read > 0) {
            pushback.unread(header, 0, read)
        }
        val isGzip = read == 2 &&
            (header[0].toInt() and 0xFF) == 0x1F &&
            (header[1].toInt() and 0xFF) == 0x8B
        return if (isGzip) GZIPInputStream(pushback, 64 * 1024) else pushback
    }

    companion object {
        private val UTC_TZ: TimeZone = TimeZone.getTimeZone("UTC")
        private val XMLTV_DATE_REGEX = Regex(
            """^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})?(?:\s*([+-]\d{2}:?\d{2}|Z))?$""",
            RegexOption.IGNORE_CASE,
        )
        private val ISO_DATE_REGEX = Regex(
            """^(\d{4})-(\d{2})-(\d{2})[T\s](\d{2}):(\d{2})(?::(\d{2}))?(?:Z|([+-]\d{2}:?\d{2}))?$""",
            RegexOption.IGNORE_CASE,
        )

        /**
         * Parses XMLTV timestamps such as:
         * - `20261205183000 +0000`
         * - `20261205183000 -0500`
         * - `20261205183000 +05:30`
         * - `20261205183000Z`
         * - `202612051830 +0200`
         * - `2026-12-05T18:30:00Z`
         * Avoids `java.time` so API 24 devices run cleanly without core library desugaring.
         */
        fun parseXmltvTimeMillis(raw: String): Long? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null

            XMLTV_DATE_REGEX.matchEntire(trimmed)?.let { match ->
                val year = match.groupValues[1].toIntOrNull() ?: return null
                val month = match.groupValues[2].toIntOrNull() ?: return null
                val day = match.groupValues[3].toIntOrNull() ?: return null
                val hour = match.groupValues[4].toIntOrNull() ?: return null
                val minute = match.groupValues[5].toIntOrNull() ?: return null
                val second = match.groupValues[6].toIntOrNull() ?: 0
                val offsetMinutes = parseOffsetMinutes(match.groupValues[7]) ?: return null
                return toUtcMillis(year, month, day, hour, minute, second, offsetMinutes)
            }

            ISO_DATE_REGEX.matchEntire(trimmed)?.let { match ->
                val year = match.groupValues[1].toIntOrNull() ?: return null
                val month = match.groupValues[2].toIntOrNull() ?: return null
                val day = match.groupValues[3].toIntOrNull() ?: return null
                val hour = match.groupValues[4].toIntOrNull() ?: return null
                val minute = match.groupValues[5].toIntOrNull() ?: return null
                val second = match.groupValues[6].toIntOrNull() ?: 0
                val offsetMinutes = parseOffsetMinutes(match.groupValues[7]) ?: return null
                return toUtcMillis(year, month, day, hour, minute, second, offsetMinutes)
            }

            return null
        }

        private fun parseOffsetMinutes(rawOffset: String): Int? {
            val clean = rawOffset.trim()
            if (clean.isEmpty() || clean.equals("Z", ignoreCase = true)) return 0
            val sign = when (clean.first()) {
                '+' -> 1
                '-' -> -1
                else -> return null
            }
            val digits = clean.drop(1).replace(":", "")
            if (digits.length != 4) return null
            val hours = digits.substring(0, 2).toIntOrNull() ?: return null
            val minutes = digits.substring(2, 4).toIntOrNull() ?: return null
            if (hours > 14 || minutes > 59) return null
            return sign * (hours * 60 + minutes)
        }

        private fun toUtcMillis(
            year: Int,
            month: Int,
            day: Int,
            hour: Int,
            minute: Int,
            second: Int,
            offsetMinutes: Int,
        ): Long? {
            return try {
                val cal = GregorianCalendar(UTC_TZ).apply {
                    isLenient = false
                    clear()
                    set(year, month - 1, day, hour, minute, second)
                }
                cal.timeInMillis - (offsetMinutes * 60_000L)
            } catch (_: Exception) {
                null
            }
        }
    }
}
