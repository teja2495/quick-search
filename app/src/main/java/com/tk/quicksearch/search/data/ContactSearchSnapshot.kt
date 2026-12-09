package com.tk.quicksearch.search.data

import android.content.ContentResolver
import android.os.SystemClock
import android.util.Log
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.FuzzyMatcher
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.PhoneNumberUtils
import com.tk.quicksearch.search.utils.PreparedSearchText
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import com.tk.quicksearch.search.utils.SearchTokenCoveragePolicy
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** A contact with a phone number plus pre-normalized fields used for in-memory matching and ranking. */
internal class ContactSearchEntry(
    val contact: ContactInfo,
    primaryName: String,
    alternativeName: String?,
) {
    val preparedPrimaryName: PreparedSearchText = SearchTextNormalizer.prepareForSearch(primaryName)
    val preparedAlternativeName: PreparedSearchText? =
        alternativeName
            ?.takeIf { it.isNotBlank() && it != primaryName }
            ?.let(SearchTextNormalizer::prepareForSearch)
    val phoneDigits: List<String> =
        if (contact.phoneNumbers.isEmpty()) {
            emptyList()
        } else {
            contact.phoneNumbers.map(PhoneNumberUtils::extractDigits)
        }
    val lowerDisplayName: String = contact.displayName.lowercase(Locale.getDefault())

    @Volatile
    private var cachedFuzzyPrimaryText: FuzzyMatcher.PreparedText? = null

    fun fuzzyPrimaryText(): FuzzyMatcher.PreparedText {
        cachedFuzzyPrimaryText?.let { return it }
        return FuzzyMatcher.prepareText(preparedPrimaryName.normalized).also {
            cachedFuzzyPrimaryText = it
        }
    }
}

/**
 * Process-wide snapshot of every contact with a phone number, sorted by display name. Typing
 * reuses it for name, nickname, phone-number, and fuzzy matching instead of re-reading the
 * provider on each keystroke. A provider change ([ContactsChangeTracker]) or the TTL marks it
 * stale; a stale snapshot keeps serving while one background reload replaces it, so a keystroke
 * never waits on a full provider scan once a snapshot exists.
 */
internal object ContactSearchSnapshot {
    // The observer catches real changes; the TTL only bounds staleness if it failed to register.
    private const val MAX_AGE_MILLIS = 30L * 60L * 1000L
    private const val PRIORITY_NICKNAME_STARTS_WITH = 2
    private const val CONTACT_FUZZY_CANDIDATE_BUFFER_MULTIPLIER = 10

    private class Cached(
        val entries: List<ContactSearchEntry>,
        val byId: Map<Long, ContactSearchEntry>,
        val loadedAtElapsedMillis: Long,
        val changeGeneration: Long,
    )

    private class ScoredEntry(
        val entry: ContactSearchEntry,
        val score: Int,
    )

