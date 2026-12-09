package com.tk.quicksearch.search.data

import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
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
