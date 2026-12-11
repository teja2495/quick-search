package com.tk.quicksearch.search.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.Uri
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.noted.NotedHiddenCalendarEvents
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.widgets.utils.requestCalendarWidgetsRefresh
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

class CalendarRepository(
    private val context: Context,
) {
    private val contentResolver = context.contentResolver

    companion object {
        private val INSTANCE_PROJECTION =
            arrayOf(
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
            )

        // Instances expose the event's RRULE, which saves a second Events query per read.
        private val INSTANCE_PROJECTION_WITH_RRULE = INSTANCE_PROJECTION + CalendarContract.Instances.RRULE
        private val EVENT_RECURRENCE_PROJECTION =
            arrayOf(
                CalendarContract.Events._ID,
                CalendarContract.Events.RRULE,
            )

        private const val MAX_EVENT_SEARCH_CANDIDATES = 500
        private const val MAX_SEARCH_ROWS_LIMIT = MAX_EVENT_SEARCH_CANDIDATES * 8
        private const val PAST_WINDOW_YEARS = 2L
        private const val FUTURE_WINDOW_YEARS = 2L
        private const val MILLIS_PER_DAY = 24L * 60L * 60L * 1000L
        private const val MILLIS_PER_YEAR = 1000L * 60L * 60L * 24L * 365L

        // Without past events, search reads from a day before today: all-day instances are stored
        // at UTC midnight, which can fall before local midnight.
        private const val SEARCH_WINDOW_PAST_MARGIN_MILLIS = 24L * 60L * 60L * 1000L

        // getEventsByIds first reads this near window; only events without an upcoming instance in
        // it need the multi-year window.
        private const val NEAR_WINDOW_FUTURE_MILLIS = 31L * 24L * 60L * 60L * 1000L
        private const val NEAR_WINDOW_PAST_MILLIS = 24L * 60L * 60L * 1000L
        private const val NEAR_WINDOW_RESOLVED_MARGIN_MILLIS = 24L * 60L * 60L * 1000L

        private const val TAG = "CalendarRepository"

        private val isCalendarObserverRegistered = AtomicBoolean(false)

        @Volatile private var instancesRruleColumnSupported = true
        @Volatile private var cachedTodayStartMillis = 0L
        @Volatile private var cachedTomorrowStartMillis = 0L
        @Volatile private var cachedTodayZoneId: ZoneId? = null
    }

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED

    /** Whether today's search rows for [includePastEvents] are already warm in memory. */
    fun hasReadySearchRows(includePastEvents: Boolean): Boolean {
        if (!hasPermission()) return false
        return CalendarSearchRowsCache.peek(searchRowsKey(startOfTodayMillis(), includePastEvents)) != null
    }

    /** Starts loading today's search rows in the background ahead of the first calendar query. */
    fun prewarmSearchRows(includePastEvents: Boolean) {
        if (!hasPermission()) return
        ensureCalendarObserverRegistered()
        val todayStartMillis = startOfTodayMillis()
        CalendarSearchRowsCache.prewarm(searchRowsKey(todayStartMillis, includePastEvents)) {
            loadSearchRows(todayStartMillis, includePastEvents)
        }
    }

    /**
     * Single-pass in-memory calendar search and ranking over [CalendarSearchRowsCache], combining
     * title, nickname, exclusion, recency/open-count, and future-first ordering without redundant
     * re-normalization or sorting passes.
     */
    fun searchAndRankEvents(
        queryContext: SearchQueryContext,
        includePastEvents: Boolean,
        excludedEventIds: Set<Long>,
        calendarNicknames: Map<Long, String>,
        recentLastOpenedTimes: Map<Long, Long>,
        openCounts: Map<Long, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
        resultLimit: Int,
        cancellationSignal: CancellationSignal? = null,
        ensureActive: () -> Unit = {},
    ): List<CalendarEventInfo> {
        if (queryContext.normalizedQuery.isBlank() || resultLimit <= 0 || !hasPermission()) {
            return emptyList()
        }

        val now = System.currentTimeMillis()
        val todayStartMillis = startOfTodayMillis(now)
        val searchRows = getSearchRowsCancellable(todayStartMillis, includePastEvents, ensureActive)
        val inMemory =
            searchRows.searchInMemory(
                queryContext = queryContext,
                now = now,
                maxCandidates = MAX_EVENT_SEARCH_CANDIDATES,
                excludedEventIds = excludedEventIds,
                calendarNicknames = calendarNicknames,
                ensureActive = ensureActive,
            )

        val scored = inMemory.scoredMatches
        if (inMemory.missingNicknameMatches.isNotEmpty()) {
            val missingPriorityById = HashMap<Long, Int>(inMemory.missingNicknameMatches.size * 2)
            for (i in inMemory.missingNicknameMatches.indices) {
                val (id, priority) = inMemory.missingNicknameMatches[i]
                missingPriorityById[id] = priority
            }
            val missingEvents =
                resolveEventsByIdsWithEntry(
                    ids = missingPriorityById.keys,
                    entry = searchRows,
                    now = now,
                    cancellationSignal = cancellationSignal,
                )
            val locale = Locale.getDefault()
            for (i in missingEvents.indices) {
                val event = missingEvents[i]
                val nicknamePriority = missingPriorityById[event.eventId] ?: SearchRankingUtils.PRIORITY_NO_MATCH
                val titlePriority =
                    SearchRankingUtils.calculateMatchPriority(
                        text = searchRows.titleTexts.prepare(event.title),
                        query = queryContext,
                    )
                val bestPriority = minOf(titlePriority, nicknamePriority)
                if (!SearchRankingUtils.isOtherMatch(bestPriority)) {
                    scored.add(
                        ScoredCalendarEvent(
                            event = event,
                            lowerTitle = event.title.lowercase(locale),
                            priority = bestPriority,
                        ),
                    )
                }
            }
        }

        if (scored.isEmpty()) return emptyList()
        CalendarSearchRowsCache.sortScoredCalendarEvents(
            scored = scored,
            now = now,
            recentLastOpenedTimes = recentLastOpenedTimes,
            openCounts = openCounts,
            secondaryRankingSignal = secondaryRankingSignal,
        )
        val count = minOf(scored.size, resultLimit)
        return List(count) { scored[it].event }
    }

    fun searchFutureEventsByTitle(
        query: String,
        limit: Int,
        includePastEvents: Boolean = false,
    ): List<CalendarEventInfo> {
        if (query.isBlank() || limit <= 0 || !hasPermission()) return emptyList()

        val queryContext = SearchQueryContext.fromRawQuery(query)
        if (queryContext.normalizedQuery.isBlank()) return emptyList()

        return searchAndRankEvents(
            queryContext = queryContext,
            includePastEvents = includePastEvents,
            excludedEventIds = emptySet(),
            calendarNicknames = emptyMap(),
            recentLastOpenedTimes = emptyMap(),
            openCounts = emptyMap(),
            secondaryRankingSignal = SecondaryRankingSignal.NONE,
            resultLimit = limit,
        )
    }

    private fun getSearchRowsCancellable(
        todayStartMillis: Long,
        includePastEvents: Boolean,
        ensureActive: () -> Unit,
    ): CalendarSearchRowsCache.Entry {
        ensureCalendarObserverRegistered()
        return CalendarSearchRowsCache.getOrAwait(
            key = searchRowsKey(todayStartMillis, includePastEvents),
            load = { loadSearchRows(todayStartMillis, includePastEvents) },
            ensureActive = ensureActive,
        )
    }

    private fun loadSearchRows(
        todayStartMillis: Long,
        includePastEvents: Boolean,
    ): List<CalendarEventInfo> {
        val now = System.currentTimeMillis()
        // Read oldest first under a row cap, so past instances that search would drop must not
        // use up the cap before today's and upcoming ones.
        val windowStart =
            if (includePastEvents) {
                now - (MILLIS_PER_YEAR * PAST_WINDOW_YEARS)
            } else {
                todayStartMillis - SEARCH_WINDOW_PAST_MARGIN_MILLIS
            }
        return queryInstancesInWindow(
            windowStart = windowStart,
            windowEnd = now + (MILLIS_PER_YEAR * FUTURE_WINDOW_YEARS),
            limit = MAX_SEARCH_ROWS_LIMIT,
            eventIds = null,
        )
    }

    private fun searchRowsKey(
        todayStartMillis: Long,
        includePastEvents: Boolean,
    ) = CalendarSearchRowsCache.Key(todayStartMillis, includePastEvents)

    private fun ensureCalendarObserverRegistered() {
        if (!isCalendarObserverRegistered.compareAndSet(false, true)) return
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    CalendarSearchRowsCache.markChanged()
                    requestCalendarWidgetsRefresh(context.applicationContext)
                }
            }
        val registered =
            runCatching {
                context.applicationContext.contentResolver.registerContentObserver(
                    CalendarContract.CONTENT_URI,
                    true,
                    observer,
                )
            }.isSuccess
        // Without an observer the TTL alone bounds staleness; retry registration next search.
        if (!registered) isCalendarObserverRegistered.set(false)
        CalendarSearchRowsCache.isObserverRegistered = registered
    }

    private fun startOfTodayMillis(now: Long = System.currentTimeMillis()): Long {
        val zone = ZoneId.systemDefault()
        val cachedStart = cachedTodayStartMillis
        val cachedEnd = cachedTomorrowStartMillis
        if (cachedTodayZoneId == zone && now >= cachedStart && now < cachedEnd) {
            return cachedStart
        }
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        cachedTodayStartMillis = start
        cachedTomorrowStartMillis = end
        cachedTodayZoneId = zone
        return start
    }

    /**
     * Each event's instance nearest now: its next one, or its latest when none is upcoming. Events
     * with an upcoming instance in the next month resolve from a short window; only the rest read
     * the multi-year window.
     */
    fun getEventsByIds(
        ids: Set<Long>,
        cancellationSignal: CancellationSignal? = null,
    ): List<CalendarEventInfo> {
        if (ids.isEmpty() || !hasPermission()) return emptyList()
        val now = System.currentTimeMillis()
        val nearRows =
            queryInstancesInWindow(
                windowStart = now - NEAR_WINDOW_PAST_MILLIS,
                windowEnd = now + NEAR_WINDOW_FUTURE_MILLIS,
                limit = ids.size,
                eventIds = ids,
                cancellationSignal = cancellationSignal,
            )
        val resolved =
            resolvedUpcomingInstances(
                instancesByEvent = nearRows.groupBy { it.eventId },
                anchorMillis = now,
                resolvedBeforeMillis = now + NEAR_WINDOW_FUTURE_MILLIS - NEAR_WINDOW_RESOLVED_MARGIN_MILLIS,
            )
        val missingIds = ids - resolved.keys
        val farRows =
            if (missingIds.isEmpty()) {
                emptyList()
            } else {
                queryInstancesInWindow(
                    windowStart = now - (MILLIS_PER_YEAR * PAST_WINDOW_YEARS),
                    windowEnd = now + (MILLIS_PER_YEAR * FUTURE_WINDOW_YEARS),
                    limit = missingIds.size,
                    eventIds = missingIds,
                    cancellationSignal = cancellationSignal,
                )
            }
        val selected = resolved.values + selectNearestInstancePerEvent(farRows.groupBy { it.eventId }, now).values
        return sortByDistanceToNow(selected, now).take(ids.size)
    }

    /**
     * [getEventsByIds] for search, which reuses the cached search rows when they hold an event's
     * upcoming instance and reads the provider only for the rest.
     */
    fun getEventsByIdsForSearch(
        ids: Set<Long>,
        includePastEvents: Boolean,
        cancellationSignal: CancellationSignal? = null,
    ): List<CalendarEventInfo> {
        if (ids.isEmpty() || !hasPermission()) return emptyList()
        val now = System.currentTimeMillis()
        val cachedRows = CalendarSearchRowsCache.peek(searchRowsKey(startOfTodayMillis(now), includePastEvents))
        return resolveEventsByIdsWithEntry(ids, cachedRows, now, cancellationSignal)
    }

    private fun resolveEventsByIdsWithEntry(
        ids: Set<Long>,
        entry: CalendarSearchRowsCache.Entry?,
        now: Long,
        cancellationSignal: CancellationSignal?,
    ): List<CalendarEventInfo> {
        // Cached rows are a prefix of the window in start order, so an event's upcoming instance
        // found there is its next one.
        val fromCache =
            entry?.let { cached ->
                resolvedUpcomingInstances(
                    instancesByEvent = ids.mapNotNull { id -> cached.instancesByEvent[id]?.let { id to it } }.toMap(),
                    anchorMillis = now,
                    resolvedBeforeMillis = Long.MAX_VALUE,
                )
            }.orEmpty()
        val missingIds = ids - fromCache.keys
        if (missingIds.isEmpty()) return fromCache.values.toList()
        return fromCache.values.toList() + getEventsByIds(missingIds, cancellationSignal)
    }

    fun getUpcomingEventsSortedAscending(limit: Int): List<CalendarEventInfo> {
        if (limit <= 0 || !hasPermission()) return emptyList()
        val now = System.currentTimeMillis()
        CalendarSearchRowsCache.peekForToday(startOfTodayMillis(now))
            ?.upcomingEventsSortedAscendingOrNull(now = now, limit = limit, maxRowsCap = MAX_SEARCH_ROWS_LIMIT)
            ?.let { return it }
        val windowEnd = now + (MILLIS_PER_YEAR * FUTURE_WINDOW_YEARS)
        val rows = queryInstancesInWindow(now, windowEnd, limit * 4, eventIds = null)
        if (rows.isEmpty()) return emptyList()
        return rows
            .filter { it.startMillis >= now }
            .groupBy { it.eventId }
            .mapValues { (_, instances) -> instances.minByOrNull { it.startMillis }!! }
            .values
            .sortedBy { it.startMillis }
            .take(limit)
    }

    fun getTodayEvents(limit: Int = 50): List<CalendarEventInfo> = getEventsOn(LocalDate.now(), limit)


    /** Events on [day], all-day and timed, including ones that started earlier and run into it; earliest first. */
    fun getEventsOn(
        day: LocalDate,
        limit: Int = 50,
    ): List<CalendarEventInfo> {
        if (limit <= 0 || !hasPermission()) return emptyList()
        val zoneId = ZoneId.systemDefault()
        val startOfDay = day.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val startOfTomorrow = day.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val utcStartOfDay = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val utcStartOfTomorrow = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        // CalendarContract stores all-day instances at UTC midnight. Query both the local-day
        // and UTC-day boundaries, then use the normalized local timestamps for final filtering.
        val queryStart = minOf(startOfDay, utcStartOfDay)
        val queryEnd = maxOf(startOfTomorrow, utcStartOfTomorrow) - 1
        return queryInstancesInWindow(queryStart, queryEnd, limit, null)
            .filter { event ->
                shouldShowTodayEvent(
                    event = event,
                    startOfDay = startOfDay,
                    startOfTomorrow = startOfTomorrow,
                )
            }
            .sortedBy { it.startMillis }
    }

    /**
     * Instances that overlap the days from [firstDay] through [lastDay], all-day and timed, earliest
     * first; all-day times are local midnights. For the Calendar widget's month grid.
     */
    fun getEventsBetween(
        firstDay: LocalDate,
        lastDay: LocalDate,
        limit: Int,
    ): List<CalendarEventInfo> {
        if (limit <= 0 || lastDay.isBefore(firstDay) || !hasPermission()) return emptyList()
        val zoneId = ZoneId.systemDefault()
        val start = firstDay.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val end = lastDay.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        // All-day instances are stored at UTC midnight, so widen the window to both boundaries.
        val queryStart = minOf(start, firstDay.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        val queryEnd = maxOf(end, lastDay.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()) - 1
        return queryInstancesInWindow(queryStart, queryEnd, limit, null)
            .filter { it.startMillis < end && (it.endMillis > start || it.startMillis >= start) }
            .sortedBy { it.startMillis }
    }

    /** Each event's display color (its own color, else its calendar's), as ARGB. */
    fun getEventDisplayColors(eventIds: Set<Long>): Map<Long, Int> {
        if (eventIds.isEmpty() || !hasPermission()) return emptyMap()
        val colors = HashMap<Long, Int>(eventIds.size)
        runCatching {
            contentResolver
                .query(
                    CalendarContract.Events.CONTENT_URI,
                    arrayOf(CalendarContract.Events._ID, CalendarContract.Events.DISPLAY_COLOR),
                    "${CalendarContract.Events._ID} IN (${eventIds.joinToString(",")})",
                    null,
                    null,
                )?.use { cursor ->
                    val idIndex = cursor.getColumnIndexOrThrow(CalendarContract.Events._ID)
                    val colorIndex = cursor.getColumnIndexOrThrow(CalendarContract.Events.DISPLAY_COLOR)
                    while (cursor.moveToNext()) {
                        if (!cursor.isNull(colorIndex)) colors[cursor.getLong(idIndex)] = cursor.getInt(colorIndex)
                    }
                }
        }.onFailure { Log.w(TAG, "Event color query failed", it) }
        return colors
    }

    fun getEventInstancesAroundNow(limit: Int = 2000): List<CalendarEventInfo> {
        if (limit <= 0 || !hasPermission()) return emptyList()
        return queryEventInstancesAroundNow(now = System.currentTimeMillis(), limit = limit)
    }

    private fun getEventRecurrenceRules(eventIds: Set<Long>): Map<Long, String?> {
        if (eventIds.isEmpty() || !hasPermission()) return emptyMap()

        val selection =
            buildString {
                append(CalendarContract.Events._ID)
                append(" IN (")
                append(eventIds.joinToString(","))
                append(")")
            }

        val recurrenceByEventId = mutableMapOf<Long, String?>()
        contentResolver
            .query(
                CalendarContract.Events.CONTENT_URI,
                EVENT_RECURRENCE_PROJECTION,
                selection,
                null,
                null,
            )
            ?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(CalendarContract.Events._ID)
                val rruleIndex = cursor.getColumnIndexOrThrow(CalendarContract.Events.RRULE)

                while (cursor.moveToNext()) {
                    val eventId = cursor.getLong(idIndex)
                    val recurrenceRule = cursor.getString(rruleIndex)?.trim().orEmpty()
                    recurrenceByEventId[eventId] = recurrenceRule.ifBlank { null }
                }
            }

        return recurrenceByEventId
    }

    private fun sortByDistanceToNow(
        events: Collection<CalendarEventInfo>,
        now: Long,
    ): List<CalendarEventInfo> =
        events.sortedWith(
            compareBy<CalendarEventInfo> { eventDistanceToNow(it.startMillis, now) }
                .thenByDescending { it.startMillis >= now }
                .thenBy { it.startMillis },
        )

    private fun queryEventInstancesAroundNow(
        now: Long,
        limit: Int,
    ): List<CalendarEventInfo> {
        val windowStart = now - (MILLIS_PER_YEAR * PAST_WINDOW_YEARS)
        val windowEnd = now + (MILLIS_PER_YEAR * FUTURE_WINDOW_YEARS)
        return queryInstancesInWindow(windowStart, windowEnd, limit, eventIds = null)
            .sortedBy { it.startMillis }
    }

    private fun queryInstancesInWindow(
        windowStart: Long,
        windowEnd: Long,
        limit: Int,
        eventIds: Set<Long>?,
        cancellationSignal: CancellationSignal? = null,
    ): List<CalendarEventInfo> {
        val uri: Uri = CalendarContract.Instances.CONTENT_URI
            .buildUpon()
            .appendPath(windowStart.toString())
            .appendPath(windowEnd.toString())
            .build()

        val selection =
            if (eventIds.isNullOrEmpty()) {
                null
            } else {
                buildString {
                    append(CalendarContract.Instances.EVENT_ID)
                    append(" IN (")
                    append(eventIds.joinToString(","))
                    append(")")
                }
            }

        val rawLimit = if (eventIds.isNullOrEmpty()) limit else Int.MAX_VALUE
        if (instancesRruleColumnSupported) {
            val rows =
                try {
                    readInstances(uri, INSTANCE_PROJECTION_WITH_RRULE, selection, rawLimit, cancellationSignal)
                } catch (e: SecurityException) {
                    throw e
                } catch (e: android.os.OperationCanceledException) {
                    throw e
                } catch (e: RuntimeException) {
                    // A provider without the column: use the separate Events query from now on.
                    Log.w(TAG, "Instances query with RRULE failed; reading recurrence separately", e)
                    instancesRruleColumnSupported = false
                    null
                }
            if (rows != null) return rows
        }

        val rows = readInstances(uri, INSTANCE_PROJECTION, selection, rawLimit, cancellationSignal) ?: return emptyList()
        if (rows.isEmpty()) return emptyList()

        val recurrenceByEventId = getEventRecurrenceRules(rows.map { it.eventId }.toSet())
        return rows.map { event -> event.copy(recurrenceRule = recurrenceByEventId[event.eventId]) }
    }

    /**
     * Reads instance rows, with each event's recurrence rule when [projection] has the RRULE column.
     * Returns null when the projection asks for RRULE and the cursor lacks it.
     */
    private fun readInstances(
        uri: Uri,
        projection: Array<String>,
        selection: String?,
        rawLimit: Int,
        cancellationSignal: CancellationSignal? = null,
    ): List<CalendarEventInfo>? {
        val wantsRrule = CalendarContract.Instances.RRULE in projection
        val rows = mutableListOf<CalendarEventInfo>()
        // Instances of one event share their title and rule; keep one copy of each string.
        val sharedStrings = HashMap<String, String>()
        val lowerByTitle = HashMap<String, String>()
        // The same event can come from several synced calendars (holiday calendars, shared or
        // duplicated accounts). Keep one row per lowercase title and start time.
        val seenStartsByLowerTitle = HashMap<String, Any>()
        // Events hidden in Noted stay hidden here; titles repeat across instances, so check each once.
        val hiddenNames = NotedHiddenCalendarEvents.namesBlocking(context)
        val hiddenByTitle = HashMap<String, Boolean>()
        val systemZone = ZoneId.systemDefault()
        val utcMidnightCache = HashMap<Long, Long>()
        val locale = Locale.getDefault()
        val cursor =
            contentResolver.query(
                uri,
                projection,
                selection,
                null,
                "${CalendarContract.Instances.BEGIN} ASC",
                cancellationSignal,
            ) ?: return rows
        cursor.use {
            val idIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_ID)
            val titleIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
            val beginIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
            val endIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END)
            val allDayIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.ALL_DAY)
            val rruleIndex = if (wantsRrule) cursor.getColumnIndex(CalendarContract.Instances.RRULE) else -1
            if (wantsRrule && rruleIndex < 0) {
                instancesRruleColumnSupported = false
                return null
            }

            while (cursor.moveToNext() && rows.size < rawLimit) {
                val rawTitle = cursor.getString(titleIndex)
                if (rawTitle.isNullOrBlank()) continue
                val title = rawTitle.trim()
                val isHidden =
                    hiddenNames.isNotEmpty() &&
                        hiddenByTitle.getOrPut(title) { NotedHiddenCalendarEvents.isHidden(title, hiddenNames) }
                if (isHidden) continue

                val id = cursor.getLong(idIndex)
                val rawStartMillis = cursor.getLong(beginIndex)
                val rawEndMillis = cursor.getLong(endIndex)
                val allDay = cursor.getInt(allDayIndex) == 1
                // Android Calendar stores all-day event timestamps as UTC midnight.
                // Normalize to local midnight so date formatting and filtering work correctly
                // regardless of the device timezone.
                val startMillis =
                    if (allDay) utcMidnightToLocalMidnight(rawStartMillis, systemZone, utcMidnightCache) else rawStartMillis
                val lowerTitle = lowerByTitle.getOrPut(title) { title.lowercase(locale) }
                if (!markInstanceSeen(seenStartsByLowerTitle, lowerTitle, startMillis)) continue

                val endMillis =
                    if (allDay) utcMidnightToLocalMidnight(rawEndMillis, systemZone, utcMidnightCache) else rawEndMillis
                val recurrenceRule =
                    if (rruleIndex >= 0) {
                        cursor.getString(rruleIndex)?.trim()?.takeIf(String::isNotBlank)
                    } else {
                        null
                    }
                rows.add(
                    CalendarEventInfo(
                        eventId = id,
                        title = sharedStrings.getOrPut(title) { title },
                        startMillis = startMillis,
                        endMillis = endMillis,
                        allDay = allDay,
                        recurrenceRule = recurrenceRule?.let { rule -> sharedStrings.getOrPut(rule) { rule } },
                    ),
                )
            }
        }
        return rows
    }

    private fun markInstanceSeen(
        seenStartsByLowerTitle: HashMap<String, Any>,
        lowerTitle: String,
        startMillis: Long,
    ): Boolean {
        val existing = seenStartsByLowerTitle[lowerTitle]
        if (existing == null) {
            seenStartsByLowerTitle[lowerTitle] = startMillis
            return true
        }
        if (existing is Long) {
            if (existing == startMillis) return false
            val set = HashSet<Long>(4)
            set.add(existing)
            set.add(startMillis)
            seenStartsByLowerTitle[lowerTitle] = set
            return true
        }
        @Suppress("UNCHECKED_CAST")
        return (existing as HashSet<Long>).add(startMillis)
    }

    private fun eventDistanceToNow(
        startMillis: Long,
        now: Long,
    ): Long = if (startMillis >= now) startMillis - now else now - startMillis

    private fun utcMidnightToLocalMidnight(
        utcMillis: Long,
        systemZone: ZoneId,
        cache: HashMap<Long, Long>,
    ): Long =
        cache.getOrPut(utcMillis) {
            LocalDate.ofEpochDay(Math.floorDiv(utcMillis, MILLIS_PER_DAY))
                .atStartOfDay(systemZone)
                .toInstant()
                .toEpochMilli()
        }
}

