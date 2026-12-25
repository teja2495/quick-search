package com.tk.quicksearch.tools.speedTest

import java.util.Locale

/** Matches whole queries only, so searches that merely contain "test" are left alone. */
object SpeedTestIntentParser {
    private val phrases =
        setOf(
            "test",
            "speed test",
            "speedtest",
            "test speed",
            "internet speed",
            "internet speed test",
            "internet speedtest",
            "internet test",
            "test internet",
            "test internet speed",
            "check internet speed",
            "wifi speed",
            "wifi speed test",
            "wifi speedtest",
            "wifi test",
            "test wifi",
            "test wifi speed",
            "check wifi speed",
            "network speed",
            "network speed test",
            "connection speed",
            "ndt7",
        )
    private val wifi = Regex("""\bwi[- ]fi\b""")
    private val separators = Regex("""[\s-]+""")

    fun matches(query: String): Boolean =
        query
            .trim()
            .lowercase(Locale.ROOT)
            .replace(wifi, "wifi")
            .replace(separators, " ") in phrases
}
