package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.appShortcuts.AppShortcutSearchAlgorithm
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.allAppShortcutsKey
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.fuzzy.FuzzySearchConfig
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.SearchQueryContext
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Fixed expected results for app and app shortcut search. These were recorded from the search
 * implementation before its catalog-preparation optimizations, so a change here is a change in
 * what users see, not just an internal refactor.
 */
class AppAndShortcutSearchExpectationsTest {
    private val appNames =
        listOf(
            "Chrome", "Google Calendar", "GitHub", "Google Maps", "Settings", "Camera", "Café Notes",
            "İstanbul Transit", "YouTube Music", "WhatsApp", "Wi-Fi", "Files by Google", "ChatGPT",
            "Microsoft Outlook", "1Password 8", "My-App_Name.Pro", "QS Debug", "Duolingo", "Amazon Shopping",
            "Google Play Store", "Gmail", "Google", "Google Photos", "Google Drive", "Calculator", "Clock",
            "Contacts", "Messages", "Phone", "Spotify", "Snapchat", "Signal", "Slack", "Shazam", "Samsung Notes",
        )

    private val apps =
        appNames.mapIndexed { i, name ->
            AppInfo(
                appName = name,
                packageName = "pkg.$i",
                lastUsedTime = (i * 37L) % 500,
                totalTimeInForeground = 0L,
                launchCount = (i * 13) % 40,
                firstInstallTime = 0L,
                isSystemApp = false,
                isArchived = name == "İstanbul Transit",
                searchAliases = if (name == "Camera") listOf("Photo", "Snap") else emptyList(),
            )
        }

    private val appNicknames =
        mapOf("pkg.0" to "browser, web", "pkg.1" to "cal", "pkg.7" to "secret", "pkg.20" to "mail")

    @Test
    fun `app search returns the recorded results`() {
        val expected =
            mapOf(
                "g m" to "Google Maps,Amazon Shopping,Messages,Gmail,Samsung Notes",
                "gm" to "Gmail,Google Maps",
                "ytm" to "YouTube Music",
                "cal" to "Calculator,Google Calendar",
                "browser" to "Chrome",
                "photo" to "Camera,Google Photos",
                "setings" to "Settings",
                "gogle" to "Google Maps,Google,Files by Google,Google Drive,Google Calendar,Google Play Store,Google Photos",
                "cafe" to "Café Notes",
                "istanbul" to "İstanbul Transit",
                // An archived app keeps its nickname, but it doesn't match until the app is restored.
                "secret" to "",
                "zzqx" to "",
            )
        for ((query, names) in expected) {
            val results =
                AppSearchAlgorithm.findMatches(
                    queryContext = SearchQueryContext.fromRawQuery(query),
                    source = apps,
                    limit = 10,
                    fuzzySearchStrategy = FuzzyAppSearchStrategy(FuzzySearchConfig.DEFAULT_APP_CONFIG),
                    appNicknames = appNicknames,
                    secondaryRankingSignal = SecondaryRankingSignal.MOST_OPENED,
                )
            assertEquals("query='$query'", names, results.joinToString(",") { it.appName })
        }
    }

    @Test
    fun `app shortcut search returns the recorded results`() {
        val shortcuts = mutableListOf<StaticShortcut>()
        fun add(pkg: String, app: String, id: String, short: String?, long: String?) =
            StaticShortcut(
                packageName = pkg,
                appLabel = app,
                id = id,
                shortLabel = short,
                longLabel = long,
                iconResId = null,
                enabled = true,
                intents = emptyList(),
            ).also { shortcuts += it }
        val compose = add("com.google.android.gm", "Gmail", "compose", "Compose", "Compose email")
        val gmailSearch = add("com.google.android.gm", "Gmail", "search", "Search", "Search mail")
        val home = add("com.google.android.apps.maps", "Google Maps", "home", "Home", "Navigate home")
        val work = add("com.google.android.apps.maps", "Google Maps", "work", "Work", "Navigate to work")
        add("com.whatsapp", "WhatsApp", "new_chat", "New chat", "Start a new chat")
        val whatsappCamera = add("com.whatsapp", "WhatsApp", "camera", "Camera", "WhatsApp Camera")
        add("com.example.disabled", "Disabled App", "one", "Hidden One", null)
        val wifi = add("com.android.settings", "Settings", "wifi", "Wi-Fi", "Wi-Fi Settings")
        add("com.android.settings", "Settings", "bt", "Bluetooth", "Bluetooth Settings")
        for (i in 0 until 40) {
            add("com.example.app$i", "App $i", "item_$i", if (i % 7 == 0) "Calendar $i" else "Action $i", null)
        }

        val expected =
            mapOf(
                "compse" to "com.google.android.gm:compose",
                "write gmail" to "com.google.android.gm:compose",
                "gmail compose" to "com.google.android.gm:compose",
                "house" to "com.google.android.apps.maps:home",
                "net settings" to "com.android.settings:wifi",
                "bluetoth" to "com.android.settings:bt",
                // Fuzzy matches rank alphabetically when no other signal applies.
                "calender" to
                    "com.example.app0:item_0,com.example.app14:item_14,com.example.app21:item_21," +
                    "com.example.app28:item_28,com.example.app35:item_35",
                // Disabled shortcuts (one, or a whole app's) never show.
                "camera" to "",
                "hidden" to "",
                // Excluded shortcuts never show.
                "work" to "",
            )
        for ((query, keys) in expected) {
            val results =
                AppShortcutSearchAlgorithm.search(
                    fullList = shortcuts,
                    queryContext = SearchQueryContext.fromRawQuery(query),
                    excludedIds = setOf(shortcutKey(work)),
                    disabledIds = setOf(shortcutKey(whatsappCamera), allAppShortcutsKey("com.example.disabled")),
                    shortcutNicknames =
                        mapOf(
                            shortcutKey(compose) to "mail, write",
                            shortcutKey(home) to "house",
                            shortcutKey(wifi) to "wireless, net",
                        ),
                    recentShortcutScores = mapOf(shortcutKey(compose) to 30, shortcutKey(gmailSearch) to 10),
                    secondaryRankingSignal = SecondaryRankingSignal.RECENCY,
                    resultLimit = 5,
                    enableFuzzyMatching = true,
                )
            assertEquals("query='$query'", keys, results.joinToString(",") { shortcutKey(it) })
        }
    }
}
