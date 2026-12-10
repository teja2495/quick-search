package com.tk.quicksearch.search.data

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.PreparedSearchText
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.Locale
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicLong

/** Pre-resolved calendar event candidate with normalized search text ready for fast matching. */
internal class CalendarSearchCandidate(
    val event: CalendarEventInfo,
    val preparedTitle: PreparedSearchText,
    val lowerTitle: String,
)

/** Output of an in-memory search pass over [CalendarSearchRowsCache.Entry]. */
internal class CalendarInMemorySearchResult(
    val scoredMatches: MutableList<ScoredCalendarEvent>,
    /** Event IDs whose nickname matched the query but were not present in the resolved candidates. */
    val missingNicknameMatches: List<Pair<Long, Int>>,
)

internal class ScoredCalendarEvent(
    val event: CalendarEventInfo,
    val lowerTitle: String,
    val priority: Int,
)

/**
 * Process-wide cache of the calendar instance window that event search scores. Shared across
 * repository instances so a new search screen doesn't re-expand every recurring event, and loaded
 * by one caller at a time. After a calendar change the previous rows keep serving while a debounced
 * background reload runs, because syncs notify the provider many times in a row. Reloads after a
 * change wait until a search surface is visible, so syncs in the background cost nothing.
 */
internal object CalendarSearchRowsCache {
    private const val FRESH_MILLIS = 5L * 60L * 1000L

    // With the calendar observer registered and no change seen, rows stay current this long.
    private const val MAX_UNCHANGED_AGE_MILLIS = 60L * 60L * 1000L
    private const val CHANGE_RELOAD_DELAY_MILLIS = 3_000L
    private const val WAIT_POLL_MILLIS = 50L
    private const val DISTANCE_CAP_CACHE_MILLIS = 60_000L
    private const val PRIORITY_NICKNAME_STARTS_WITH = 2
    private const val ALL_DAY_BOUNDARY_MARGIN_MILLIS = 24L * 60L * 60L * 1000L

    /** The day and past-events setting the rows were loaded for; either change needs a new window. */
    data class Key(
        val todayStartMillis: Long,
        val includePastEvents: Boolean,
    )

    internal class EventGroup(
        val eventId: Long,
        val primaryTitle: String,
        val preparedPrimaryTitle: PreparedSearchText,
        val lowerPrimaryTitle: String,
        /** Sorted ascending by [CalendarEventInfo.startMillis]. */
        val instances: List<CalendarEventInfo>,
    )

    private class ResolvedCandidates(
        val validFromMillis: Long,
        val validUntilMillis: Long,
        val maxCandidates: Int,
        val candidates: Array<CalendarSearchCandidate>,
    )