/**
 * Whether [event] belongs to the day from [startOfDay] to [startOfTomorrow]: it starts that day, or
 * it started earlier and is still running then, like a multi-day trip or an event past midnight.
 */
internal fun shouldShowTodayEvent(
    event: CalendarEventInfo,
    startOfDay: Long,
    startOfTomorrow: Long,
): Boolean {
    if (event.startMillis >= startOfTomorrow) return false
    return event.startMillis >= startOfDay || event.endMillis > startOfDay
}

/** Each event's instance nearest [anchorMillis]: its first at or after it, else its latest. */
internal fun selectNearestInstancePerEvent(
    instancesByEvent: Map<Long, List<CalendarEventInfo>>,
    anchorMillis: Long,
): Map<Long, CalendarEventInfo> =
    instancesByEvent
        .filterValues { it.isNotEmpty() }
        .mapValues { (_, candidates) ->
            val nearestFuture =
                candidates.filter { it.startMillis >= anchorMillis }.minByOrNull { it.startMillis }
            nearestFuture ?: candidates.maxByOrNull { it.startMillis } ?: candidates.first()
        }

/**
 * Each event's first instance at or after [anchorMillis] that starts before [resolvedBeforeMillis];
 * events without one are left out, for the caller to read from a wider window.
 */
internal fun resolvedUpcomingInstances(
    instancesByEvent: Map<Long, List<CalendarEventInfo>>,
    anchorMillis: Long,
    resolvedBeforeMillis: Long,
): Map<Long, CalendarEventInfo> =
    buildMap {
        instancesByEvent.forEach { (eventId, instances) ->
            val next = instances.filter { it.startMillis >= anchorMillis }.minByOrNull { it.startMillis }
            if (next != null && next.startMillis < resolvedBeforeMillis) put(eventId, next)
        }
    }
