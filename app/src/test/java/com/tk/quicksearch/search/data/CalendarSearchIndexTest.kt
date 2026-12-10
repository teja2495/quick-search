package com.tk.quicksearch.search.data

import com.tk.quicksearch.search.calendar.CalendarRecurrenceFrequency
import com.tk.quicksearch.search.calendar.parseRecurrenceRule
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.SearchQueryContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarSearchIndexTest {
    private val day = 24L * 60L * 60L * 1000L
    private val hour = 60L * 60L * 1000L
    private val todayStart = 100L * day
    private val now = todayStart + 10L * hour

    @Test
    fun nearestInstanceForAnchorHandlesSingleAllFutureAllPastAndMixed() {
        val single = listOf(event(1, "Solo", now + hour))
        assertEquals(now + hour, CalendarSearchRowsCache.nearestInstanceForAnchor(single, now).startMillis)

        val allFuture = listOf(event(1, "Future", now + hour), event(1, "Future", now + 2 * hour))
        assertEquals(now + hour, CalendarSearchRowsCache.nearestInstanceForAnchor(allFuture, now).startMillis)

        val allPast = listOf(event(1, "Past", now - 2 * hour), event(1, "Past", now - hour))
        assertEquals(now - hour, CalendarSearchRowsCache.nearestInstanceForAnchor(allPast, now).startMillis)

        val mixed =
            listOf(
                event(1, "Recurring", now - 3 * hour),
                event(1, "Recurring", now - hour),
                event(1, "Recurring", now + 2 * hour),
                event(1, "Recurring", now + 5 * hour),
            )
        assertEquals(now + 2 * hour, CalendarSearchRowsCache.nearestInstanceForAnchor(mixed, now).startMillis)
        assertEquals(now + 2 * hour, CalendarSearchRowsCache.nearestInstanceForAnchor(mixed, now + 2 * hour).startMillis)
    }

    @Test
    fun resolveCandidatesReusesCachedArrayUntilNowCrossesUpcomingStart() {
        val rows =
            listOf(
                event(1, "Standup", now - hour),
                event(1, "Standup", now + hour),
                event(1, "Standup", now + day),
                event(2, "Dentist", now + 3 * hour),
            )
        val entry =
            CalendarSearchRowsCache.Entry(
                rows = rows,
                fetchedAtElapsedMillis = 0L,
                changeGeneration = 0L,
                key = CalendarSearchRowsCache.Key(todayStartMillis = todayStart, includePastEvents = true),
                load = { rows },
                initialNowMillis = now,
            )

        val first = entry.resolveCandidates(now, maxCandidates = 500)
        val second = entry.resolveCandidates(now + 30 * 60_000L, maxCandidates = 500)
        assertSame(first, second)
        assertEquals(now + hour, first.first { it.event.eventId == 1L }.event.startMillis)

        // Once now moves past Standup's upcoming instance, it advances to tomorrow's instance.
        val afterFirstStandup = entry.resolveCandidates(now + hour + 1L, maxCandidates = 500)
        assertEquals(now + day, afterFirstStandup.first { it.event.eventId == 1L }.event.startMillis)
    }

    @Test
    fun resolveCandidatesExcludesYesterdayMarginRowsWhenPastEventsDisabled() {
        val rows =
            listOf(
                event(1, "Yesterday Only", todayStart - hour),
                event(2, "Earlier Today", todayStart + hour),
                event(3, "Tomorrow", todayStart + day),
            )
        val entry =
            CalendarSearchRowsCache.Entry(
                rows = rows,
                fetchedAtElapsedMillis = 0L,
                changeGeneration = 0L,
                key = CalendarSearchRowsCache.Key(todayStartMillis = todayStart, includePastEvents = false),
                load = { rows },
                initialNowMillis = now,
            )

        val candidates = entry.resolveCandidates(now, maxCandidates = 500)
        assertEquals(listOf(2L, 3L), candidates.map { it.event.eventId })
    }

    @Test
    fun searchInMemoryAndSortMatchPriorityRecencyFutureFirstNicknamesAndExclusions() {
        val rows =
            listOf(
                event(1, "Team Meeting", now + 5 * hour),
                event(2, "Meeting Notes", now + 3 * hour),
                event(3, "Meeting Past", now - 2 * hour),
                event(4, "Meeting Recent", now + 10 * hour),
                event(5, "Excluded Meeting", now + hour),
                event(6, "Dr Smith", now + 2 * hour),
            )
        val entry =
            CalendarSearchRowsCache.Entry(
                rows = rows,
                fetchedAtElapsedMillis = 0L,
                changeGeneration = 0L,
                key = CalendarSearchRowsCache.Key(todayStartMillis = todayStart, includePastEvents = true),
                load = { rows },
                initialNowMillis = now,
            )

        val result =
            entry.searchInMemory(
                queryContext = SearchQueryContext.fromRawQuery("meet"),
                now = now,
                maxCandidates = 500,
                excludedEventIds = setOf(5L),
                calendarNicknames = mapOf(6L to "meeting", 99L to "meet-uncached"),
            )

        CalendarSearchRowsCache.sortScoredCalendarEvents(
            scored = result.scoredMatches,
            now = now,
            recentLastOpenedTimes = mapOf(4L to 999L),
            openCounts = emptyMap(),
            secondaryRankingSignal = SecondaryRankingSignal.RECENCY,
        )

        // Priority 1 (starts with): 4 (recency=999), 2 (future), 3 (past).
        // Priority 2 (nickname starts with): 6 ("meeting" nickname).
        // Priority 3 (word starts with): 1 ("Team Meeting").
        // Excluded: 5.
        assertEquals(listOf(4L, 2L, 3L, 6L, 1L), result.scoredMatches.map { it.event.eventId })
        assertEquals(listOf(99L), result.missingNicknameMatches.map { it.first })
    }

    @Test
    fun upcomingEventsSortedAscendingReusesCacheSafely() {
        val rows =
            listOf(
                event(1, "Past", now - hour),
                event(2, "Later", now + 3 * hour),
                event(3, "Soon", now + hour),
                event(3, "Soon Next Week", now + 7 * day),
            )
        val entry =
            CalendarSearchRowsCache.Entry(
                rows = rows,
                fetchedAtElapsedMillis = 0L,
                changeGeneration = 0L,
                key = CalendarSearchRowsCache.Key(todayStartMillis = todayStart, includePastEvents = false),
                load = { rows },
                initialNowMillis = now,
            )

        val upcoming = entry.upcomingEventsSortedAscendingOrNull(now = now, limit = 10, maxRowsCap = 4000)
        assertEquals(listOf(3L, 2L), upcoming?.map { it.eventId })

        // When rows hit maxRowsCap and the Nth upcoming event is within 24h of the last row,
        // return null so the caller falls back to the provider rather than risking missing rows.
        val truncatedUnsafe = entry.upcomingEventsSortedAscendingOrNull(now = now, limit = 2, maxRowsCap = rows.size)
        assertEquals(listOf(3L, 2L), truncatedUnsafe?.map { it.eventId })

        val truncatedNearBoundary =
            CalendarSearchRowsCache.Entry(
                rows = listOf(event(1, "Soon", now + hour), event(2, "Boundary", now + 2 * hour)),
                fetchedAtElapsedMillis = 0L,
                changeGeneration = 0L,
                key = CalendarSearchRowsCache.Key(todayStartMillis = todayStart, includePastEvents = false),
                load = { emptyList() },
                initialNowMillis = now,
            )
        assertNull(
            truncatedNearBoundary.upcomingEventsSortedAscendingOrNull(now = now, limit = 2, maxRowsCap = 2),
        )
    }

    @Test
    fun parseRecurrenceRuleHandlesCommonAndMalformedRules() {
        assertNull(parseRecurrenceRule(null))
        assertNull(parseRecurrenceRule(""))
        assertNull(parseRecurrenceRule("INTERVAL=2"))

        val daily = parseRecurrenceRule("FREQ=DAILY;COUNT=10")
        assertEquals(CalendarRecurrenceFrequency.DAILY, daily?.frequency)
        assertEquals(1, daily?.interval)

        val biWeekly = parseRecurrenceRule("WKST=MO;freq=weekly;INTERVAL=2;BYDAY=MO,WE")
        assertEquals(CalendarRecurrenceFrequency.WEEKLY, biWeekly?.frequency)
        assertEquals(2, biWeekly?.interval)

        val yearly = parseRecurrenceRule("FREQ=YEARLY;INTERVAL=bad")
        assertEquals(CalendarRecurrenceFrequency.YEARLY, yearly?.frequency)
        assertEquals(1, yearly?.interval)

        assertTrue(parseRecurrenceRule("FREQ=SECONDLY") == null)
    }

    private fun event(
        eventId: Long,
        title: String,
        startMillis: Long,
    ) = CalendarEventInfo(
        eventId = eventId,
        title = title,
        startMillis = startMillis,
        endMillis = startMillis + hour,
        allDay = false,
    )
}
