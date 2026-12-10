package com.tk.quicksearch.searchEngines

import com.tk.quicksearch.search.core.SearchResultsState
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchSectionRegistry
import com.tk.quicksearch.search.core.SearchStateExtractor
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.UnifiedSearchResults
import com.tk.quicksearch.search.core.UnifiedSectionSearchResult
import com.tk.quicksearch.search.core.UnifiedSectionSearchConfig
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.ReminderInfo
import java.time.LocalDate
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecondarySearchOrchestratorTest {
    @Test
    fun `rapid query changes publish the latest search`() = runTest {
        val harness = Harness(this)

        harness.search("first")
        advanceTimeBy(100)
        harness.search("second")
        advanceUntilIdle()

        assertEquals(listOf("first", "second"), harness.dataSource.queries)
        assertFalse(harness.state.isSecondarySearchInProgress)
    }

    @Test
    fun `late non-cancellable result cannot overwrite the latest query`() = runTest {
        val harness =
            Harness(
                scope = this,
                disabledSections = allSecondarySections - SearchSection.CONTACTS,
                initialState = SearchUiState(hasContactPermission = true),
            ) { query ->
                withContext(NonCancellable) {
                    delay(if (query == "old") 400 else 50)
                }
                UnifiedSearchResults(contactResults = listOf(contact(query)))
            }

        harness.search("old")
        advanceTimeBy(150)
        runCurrent()
        harness.search("new")
        advanceUntilIdle()

        assertEquals(listOf("old", "new"), harness.dataSource.queries)
        assertEquals(listOf("new"), harness.state.contactResults.map { it.displayName })
        assertFalse(harness.state.isSecondarySearchInProgress)
    }

    @Test
    fun `no-result prefix skips longer query and backspace makes section searchable again`() = runTest {
        val harness =
            Harness(
                scope = this,
                disabledSections = allSecondarySections - SearchSection.CONTACTS,
                initialState = SearchUiState(hasContactPermission = true),
            )

        harness.search("ab")
        advanceUntilIdle()
        harness.search("abc")
        advanceUntilIdle()
        harness.search("ab")
        advanceUntilIdle()

        assertEquals(listOf("ab", "ab"), harness.dataSource.queries)
    }

    @Test
    fun `top matches can search a section disabled from regular results`() = runTest {
        val harness =
            Harness(
                scope = this,
                disabledSections = allSecondarySections,
                initialState =
                    SearchUiState(
                        hasContactPermission = true,
                        topMatchesEnabled = true,
                        topMatchesSectionOrder = listOf(SearchSection.CONTACTS),
                    ),
            )

        harness.search("ada")
        advanceUntilIdle()

        assertTrue(harness.dataSource.configs.single().getValue(SearchSection.CONTACTS).shouldSearch)
    }

    @Test
    fun `permission-off section does not run and staged app results are flushed`() = runTest {
        val pendingApp = app("pending")
        val harness =
            Harness(
                scope = this,
                disabledSections = allSecondarySections - SearchSection.CONTACTS,
                initialState = SearchUiState(pendingSearchResults = listOf(pendingApp)),
            )

        harness.search("ada")
        advanceUntilIdle()

        assertTrue(harness.dataSource.queries.isEmpty())
        assertEquals(listOf(pendingApp), harness.state.searchResults)
        assertNull(harness.state.pendingSearchResults)
    }

    @Test
    fun `clearing query cancels work and clears secondary and staged results`() = runTest {
        val harness =
            Harness(
                scope = this,
                initialState =
                    SearchUiState(
                        contactResults = listOf(contact("stale")),
                        pendingSearchResults = listOf(app("pending")),
                    ),
            )

        harness.search("query")
        advanceTimeBy(100)
        harness.search("")
        advanceUntilIdle()

        assertEquals(listOf("query"), harness.dataSource.queries)
        assertTrue(harness.state.contactResults.isEmpty())
        assertTrue(harness.state.searchResults.isEmpty())
        assertNull(harness.state.pendingSearchResults)
        assertFalse(harness.state.isSecondarySearchInProgress)
    }

    @Test
    fun `section refresh searches only that section and applies its rows`() = runTest {
        var reminderTitle = "before"
        val harness =
            Harness(this) { UnifiedSearchResults(reminderResults = listOf(reminder(reminderTitle))) }

        harness.search("rem")
        advanceUntilIdle()
        reminderTitle = "after"
        harness.refresh(setOf(SearchSection.REMINDERS))
        advanceUntilIdle()

        val refreshConfig = harness.dataSource.configs.last()
        assertEquals(setOf(SearchSection.REMINDERS), refreshConfig.filterValues { it.shouldSearch }.keys)
        assertEquals(listOf("after"), harness.state.reminderResults.map { it.title })
    }

    @Test
    fun `section refresh during a running search restarts the full search`() = runTest {
        val harness =
            Harness(this) {
                delay(500)
                UnifiedSearchResults()
            }

        harness.search("rem")
        advanceTimeBy(100)
        harness.refresh(setOf(SearchSection.REMINDERS))
        advanceUntilIdle()

        val lastSearched = harness.dataSource.configs.last().filterValues { it.shouldSearch }.keys
        assertTrue(lastSearched.size > 1)
    }

    @Test
    fun `section refresh result is dropped once a newer query starts`() = runTest {
        val harness =
            Harness(this) { query ->
                if (query == "rem") delay(300)
                UnifiedSearchResults(reminderResults = listOf(reminder(query)))
            }

        harness.search("rem")
        advanceUntilIdle()
        harness.refresh(setOf(SearchSection.REMINDERS))
        advanceTimeBy(100)
        harness.search("remind")
        advanceUntilIdle()

        assertEquals(listOf("remind"), harness.state.reminderResults.map { it.title })
    }

    @Test
    fun `changing a Files alias chip reruns the same query with the new scope after a miss`() = runTest {
        val allFileTypes = setOf(FileType.DOCUMENTS, FileType.PICTURES)
        val harness =
            Harness(
                scope = this,
                disabledSections = allSecondarySections,
                initialState = SearchUiState(
                    query = "report",
                    detectedAliasSearchSection = SearchSection.FILES,
                    hasFilePermission = true,
                    enabledFileTypes = allFileTypes,
                    showFolders = true,
                ),
            )

        harness.refreshCurrentSearch()
        advanceUntilIdle()
        harness.state = harness.state.copy(aliasFileTypeFilter = FileType.DOCUMENTS)
        harness.refreshCurrentSearch()
        advanceUntilIdle()
        harness.state = harness.state.copy(aliasFileTypeFilter = null)
        harness.refreshCurrentSearch()
        advanceUntilIdle()

        assertEquals(listOf("report", "report", "report"), harness.dataSource.queries)
        assertEquals(List(3) { SearchSection.FILES }, harness.dataSource.aliasSections)
        assertEquals(
            listOf(allFileTypes, setOf(FileType.DOCUMENTS), allFileTypes),
            harness.dataSource.fileTypeFilters,
        )
        assertEquals(listOf(true, false, true), harness.dataSource.folderVisibility)
        assertEquals(
            List(3) { setOf(SearchSection.FILES) },
            harness.dataSource.configs.map { configs -> configs.filterValues { it.shouldSearch }.keys },
        )
    }

    @Test
    fun `notes and reminders search without artificial debounce delay`() = runTest {
        val harness = Harness(this)

        harness.search("test")
        advanceUntilIdle()

        assertTrue(harness.dataSource.sectionDelays.single().isEmpty())
    }

    @Test
    fun `noted section is skipped when Noted app is unavailable`() = runTest {
        val harness =
            Harness(
                scope = this,
                disabledSections = allSecondarySections - SearchSection.NOTED,
                initialState =
                    SearchUiState(
                        topMatchesEnabled = true,
                        topMatchesSectionOrder = listOf(SearchSection.NOTED),
                    ),
                isNotedAvailable = { false },
            )

        harness.search("note")
        advanceUntilIdle()

        assertTrue(harness.dataSource.queries.isEmpty())
        assertFalse(harness.state.isSecondarySearchInProgress)
    }

    @Test
    fun `top matches sections flush immediately without waiting for slower non-top-matches sections`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var state =
            SearchUiState(
                query = "rem",
                hasFilePermission = true,
                topMatchesEnabled = true,
                topMatchesSectionOrder = listOf(SearchSection.REMINDERS),
            )
        var stateUpdates = 0
        val dataSource =
            object : SecondarySearchDataSource {
                override suspend fun performSearch(
                    query: String,
                    enabledFileTypes: Set<FileType>,
                    sectionSearchConfig: Map<SearchSection, UnifiedSectionSearchConfig>,
                    showFolders: Boolean,
                    showSystemFiles: Boolean,
                    aliasSection: SearchSection?,
                    sectionSearchDelayMillis: Map<SearchSection, Long>,
                    onSectionResult: suspend (
                        result: UnifiedSectionSearchResult,
                        recencyIndex: RecentResultRankingUtils.RecencyIndex,
                    ) -> Unit,
                ): UnifiedSearchResults {
                    val recency = RecentResultRankingUtils.RecencyIndex()
                    val rem = listOf(reminder("Remember milk"))
                    onSectionResult(UnifiedSectionSearchResult.Reminders(rem), recency)
                    delay(100)
                    onSectionResult(UnifiedSectionSearchResult.Files(emptyList()), recency)
                    return UnifiedSearchResults(reminderResults = rem, recencyIndex = recency)
                }
            }
        val orchestrator =
            SecondarySearchOrchestrator(
                scope = this,
                unifiedSearchHandler = dataSource,
                webSuggestionHandler = FakeWebSuggestions,
                sectionManager =
                    FixedDisabledSections(
                        allSecondarySections - SearchSection.REMINDERS - SearchSection.FILES,
                    ),
                resultsStateUpdater = { transform ->
                    stateUpdates++
                    state = state.withResults(transform)
                },
                currentStateProvider = { state },
                workerDispatcher = dispatcher,
                mainDispatcher = dispatcher,
                mainThreadChecker = { true },
            )

        orchestrator.performSecondarySearches("rem")
        runCurrent()

        // Reminder result must already be visible at t=0 before the 100ms file search finishes.
        assertEquals(listOf("Remember milk"), state.reminderResults.map { it.title })
        assertEquals(setOf(SearchSection.FILES), state.secondarySearchSectionsInProgress)
        assertTrue(stateUpdates >= 2)

        advanceUntilIdle()
        assertFalse(state.isSecondarySearchInProgress)
        assertTrue(state.secondarySearchSectionsInProgress.isEmpty())
    }

    private class Harness(
        scope: TestScope,
        disabledSections: Set<SearchSection> = emptySet(),
        initialState: SearchUiState = SearchUiState(),
        isNotedAvailable: () -> Boolean = { true },
        responder: suspend (String) -> UnifiedSearchResults = { UnifiedSearchResults() },
    ) {
        var state = initialState
        val dataSource = FakeDataSource(responder)
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)
        private val orchestrator =
            SecondarySearchOrchestrator(
                scope = scope,
                unifiedSearchHandler = dataSource,
                webSuggestionHandler = FakeWebSuggestions,
                sectionManager = FixedDisabledSections(disabledSections),
                resultsStateUpdater = { transform -> state = state.withResults(transform) },
                currentStateProvider = { state },
                workerDispatcher = dispatcher,
                mainDispatcher = dispatcher,
                mainThreadChecker = { true },
                isNotedAvailable = isNotedAvailable,
            )

        fun search(query: String) {
            state = state.copy(query = query)
            orchestrator.performSecondarySearches(query)
        }

        fun refreshCurrentSearch() = orchestrator.refreshCurrentSearch()

        fun refresh(sections: Set<SearchSection>) {
            orchestrator.refreshSections(state.query, sections)
        }
    }

    private class FakeDataSource(
        private val responder: suspend (String) -> UnifiedSearchResults,
    ) : SecondarySearchDataSource {
        val queries = mutableListOf<String>()
        val configs = mutableListOf<Map<SearchSection, UnifiedSectionSearchConfig>>()
        val aliasSections = mutableListOf<SearchSection?>()
        val fileTypeFilters = mutableListOf<Set<FileType>>()
        val folderVisibility = mutableListOf<Boolean>()
        val sectionDelays = mutableListOf<Map<SearchSection, Long>>()

        override suspend fun performSearch(
            query: String,
            enabledFileTypes: Set<FileType>,
            sectionSearchConfig: Map<SearchSection, UnifiedSectionSearchConfig>,
            showFolders: Boolean,
            showSystemFiles: Boolean,
            aliasSection: SearchSection?,
            sectionSearchDelayMillis: Map<SearchSection, Long>,
            onSectionResult: suspend (
                result: UnifiedSectionSearchResult,
                recencyIndex: RecentResultRankingUtils.RecencyIndex,
            ) -> Unit,
        ): UnifiedSearchResults {
            queries += query
            configs += sectionSearchConfig
            aliasSections += aliasSection
            fileTypeFilters += enabledFileTypes
            folderVisibility += showFolders
            sectionDelays += sectionSearchDelayMillis
            val results = responder(query)
            sectionSearchConfig.filterValues { it.shouldSearch }.keys.forEach { section ->
                val result =
                    when (section) {
                        SearchSection.CONTACTS -> UnifiedSectionSearchResult.Contacts(results.contactResults)
                        SearchSection.FILES -> UnifiedSectionSearchResult.Files(results.fileResults)
                        SearchSection.SETTINGS -> UnifiedSectionSearchResult.Settings(results.settingResults)
                        SearchSection.CALENDAR -> UnifiedSectionSearchResult.Calendar(results.calendarEvents)
                        SearchSection.REMINDERS -> UnifiedSectionSearchResult.Reminders(results.reminderResults)
                        SearchSection.NOTES -> UnifiedSectionSearchResult.Notes(results.noteResults)
                        SearchSection.BOOKMARKS -> UnifiedSectionSearchResult.Bookmarks(results.bookmarkResults)
                        SearchSection.NOTED -> UnifiedSectionSearchResult.Noted(results.notedResults)
                        SearchSection.APP_SETTINGS ->
                            UnifiedSectionSearchResult.AppSettings(results.appSettingResults)
                        SearchSection.APP_SHORTCUTS ->
                            UnifiedSectionSearchResult.AppShortcuts(results.appShortcutResults)
                        SearchSection.APPS -> UnifiedSectionSearchResult.Skipped(section)
                    }
                onSectionResult(result, results.recencyIndex)
            }
            return results
        }
    }

    private data class FixedDisabledSections(
        override val disabledSections: Set<SearchSection>,
    ) : DisabledSearchSectionsProvider

    private object FakeWebSuggestions : SecondaryWebSuggestionController {
        override val isEnabled: Boolean = false

        override fun fetchWebSuggestions(
            query: String,
            currentQueryVersion: Long,
            activeQueryVersionProvider: () -> Long,
            activeQueryProvider: () -> String,
        ) = Unit

        override fun cancelSuggestions() = Unit
    }

    private companion object {
        val allSecondarySections: Set<SearchSection>
            get() = SearchSectionRegistry.secondarySearchDefinitions.map { it.section }.toSet()

        fun contact(name: String) =
            ContactInfo(
                contactId = name.hashCode().toLong(),
                lookupKey = name,
                displayName = name,
                phoneNumbers = emptyList(),
            )

        fun reminder(title: String) =
            ReminderInfo(
                reminderId = title.hashCode().toLong().let { if (it <= 0L) -it + 1L else it },
                title = title,
                date = LocalDate.of(2030, 1, 1),
                timeMinutes = null,
            )

        fun app(name: String) =
            AppInfo(
                appName = name,
                packageName = "test.$name",
                lastUsedTime = 0L,
                totalTimeInForeground = 0L,
                firstInstallTime = 0L,
                isSystemApp = false,
            )
    }
}

/** Applies a results-only update the way SearchViewModel does, keeping the other sub-states. */
private fun SearchUiState.withResults(transform: (SearchResultsState) -> SearchResultsState): SearchUiState =
    SearchUiState(
        results = transform(SearchStateExtractor.extractResultsState(this)),
        permissions = SearchStateExtractor.extractPermissionState(this),
        features = SearchStateExtractor.extractFeatureState(this),
        config = SearchStateExtractor.extractConfigState(this),
    )
