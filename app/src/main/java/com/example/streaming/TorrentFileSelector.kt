package com.example.streaming

class UnsupportedTorrentFilesException(
    message: String,
    val rawDetails: String? = null,
) : IllegalStateException(message)

object TorrentFileSelector {
    private val VIDEO_EXTENSIONS = setOf(
        "mkv",
        "mp4",
        "m4v",
        "webm",
        "avi",
        "mov",
        "ts",
        "m2ts",
        "mts",
        "mpg",
        "mpeg",
        "3gp",
        "flv",
        "wmv",
    )

    private val SAMPLE_REGEX = Regex("\\bsample\\b", RegexOption.IGNORE_CASE)

    fun isPlayableVideoFile(file: TorrentFileEntry): Boolean {
        val nameOrPath = file.name.ifBlank { file.path }.trim()
        val ext = nameOrPath.substringAfterLast('.', "").lowercase()
        return ext in VIDEO_EXTENSIONS
    }

    fun listVideoFiles(files: List<TorrentFileEntry>): List<TorrentFileEntry> =
        files.filter { isPlayableVideoFile(it) }
            .sortedByDescending { it.length }

    fun pickFile(
        files: List<TorrentFileEntry>,
        explicitFileIdx: Int? = null,
        filenameHint: String? = null,
        season: Int? = null,
        episode: Int? = null,
        useExactFileIndex: Boolean = false,
        isOneBasedFileIds: Boolean = false,
    ): TorrentFileEntry {
        if (files.isEmpty()) {
            throw UnsupportedTorrentFilesException(
                message = "This torrent contains no files.",
                rawDetails = "The streaming server returned an empty file list.",
            )
        }

        if (explicitFileIdx != null && (useExactFileIndex || !isOneBasedFileIds)) {
            val matched = files.firstOrNull { it.index == explicitFileIdx }
                ?: throw UnsupportedTorrentFilesException(
                    message = "Requested file index $explicitFileIdx was not found in this torrent.",
                    rawDetails = "Available indices: ${files.joinToString { "${it.index}:${it.displayName}" }}",
                )
            if (!isPlayableVideoFile(matched)) {
                throw UnsupportedTorrentFilesException(
                    message = "Selected file '${matched.displayName}' is not a supported video format.",
                    rawDetails = "Selected fileIdx=$explicitFileIdx (${matched.path}) is not a playable video extension.",
                )
            }
            return matched
        }

        val videoFiles = files.filter { isPlayableVideoFile(it) }
        if (videoFiles.isEmpty()) {
            val sampleNames = files.take(5).joinToString { it.displayName }
            throw UnsupportedTorrentFilesException(
                message = "No playable video files found in this torrent (unsupported archive or format).",
                rawDetails = "Torrent files (${files.size}): $sampleNames",
            )
        }

        val cleanHint = filenameHint?.trim()?.substringAfterLast('/')?.takeIf { it.isNotEmpty() }
        if (cleanHint != null) {
            val exactHint = videoFiles.firstOrNull {
                it.displayName.equals(cleanHint, ignoreCase = true) ||
                    it.path.substringAfterLast('/').equals(cleanHint, ignoreCase = true)
            }
            if (exactHint != null) return exactHint
        }

        if (explicitFileIdx != null && isOneBasedFileIds) {
            val mapped = files.firstOrNull { it.index == explicitFileIdx + 1 }
                ?: files.getOrNull(explicitFileIdx)
            if (mapped != null) {
                if (!isPlayableVideoFile(mapped)) {
                    throw UnsupportedTorrentFilesException(
                        message = "Selected file '${mapped.displayName}' is not a supported video format.",
                        rawDetails = "Selected fileIdx=$explicitFileIdx (${mapped.path}) is not a playable video extension.",
                    )
                }
                return mapped
            }
        }

        if (season != null && episode != null && season >= 0 && episode >= 0) {
            val episodeMatches = videoFiles.filter { file ->
                matchesSeasonAndEpisode(file.path.ifBlank { file.displayName }, season, episode)
            }
            if (episodeMatches.isNotEmpty()) {
                val nonSample = episodeMatches.filterNot { isSampleFile(it) }
                return (nonSample.ifEmpty { episodeMatches }).maxBy { it.length }
            }
        }

        val nonSampleVideos = videoFiles.filterNot { isSampleFile(it) }
        return (nonSampleVideos.ifEmpty { videoFiles }).maxBy { it.length }
    }

    internal fun isSampleFile(file: TorrentFileEntry): Boolean {
        val text = "${file.path} ${file.name}"
        return SAMPLE_REGEX.containsMatchIn(text) && file.length < 150L * 1024L * 1024L
    }

    internal fun matchesSeasonAndEpisode(nameOrPath: String, season: Int, episode: Int): Boolean {
        val s = Regex.escape(season.toString())
        val e = Regex.escape(episode.toString())
        val patterns = listOf(
            Regex("""(?:^|[^0-9a-zA-Z])S0*$s[._\-\s]*E0*$e(?:[^0-9]|$)""", RegexOption.IGNORE_CASE),
            Regex("""(?:^|[^0-9])0*$s[xX]0*$e(?:[^0-9]|$)"""),
            Regex("""\bSeason[._\s]*0*$s[._\-\s]*(?:Episode|Ep?)[._\s]*0*$e\b""", RegexOption.IGNORE_CASE),
        )
        return patterns.any { it.containsMatchIn(nameOrPath) }
    }
}
