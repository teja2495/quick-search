package com.tk.quicksearch.search.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.DONE_UNDO_WINDOW_MILLIS
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Today's Home events, with the ones just marked done kept in place while they offer Undo. */
internal class PendingDoneCalendarEvents(
    val events: List<CalendarEventInfo>,
    val pendingDoneIds: Set<Long>,
    val markDone: (CalendarEventInfo) -> Unit,
    val undoDone: (CalendarEventInfo) -> Unit,
)

/**
 * Marking an event done saves it at once through [onMarkDone], which drops it from [events] after
 * [DONE_UNDO_WINDOW_MILLIS]; its row stays at its old index until then with an Undo button, as
 * reminders do. Undo calls [onUndoDone] and keeps the row until the event is back in [events], so it
 * doesn't flicker.
 */
@Composable
internal fun rememberPendingDoneCalendarEvents(
    events: List<CalendarEventInfo>,
    onMarkDone: (CalendarEventInfo) -> Unit,
    onUndoDone: (CalendarEventInfo) -> Unit,
): PendingDoneCalendarEvents {
    val scope = rememberCoroutineScope()
    val currentMarkDone by rememberUpdatedState(onMarkDone)
    val currentUndoDone by rememberUpdatedState(onUndoDone)
    // Events just marked done, with the index they had.
    var pending by remember { mutableStateOf(emptyMap<Long, Pair<Int, CalendarEventInfo>>()) }
    // Pending events whose Undo was tapped, kept until they are back in [events].
    var undoing by remember { mutableStateOf(emptySet<Long>()) }
    val jobs = remember { mutableMapOf<Long, Job>() }

    // Pending events whose Undo window has ended, kept until they leave [events] so the row doesn't
    // briefly lose its done state before the removal lands.
    var expired by remember { mutableStateOf(emptySet<Long>()) }

    LaunchedEffect(events, undoing, expired) {
        val restored = undoing.filter { id -> events.any { it.eventId == id } }.toSet()
        if (restored.isNotEmpty()) {
            pending = pending - restored
            undoing = undoing - restored
        }
        val gone = expired.filterNot { id -> events.any { it.eventId == id } }.toSet()
        if (gone.isNotEmpty()) {
            pending = pending - gone
            expired = expired - gone
        }
    }

    val shown =
        if (pending.isEmpty()) {
            events
        } else {
            val live = events.filterNot { it.eventId in pending }.toMutableList()
            pending.values.sortedBy { it.first }.forEach { (index, event) ->
                live.add(index.coerceIn(0, live.size), event)
            }
            live
        }

    return PendingDoneCalendarEvents(
        events = shown,
        pendingDoneIds = pending.keys - undoing,
        markDone = { event ->
            val index = shown.indexOfFirst { it.eventId == event.eventId }.coerceAtLeast(0)
            pending = pending + (event.eventId to (index to event))
            undoing = undoing - event.eventId
            expired = expired - event.eventId
            jobs.remove(event.eventId)?.cancel()
            currentMarkDone(event)
            jobs[event.eventId] =
                scope.launch {
                    delay(DONE_UNDO_WINDOW_MILLIS)
                    expired = expired + event.eventId
                    jobs.remove(event.eventId)
                }
        },
        undoDone = { event ->
            jobs.remove(event.eventId)?.cancel()
            expired = expired - event.eventId
            undoing = undoing + event.eventId
            currentUndoDone(event)
        },
    )
}
