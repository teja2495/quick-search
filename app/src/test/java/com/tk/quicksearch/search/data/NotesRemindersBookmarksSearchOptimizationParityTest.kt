package com.tk.quicksearch.search.data

import com.tk.quicksearch.search.data.bookmarks.BookmarkRepository
import com.tk.quicksearch.search.data.bookmarks.BookmarkUrls
import com.tk.quicksearch.search.models.BookmarkInfo
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.notes.NotesTextUtils
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesRemindersBookmarksSearchOptimizationParityTest {
    @Test
    fun `notes search optimization matches reference ranking across triggers, pins, quick note, body search, and signals`() {
        val notes =
            listOf(
                note(1L, "Quick Note", "Buy milk and eggs"),
                note(2L, "Grocery List", "milk, bread, café beans"),
                note(3L, "Café Ideas", "espresso tonic recipe"),
                note(4L, "Project Milkshake", "launch checklist"),
                note(5L, "Meeting Notes", "Discuss milk delivery schedule"),
                note(6L, "Zeta Note", "hidden trigger target"),
                note(7L, "Alpha Note", "some body text with café and tea"),
                note(8L, "Beta Note", "another milk note"),
                note(9L, "milk", "exact short title"),
            )
        val quickNoteId = 1L
        val pinnedIds = setOf(1L, 3L, 5L)
        val recentScores = mapOf(2L to 20, 4L to 35, 8L to 10, 9L to 5)
        val openCounts = mapOf(2L to 4, 4L to 2, 8L to 9, 9L to 12)
        val indexed = NotesRepository.buildIndexedNotes(notes, Locale.getDefault())

        fun referenceSearch(
            query: String,
            triggerIds: Set<Long>,
            signal: SecondaryRankingSignal,
            includeContent: Boolean,
            limit: Int,
        ): List<NoteInfo> {
            val normalizedQuery = NotesTextUtils.normalize(query)
            if (normalizedQuery.isBlank() || limit <= 0) return emptyList()
            val locale = Locale.getDefault()
            val matches =
                notes.mapNotNull { note ->
                    val normalizedTitle = NotesTextUtils.normalize(note.title)
                    val titleStartsWith = normalizedTitle.startsWith(normalizedQuery)
                    val titleContains = titleStartsWith || normalizedTitle.contains(normalizedQuery)
                    val triggerMatches = triggerIds.contains(note.noteId)
                    val bodyContains =
                        includeContent &&
                            !titleContains &&
                            !triggerMatches &&
                            NotesTextUtils.normalize(NotesTextUtils.toSearchablePlainText(note.markdownContent))
                                .contains(normalizedQuery)
                    if (!titleContains && !bodyContains && !triggerMatches) return@mapNotNull null
                    val score =
                        when {
                            triggerMatches -> 500
                            titleStartsWith -> 400
                            titleContains -> 300
                            bodyContains -> 200
                            else -> 0
                        } +
                            if (note.noteId == quickNoteId) 50 else 0 +
                            if (pinnedIds.contains(note.noteId)) 20 else 0
                    note to score
                }
            return matches
                .sortedWith(
                    compareByDescending<Pair<NoteInfo, Int>> { it.second }
                        .thenByDescending {
                            when (signal) {
                                SecondaryRankingSignal.RECENCY -> recentScores[it.first.noteId] ?: 0
                                SecondaryRankingSignal.MOST_OPENED -> openCounts[it.first.noteId] ?: 0
                                SecondaryRankingSignal.NONE -> 0
                            }
                        }.thenBy { it.first.title.lowercase(locale) },
                ).take(limit)
                .map { it.first }
        }

        val queries = listOf("m", "milk", "cafe", "note", "quick", "zeta", "tea", "eggs", "missing")
        for (query in queries) {
            val triggerIds = if (query == "milk") setOf(6L) else emptySet()
            val normalizedQuery = NotesTextUtils.normalize(query)
            for (includeContent in listOf(false, true)) {
                for (signal in SecondaryRankingSignal.entries) {
                    for (limit in listOf(1, 3, 25)) {
                        val expected = referenceSearch(query, triggerIds, signal, includeContent, limit)
                        val actual =
                            NotesRepository.searchIndexedNotes(
                                indexedNotes = indexed,
                                normalizedQuery = normalizedQuery,
                                quickNoteId = quickNoteId,
                                pinnedIds = pinnedIds,
                                triggerMatchingIds = triggerIds,
                                recentNoteScores = recentScores,
                                noteOpenCounts = openCounts,
                                secondaryRankingSignal = signal,
                                includeContent = includeContent,
                                resultLimit = limit,
                            )
                        assertEquals(
                            "notes parity query=$query content=$includeContent signal=$signal limit=$limit",
                            expected.map { it.noteId },
                            actual.map { it.noteId },
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `reminders bucketed search matches reference sort across past filter, same dueMillis ties, and limits`() {
        val today = LocalDate.of(2026, 12, 9)
        val reminders =
            listOf(
                ReminderInfo(1L, "Call dentist", today.plusDays(2), 10 * 60),
                ReminderInfo(2L, "Dentist follow-up", today.minusDays(1), 9 * 60),
                ReminderInfo(3L, "Buy dental floss", today, null),
                ReminderInfo(4L, "Call mom", today, 14 * 60),
                ReminderInfo(5L, "Call dad", today, 14 * 60), // identical dueMillis tie with #4
                ReminderInfo(6L, "Café pickup", today.plusDays(1), 8 * 60),
                ReminderInfo(7L, "Pay rent", today.minusDays(5), null),
                ReminderInfo(8L, "Recall car service", today.plusDays(3), 11 * 60),
                ReminderInfo(9L, "Call plumber", today, 9 * 60),
            )
        val indexed = ReminderRepository.buildIndexedReminders(reminders)

        fun referenceSearch(
            query: String,
            includePast: Boolean,
            limit: Int,
        ): List<ReminderInfo> {
            val queryContext = SearchQueryContext.fromRawQuery(query)
            if (queryContext.normalizedQuery.isBlank() || limit <= 0) return emptyList()
            val matches =
                reminders.mapNotNull { reminder ->
                    if (!includePast && reminder.date.isBefore(today)) return@mapNotNull null
                    val priority =
                        SearchRankingUtils.calculateMatchPriority(
                            SearchTextNormalizer.prepareForSearch(reminder.title),
                            queryContext,
                        )
                    if (SearchRankingUtils.isOtherMatch(priority)) null else reminder to priority
                }
            return matches
                .sortedWith(compareBy<Pair<ReminderInfo, Int>> { it.second }.thenBy { it.first.dueMillis })
                .take(limit)
                .map { it.first }
        }

        val queries = listOf("c", "call", "dent", "cafe", "pay", "all", "missing")
        for (query in queries) {
            val queryContext = SearchQueryContext.fromRawQuery(query)
            for (includePast in listOf(false, true)) {
                for (limit in listOf(1, 2, 4, 25)) {
                    val expected = referenceSearch(query, includePast, limit)
                    val actual =
                        ReminderRepository.searchIndexedReminders(
                            indexed = indexed,
                            queryContext = queryContext,
                            minDate = if (includePast) null else today,
                            resultLimit = limit,
                        )
                    assertEquals(
                        "reminders parity query=$query includePast=$includePast limit=$limit",
                        expected.map { it.reminderId },
                        actual.map { it.reminderId },
                    )
                }
            }
        }
    }

    @Test
    fun `bookmarks bucketed search matches reference sort across name and host matches and limits`() {
        val locale = Locale.getDefault()
        val rawBookmarks =
            listOf(
                bookmark(1L, "GitHub", "https://github.com"),
                bookmark(2L, "Kotlin Docs", "https://kotlinlang.org/docs"),
                bookmark(3L, "My Git Repo", "https://gitlab.com/user/repo"),
                bookmark(4L, "Code Search", "https://github.com/search"),
                bookmark(5L, "Alpha Hub", "https://example.com/hub"),
                bookmark(6L, "Café Guide", "https://coffee.example.org"),
                bookmark(7L, "git cheatsheet", "https://training.github.com"),
                bookmark(8L, "Digital Ocean", "https://www.digitalocean.com"),
                bookmark(9L, "Android Dev", "https://developer.android.com"),
            ).sortedWith(compareBy({ it.name.lowercase(locale) }, { it.bookmarkId }))

        val entries =
            rawBookmarks.map { bm ->
                BookmarkRepository.BookmarkSearchEntry(
                    bookmark = bm,
                    name = SearchTextNormalizer.prepareForSearch(bm.name),
                    host = SearchTextNormalizer.prepareForSearch(BookmarkUrls.displayHost(bm.url)),
                    sortName = bm.name.lowercase(locale),
                )
            }

        fun referenceSearch(
            query: String,
            limit: Int,
        ): List<BookmarkInfo> {
            val normalizedQuery = SearchTextNormalizer.normalizeForSearch(query.trim())
            if (normalizedQuery.isBlank() || limit <= 0) return emptyList()
            val tokens = normalizedQuery.split(' ').filter { it.isNotBlank() }
            val compactQuery = SearchTextNormalizer.compactForSearch(normalizedQuery)
            return entries
                .mapNotNull { entry ->
                    val namePriority =
                        SearchRankingUtils.calculateMatchPriority(entry.name, normalizedQuery, tokens, compactQuery)
                    val hostPriority =
                        SearchRankingUtils.calculateMatchPriority(entry.host, normalizedQuery, tokens, compactQuery)
                    val priority = minOf(namePriority, hostPriority)
                    if (SearchRankingUtils.isOtherMatch(priority)) null else entry to priority
                }.sortedWith(
                    compareBy<Pair<BookmarkRepository.BookmarkSearchEntry, Int>> { it.second }
                        .thenBy { it.first.sortName },
                ).take(limit)
                .map { it.first.bookmark }
        }

        val queries = listOf("g", "git", "github", "hub", "doc", "cafe", "coffee", "android", "missing")
        for (query in queries) {
            val queryContext = SearchQueryContext.fromRawQuery(query)
            for (limit in listOf(1, 2, 4, 25)) {
                val expected = referenceSearch(query, limit)
                val fastActual =
                    BookmarkRepository.searchEntries(
                        entries = entries,
                        queryContext = queryContext,
                        resultLimit = limit,
                        isPreSortedByName = true,
                    )
                val fallbackActual =
                    BookmarkRepository.searchEntries(
                        entries = entries,
                        queryContext = queryContext,
                        resultLimit = limit,
                        isPreSortedByName = false,
                    )
                assertEquals(
                    "bookmarks fast parity query=$query limit=$limit",
                    expected.map { it.bookmarkId },
                    fastActual.map { it.bookmarkId },
                )
                assertEquals(
                    "bookmarks fallback parity query=$query limit=$limit",
                    expected.map { it.bookmarkId },
                    fallbackActual.map { it.bookmarkId },
                )
            }
        }
    }

    @Test
    fun `search helpers propagate cancellation via ensureActive`() {
        val notes = NotesRepository.buildIndexedNotes(List(64) { note(it.toLong() + 1, "Note $it", "") })
        var cancelledNotes = false
        try {
            NotesRepository.searchIndexedNotes(
                indexedNotes = notes,
                normalizedQuery = "note",
                quickNoteId = -1L,
                pinnedIds = emptySet(),
                triggerMatchingIds = emptySet(),
                ensureActive = { throw CancellationException("cancelled") },
            )
        } catch (_: CancellationException) {
            cancelledNotes = true
        }
        assertTrue(cancelledNotes)

        val reminders =
            ReminderRepository.buildIndexedReminders(
                List(64) { ReminderInfo(it.toLong() + 1, "Reminder $it", LocalDate.of(2026, 12, 9), null) },
            )
        var cancelledReminders = false
        try {
            ReminderRepository.searchIndexedReminders(
                indexed = reminders,
                queryContext = SearchQueryContext.fromRawQuery("rem"),
                minDate = null,
                resultLimit = 25,
                ensureActive = { throw CancellationException("cancelled") },
            )
        } catch (_: CancellationException) {
            cancelledReminders = true
        }
        assertTrue(cancelledReminders)

        val bookmarks =
            List(64) { idx ->
                val bm = bookmark(idx.toLong() + 1, "Site $idx", "https://site$idx.example.com")
                BookmarkRepository.BookmarkSearchEntry(
                    bookmark = bm,
                    name = SearchTextNormalizer.prepareForSearch(bm.name),
                    host = SearchTextNormalizer.prepareForSearch(BookmarkUrls.displayHost(bm.url)),
                    sortName = bm.name.lowercase(Locale.getDefault()),
                )
            }
        var cancelledBookmarks = false
        try {
            BookmarkRepository.searchEntries(
                entries = bookmarks,
                queryContext = SearchQueryContext.fromRawQuery("site"),
                resultLimit = 25,
                isPreSortedByName = true,
                ensureActive = { throw CancellationException("cancelled") },
            )
        } catch (_: CancellationException) {
            cancelledBookmarks = true
        }
        assertTrue(cancelledBookmarks)
    }

    private fun note(id: Long, title: String, body: String): NoteInfo =
        NoteInfo(
            noteId = id,
            title = title,
            markdownContent = body,
            createdAtMillis = id * 1000L,
            updatedAtMillis = id * 1000L,
        )

    private fun bookmark(id: Long, name: String, url: String): BookmarkInfo =
        BookmarkInfo(
            bookmarkId = id,
            name = name,
            url = url,
            browserPackageName = null,
            createdAtMillis = id * 1000L,
        )
}
