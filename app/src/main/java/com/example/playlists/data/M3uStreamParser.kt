package com.example.playlists.data

import com.example.core.database.ChannelEntity
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

class PlaylistImportException(message: String, cause: Throwable? = null) : Exception(message, cause)

data class M3uParseResult(
    val channelCount: Int,
    val discoveredEpgUrl: String? = null,
)

/**
 * Streaming M3U / M3U8 parser capable of handling 50,000+ entries with constant low memory usage.
 */
class M3uStreamParser {

    private data class ExtInfMetadata(
        val tvgId: String,
        val tvgName: String,
        val tvgLogo: String,
        val groupTitle: String,
        val displayName: String,
    )

    suspend fun parse(
        inputStream: InputStream,
        playlistId: Long,
        batchSize: Int = 1000,
        onBatch: suspend (List<ChannelEntity>) -> Unit,
    ): Int {
        return parseWithMetadata(
            inputStream = inputStream,
            playlistId = playlistId,
            batchSize = batchSize,
            onBatch = onBatch,
        ).channelCount
    }

    suspend fun parseWithMetadata(
        inputStream: InputStream,
        playlistId: Long,
        batchSize: Int = 1000,
        onBatch: suspend (List<ChannelEntity>) -> Unit,
    ): M3uParseResult {
        val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8), 64 * 1024)
        val batch = ArrayList<ChannelEntity>(batchSize)
        var pendingExtInf: ExtInfMetadata? = null
        var fallbackGroupTitle: String? = null
        var discoveredEpgUrl: String? = null
        var totalCount = 0
        var isFirstLine = true

        reader.use { buffered ->
            while (true) {
                var line = buffered.readLine() ?: break
                if (isFirstLine) {
                    isFirstLine = false
                    line = line.removePrefix("\uFEFF")
                }
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue

                when {
                    trimmed.startsWith("#EXTM3U", ignoreCase = true) -> {
                        if (discoveredEpgUrl == null) {
                            discoveredEpgUrl = extractM3uHeaderEpgUrl(trimmed)
                        }
                    }
                    trimmed.startsWith("#EXTINF:", ignoreCase = true) -> {
                        pendingExtInf = parseExtInfLine(trimmed)
                    }
                    trimmed.startsWith("#EXTGRP:", ignoreCase = true) -> {
                        fallbackGroupTitle = trimmed.substringAfter(":").trim()
                    }
                    trimmed.startsWith("#") -> {
                        // Skip #EXTVLCOPT, #KODIPROP, comments, etc.
                    }
                    else -> {
                        if (isLikelyStreamUrl(trimmed) || pendingExtInf != null) {
                            val meta = pendingExtInf
                            val group = meta?.groupTitle?.ifBlank { null }
                                ?: fallbackGroupTitle?.ifBlank { null }
                                ?: "Uncategorized"
                            val displayName = meta?.displayName?.ifBlank { null }
                                ?: meta?.tvgName?.ifBlank { null }
                                ?: "Channel ${totalCount + 1}"

                            batch.add(
                                ChannelEntity(
                                    playlistId = playlistId,
                                    tvgId = meta?.tvgId.orEmpty(),
                                    tvgName = meta?.tvgName.orEmpty(),
                                    name = displayName,
                                    logoUrl = meta?.tvgLogo.orEmpty(),
                                    groupTitle = group,
                                    streamUrl = trimmed,
                                    sortOrder = totalCount,
                                ),
                            )
                            totalCount++

                            if (batch.size >= batchSize) {
                                onBatch(batch.toList())
                                batch.clear()
                            }
                        }
                        pendingExtInf = null
                        fallbackGroupTitle = null
                    }
                }
            }
        }

        if (batch.isNotEmpty()) {
            onBatch(batch.toList())
            batch.clear()
        }

        if (totalCount == 0) {
            throw PlaylistImportException(
                "No channels were found. Verify that the URL points to a valid M3U or M3U8 playlist.",
            )
        }

        return M3uParseResult(
            channelCount = totalCount,
            discoveredEpgUrl = discoveredEpgUrl,
        )
    }

    private fun extractM3uHeaderEpgUrl(headerLine: String): String? {
        val raw = extractAttribute(headerLine, "url-tvg")
            .ifBlank { extractAttribute(headerLine, "x-tvg-url") }
            .ifBlank { extractAttribute(headerLine, "tvg-url") }
        if (raw.isBlank()) return null

        // Headers sometimes provide multiple comma-separated XMLTV URLs; pick the first valid http/https URL.
        return raw.split(',')
            .map { it.trim() }
            .firstOrNull { candidate ->
                candidate.startsWith("http://", ignoreCase = true) ||
                    candidate.startsWith("https://", ignoreCase = true)
            }
    }

    private fun parseExtInfLine(line: String): ExtInfMetadata {
        val commaIndex = findDisplayNameComma(line)
        val headerPart = if (commaIndex >= 0) line.substring(0, commaIndex) else line
        val displayName = if (commaIndex >= 0 && commaIndex + 1 < line.length) {
            line.substring(commaIndex + 1).trim()
        } else {
            ""
        }

        return ExtInfMetadata(
            tvgId = extractAttribute(headerPart, "tvg-id"),
            tvgName = extractAttribute(headerPart, "tvg-name"),
            tvgLogo = extractAttribute(headerPart, "tvg-logo"),
            groupTitle = extractAttribute(headerPart, "group-title"),
            displayName = displayName,
        )
    }

    private fun findDisplayNameComma(line: String): Int {
        var inDoubleQuotes = false
        var inSingleQuotes = false
        for (i in line.indices) {
            when (val ch = line[i]) {
                '"' -> if (!inSingleQuotes) inDoubleQuotes = !inDoubleQuotes
                '\'' -> if (!inDoubleQuotes) inSingleQuotes = !inSingleQuotes
                ',' -> if (!inDoubleQuotes && !inSingleQuotes) return i
            }
        }
        return -1
    }

    private fun extractAttribute(header: String, key: String): String {
        val keyRegex = Regex("""(?i)\b${Regex.escape(key)}\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]*))""")
        val match = keyRegex.find(header) ?: return ""
        return (match.groupValues[1].ifEmpty {
            match.groupValues[2].ifEmpty { match.groupValues[3] }
        }).trim()
    }

    private fun isLikelyStreamUrl(line: String): Boolean {
        val lower = line.lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("rtmp://") ||
            lower.startsWith("rtsp://") ||
            lower.startsWith("udp://") ||
            lower.startsWith("rtp://")
    }
}
