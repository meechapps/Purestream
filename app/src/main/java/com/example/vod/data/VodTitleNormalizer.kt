package com.example.vod.data

import java.text.Normalizer
import java.util.Locale

private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
private val TRAILING_OR_BRACKET_YEAR_REGEX = Regex("""(?:\(|\[|\s-\s)(19\d{2}|20\d{2})(?:\)|\])?""")
private val ANY_YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")
private val BRACKET_TAG_REGEX = Regex("""\[[^\]]*]|\([^)]*\)""")
private val NON_ALNUM_REGEX = Regex("""[^a-z0-9]+""")
private val IMDB_EXTRACT_REGEX = Regex("""(tt\d{5,10})""", RegexOption.IGNORE_CASE)
private val DIGITS_ONLY_REGEX = Regex("""\d{1,12}""")

object VodTitleNormalizer {

    fun normalizeTitle(rawTitle: String): String {
        if (rawTitle.isBlank()) return ""
        var cleaned = Normalizer.normalize(rawTitle, Normalizer.Form.NFKD)
            .replace(DIACRITICS_REGEX, "")
            .lowercase(Locale.US)
            .replace("&", " and ")
            .trim()

        // Strip bracketed tags like [4K], (2023), [MULTI], etc.
        cleaned = cleaned.replace(BRACKET_TAG_REGEX, " ")
        // Strip trailing "- 2023" style year suffixes if present
        cleaned = cleaned.replace(Regex("""\s*[-–|]\s*(19\d{2}|20\d{2})\s*$"""), " ")

        val tokens = cleaned.split(NON_ALNUM_REGEX).filter { it.isNotBlank() }
        return tokens.joinToString(separator = "")
    }

    fun extractYear(vararg candidates: String): String {
        for (raw in candidates) {
            if (raw.isBlank()) continue
            val bracketed = TRAILING_OR_BRACKET_YEAR_REGEX.find(raw)
            if (bracketed != null) {
                return bracketed.groupValues[1]
            }
            val any = ANY_YEAR_REGEX.find(raw)
            if (any != null) {
                return any.groupValues[1]
            }
        }
        return ""
    }

    fun normalizeImdbId(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val match = IMDB_EXTRACT_REGEX.find(trimmed)
        if (match != null) {
            return match.groupValues[1].lowercase(Locale.US)
        }
        if (DIGITS_ONLY_REGEX.matches(trimmed) && trimmed.length >= 6) {
            return "tt$trimmed"
        }
        return ""
    }

    fun normalizeTmdbId(raw: String): String {
        val trimmed = raw.trim().lowercase(Locale.US)
        if (trimmed.isEmpty()) return ""
        val stripped = trimmed.removePrefix("tmdb:").trim()
        return if (DIGITS_ONLY_REGEX.matches(stripped)) stripped else ""
    }
}
