package com.tk.quicksearch.search.appShortcuts

import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.allAppShortcutsKey
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.searchScreen.appShortcutTopMatchPriority
import com.tk.quicksearch.search.utils.CachedSearchMatcher
import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.FuzzyMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppShortcutSearchOptimizationParityTest {
    @Test
    fun `prepared catalog search matches uncached fallback across signals, nicknames, exclusions, and fuzzy queries`() {
        val shortcuts =
            listOf(
                shortcut("com.google.android.gm", "Gmail", "compose", "Compose", "Compose email"),
                shortcut("com.google.android.gm", "Gmail", "search", "Search", "Search mail"),
                shortcut("com.google.android.apps.maps", "Google Maps", "home", "Home", "Navigate home"),
                shortcut("com.google.android.apps.maps", "Google Maps", "work", "Work", "Navigate to work"),
                shortcut("com.whatsapp", "WhatsApp", "new_chat", "New chat", "Start a new chat"),
                shortcut("com.whatsapp", "WhatsApp", "camera", "Camera", "WhatsApp Camera"),
                shortcut("com.instagram.android", "Instagram", "post", "New post", "Create post"),
                shortcut("com.instagram.android", "Instagram", "reels", "Reels", "Watch Reels"),
                shortcut("com.example.cafe", "Café Notes", "espresso", "Café Note", "Quick café note"),
                shortcut("com.example.istanbul", "İstanbul Transit", "route", "İstanbul Route", null),
                shortcut("com.example.disabled", "Disabled App", "one", "Hidden One", null),
                shortcut("com.example.disabled", "Disabled App", "two", "Hidden Two", null),
                shortcut("com.android.settings", "Settings", "wifi", "Wi-Fi", "Wi-Fi Settings"),
                shortcut("com.android.settings", "Settings", "bt", "Bluetooth", "Bluetooth Settings"),
                shortcut("com.spotify.music", "Spotify", "search", "Search", "Search music"),
                shortcut("com.spotify.music", "Spotify", "liked", "Liked Songs", null),
            )

        val excludedIds = setOf(shortcutKey(shortcuts[3])) // Google Maps Work
        val disabledIds =
            setOf(
                shortcutKey(shortcuts[5]), // WhatsApp Camera
                allAppShortcutsKey("com.example.disabled"), // Whole app disabled
            )
        val nicknames =
            mapOf(
                shortcutKey(shortcuts[0]) to "mail, write",
                shortcutKey(shortcuts[2]) to "house",
                shortcutKey(shortcuts[12]) to "wireless, net",
            )
        val recencyScores =
            mapOf(
                shortcutKey(shortcuts[14]) to 20, // Spotify Search
                shortcutKey(shortcuts[1]) to 10, // Gmail Search
                shortcutKey(shortcuts[0]) to 30,
                shortcutKey(shortcuts[6]) to 15,
            )
        val openCounts =
            mapOf(
                shortcutKey(shortcuts[1]) to 50,
                shortcutKey(shortcuts[14]) to 5,
                shortcutKey(shortcuts[7]) to 12,
            )

        val cache = SearchTextCache()
        val cachedMatcher = CachedSearchMatcher(cache)
        val alignedPrepared = PreparedAppShortcutData.buildAlignedCatalog(shortcuts, cache)

        val queries =
            listOf(
                "c",
                "com",
                "compose",
                "gmail",
                "compose gmail",
                "gmail compose",
                "search",
                "mail",
                "write",
                "write gmail",
                "gmail mail",
                "house",
                "maps house",
                "wireless",
                "net settings",
                "cafe",
                "istanbul",
                "hidden",
                "camera",
                "work",
                "compse",
                "instgram",
                "bluetoth",
                "spotfy search",
                "zzqx",
            )

        for (signal in SecondaryRankingSignal.entries) {
            for (enableFuzzy in listOf(false, true)) {
                for (limit in listOf(2, 5, 25)) {
                    for (query in queries) {
                        val queryContext = SearchQueryContext.fromRawQuery(query)
                        val uncached =
                            AppShortcutSearchAlgorithm.search(
                                fullList = shortcuts,
                                queryContext = queryContext,
                                excludedIds = excludedIds,
                                disabledIds = disabledIds,
                                shortcutNicknames = nicknames,
                                recentShortcutScores = recencyScores,
                                shortcutOpenCounts = openCounts,
                                secondaryRankingSignal = signal,
                                resultLimit = limit,
                                enableFuzzyMatching = enableFuzzy,
                                matcher = DefaultSearchMatcher,
                                textCache = SearchTextCache(),
                                combinedFieldsCache = null,
                                alignedPreparedData = null,
                            )
                        val optimized =
                            AppShortcutSearchAlgorithm.search(
                                fullList = shortcuts,
                                queryContext = queryContext,
                                excludedIds = excludedIds,
                                disabledIds = disabledIds,
                                shortcutNicknames = nicknames,
                                recentShortcutScores = recencyScores,
                                shortcutOpenCounts = openCounts,
                                secondaryRankingSignal = signal,
                                resultLimit = limit,
                                enableFuzzyMatching = enableFuzzy,
                                matcher = cachedMatcher,
                                textCache = cache,
                                combinedFieldsCache = null,
                                alignedPreparedData = alignedPrepared,
                            )
                        assertEquals(
                            "Mismatch for query='$query' signal=$signal fuzzy=$enableFuzzy limit=$limit",
                            uncached,
                            optimized,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `prepared catalog fuzzy candidate cap matches uncached fallback on large catalogs`() {
        val shortcuts =
            (0 until 60).map { index ->
                shortcut(
                    pkg = "com.example.app$index",
                    appLabel = "App $index",
                    id = "item_$index",
                    shortLabel = if (index % 7 == 0) "Calendar $index" else "Action $index",
                    longLabel = null,
                )
            }
        val cache = SearchTextCache()
        val alignedPrepared = PreparedAppShortcutData.buildAlignedCatalog(shortcuts, cache)
        val queryContext = SearchQueryContext.fromRawQuery("calender")

        for (limit in listOf(1, 2, 3, 10)) {
            val uncached =
                AppShortcutSearchAlgorithm.search(
                    fullList = shortcuts,
                    queryContext = queryContext,
                    excludedIds = emptySet(),
                    disabledIds = emptySet(),
                    shortcutNicknames = emptyMap(),
                    resultLimit = limit,
                    enableFuzzyMatching = true,
                    matcher = DefaultSearchMatcher,
                    textCache = SearchTextCache(),
                    alignedPreparedData = null,
                )
            val optimized =
                AppShortcutSearchAlgorithm.search(
                    fullList = shortcuts,
                    queryContext = queryContext,
                    excludedIds = emptySet(),
                    disabledIds = emptySet(),
                    shortcutNicknames = emptyMap(),
                    resultLimit = limit,
                    enableFuzzyMatching = true,
                    matcher = CachedSearchMatcher(cache),
                    textCache = cache,
                    alignedPreparedData = alignedPrepared,
                )
            assertEquals("Mismatch for limit=$limit", uncached, optimized)
        }
    }

    @Test
    fun `fuzzy matcher prepared overload matches string overload across edge cases`() {
        val queries = listOf("", " ", "compose", "compse", "google map", "wi-fi", "bluetooth")
        val primaries = listOf("", "compose", "compose email", "wi-fi settings", "bluetooth", "new chat")
        val secondaries = listOf(null, "", "gmail", "google maps", "settings wireless")

        for (maxDist in listOf(null, 0, 1, 2)) {
            for (query in queries) {
                val preparedQuery = FuzzyMatcher.prepareText(query)
                for (primary in primaries) {
                    val preparedPrimary = FuzzyMatcher.prepareText(primary)
                    for (secondary in secondaries) {
                        val preparedSecondary = secondary?.let(FuzzyMatcher::prepareText)
                        val expected = FuzzyMatcher.score(query, primary, secondary, maxDist)
                        val actual =
                            FuzzyMatcher.score(
                                query = preparedQuery,
                                primaryTarget = preparedPrimary,
                                secondaryTarget = preparedSecondary,
                                maxEditDistance = maxDist,
                            )
                        assertEquals(
                            "Mismatch for q='$query' p='$primary' s='$secondary' d=$maxDist",
                            expected,
                            actual,
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `prepared search invokes ensureActive and aborts when cancelled`() {
        val shortcuts =
            (0 until 100).map { index ->
                shortcut("com.example.pkg$index", "App $index", "id_$index", "Shortcut $index", null)
            }
        val alignedPrepared = PreparedAppShortcutData.buildAlignedCatalog(shortcuts)
        var checks = 0
        var cancelled = false
        try {
            AppShortcutSearchAlgorithm.search(
                fullList = shortcuts,
                queryContext = SearchQueryContext.fromRawQuery("shortcut"),
                excludedIds = emptySet(),
                disabledIds = emptySet(),
                shortcutNicknames = emptyMap(),
                alignedPreparedData = alignedPrepared,
                ensureActive = {
                    checks++
                    if (checks >= 2) throw CancellationException("superseded")
                },
            )
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertEquals(2, checks)
    }

    @Test
    fun `top matches appShortcutTopMatchPriority with cached matcher matches default matcher`() {
        val shortcuts =
            listOf(
                shortcut("com.google.android.gm", "Gmail", "compose", "Compose", null),
                shortcut("com.spotify.music", "Spotify", "liked", "Liked Songs", null),
            )
        val cache = SearchTextCache()
        val cachedMatcher = CachedSearchMatcher(cache)
        val combinedCache = AppShortcutCombinedFieldsCache()
        val nicknames = listOf(null, "mail", "write, send")
        val queries = listOf("com", "gmail", "compose gmail", "send", "spotify", "zzz")

        for (shortcut in shortcuts) {
            for (nickname in nicknames) {
                for (query in queries) {
                    val queryContext = SearchQueryContext.fromRawQuery(query)
                    val expected =
                        appShortcutTopMatchPriority(
                            shortcut = shortcut,
                            nickname = nickname,
                            query = queryContext,
                            matcher = DefaultSearchMatcher,
                            combinedFieldsCache = null,
                        )
                    val actual =
                        appShortcutTopMatchPriority(
                            shortcut = shortcut,
                            nickname = nickname,
                            query = queryContext,
                            matcher = cachedMatcher,
                            combinedFieldsCache = combinedCache,
                        )
                    assertEquals("Mismatch for $shortcut nick=$nickname q=$query", expected, actual)
                }
            }
        }
    }

    private fun shortcut(
        pkg: String,
        appLabel: String,
        id: String,
        shortLabel: String?,
        longLabel: String?,
    ): StaticShortcut =
        StaticShortcut(
            packageName = pkg,
            appLabel = appLabel,
            id = id,
            shortLabel = shortLabel,
            longLabel = longLabel,
            iconResId = null,
            iconBase64 = null,
            enabled = true,
            intents = emptyList(),
        )
}
