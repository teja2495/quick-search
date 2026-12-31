package com.tk.quicksearch.tools.notificationSummary

import java.util.Locale

/** Matches whole queries only, so searches that merely contain "notification" are left alone. */
object NotificationSummaryIntentParser {
    /** The phrase put in the search bar when the summary is started without typing one. */
    const val DEFAULT_QUERY = "summarize notifications"

    private val phrases =
        setOf(
            "notification summary",
            "notifications summary",
            "summary notifications",
            "summary of notifications",
            "summary of my notifications",
            "summarize notification",
            "summarize notifications",
            "summarize my notifications",
            "summarize all notifications",
            "summarize all my notifications",
            "notification digest",
            "notification recap",
        )
    private val separators = Regex("""[\s-]+""")
    private val britishSpelling = Regex("""\bsummarise\b""")

    fun matches(query: String): Boolean =
        query
            .trim()
            .lowercase(Locale.ROOT)
            .replace(separators, " ")
            .replace(britishSpelling, "summarize") in phrases
}
