package com.example.vod.data

import com.example.addons.data.StremioMetaDetails
import com.example.core.database.ProviderVodDao
import com.example.core.database.ProviderVodItemEntity
import com.example.core.database.ProviderVodMediaType

enum class VodMatchStrategy {
    IMDB_ID,
    TMDB_ID,
    TITLE_AND_YEAR,
    TITLE_ONLY,
}

data class ProviderVodMatchResult(
    val item: ProviderVodItemEntity,
    val strategy: VodMatchStrategy,
)

class ProviderVodMatcher(
    private val providerVodDao: ProviderVodDao,
) {
    suspend fun findMatch(
        mediaType: String,
        metaId: String,
        details: StremioMetaDetails?,
    ): ProviderVodMatchResult? {
        val normalizedType = normalizeMediaType(mediaType)
        val candidateImdb = VodTitleNormalizer.normalizeImdbId(
            details?.imdbId?.takeIf { it.isNotBlank() } ?: metaId,
        )
        val candidateTmdb = VodTitleNormalizer.normalizeTmdbId(
            details?.tmdbId?.takeIf { it.isNotBlank() } ?: metaId,
        )

        if (candidateImdb.isNotEmpty()) {
            val byImdb = providerVodDao.findByImdbId(normalizedType, candidateImdb)
            if (byImdb.isNotEmpty()) {
                return ProviderVodMatchResult(byImdb.first(), VodMatchStrategy.IMDB_ID)
            }
        }

        if (candidateTmdb.isNotEmpty()) {
            val byTmdb = providerVodDao.findByTmdbId(normalizedType, candidateTmdb)
            if (byTmdb.isNotEmpty()) {
                return ProviderVodMatchResult(byTmdb.first(), VodMatchStrategy.TMDB_ID)
            }
        }

        val rawName = details?.name.orEmpty()
        val normalizedTitle = VodTitleNormalizer.normalizeTitle(rawName)
        if (normalizedTitle.isBlank()) return null

        val targetYear = VodTitleNormalizer.extractYear(details?.year.orEmpty(), rawName)
        val titleCandidates = providerVodDao.findByNormalizedTitle(normalizedType, normalizedTitle)
        return selectBestTitleCandidate(
            candidates = titleCandidates,
            targetYear = targetYear,
        )
    }

    companion object {
        fun normalizeMediaType(type: String): String {
            return if (type.trim().equals("series", ignoreCase = true)) {
                ProviderVodMediaType.SERIES
            } else {
                ProviderVodMediaType.MOVIE
            }
        }

        fun selectBestTitleCandidate(
            candidates: List<ProviderVodItemEntity>,
            targetYear: String,
        ): ProviderVodMatchResult? {
            if (candidates.isEmpty()) return null
            val cleanTargetYear = VodTitleNormalizer.extractYear(targetYear)

            if (cleanTargetYear.isNotEmpty()) {
                val targetInt = cleanTargetYear.toIntOrNull()
                val exactYear = candidates.firstOrNull { candidate ->
                    val cy = VodTitleNormalizer.extractYear(candidate.year, candidate.title)
                    cy == cleanTargetYear
                }
                if (exactYear != null) {
                    return ProviderVodMatchResult(exactYear, VodMatchStrategy.TITLE_AND_YEAR)
                }

                // Allow ±1 year difference when release dates differ between provider & addon metadata.
                if (targetInt != null) {
                    val nearYear = candidates.firstOrNull { candidate ->
                        val cy = VodTitleNormalizer.extractYear(candidate.year, candidate.title).toIntOrNull()
                        cy != null && kotlin.math.abs(cy - targetInt) <= 1
                    }
                    if (nearYear != null) {
                        return ProviderVodMatchResult(nearYear, VodMatchStrategy.TITLE_AND_YEAR)
                    }
                }

                // Only fall back to a year-less provider item; never match an explicitly different year.
                val noYearCandidate = candidates.firstOrNull { candidate ->
                    VodTitleNormalizer.extractYear(candidate.year, candidate.title).isEmpty()
                }
                return noYearCandidate?.let { ProviderVodMatchResult(it, VodMatchStrategy.TITLE_ONLY) }
            }

            return ProviderVodMatchResult(candidates.first(), VodMatchStrategy.TITLE_ONLY)
        }
    }
}
