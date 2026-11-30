package com.tk.quicksearch.tools.aiTools

/**
 * Detects "world clock" requests. Two-stage: cheap candidate scan, then extraction.
 */
object WorldClockIntentParser {
    private val timeInPrefixRegex =
            Regex("""(?i)^time\s+in\s+(.+)$""")

    /** "India time", "tokyo time". */
    private val timeSuffixRegex =
            Regex("""(?i)^(.+?)\s+time$""")

    /**
     * Common words before "time" that are also two-letter country codes ("me time" is not
     * Montenegro, "in time" is not India).
     */
    private val suffixStopWords =
            setOf("me", "my", "in", "at", "it", "on", "no", "to", "by", "is", "so", "do", "be", "am")

    fun isCandidate(trimmedQuery: String): Boolean = parseConfirmed(trimmedQuery) != null

    fun parseConfirmed(trimmedQuery: String): ConfirmedWorldClockQuery? {
        val normalized = trimmedQuery.trim()
        timeInPrefixRegex.matchEntire(normalized)?.let { match ->
            val extracted = match.groupValues[1].trim()
            if (extracted.isBlank()) return null
            return ConfirmedWorldClockQuery(
                    timeExpression = extracted,
                    originalQuery = normalized,
            )
        }
        val match = timeSuffixRegex.matchEntire(normalized) ?: return null
        val extracted = match.groupValues[1].trim()
        if (extracted.isBlank() || extracted.lowercase() in suffixStopWords) return null
        return ConfirmedWorldClockQuery(
                timeExpression = extracted,
                originalQuery = normalized,
                exactPlaceOnly = true,
        )
    }

    fun parseAliasConfirmed(trimmedQuery: String): ConfirmedWorldClockQuery? {
        val normalized = trimmedQuery.trim()
        if (normalized.isBlank()) return null
        return ConfirmedWorldClockQuery(
                timeExpression = normalized,
                originalQuery = normalized,
        )
    }
}

data class ConfirmedWorldClockQuery(
        val timeExpression: String,
        val originalQuery: String,
        /**
         * True for "<place> time", where the words before "time" may not be a place at all
         * ("screen time", "real time"): only a city, country or time zone named exactly counts.
         */
        val exactPlaceOnly: Boolean = false,
)