    class Entry(
        val rows: List<CalendarEventInfo>,
        internal val fetchedAtElapsedMillis: Long,
        internal val changeGeneration: Long,
        val key: Key,
        internal val load: () -> List<CalendarEventInfo>,
        initialNowMillis: Long = System.currentTimeMillis(),
        defaultMaxCandidates: Int = DEFAULT_MAX_CANDIDATES,
    ) {
        /** Normalized titles for rare per-instance title overrides and fallback scoring. */
        val titleTexts = SearchTextCache()

        /** Normalized calendar event nicknames, reused across keystrokes. */
        val nicknameTexts = SearchTextCache()

        /** [rows] grouped by event in ascending start order, built once on the load thread. */
        val instancesByEvent: Map<Long, List<CalendarEventInfo>>

        internal val eventGroups: Array<EventGroup>

        @Volatile
        private var resolvedCandidates: ResolvedCandidates? = null

        init {
            val grouped = LinkedHashMap<Long, MutableList<CalendarEventInfo>>(minOf(rows.size, 512))
            for (i in rows.indices) {
                val row = rows[i]
                grouped.getOrPut(row.eventId) { ArrayList(1) }.add(row)
            }
            val locale = Locale.getDefault()
            val lowerCache = HashMap<String, String>(grouped.size)
            val groups = ArrayList<EventGroup>(grouped.size)
            for ((eventId, list) in grouped) {
                if (list.size > 1 && !isSortedByStartMillis(list)) {
                    list.sortBy { it.startMillis }
                }
                val primaryTitle = list[0].title
                groups.add(
                    EventGroup(
                        eventId = eventId,
                        primaryTitle = primaryTitle,
                        preparedPrimaryTitle = titleTexts.prepare(primaryTitle),
                        lowerPrimaryTitle = lowerCache.getOrPut(primaryTitle) { primaryTitle.lowercase(locale) },
                        instances = list,
                    ),
                )
            }
            instancesByEvent = grouped
            eventGroups = groups.toTypedArray()
            if (eventGroups.isNotEmpty()) {
                resolvedCandidates = buildResolvedCandidates(initialNowMillis, defaultMaxCandidates)
            }
        }

        internal fun resolveCandidates(
            now: Long,
            maxCandidates: Int,
        ): Array<CalendarSearchCandidate> {
            if (eventGroups.isEmpty() || maxCandidates <= 0) return EMPTY_CANDIDATES
            val cached = resolvedCandidates
            if (cached != null &&
                cached.maxCandidates == maxCandidates &&
                now in cached.validFromMillis..cached.validUntilMillis
            ) {
                return cached.candidates
            }
            val built = buildResolvedCandidates(now, maxCandidates)
            resolvedCandidates = built
            return built.candidates
        }

        private fun buildResolvedCandidates(
            now: Long,
            maxCandidates: Int,
        ): ResolvedCandidates {
            val includePast = key.includePastEvents
            val anchorMillis = if (includePast) now else key.todayStartMillis
            val selected = ArrayList<CalendarSearchCandidate>(minOf(eventGroups.size, maxCandidates))
            var minUpcomingStart = Long.MAX_VALUE
            val locale = Locale.getDefault()

            for (i in eventGroups.indices) {
                val group = eventGroups[i]
                val event = nearestInstanceForAnchor(group.instances, anchorMillis)
                if (!includePast && event.startMillis < key.todayStartMillis) continue
                if (event.startMillis >= anchorMillis && event.startMillis < minUpcomingStart) {
                    minUpcomingStart = event.startMillis
                }
                val preparedTitle =
                    if (event.title === group.primaryTitle) {
                        group.preparedPrimaryTitle
                    } else {
                        titleTexts.prepare(event.title)
                    }
                val lowerTitle =
                    if (event.title === group.primaryTitle) {
                        group.lowerPrimaryTitle
                    } else {
                        event.title.lowercase(locale)
                    }
                selected.add(CalendarSearchCandidate(event, preparedTitle, lowerTitle))
            }

            val wasCapped = selected.size > maxCandidates
            val candidatesArray =
                if (wasCapped) {
                    selected.sortWith(
                        Comparator { a, b ->
                            val distDiff =
                                eventDistanceToNow(a.event.startMillis, now)
                                    .compareTo(eventDistanceToNow(b.event.startMillis, now))
                            if (distDiff != 0) return@Comparator distDiff
                            val aFuture = a.event.startMillis >= now
                            val bFuture = b.event.startMillis >= now
                            if (aFuture != bFuture) return@Comparator if (aFuture) -1 else 1
                            a.event.startMillis.compareTo(b.event.startMillis)
                        },
                    )
                    Array(maxCandidates) { selected[it] }
                } else {
                    selected.toTypedArray()
                }

            val validUntilMillis =
                if (!includePast) {
                    if (wasCapped) now + DISTANCE_CAP_CACHE_MILLIS else Long.MAX_VALUE
                } else {
                    if (wasCapped) minOf(minUpcomingStart, now + DISTANCE_CAP_CACHE_MILLIS) else minUpcomingStart
                }

            return ResolvedCandidates(
                validFromMillis = if (includePast) now else Long.MIN_VALUE,
                validUntilMillis = validUntilMillis,
                maxCandidates = maxCandidates,
                candidates = candidatesArray,
            )
        }

        /**
         * Single-pass in-memory scoring over pre-resolved candidates. Also identifies any
         * nicknamed event IDs matching [queryContext] that were not present in [candidates] so the
         * caller can hydrate only those missing IDs.
         */
        internal fun searchInMemory(
            queryContext: SearchQueryContext,
            now: Long,
            maxCandidates: Int,
            excludedEventIds: Set<Long>,
            calendarNicknames: Map<Long, String>,
            ensureActive: () -> Unit = {},
        ): CalendarInMemorySearchResult {
            val candidates = resolveCandidates(now, maxCandidates)
            val hasExcluded = excludedEventIds.isNotEmpty()
            val hasNicknames = calendarNicknames.isNotEmpty()
            val scored = ArrayList<ScoredCalendarEvent>(16)
            var matchedIds: HashSet<Long>? = null

            for (i in candidates.indices) {
                if ((i and 63) == 0) ensureActive()
                val candidate = candidates[i]
                val eventId = candidate.event.eventId
                if (hasExcluded && eventId in excludedEventIds) continue

                var priority = SearchRankingUtils.calculateMatchPriority(candidate.preparedTitle, queryContext)
                if (hasNicknames) {
                    val nickname = calendarNicknames[eventId]
                    if (nickname != null) {
                        val nicknamePriority = calculateNicknamePriority(nickname, queryContext, nicknameTexts)
                        if (nicknamePriority < priority) priority = nicknamePriority
                    }
                }
                if (!SearchRankingUtils.isOtherMatch(priority)) {
                    scored.add(ScoredCalendarEvent(candidate.event, candidate.lowerTitle, priority))
                    if (hasNicknames) {
                        (matchedIds ?: HashSet<Long>().also { matchedIds = it }).add(eventId)
                    }
                }
            }

            val missingNicknames =
                if (!hasNicknames) {
                    emptyList()
                } else {
                    var missing: ArrayList<Pair<Long, Int>>? = null
                    for ((eventId, nickname) in calendarNicknames) {
                        if (eventId <= 0L) continue
                        if (hasExcluded && eventId in excludedEventIds) continue
                        if (matchedIds != null && eventId in matchedIds) continue
                        val nicknamePriority = calculateNicknamePriority(nickname, queryContext, nicknameTexts)
                        if (!SearchRankingUtils.isOtherMatch(nicknamePriority)) {
                            (missing ?: ArrayList<Pair<Long, Int>>(4).also { missing = it })
                                .add(eventId to nicknamePriority)
                        }
                    }
                    missing ?: emptyList()
                }

            return CalendarInMemorySearchResult(scored, missingNicknames)
        }

        /**
         * Upcoming unique events sorted ascending by start time when this entry's window safely
         * covers the requested [limit]; returns null if the provider must be queried instead.
         */
        internal fun upcomingEventsSortedAscendingOrNull(
            now: Long,
            limit: Int,
            maxRowsCap: Int,
        ): List<CalendarEventInfo>? {
            if (key.includePastEvents || limit <= 0) return null
            val upcoming = ArrayList<CalendarEventInfo>(minOf(eventGroups.size, limit * 2))
            for (i in eventGroups.indices) {
                val instances = eventGroups[i].instances
                val last = instances[instances.size - 1]
                if (last.startMillis < now) continue
                val firstUpcoming = nearestInstanceForAnchor(instances, now)
                if (firstUpcoming.startMillis >= now) {
                    upcoming.add(firstUpcoming)
                }
            }
            if (upcoming.size > 1) {
                upcoming.sortBy { it.startMillis }
            }
            val wasTruncated = rows.size >= maxRowsCap
            if (!wasTruncated) {
                return if (upcoming.size > limit) upcoming.subList(0, limit).toList() else upcoming
            }
            if (upcoming.size < limit) return null
            val lastRowStart = rows[rows.size - 1].startMillis
            val nthUpcomingStart = upcoming[limit - 1].startMillis
            // Only reuse a truncated window when the Nth upcoming event precedes the truncation
            // boundary by at least a day (absorbing any all-day UTC-to-local shift).
            if (nthUpcomingStart < lastRowStart - ALL_DAY_BOUNDARY_MARGIN_MILLIS) {
                return upcoming.subList(0, limit).toList()
            }
            return null
        }
    }