    private val loadLock = Any()
    private val isBackgroundReloadQueued = AtomicBoolean(false)
    private val backgroundExecutor by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "ContactSearchSnapshot").apply { isDaemon = true }
        }
    }
    @Volatile private var cached: Cached? = null

    /** Prepared (normalized) contact nicknames for ranking; cleared with the snapshot. */
    val textCache = SearchTextCache()

    /** Whether an in-memory snapshot is already loaded and usable without blocking on provider I/O. */
    fun hasCachedSnapshot(): Boolean = cached != null

    /**
     * Looks up contacts by ID from the in-memory snapshot when it is already loaded and fresh.
     * Returns null when the snapshot is cold or stale so callers can fall back to a targeted query.
     */
    fun getByIdsIfFresh(
        contentResolver: ContentResolver,
        contactIds: Set<Long>,
    ): List<ContactInfo>? {
        val snapshot = cached ?: return null
        val generation = ContactsChangeTracker.generation(contentResolver)
        if (!snapshot.isFresh(generation)) return null
        val matched = ArrayList<ContactSearchEntry>(contactIds.size)
        for (id in contactIds) {
            snapshot.byId[id]?.let(matched::add)
        }
        matched.sortBy { it.lowerDisplayName }
        return matched.map { it.contact }
    }

    fun get(
        contentResolver: ContentResolver,
        load: () -> List<ContactSearchEntry>,
    ): List<ContactSearchEntry> {
        val generation = ContactsChangeTracker.generation(contentResolver)
        cached?.let { snapshot ->
            if (!snapshot.isFresh(generation)) reloadInBackground(contentResolver, load)
            return snapshot.entries
        }
        // One load at a time; concurrent keystrokes reuse it instead of each reading every contact.
        synchronized(loadLock) {
            cached?.let { return it.entries }
            return loadLocked(contentResolver, load)
        }
    }

    /** Builds the snapshot ahead of the first search, or refreshes it when stale. */
    fun prewarm(
        contentResolver: ContentResolver,
        load: () -> List<ContactSearchEntry>,
    ) {
        val generation = ContactsChangeTracker.generation(contentResolver)
        if (cached?.isFresh(generation) == true) return
        synchronized(loadLock) {
            if (cached?.isFresh(ContactsChangeTracker.generation(contentResolver)) == true) return
            loadLocked(contentResolver, load)
        }
    }

    /** Drops the snapshot so the next read reloads it (memory pressure or permission loss). */
    fun release() {
        cached = null
        textCache.clear()
    }

    private fun Cached.isFresh(generation: Long): Boolean {
        val age = SystemClock.elapsedRealtime() - loadedAtElapsedMillis
        return changeGeneration == generation && age in 0 until MAX_AGE_MILLIS
    }

    private fun loadLocked(
        contentResolver: ContentResolver,
        load: () -> List<ContactSearchEntry>,
    ): List<ContactSearchEntry> {
        val generation = ContactsChangeTracker.generation(contentResolver)
        val startElapsed = SystemClock.elapsedRealtime()
        val entries = load()
        val byId = HashMap<Long, ContactSearchEntry>(entries.size * 4 / 3 + 1)
        for (i in entries.indices) {
            val entry = entries[i]
            byId[entry.contact.contactId] = entry
        }
        SnapshotLoadLog.loaded("Contact search snapshot", entries.size, startElapsed)
        cached = Cached(entries, byId, startElapsed, generation)
        // Names that left the snapshot shouldn't stay prepared forever.
        textCache.clear()
        return entries
    }

    private fun reloadInBackground(
        contentResolver: ContentResolver,
        load: () -> List<ContactSearchEntry>,
    ) {
        if (!isBackgroundReloadQueued.compareAndSet(false, true)) return
        backgroundExecutor.execute {
            try {
                synchronized(loadLock) {
                    val current = cached
                    if (current == null || !current.isFresh(ContactsChangeTracker.generation(contentResolver))) {
                        loadLocked(contentResolver, load)
                    }
                }
            } catch (_: SecurityException) {
                // Permission revoked: stop serving contacts that can no longer be read.
                release()
            } catch (exception: Exception) {
                Log.w(TAG, "Contact search snapshot reload failed", exception)
            } finally {
                isBackgroundReloadQueued.set(false)
            }
        }
    }

    /** Every whitespace token appears in one of the names, or the space-free query appears in one. */
    fun findByNameTokens(
        entries: List<ContactSearchEntry>,
        query: String,
        limit: Int,
        excludedContactIds: Set<Long>,
        allowNumberSearch: Boolean = false,
    ): List<ContactInfo> {
        if (limit <= 0) return emptyList()
        val queryContext = SearchQueryContext.fromRawQuery(query)
        val tokens = queryContext.tokens
        val compactQuery = queryContext.compactQuery
        val queryDigits =
            if (allowNumberSearch && queryContext.normalizedQuery.any(Char::isDigit)) {
                PhoneNumberUtils.extractDigits(queryContext.normalizedQuery).takeIf { it.isNotEmpty() }
            } else {
                null
            }
        if (tokens.isEmpty() && compactQuery.isEmpty() && queryDigits == null) return emptyList()
        val results = ArrayList<ContactInfo>(minOf(limit, 16))
        for (i in entries.indices) {
            val entry = entries[i]
            if (entry.contact.contactId in excludedContactIds) continue
            val primary = entry.preparedPrimaryName
            val alternative = entry.preparedAlternativeName
            val matchesTokens =
                tokens.isNotEmpty() &&
                    tokens.all { token ->
                        primary.normalized.contains(token) ||
                            alternative?.normalized?.contains(token) == true
                    }
            val matchesCompact =
                compactQuery.isNotEmpty() &&
                    (primary.compact.contains(compactQuery) ||
                        alternative?.compact?.contains(compactQuery) == true)
            val matchesPhone =
                queryDigits != null && entry.phoneDigits.any { it.contains(queryDigits) }
            if (matchesTokens || matchesCompact || matchesPhone) {
                results.add(entry.contact)
                if (results.size >= limit) break
            }
        }
        return results
    }

    /**
     * Single-pass in-memory search and ranking over the snapshot entries, combining display-name,
     * nickname, phone-number, and optional fuzzy matching without per-keystroke provider IPC.
     */
    fun searchAndRank(
        entries: List<ContactSearchEntry>,
        queryContext: SearchQueryContext,
        excludedContactIds: Set<Long>,
        contactNicknames: Map<Long, String>,
        recentContactScores: Map<Long, Int>,
        contactOpenCounts: Map<Long, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
        enableFuzzyMatching: Boolean,
        fuzzyCandidateLimit: Int,
        fuzzyMinScore: Int,
        fuzzyMaxEditDistance: Int,
        resultLimit: Int,
        allowNumberSearch: Boolean,
        ensureActive: () -> Unit = {},
    ): List<ContactInfo> {
        if (entries.isEmpty() || resultLimit <= 0 || queryContext.normalizedQuery.isBlank()) {
            return emptyList()
        }

        val hasExcluded = excludedContactIds.isNotEmpty()
        val hasNicknames = contactNicknames.isNotEmpty()
        val queryDigits =
            if (allowNumberSearch && queryContext.normalizedQuery.any(Char::isDigit)) {
                PhoneNumberUtils.extractDigits(queryContext.normalizedQuery).takeIf { it.isNotEmpty() }
            } else {
                null
            }

        val exactMatches = ArrayList<ScoredEntry>(minOf(resultLimit, 32))
        for (i in entries.indices) {
            if ((i and 255) == 0) ensureActive()
            val entry = entries[i]
            val contactId = entry.contact.contactId
            if (hasExcluded && contactId in excludedContactIds) continue

            var priority = SearchRankingUtils.calculateMatchPriority(entry.preparedPrimaryName, queryContext)
            if (hasNicknames) {
                val nickname = contactNicknames[contactId]
                if (nickname != null) {
                    val nicknamePriority = calculateNicknamePriority(nickname, queryContext)
                    if (nicknamePriority < priority) priority = nicknamePriority
                }
            }
            if (queryDigits != null && priority > SearchRankingUtils.PRIORITY_STARTS_WITH) {
                val phonePriority = matchPhoneDigitsPriority(entry.phoneDigits, queryDigits)
                if (phonePriority < priority) priority = phonePriority
            }
            if (!SearchRankingUtils.isOtherMatch(priority)) {
                exactMatches.add(ScoredEntry(entry, priority))
            }
        }

        if (exactMatches.size > 1) {
            exactMatches.sortWith(
                exactEntryComparator(
                    recentContactScores = recentContactScores,
                    contactOpenCounts = contactOpenCounts,
                    secondaryRankingSignal = secondaryRankingSignal,
                ),
            )
        }

        val exactCount = minOf(exactMatches.size, resultLimit)
        val results = ArrayList<ContactInfo>(exactCount)
        for (i in 0 until exactCount) {
            results.add(exactMatches[i].entry.contact)
        }

        if (!enableFuzzyMatching || exactCount >= resultLimit) {
            return results
        }

        val remainingSlots = resultLimit - exactCount
        val exactContactIds =
            if (exactCount > 0) {
                HashSet<Long>(exactCount * 2).apply {
                    for (i in 0 until exactCount) add(exactMatches[i].entry.contact.contactId)
                }
            } else {
                emptySet()
            }
        val fuzzyCandidateBudget =
            minOf(
                fuzzyCandidateLimit,
                (remainingSlots * CONTACT_FUZZY_CANDIDATE_BUFFER_MULTIPLIER).coerceAtLeast(remainingSlots),
            )
        if (fuzzyCandidateBudget <= 0) return results

        val preparedQuery = FuzzyMatcher.prepareText(queryContext.normalizedQuery)
        val fuzzyMatches = ArrayList<ScoredEntry>(minOf(remainingSlots, 16))
        var inspectedCandidates = 0
        for (i in entries.indices) {
            if ((i and 127) == 0) ensureActive()
            val entry = entries[i]
            val contactId = entry.contact.contactId
            if (hasExcluded && contactId in excludedContactIds) continue
            if (exactContactIds.isNotEmpty() && contactId in exactContactIds) continue

            inspectedCandidates++
            val nickname = if (hasNicknames) contactNicknames[contactId] else null
            val preparedNickname = nickname?.let { textCache.prepare(it) }
            val fuzzyNickname = preparedNickname?.let { FuzzyMatcher.prepareText(it.normalized) }
            val fuzzyScore =
                FuzzyMatcher.score(
                    query = preparedQuery,
                    primaryTarget = entry.fuzzyPrimaryText(),
                    secondaryTarget = fuzzyNickname,
                    maxEditDistance = fuzzyMaxEditDistance,
                )
            if (fuzzyScore >= fuzzyMinScore &&
                SearchTokenCoveragePolicy.areAllTokensCovered(
                    query = queryContext,
                    primaryText = entry.preparedPrimaryName,
                    supportingText = NicknameUtils.searchText(nickname)?.let(textCache::prepare),
                    fuzzyMinScore = fuzzyMinScore,
                    fuzzyMaxEditDistance = fuzzyMaxEditDistance,
                )
            ) {
                fuzzyMatches.add(ScoredEntry(entry, fuzzyScore))
            }
            if (inspectedCandidates >= fuzzyCandidateBudget) break
        }

        if (fuzzyMatches.size > 1) {
            fuzzyMatches.sortWith(
                fuzzyEntryComparator(
                    recentContactScores = recentContactScores,
                    contactOpenCounts = contactOpenCounts,
                    secondaryRankingSignal = secondaryRankingSignal,
                ),
            )
        }
        val fuzzyCount = minOf(fuzzyMatches.size, remainingSlots)
        for (i in 0 until fuzzyCount) {
            results.add(fuzzyMatches[i].entry.contact)
        }
        return results
    }

    private fun calculateNicknamePriority(
        nickname: String,
        query: SearchQueryContext,
    ): Int {
        if (!NicknameUtils.hasMultiple(nickname)) {
            return nicknameAliasPriority(textCache.prepare(nickname), query)
        }
        var best = SearchRankingUtils.PRIORITY_NO_MATCH
        for (alias in NicknameUtils.split(nickname)) {
            val priority = nicknameAliasPriority(textCache.prepare(alias), query)
            if (priority < best) best = priority
        }
        return best
    }

    private fun nicknameAliasPriority(
        prepared: PreparedSearchText,
        query: SearchQueryContext,
    ): Int {
        if (prepared.normalized == query.normalizedQuery ||
            (query.compactQuery.isNotBlank() && prepared.compact == query.compactQuery)
        ) {
            return PRIORITY_NICKNAME_STARTS_WITH
        }
        val namePriority = SearchRankingUtils.calculateMatchPriority(prepared, query)
        return if (namePriority == SearchRankingUtils.PRIORITY_NO_MATCH) {
            SearchRankingUtils.PRIORITY_NO_MATCH
        } else {
            namePriority + 1
        }
    }

    private fun matchPhoneDigitsPriority(
        phoneDigits: List<String>,
        queryDigits: String,
    ): Int {
        var best = SearchRankingUtils.PRIORITY_NO_MATCH
        for (i in phoneDigits.indices) {
            val digits = phoneDigits[i]
            if (digits.startsWith(queryDigits)) return SearchRankingUtils.PRIORITY_STARTS_WITH
            if (best > SearchRankingUtils.PRIORITY_CONTAINS && digits.contains(queryDigits)) {
                best = SearchRankingUtils.PRIORITY_CONTAINS
            }
        }
        return best
    }

    private fun exactEntryComparator(
        recentContactScores: Map<Long, Int>,
        contactOpenCounts: Map<Long, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
    ): Comparator<ScoredEntry> =
        Comparator { a, b ->
            val priorityDiff = a.score.compareTo(b.score)
            if (priorityDiff != 0) return@Comparator priorityDiff
            val secondaryDiff =
                secondarySignalScore(b.entry.contact.contactId, recentContactScores, contactOpenCounts, secondaryRankingSignal)
                    .compareTo(
                        secondarySignalScore(a.entry.contact.contactId, recentContactScores, contactOpenCounts, secondaryRankingSignal),
                    )
            if (secondaryDiff != 0) return@Comparator secondaryDiff
            a.entry.lowerDisplayName.compareTo(b.entry.lowerDisplayName)
        }

    private fun fuzzyEntryComparator(
        recentContactScores: Map<Long, Int>,
        contactOpenCounts: Map<Long, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
    ): Comparator<ScoredEntry> =
        Comparator { a, b ->
            val scoreDiff = b.score.compareTo(a.score)
            if (scoreDiff != 0) return@Comparator scoreDiff
            val secondaryDiff =
                secondarySignalScore(b.entry.contact.contactId, recentContactScores, contactOpenCounts, secondaryRankingSignal)
                    .compareTo(
                        secondarySignalScore(a.entry.contact.contactId, recentContactScores, contactOpenCounts, secondaryRankingSignal),
                    )
            if (secondaryDiff != 0) return@Comparator secondaryDiff
            a.entry.lowerDisplayName.compareTo(b.entry.lowerDisplayName)
        }

    private fun secondarySignalScore(
        contactId: Long,
        recentContactScores: Map<Long, Int>,
        contactOpenCounts: Map<Long, Int>,
        signal: SecondaryRankingSignal,
    ): Int =
        when (signal) {
            SecondaryRankingSignal.RECENCY -> recentContactScores[contactId] ?: 0
            SecondaryRankingSignal.MOST_OPENED -> contactOpenCounts[contactId] ?: 0
            SecondaryRankingSignal.NONE -> 0
        }

    private const val TAG = "ContactSearchSnapshot"
}
