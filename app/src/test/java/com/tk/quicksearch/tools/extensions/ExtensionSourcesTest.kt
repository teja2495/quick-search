package com.tk.quicksearch.tools.extensions

import com.tk.quicksearch.search.appSettings.registeredBooleanSettings
import com.tk.quicksearch.searchEngines.AliasHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionSourcesTest {
    @Test
    fun everyExtensionIsOffByDefaultAndHasAnAliasAndASetting() {
        val aliases = AliasHandler.FEATURE_ALIAS_DEFINITIONS.filter { it.extension != null }
        assertEquals(ExtensionType.entries.toList(), aliases.map { it.extension })
        for (type in ExtensionType.entries) {
            assertFalse(type.setting.defaultValue)
            assertTrue(type.setting in registeredBooleanSettings)
            assertEquals(type.aliasFeatureId, AliasHandler.requiredAliasIdFor(type.setting))
        }
    }

    @Test
    fun openLibraryReadsBooks() {
        val books =
            OpenLibrarySource.parseSearch(
                """{"docs":[
                {"key":"/works/OL1W","title":"Dune","author_name":["Frank Herbert"],"first_publish_year":1965,
                 "cover_i":42,"ratings_average":4.31,"ratings_count":26,"number_of_pages_median":412},
                {"key":"/works/OL2W","title":"Bare","description":"Known.\n----------\nSee also"},
                {"title":"No key"}]}""",
            )
        assertEquals(2, books.size)
        assertEquals("Frank Herbert · 1965", books[0].subtitle)
        assertEquals("https://openlibrary.org/works/OL1W", books[0].pageUrl)
        assertEquals("https://covers.openlibrary.org/b/id/42-M.jpg", books[0].imageUrl)
        assertEquals(ExtensionRating.OutOfFive(4.31), books[0].rating)
        assertEquals("https://covers.openlibrary.org/b/id/42-L.jpg", books[0].largeImageUrl)
        assertEquals(26, books[0].ratingCount)
        assertEquals(412, books[0].pageCount)
        assertNull(books[1].ratingCount)
        assertNull(books[1].pageCount)
        assertFalse(books[0].hasDetails)
        assertNull(books[1].subtitle)
        assertNull(books[1].imageUrl)
        assertNull(books[1].rating)
        assertEquals("Known.", books[1].description)
        assertTrue(books[1].hasDetails)
    }

    @Test
    fun pickingAResultSwapsItWithTheOneInTheCard() {
        val (a, b, c) = listOf("a", "b", "c").map { ExtensionResult(id = it, title = it, pageUrl = "") }
        val picked = c.copy(description = "Cached details")
        val state = ExtensionState(selected = a, others = listOf(b, c)).withSelected(picked)
        assertEquals(picked, state.selected)
        assertEquals(listOf(b, a), state.others)
        assertEquals(listOf(b, picked), state.withSelected(a).others)
        val loadedRow = b.copy(category = "Action")
        assertEquals(listOf(loadedRow, a), state.withRow(loadedRow).others)
        assertEquals(state, state.withRow(picked))
    }

    @Test
    fun openLibraryReadsBothDescriptionShapes() {
        assertEquals("Plain", OpenLibrarySource.parseWorkDescription("""{"description":"Plain"}"""))
        assertEquals(
            "Typed",
            OpenLibrarySource.parseWorkDescription("""{"description":{"type":"/type/text","value":"Typed"}}"""),
        )
        assertNull(OpenLibrarySource.parseWorkDescription("{}"))
    }

    @Test
    fun cinemetaPutsTheExactTitleFirstAndMixesMoviesWithSeries() {
        fun list(
            kind: String,
            vararg titles: String,
        ) = CinemetaSource.parseSearch(
            kind,
            titles.withIndex().joinToString(",", """{"metas":[""", "]}") { (i, title) ->
                """{"id":"tt$i","name":"$title","releaseInfo":"2008","poster":"https://img.example/poster/small/tt$i/img"}"""
            },
        )
        val merged =
            CinemetaSource.merge(
                "breaking bad",
                list(CinemetaSource.MOVIE, "El Camino: A Breaking Bad Movie", "Unrelated"),
                list(CinemetaSource.SERIES, "Breaking Bad"),
            )
        assertEquals(listOf("Breaking Bad", "El Camino: A Breaking Bad Movie", "Unrelated"), merged.map { it.title })
        assertEquals("https://img.example/poster/medium/tt0/img", merged.first().largeImageUrl)
        // The same number in both catalogs stays two different results.
        assertEquals(merged.size, merged.map { it.id }.distinct().size)
    }

    @Test
    fun cinemetaDetailsAddRatingAndDescription() {
        val result = ExtensionResult(id = "movie/tt1", title = "Heat", pageUrl = "", hasDetails = false)
        val detailed =
            CinemetaSource.parseDetails(
                result,
                """{"meta":{"releaseInfo":"1995","genres":["Crime","Drama","Action"],"runtime":"170 min",
                "imdbRating":"8.3","description":"A heist."}}""",
            )
        assertEquals("1995", detailed.subtitle)
        assertEquals(170, detailed.runtimeMinutes)
        assertEquals(170, CinemetaSource.parseRuntimeMinutes("2h 50min"))
        assertNull(CinemetaSource.parseRuntimeMinutes("N/A"))
        assertEquals("Crime, Drama", detailed.category)
        assertEquals(ExtensionRating.OutOfTen(8.3), detailed.rating)
        assertEquals("A heist.", detailed.description)
        assertTrue(detailed.hasDetails)
        assertTrue(CinemetaSource.parseDetails(result, "{}").hasDetails)
    }

    @Test
    fun gitHubReadsRepositories() {
        val repo =
            GitHubSource
                .parseSearch(
                    "okhttp",
                    """{"items":[{"full_name":"square/okhttp","name":"okhttp","html_url":"https://github.com/square/okhttp",
                    "description":null,"language":"Kotlin","stargazers_count":45000,
                    "owner":{"login":"square","avatar_url":"https://avatars.example/1"}}]}""",
                ).single()
        assertEquals("okhttp", repo.title)
        assertEquals("square", repo.subtitle)
        assertEquals("Kotlin", repo.category)
        assertNull(repo.description)
        assertEquals(ExtensionRating.Stars(45000.0), repo.rating)
        assertTrue(repo.hasDetails)
    }

    @Test
    fun gitHubPutsNameMatchesFirst() {
        fun ids(
            query: String,
            vararg repos: Pair<String, String>,
        ): List<String> {
            val items =
                repos.joinToString(",") { (id, description) ->
                    """{"full_name":"$id","name":"${id.substringAfter('/')}","html_url":"u","description":"$description"}"""
                }
            return GitHubSource.parseSearch(query, """{"items":[$items]}""").map { it.id }
        }
        val repos = arrayOf("a/quickwit" to "Search", "b/pouchdb-quick-search" to "", "c/quick-search" to "", "d/quick-search" to "")
        val expected = listOf("c/quick-search", "b/pouchdb-quick-search", "d/quick-search", "a/quickwit")
        assertEquals(expected, ids("quick search", *repos))
        assertEquals("c/quick-search", ids("quicksearch", *repos).first())
        assertEquals("d/quick-search", ids("d/quick-search", *repos).first())
        assertEquals(
            "microsoft/vscode",
            ids("visual studio code", "microsoft/vscode" to "Visual Studio Code", "e/visual-studio-code" to "Theme").first(),
        )
    }

    @Test
    fun steamKeepsGamesAndRatesThemByReviews() {
        val games =
            SteamSource.parseSearch(
                "portal",
                """{"items":[{"type":"app","id":620,"name":"Portal 2"},{"type":"sub","id":7,"name":"Portal Bundle"},
                {"type":"app","id":400,"name":"Portal"}]}""",
            )
        assertEquals(listOf("400", "620"), games.map { it.id })

        val detailed =
            SteamSource.parseDetails(
                games.first(),
                """{"strReleaseDate":"Oct 10, 2007","strGenres":"Action","strDescription":"Think &amp; <b>play</b>",
                "ReviewSummary":{"cRecommendationsPositive":98,"cRecommendationsNegative":2}}""",
            )
        assertEquals("2007", detailed.subtitle)
        assertEquals("Action", detailed.category)
        assertEquals(100, detailed.ratingCount)
        assertEquals("Think & play", detailed.description)
        assertEquals(ExtensionRating.PercentPositive(98.0), detailed.rating)
        assertNull(SteamSource.parseDetails(games.first(), "{}").rating)
    }

    @Test
    fun steamFillsAnEmptyHoverCardFromTheStorePage() {
        val game = ExtensionResult(id = "400", title = "GTA+", pageUrl = "", hasDetails = false)
        val store =
            SteamSource.parseStoreDetails(
                game,
                """{"400":{"data":{"header_image":"https://img.example/h.jpg","short_description":"Join &amp; play",
                "genres":[{"description":"Action"},{"description":"RPG"}],"release_date":{"date":"4 Mar, 2025"}}}}""",
            )
        assertEquals("2025", store.subtitle)
        assertEquals("Action, RPG", store.category)
        assertEquals("Join & play", store.description)
        assertEquals("https://img.example/h.jpg", store.largeImageUrl)
        assertTrue(store.hasDetails)
        // What the hover card leaves out keeps the store page's value.
        assertEquals(store, SteamSource.parseDetails(store, "{}"))
    }

    @Test
    fun cardWaitsForTheBannerInsteadOfShowingTheThumbnail() {
        val found =
            ExtensionResult(id = "1", title = "Game", pageUrl = "", imageUrl = "small", hasDetails = false)
        assertNull(found.cardImageUrl)
        assertEquals("large", found.copy(largeImageUrl = "large").cardImageUrl)
        assertEquals("small", found.copy(hasDetails = true).cardImageUrl)
    }

    @Test
    fun steamOrderStandsUnlessATitleMatchesExactly() {
        fun titles(query: String) =
            SteamSource
                .parseSearch(
                    query,
                    """{"items":[{"type":"app","id":1,"name":"Grand Theft Auto V"},{"type":"app","id":2,"name":"GTA+"},
                    {"type":"app","id":3,"name":"Portal™"}]}""",
                ).map { it.title }
        assertEquals("Grand Theft Auto V", titles("gta").first())
        assertEquals("GTA+", titles("gta+").first())
        assertEquals("Portal™", titles("portal").first())
    }

    @Test
    fun rankingIgnoresCaseAndPunctuationAndKeepsSourceOrderForTies() {
        val titles = listOf("Matrix Reloaded", "Other", "The Matrix", "Matrix Revolutions")
        assertEquals(
            listOf("The Matrix", "Matrix Reloaded", "Matrix Revolutions", "Other"),
            rankByTitle("matrix!", titles) { it },
        )
    }
}