    private const val DEFAULT_MAX_CANDIDATES = 500
    private val EMPTY_CANDIDATES = emptyArray<CalendarSearchCandidate>()

    private val changeGeneration = AtomicLong()
    private val loadLock = Any()
    private val mainHandler by lazy { Handler(Looper.getMainLooper()) }
    private val reloadExecutor by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "CalendarSearchRowsLoad").apply { isDaemon = true }
        }
    }
    private val reloadAfterChange =
        Runnable {
            val entry = cached ?: return@Runnable
            startLoadIfNeeded(entry.key, entry.load, reloadIfStale = true)
        }

    @Volatile private var cached: Entry? = null

    // Guarded by loadLock: shared in-flight load for pendingLoadKey.
    private var pendingLoad: Future<Entry>? = null
    private var pendingLoadKey: Key? = null

    /** Set once the calendar ContentObserver is registered; without it only [FRESH_MILLIS] bounds staleness. */
    @Volatile var isObserverRegistered: Boolean = false

    @Volatile private var isSurfaceVisible: Boolean = false

    /** Returns usable rows for [key] immediately without blocking, scheduling a reload if changed. */
    fun getIfReady(key: Key): Entry? {
        val entry = usableOrNull(key) ?: return null
        if (entry.changeGeneration != changeGeneration.get()) scheduleReloadAfterChange()
        return entry
    }

    /** Starts loading rows for [key] asynchronously if not already usable or loading. */
    fun prewarm(
        key: Key,
        load: () -> List<CalendarEventInfo>,
    ) {
        if (usableOrNull(key) != null) return
        startLoadIfNeeded(key, load, reloadIfStale = false)
    }

    fun get(
        key: Key,
        load: () -> List<CalendarEventInfo>,
    ): Entry = getOrAwait(key, load, ensureActive = {})

    /**
     * Returns usable rows for [key], or shares one background load and polls cancellably via
     * [ensureActive] so superseded keystrokes exit promptly while the load finishes for the next.
     */
    fun getOrAwait(
        key: Key,
        load: () -> List<CalendarEventInfo>,
        ensureActive: () -> Unit,
    ): Entry {
        getIfReady(key)?.let { return it }
        val future = startLoadIfNeeded(key, load, reloadIfStale = false)
            ?: getIfReady(key)?.let { return it }
            ?: return loadAndCache(key, load, reloadIfStale = false)
        while (true) {
            try {
                return future.get(WAIT_POLL_MILLIS, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                ensureActive()
            } catch (e: ExecutionException) {
                val cause = e.cause
                if (cause is RuntimeException) throw cause
                if (cause is Error) throw cause
                throw e
            }
        }
    }

    /** Usable rows for [key] without loading, or null. */
    fun peek(key: Key): Entry? = usableOrNull(key)

    /** Any usable entry for [todayStartMillis] regardless of includePastEvents, without loading. */
    fun peekForToday(todayStartMillis: Long): Entry? {
        val entry = cached ?: return null
        if (entry.key.todayStartMillis != todayStartMillis) return null
        return usableOrNull(entry.key)
    }

    fun markChanged() {
        changeGeneration.incrementAndGet()
        if (cached != null && isSurfaceVisible) scheduleReloadAfterChange()
    }

    /** Paired with the UI surfaces' start and stop; a change seen while hidden reloads immediately on return. */
    fun onSurfaceVisibilityChanged(visible: Boolean) {
        isSurfaceVisible = visible
        if (!visible) {
            mainHandler.removeCallbacks(reloadAfterChange)
            return
        }
        val entry = cached ?: return
        if (entry.changeGeneration != changeGeneration.get()) {
            mainHandler.removeCallbacks(reloadAfterChange)
            startLoadIfNeeded(entry.key, entry.load, reloadIfStale = true)
        }
    }

    fun release() {
        synchronized(loadLock) {
            cached = null
            pendingLoad = null
            pendingLoadKey = null
        }
        mainHandler.removeCallbacks(reloadAfterChange)
    }

    private fun startLoadIfNeeded(
        key: Key,
        load: () -> List<CalendarEventInfo>,
        reloadIfStale: Boolean,
    ): Future<Entry>? =
        synchronized(loadLock) {
            val inFlight = pendingLoad
            if (inFlight != null && !inFlight.isDone && pendingLoadKey == key) {
                return inFlight
            }
            usableOrNull(key)?.let { entry ->
                val isCurrent = entry.changeGeneration == changeGeneration.get()
                if (isCurrent || !reloadIfStale) return null
            }
            val future = reloadExecutor.submit<Entry> { loadAndCache(key, load, reloadIfStale) }
            pendingLoad = future
            pendingLoadKey = key
            future
        }

    private fun loadAndCache(
        key: Key,
        load: () -> List<CalendarEventInfo>,
        reloadIfStale: Boolean,
    ): Entry {
        usableOrNull(key)?.let { entry ->
            val isCurrent = entry.changeGeneration == changeGeneration.get()
            if (isCurrent || !reloadIfStale) return entry
        }
        val generation = changeGeneration.get()
        val startElapsed = SystemClock.elapsedRealtime()
        val rows = load()
        val entry = Entry(rows, startElapsed, generation, key, load)
        SnapshotLoadLog.loaded("Calendar search rows", rows.size, startElapsed)
        cached = entry
        if (generation != changeGeneration.get() && isSurfaceVisible) {
            scheduleReloadAfterChange()
        }
        return entry
    }

    private fun scheduleReloadAfterChange() {
        mainHandler.removeCallbacks(reloadAfterChange)
        mainHandler.postDelayed(reloadAfterChange, CHANGE_RELOAD_DELAY_MILLIS)
    }

    /**
     * Rows for [key] that are fresh, even when the calendar changed since (a reload is then due),
     * or older but unchanged while the observer is watching.
     */
    private fun usableOrNull(key: Key): Entry? {
        val entry = cached ?: return null
        if (entry.key != key) return null
        val age = SystemClock.elapsedRealtime() - entry.fetchedAtElapsedMillis
        if (age !in 0 until MAX_UNCHANGED_AGE_MILLIS) return null
        if (age < FRESH_MILLIS) return entry
        return entry.takeIf { isObserverRegistered && it.changeGeneration == changeGeneration.get() }
    }

    private fun isSortedByStartMillis(instances: List<CalendarEventInfo>): Boolean {
        for (i in 1 until instances.size) {
            if (instances[i].startMillis < instances[i - 1].startMillis) return false
        }
        return true
    }

    internal fun nearestInstanceForAnchor(
        sortedInstances: List<CalendarEventInfo>,
        anchorMillis: Long,
    ): CalendarEventInfo {
        val size = sortedInstances.size
        if (size == 1) return sortedInstances[0]
        if (sortedInstances[0].startMillis >= anchorMillis) return sortedInstances[0]
        if (sortedInstances[size - 1].startMillis < anchorMillis) return sortedInstances[size - 1]
        var low = 0
        var high = size - 1
        while (low < high) {
            val mid = (low + high) ushr 1
            if (sortedInstances[mid].startMillis < anchorMillis) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        return sortedInstances[low]
    }

    internal fun calculateNicknamePriority(
        nickname: String,
        query: SearchQueryContext,
        cache: SearchTextCache,
    ): Int {
        if (nickname.isBlank()) return SearchRankingUtils.PRIORITY_NO_MATCH
        if (!NicknameUtils.hasMultiple(nickname)) {
            return nicknameAliasPriority(cache.prepare(nickname), query)
        }
        var best = SearchRankingUtils.PRIORITY_NO_MATCH
        for (alias in NicknameUtils.split(nickname)) {
            val priority = nicknameAliasPriority(cache.prepare(alias), query)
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

    internal fun sortScoredCalendarEvents(
        scored: MutableList<ScoredCalendarEvent>,
        now: Long,
        recentLastOpenedTimes: Map<Long, Long>,
        openCounts: Map<Long, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
    ) {
        if (scored.size <= 1) return
        scored.sortWith(
            Comparator { a, b ->
                val priorityDiff = a.priority.compareTo(b.priority)
                if (priorityDiff != 0) return@Comparator priorityDiff
                val secondaryDiff =
                    calendarSecondaryScore(b.event.eventId, recentLastOpenedTimes, openCounts, secondaryRankingSignal)
                        .compareTo(
                            calendarSecondaryScore(a.event.eventId, recentLastOpenedTimes, openCounts, secondaryRankingSignal),
                        )
                if (secondaryDiff != 0) return@Comparator secondaryDiff
                val aFuture = a.event.startMillis >= now
                val bFuture = b.event.startMillis >= now
                if (aFuture != bFuture) return@Comparator if (aFuture) -1 else 1
                val orderKeyDiff =
                    calendarFutureFirstOrderKey(a.event.startMillis, now)
                        .compareTo(calendarFutureFirstOrderKey(b.event.startMillis, now))
                if (orderKeyDiff != 0) return@Comparator orderKeyDiff
                a.lowerTitle.compareTo(b.lowerTitle)
            },
        )
    }

    private fun calendarSecondaryScore(
        eventId: Long,
        recentLastOpenedTimes: Map<Long, Long>,
        openCounts: Map<Long, Int>,
        signal: SecondaryRankingSignal,
    ): Long =
        when (signal) {
            SecondaryRankingSignal.RECENCY -> recentLastOpenedTimes[eventId] ?: 0L
            SecondaryRankingSignal.MOST_OPENED -> (openCounts[eventId] ?: 0).toLong()
            SecondaryRankingSignal.NONE -> 0L
        }

    private fun eventDistanceToNow(
        startMillis: Long,
        now: Long,
    ): Long = if (startMillis >= now) startMillis - now else now - startMillis

    private fun calendarFutureFirstOrderKey(
        startMillis: Long,
        now: Long,
    ): Long = if (startMillis >= now) startMillis else Long.MAX_VALUE - startMillis
}
