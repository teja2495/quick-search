package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.core.SearchFeatureState
import com.tk.quicksearch.search.core.SearchPermissionState
import com.tk.quicksearch.search.core.SearchResultsState
import com.tk.quicksearch.search.core.SearchStateExtractor
import com.tk.quicksearch.search.core.SearchUiConfigState
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SearchVisibilityStateResolver
import com.tk.quicksearch.search.core.LatestSearchJobRunner
import com.tk.quicksearch.search.fuzzy.FuzzySearchConfig
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.searchScreen.components.queryHighlightRanges
import com.tk.quicksearch.search.utils.CachedSearchMatcher
import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class AppSearchOptimizationParityTest {
    @Test
    fun `aligned prepared search matches uncached search across ranking signals and edge cases`() {
        val apps =
            listOf(
                app("Chrome", "com.android.chrome", lastUsed = 500L, launches = 12),
                app("Google Calendar", "com.google.android.calendar", lastUsed = 900L, launches = 5),
                app("GitHub", "com.github.android", lastUsed = 300L, launches = 20),
                app("Google Maps", "com.google.android.apps.maps", lastUsed = 1200L, launches = 30),
                app("Settings", "com.android.settings", lastUsed = 100L, launches = 40),
                app("Camera", "com.android.camera", aliases = listOf("Photo", "Snap"), lastUsed = 700L, launches = 8),
                app("Café Notes", "com.example.cafe", lastUsed = 400L, launches = 3),
                app("İstanbul Transit", "com.example.istanbul", lastUsed = 450L, launches = 2),
                app("Archived Tool", "com.example.archived", isArchived = true, lastUsed = 200L, launches = 1),
                app("YouTube Music", "com.google.android.apps.youtube.music", lastUsed = 1100L, launches = 18),
            )
        val nicknames =
            mapOf(
                "com.android.chrome" to "browser, web",
                "com.example.archived" to "secret",
                "com.google.android.calendar" to "cal",
            )
        val fuzzyStrategy = FuzzyAppSearchStrategy(FuzzySearchConfig.DEFAULT_APP_CONFIG)
        val cache = SearchTextCache()
        val cachedMatcher = CachedSearchMatcher(cache)
        val prepared = apps.associate { it.launchCountKey() to PreparedAppSearchData.from(it, cache) }
        val aligned = Array(apps.size) { prepared.getValue(apps[it].launchCountKey()) }

        val queries =
            listOf(
                "c",
                "ch",
                "chr",
                "gc",
                "gm",
                "ytm",
                "browser",
                "web",
                "cal",
                "photo",
                "cafe",
                "istanbul",
                "secret",
                "google map",
                "setings",
                "githb",
                "zzqx",
            )

        for (signal in SecondaryRankingSignal.entries) {
            for (query in queries) {
                val queryContext = SearchQueryContext.fromRawQuery(query)
                val uncached =
                    AppSearchAlgorithm.findMatches(
                        queryContext = queryContext,
                        source = apps,
                        limit = 10,
                        fuzzySearchStrategy = fuzzyStrategy,
                        appNicknames = nicknames,
                        secondaryRankingSignal = signal,
                        matcher = DefaultSearchMatcher,
                        preparedAppData = emptyMap(),
                    )
                val optimized =
                    AppSearchAlgorithm.findMatchesInternal(
                        queryContext = queryContext,
                        source = apps,
                        limit = 10,
                        fuzzySearchStrategy = fuzzyStrategy,
                        appNicknames = nicknames,
                        secondaryRankingSignal = signal,
                        matcher = cachedMatcher,
                        preparedAppData = prepared,
                        alignedPreparedData = aligned,
                    )
                assertEquals("Mismatch for query='$query' signal=$signal", uncached, optimized)
            }
        }
    }

    @Test
    fun `search text normalizer handles ascii, diacritics, turkish i, and punctuation consistently`() {
        assertEquals("chrome", SearchTextNormalizer.normalizeForSearch("Chrome"))
        assertEquals("chrome", SearchTextNormalizer.normalizeForSearch("chrome"))
        assertEquals("cafe", SearchTextNormalizer.normalizeForSearch("Café"))
        assertEquals("istanbul", SearchTextNormalizer.normalizeForSearch("İstanbul"))
        assertEquals("isik", SearchTextNormalizer.normalizeForSearch("Işık"))

        val single = SearchTextNormalizer.prepareForSearch("Chrome")
        assertEquals("chrome", single.normalized)
        assertEquals("chrome", single.compact)
        assertEquals(listOf("chrome"), single.words)
        assertEquals(listOf("chrome"), single.fuzzyTokens)
        assertEquals("c", single.acronym)

        val multi = SearchTextNormalizer.prepareForSearch("YouTube-Music 2.0")
        assertEquals("youtube-music 2.0", multi.normalized)
        assertEquals("youtubemusic20", multi.compact)
        assertEquals(listOf("youtube-music", "2.0"), multi.words)
        assertEquals(listOf("youtube", "music", "2", "0"), multi.fuzzyTokens)
        assertEquals("ym20", multi.acronym)

        assertEquals("googlemaps", SearchTextNormalizer.removeSearchWhitespace("google maps"))
        assertEquals("googlemaps", SearchTextNormalizer.removeSearchWhitespace("googlemaps"))
    }

    @Test
    fun `initials calculation handles single-word, camelCase, multi-word, and aliases`() {
        assertEquals(emptyList<String>(), AppSearchInitials.initialsFor(app("Chrome", "a")))
        assertEquals(listOf("gc"), AppSearchInitials.initialsFor(app("Google Calendar", "b")))
        assertEquals(listOf("ytm"), AppSearchInitials.initialsFor(app("YouTube Music", "c")))
        assertEquals(
            listOf("gp", "pm"),
            AppSearchInitials.initialsFor(app("Google Photos", "d", aliases = listOf("Photo Manager"))),
        )
    }

    @Test
    fun `visibility resolver applyToResults matches apply and reuses instance when unchanged`() {
        val resolver = SearchVisibilityStateResolver()
        val permissions = SearchPermissionState(hasUsagePermission = true)
        val features = SearchFeatureState()
        val configs =
            listOf(
                SearchUiConfigState(isInitializing = false, isLoading = false),
                SearchUiConfigState(isInitializing = true, isLoading = true),
            )
        val resultsCases =
            listOf(
                SearchResultsState(query = ""),
                SearchResultsState(query = "chr", isAppSearchInProgress = true),
                SearchResultsState(
                    query = "chr",
                    searchResults = listOf(app("Chrome", "com.android.chrome")),
                    isAppSearchInProgress = false,
                ),
            )

        for (config in configs) {
            for (results in resultsCases) {
                val expected =
                    SearchStateExtractor.extractResultsState(
                        resolver.apply(SearchUiState(results, permissions, features, config)),
                    )
                val actual = resolver.applyToResults(results, permissions, features, config)
                assertEquals(expected, actual)

                // Second call on already-resolved state should return the exact same instance.
                val secondPass = resolver.applyToResults(actual, permissions, features, config)
                assertSame(actual, secondPass)
            }
        }
    }

    @Test
    fun `latest search job runner executes immediately when debounce is zero and drops stale work`() =
        runTest {
            val runner =
                LatestSearchJobRunner<Int>(
                    scope = this,
                    dispatcher = StandardTestDispatcher(testScheduler),
                    debounceMs = 0L,
                )
            val published = mutableListOf<Int>()
            runner.submit(compute = { 1 }, publish = { published.add(it) })
            runner.submit(compute = { 2 }, publish = { published.add(it) })
            testScheduler.runCurrent()
            assertEquals(listOf(2), published)
        }

    @Test
    fun `queryHighlightRanges handles single token, multi token, and diacritics`() {
        assertEquals(listOf(0 until 3), queryHighlightRanges("Chrome", "chr"))
        assertEquals(listOf(0 until 4), queryHighlightRanges("Café", "cafe"))
        assertEquals(listOf(0 until 10), queryHighlightRanges("Google Maps", "google map"))
        assertEquals(
            listOf(0 until 6, 7 until 11),
            queryHighlightRanges("Google Maps", "maps google"),
        )
        assertEquals(emptyList<IntRange>(), queryHighlightRanges("Settings", ""))
    }

    private fun app(
        name: String,
        pkg: String,
        aliases: List<String> = emptyList(),
        isArchived: Boolean = false,
        lastUsed: Long = 0L,
        launches: Int = 0,
    ): AppInfo =
        AppInfo(
            appName = name,
            packageName = pkg,
            lastUsedTime = lastUsed,
            totalTimeInForeground = 0L,
            launchCount = launches,
            firstInstallTime = 0L,
            isSystemApp = false,
            isArchived = isArchived,
            searchAliases = aliases,
        )
}
