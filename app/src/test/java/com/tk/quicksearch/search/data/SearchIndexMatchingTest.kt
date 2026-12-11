package com.tk.quicksearch.search.data

import com.tk.quicksearch.search.files.FileSearchPolicy
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.FileSearchTextNormalizer
import com.tk.quicksearch.search.utils.SearchQueryContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexMatchingTest {
    private val index =
        FileNameIndex(
            ids = longArrayOf(1, 2, 3, 4, 5),
            normalizedNames =
                arrayOf("teja-karlapudi resume.pdf", "holiday photos", "notes.txt", "teja_k.mkv", "readme"),
            isFolder = booleanArrayOf(false, true, false, false, false),
        )

    @Test
    fun fileTokensMatchAnywhereInNewestFirstOrder() {
        assertEquals(listOf(1L), index.matchingIds(listOf("resume", "teja"), null, false, 10, null))
    }

    @Test
    fun fileCompactQueryIgnoresSeparators() {
        assertEquals(listOf(1L, 4L), index.matchingIds(listOf("tejak"), null, false, 10, null))
        assertTrue(FileNameIndex.containsIgnoringSeparators("a.b-c_d e", "abcde"))
        assertFalse(FileNameIndex.containsIgnoringSeparators("abc", "abd"))
    }

    @Test
    fun fileTypeRulesMatchTheProviderQuery() {
        // Names without a dot are skipped unless they are folders.
        assertEquals(emptyList<Long>(), index.matchingIds(listOf("readme"), null, false, 10, null))
        assertEquals(listOf(2L), index.matchingIds(listOf("photos"), null, false, 10, null))
        assertEquals(listOf(2L), index.matchingIds(listOf("o"), null, true, 10, null))
        assertEquals(listOf(4L), index.matchingIds(emptyList(), "MKV", false, 10, null))
    }

    @Test
    fun fileMatchesStopAtTheLimit() {
        assertEquals(listOf(1L), index.matchingIds(listOf("e"), null, false, 1, null))
    }

    @Test
    fun fileSearchExactRankedIdsFiltersVisibilityAndOrdersByPriorityRecencyAndName() {
        val richIndex =
            FileNameIndex(
                ids = longArrayOf(1, 2, 3, 4, 5, 6, 7, 8),
                normalizedNames =
                    arrayOf(
                        "my report.pdf",
                        "report_alpha.pdf",
                        "report_beta.pdf",
                        "reports",
                        ".report_hidden.pdf",
                        "report_temp.tmp",
                        "report_photo.jpg",
                        "other_doc.pdf",
                    ),
                isFolder = booleanArrayOf(false, false, false, true, false, false, false, false),
            )
        val queryContext = SearchQueryContext.fromRawQuery("report")
        val preparedQuery = FileSearchPolicy.prepareQuery(queryContext)
        val filter =
            FileNameIndex.VisibilityFilter(
                enabledFileTypes = setOf(FileType.DOCUMENTS),
                showFolders = false,
                showSystemFiles = false,
                excludedExtensions = emptySet(),
                excludedIds = emptySet(),
                extension = null,
            )

        val ranked =
            richIndex.searchExactRankedIds(
                queryTokens = FileSearchTextNormalizer.queryTokens(queryContext.normalizedQuery),
                preparedFileQuery = preparedQuery,
                filter = filter,
                nicknamesById = mapOf(8L to "report"),
                recentFileScoresById = mapOf(3L to 50, 2L to 10),
                fileOpenCountsById = emptyMap(),
                secondaryRankingSignal = SecondaryRankingSignal.RECENCY,
                prefetchLimit = 50,
            )

        // 3 & 2 both start with "report" (3 ahead via recency), 1 is word-starts-with;
        // 4 (folder), 5 (hidden), 6 (.tmp system), 7 (.jpg disabled), 8 (displayName doesn't match) excluded.
        assertEquals(listOf(3L, 2L, 1L), ranked)

        // Enabling folders and excluding extension "pdf" returns only the folder.
        val folderOnlyRanked =
            richIndex.searchExactRankedIds(
                queryTokens = FileSearchTextNormalizer.queryTokens(queryContext.normalizedQuery),
                preparedFileQuery = preparedQuery,
                filter =
                    FileNameIndex.VisibilityFilter(
                        enabledFileTypes = setOf(FileType.DOCUMENTS),
                        showFolders = true,
                        showSystemFiles = false,
                        excludedExtensions = setOf("pdf"),
                        excludedIds = emptySet(),
                        extension = null,
                    ),
                nicknamesById = emptyMap(),
                recentFileScoresById = emptyMap(),
                fileOpenCountsById = emptyMap(),
                secondaryRankingSignal = SecondaryRankingSignal.NONE,
                prefetchLimit = 50,
            )
        assertEquals(listOf(4L), folderOnlyRanked)
    }

    @Test
    fun fileSearchExtensionOnlyKeepsNewestFirstWithRecencyAhead() {
        val extIndex =
            FileNameIndex(
                ids = longArrayOf(10, 20, 30, 40),
                normalizedNames = arrayOf("newest.mkv", "videos.mkv", "middle.mkv", "oldest.mkv"),
                isFolder = booleanArrayOf(false, true, false, false),
            )
        val filter =
            FileNameIndex.VisibilityFilter(
                enabledFileTypes = setOf(FileType.VIDEOS),
                showFolders = true,
                showSystemFiles = false,
                excludedExtensions = emptySet(),
                excludedIds = emptySet(),
                extension = "mkv",
            )
        val ranked =
            extIndex.searchExactRankedIds(
                queryTokens = emptyList(),
                preparedFileQuery = FileSearchPolicy.prepareQuery(SearchQueryContext.fromRawQuery("")),
                filter = filter,
                nicknamesById = emptyMap(),
                recentFileScoresById = mapOf(40L to 100),
                fileOpenCountsById = emptyMap(),
                secondaryRankingSignal = SecondaryRankingSignal.RECENCY,
                prefetchLimit = 50,
            )

        // Folder "videos.mkv" is skipped; recently opened oldest.mkv moves ahead; newest precedes middle.
        assertEquals(listOf(40L, 10L, 30L), ranked)
    }

    @Test
    fun fileFuzzyMatchingIdsScoresRecentVisibleEntriesAndSkipsExactMatches() {
        val fuzzyIndex =
            FileNameIndex(
                ids = longArrayOf(1, 2, 3, 4),
                normalizedNames =
                    arrayOf("budget_2026.pdf", "budgt_draft.pdf", ".budgt_hidden.pdf", "unrelated.txt"),
                isFolder = booleanArrayOf(false, false, false, false),
            )
        val filter =
            FileNameIndex.VisibilityFilter(
                enabledFileTypes = FileType.values().toSet(),
                showFolders = false,
                showSystemFiles = false,
                excludedExtensions = emptySet(),
                excludedIds = emptySet(),
                extension = null,
            )
        val matches =
            fuzzyIndex.fuzzyMatchingIds(
                queryContext = SearchQueryContext.fromRawQuery("budget"),
                filter = filter,
                exactMatchedIds = setOf(1L),
                nicknamesById = emptyMap(),
                recentFileScoresById = emptyMap(),
                fileOpenCountsById = emptyMap(),
                secondaryRankingSignal = SecondaryRankingSignal.NONE,
                fuzzyCandidateLimit = 100,
                fuzzyCandidateBudget = 100,
                fuzzyMinScore = 60,
                fuzzyMaxEditDistance = 2,
            )

        assertEquals(listOf(2L), matches.map { it.id })
    }

    @Test
    fun parseMediaStoreFileIdExtractsOnlyMediaStoreFileIds() {
        assertEquals(123L, FileSearchRepository.parseMediaStoreFileId("content://media/external/file/123"))
        assertEquals(
            456L,
            FileSearchRepository.parseMediaStoreFileId("content://media/external_primary/file/456"),
        )
        assertEquals(null, FileSearchRepository.parseMediaStoreFileId("content://media/external/images/123"))
        assertEquals(null, FileSearchRepository.parseMediaStoreFileId("content://com.android.providers.downloads/document/5"))
        assertEquals(null, FileSearchRepository.parseMediaStoreFileId("content://media/external/file/abc"))
    }

    @Test
    fun contactTokensMatchPrimaryOrAlternativeNames() {
        val entries =
            listOf(
                entry(1, "Ada Lovelace", "Lovelace, Ada"),
                entry(2, "Alan Turing", null),
                entry(3, "Grace Hopper", null),
                entry(4, "José García", null, phoneNumbers = listOf("+1 (716) 507-9552")),
            )

        assertEquals(listOf(1L), ids(ContactSearchSnapshot.findByNameTokens(entries, "love ada", 10, emptySet())))
        assertEquals(listOf(3L), ids(ContactSearchSnapshot.findByNameTokens(entries, "gracehop", 10, emptySet())))
        assertEquals(listOf(2L), ids(ContactSearchSnapshot.findByNameTokens(entries, "a", 10, setOf(1L, 3L, 4L))))
        assertEquals(listOf(1L), ids(ContactSearchSnapshot.findByNameTokens(entries, "a", 1, emptySet())))
        assertEquals(listOf(4L), ids(ContactSearchSnapshot.findByNameTokens(entries, "jose garcia", 10, emptySet())))
        assertEquals(
            listOf(4L),
            ids(ContactSearchSnapshot.findByNameTokens(entries, "9552", 10, emptySet(), allowNumberSearch = true)),
        )
        assertEquals(
            emptyList<Long>(),
            ids(ContactSearchSnapshot.findByNameTokens(entries, "9552", 10, emptySet(), allowNumberSearch = false)),
        )
    }

    @Test
    fun contactSearchAndRankOrdersExactPrefixWordNicknameAndSecondarySignal() {
        val entries =
            listOf(
                entry(1, "Alana", null),
                entry(2, "Alan", null),
                entry(3, "Mary Alan", null),
                entry(4, "Charlie", null),
                entry(5, "Zara", null),
            )

        val ranked =
            ContactSearchSnapshot.searchAndRank(
                entries = entries,
                queryContext = SearchQueryContext.fromRawQuery("alan"),
                excludedContactIds = setOf(5L),
                contactNicknames = mapOf(4L to "buddy, alan", 5L to "alan"),
                recentContactScores = mapOf(1L to 10),
                contactOpenCounts = emptyMap(),
                secondaryRankingSignal = SecondaryRankingSignal.RECENCY,
                enableFuzzyMatching = false,
                fuzzyCandidateLimit = 100,
                fuzzyMinScore = 60,
                fuzzyMaxEditDistance = 2,
                resultLimit = 10,
                allowNumberSearch = false,
            )

        // Prefix tie broken by recency (1 over 2) < exact nickname (4) < word start (3); excluded (5) dropped.
        assertEquals(listOf(1L, 2L, 4L, 3L), ids(ranked))
    }

    @Test
    fun contactSearchAndRankSupportsDiacriticsNumbersRecencyAndFuzzy() {
        val entries =
            listOf(
                entry(1, "José García", null, phoneNumbers = listOf("(716) 507-9552")),
                entry(2, "Jörg Müller", null),
                entry(3, "Alex Rivera", null),
                entry(4, "Alex Morgan", null),
                entry(5, "Jonathan Smith", null),
            )

        // Diacritics + phone number search
        assertEquals(
            listOf(1L),
            ids(
                ContactSearchSnapshot.searchAndRank(
                    entries = entries,
                    queryContext = SearchQueryContext.fromRawQuery("jose"),
                    excludedContactIds = emptySet(),
                    contactNicknames = emptyMap(),
                    recentContactScores = emptyMap(),
                    contactOpenCounts = emptyMap(),
                    secondaryRankingSignal = SecondaryRankingSignal.NONE,
                    enableFuzzyMatching = false,
                    fuzzyCandidateLimit = 100,
                    fuzzyMinScore = 60,
                    fuzzyMaxEditDistance = 2,
                    resultLimit = 10,
                    allowNumberSearch = false,
                ),
            ),
        )
        assertEquals(
            listOf(1L),
            ids(
                ContactSearchSnapshot.searchAndRank(
                    entries = entries,
                    queryContext = SearchQueryContext.fromRawQuery("9552"),
                    excludedContactIds = emptySet(),
                    contactNicknames = emptyMap(),
                    recentContactScores = emptyMap(),
                    contactOpenCounts = emptyMap(),
                    secondaryRankingSignal = SecondaryRankingSignal.NONE,
                    enableFuzzyMatching = false,
                    fuzzyCandidateLimit = 100,
                    fuzzyMinScore = 60,
                    fuzzyMaxEditDistance = 2,
                    resultLimit = 10,
                    allowNumberSearch = true,
                ),
            ),
        )

        // Recency breaks ties among equal prefix matches (Alex Rivera > Alex Morgan)
        assertEquals(
            listOf(3L, 4L),
            ids(
                ContactSearchSnapshot.searchAndRank(
                    entries = entries,
                    queryContext = SearchQueryContext.fromRawQuery("alex"),
                    excludedContactIds = emptySet(),
                    contactNicknames = emptyMap(),
                    recentContactScores = mapOf(3L to 50, 4L to 10),
                    contactOpenCounts = emptyMap(),
                    secondaryRankingSignal = SecondaryRankingSignal.RECENCY,
                    enableFuzzyMatching = false,
                    fuzzyCandidateLimit = 100,
                    fuzzyMinScore = 60,
                    fuzzyMaxEditDistance = 2,
                    resultLimit = 10,
                    allowNumberSearch = false,
                ),
            ),
        )

        // Fuzzy typo match ("Jonthan" -> "Jonathan Smith")
        assertEquals(
            listOf(5L),
            ids(
                ContactSearchSnapshot.searchAndRank(
                    entries = entries,
                    queryContext = SearchQueryContext.fromRawQuery("jonthan"),
                    excludedContactIds = emptySet(),
                    contactNicknames = emptyMap(),
                    recentContactScores = emptyMap(),
                    contactOpenCounts = emptyMap(),
                    secondaryRankingSignal = SecondaryRankingSignal.NONE,
                    enableFuzzyMatching = true,
                    fuzzyCandidateLimit = 100,
                    fuzzyMinScore = 60,
                    fuzzyMaxEditDistance = 2,
                    resultLimit = 10,
                    allowNumberSearch = false,
                ),
            ),
        )
    }

    @Test
    fun lastUsedTimesOnlyMoveForward() {
        val apps = listOf(app("a", lastUsed = 100L), app("b", lastUsed = 500L))

        assertSame(apps, applyLastUsedTimes(apps, mapOf("b" to 400L, "c" to 900L)))
        val updated = applyLastUsedTimes(apps, mapOf("a" to 300L))
        assertEquals(listOf(300L, 500L), updated.map { it.lastUsedTime })
    }

    @Test
    fun workProfileAppsUseQuickSearchLaunchesInsteadOfPersonalUsage() {
        val personal = app("mail", lastUsed = 900L).copy(launchCount = 7, totalTimeInForeground = 50L)
        val work = personal.copy(userHandleId = 10)
        val workOnly = app("crm", lastUsed = 900L).copy(userHandleId = 10)

        val result =
            applyOtherProfileUsage(
                listOf(personal, work, workOnly),
                otherProfileLaunchTimes = mapOf("crm:10" to 400L),
                launchCounts = mapOf("mail:10" to 2),
            )

        assertSame(personal, result[0])
        assertEquals(listOf(0L, 400L), result.drop(1).map { it.lastUsedTime })
        assertEquals(listOf(2, 0), result.drop(1).map { it.launchCount })
        assertEquals(0L, result[1].totalTimeInForeground)
    }

    @Test
    fun lastUsedRefreshKeepsPersonalEventsOffWorkProfileApps() {
        val apps = listOf(app("mail", lastUsed = 100L), app("mail", lastUsed = 100L).copy(userHandleId = 10))

        val updated = applyLastUsedTimes(apps, mapOf("mail" to 300L), mapOf("mail:10" to 200L))

        assertEquals(listOf(300L, 200L), updated.map { it.lastUsedTime })
    }

    private fun ids(contacts: List<ContactInfo>) = contacts.map { it.contactId }

    private fun entry(
        id: Long,
        name: String,
        alternativeName: String?,
        phoneNumbers: List<String> = emptyList(),
    ) = ContactSearchEntry(
        contact = ContactInfo(contactId = id, lookupKey = name, displayName = name, phoneNumbers = phoneNumbers),
        primaryName = name,
        alternativeName = alternativeName,
    )

    private fun app(
        packageName: String,
        lastUsed: Long,
    ) = AppInfo(
        appName = packageName,
        packageName = packageName,
        lastUsedTime = lastUsed,
        totalTimeInForeground = 0L,
        firstInstallTime = 0L,
        isSystemApp = false,
    )
}
