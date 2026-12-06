package com.example.guide.data

import com.example.core.database.ChannelMatchCandidate
import com.example.core.database.GuideChannelEntity
import java.text.Normalizer
import java.util.Locale

data class ResolvedGuideMatch(
    val guidePlaylistId: Long,
    val guideChannelId: String,
    val matchReason: MatchReason,
)

enum class MatchReason {
    MANUAL,
    TVG_ID,
    NORMALIZED_NAME,
}

private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
private val BRACKETED_TAG_REGEX = Regex("""\[[^\]]*]|\([^)]*\)""")
private val REGION_PREFIX_REGEX = Regex("""^(?:[a-z]{2,3})\s*[:|\-]\s*""")
private val QUALITY_NOISE_WORDS = setOf(
    "hd",
    "fhd",
    "uhd",
    "4k",
    "sd",
    "8k",
    "hevc",
    "h265",
    "h264",
    "raw",
    "vip",
    "1080p",
    "1080i",
    "720p",
    "480p",
    "60fps",
    "tv",
)
private val TOKEN_SPLIT_REGEX = Regex("""[^a-z0-9+]+""")

/**
 * Normalizes a channel display name or tvg-name for resilient EPG matching.
 * Preserves distinguishing suffixes like "+1" or channel numbers while removing
 * resolution tags (HD/FHD/UHD/4K), punctuation, accents, and short region prefixes.
 */
fun normalizeChannelName(rawName: String): String {
    if (rawName.isBlank()) return ""
    var cleaned = Normalizer.normalize(rawName, Normalizer.Form.NFKD)
        .replace(DIACRITICS_REGEX, "")
        .lowercase(Locale.US)
        .replace("&", " and ")
        .trim()

    cleaned = cleaned.replace(BRACKETED_TAG_REGEX, " ")
    cleaned = cleaned.replace(REGION_PREFIX_REGEX, "")

    val rawTokens = cleaned.split(TOKEN_SPLIT_REGEX).filter { it.isNotBlank() }
    val filteredTokens = rawTokens.filterNot { it in QUALITY_NOISE_WORDS }
    val finalTokens = filteredTokens.ifEmpty { rawTokens }
    return finalTokens.joinToString(separator = "")
}

class ChannelMatcher(guideChannels: List<GuideChannelEntity>) {

    private val byPlaylistAndId: Map<Long, Map<String, GuideChannelEntity>>
    private val byPlaylistAndLowerId: Map<Long, Map<String, GuideChannelEntity>>
    private val byPlaylistAndNormalizedName: Map<Long, Map<String, GuideChannelEntity>>

    private val globalById: Map<String, GuideChannelEntity>
    private val globalByLowerId: Map<String, GuideChannelEntity>
    private val globalByNormalizedName: Map<String, GuideChannelEntity>

    init {
        val idByPlaylist = mutableMapOf<Long, MutableMap<String, GuideChannelEntity>>()
        val lowerIdByPlaylist = mutableMapOf<Long, MutableMap<String, GuideChannelEntity>>()
        val normByPlaylist = mutableMapOf<Long, MutableMap<String, GuideChannelEntity>>()

        val gId = mutableMapOf<String, GuideChannelEntity>()
        val gLowerId = mutableMapOf<String, GuideChannelEntity>()
        val gNorm = mutableMapOf<String, GuideChannelEntity>()

        for (guide in guideChannels) {
            idByPlaylist.getOrPut(guide.playlistId) { mutableMapOf() }
                .putIfAbsent(guide.xmltvId, guide)
            lowerIdByPlaylist.getOrPut(guide.playlistId) { mutableMapOf() }
                .putIfAbsent(guide.xmltvId.lowercase(Locale.US), guide)

            val norm = guide.normalizedName.ifBlank { normalizeChannelName(guide.displayName) }
            if (norm.isNotBlank()) {
                normByPlaylist.getOrPut(guide.playlistId) { mutableMapOf() }
                    .putIfAbsent(norm, guide)
                gNorm.putIfAbsent(norm, guide)
            }

            gId.putIfAbsent(guide.xmltvId, guide)
            gLowerId.putIfAbsent(guide.xmltvId.lowercase(Locale.US), guide)
        }

        byPlaylistAndId = idByPlaylist
        byPlaylistAndLowerId = lowerIdByPlaylist
        byPlaylistAndNormalizedName = normByPlaylist
        globalById = gId
        globalByLowerId = gLowerId
        globalByNormalizedName = gNorm
    }

    fun resolve(candidate: ChannelMatchCandidate): ResolvedGuideMatch? {
        // 1. Explicit user override always wins.
        val manualId = candidate.manualGuideChannelId.trim()
        if (manualId.isNotEmpty()) {
            val found = findByXmltvId(candidate.playlistId, manualId)
            return if (found != null) {
                ResolvedGuideMatch(
                    guidePlaylistId = found.playlistId,
                    guideChannelId = found.xmltvId,
                    matchReason = MatchReason.MANUAL,
                )
            } else {
                ResolvedGuideMatch(
                    guidePlaylistId = candidate.playlistId,
                    guideChannelId = manualId,
                    matchReason = MatchReason.MANUAL,
                )
            }
        }

        // 2. Match by tvg-id first (exact then case-insensitive, preferring same playlist).
        val tvgId = candidate.tvgId.trim()
        if (tvgId.isNotEmpty()) {
            val matchedById = findByXmltvId(candidate.playlistId, tvgId)
            if (matchedById != null) {
                return ResolvedGuideMatch(
                    guidePlaylistId = matchedById.playlistId,
                    guideChannelId = matchedById.xmltvId,
                    matchReason = MatchReason.TVG_ID,
                )
            }
        }

        // 3. Fallback to normalized channel name (then tvg-name).
        val normalizedCandidates = buildList {
            val fromName = normalizeChannelName(candidate.name)
            if (fromName.isNotEmpty()) add(fromName)
            val fromTvgName = normalizeChannelName(candidate.tvgName)
            if (fromTvgName.isNotEmpty() && fromTvgName != fromName) add(fromTvgName)
        }

        for (norm in normalizedCandidates) {
            val samePlaylist = byPlaylistAndNormalizedName[candidate.playlistId]?.get(norm)
            if (samePlaylist != null) {
                return ResolvedGuideMatch(
                    guidePlaylistId = samePlaylist.playlistId,
                    guideChannelId = samePlaylist.xmltvId,
                    matchReason = MatchReason.NORMALIZED_NAME,
                )
            }
            val anyPlaylist = globalByNormalizedName[norm]
            if (anyPlaylist != null) {
                return ResolvedGuideMatch(
                    guidePlaylistId = anyPlaylist.playlistId,
                    guideChannelId = anyPlaylist.xmltvId,
                    matchReason = MatchReason.NORMALIZED_NAME,
                )
            }
        }

        return null
    }

    private fun findByXmltvId(preferredPlaylistId: Long, rawId: String): GuideChannelEntity? {
        byPlaylistAndId[preferredPlaylistId]?.get(rawId)?.let { return it }
        val lower = rawId.lowercase(Locale.US)
        byPlaylistAndLowerId[preferredPlaylistId]?.get(lower)?.let { return it }
        globalById[rawId]?.let { return it }
        return globalByLowerId[lower]
    }
}
