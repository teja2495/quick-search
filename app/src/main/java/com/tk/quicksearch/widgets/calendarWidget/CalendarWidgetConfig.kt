package com.tk.quicksearch.widgets.calendarWidget

import android.content.Context
import android.os.Parcelable
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tk.quicksearch.search.data.CalendarRepository
import com.tk.quicksearch.widgets.noteWidget.withNoteWidgetDefaults
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.utils.applyWidgetPreferences
import com.tk.quicksearch.widgets.utils.toWidgetPreferences
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.parcelize.Parcelize

internal object CalendarWidgetKeys {
    /** Set on the first save, so an unsaved widget starts from the Note look instead of the shared defaults. */
    val SAVED = booleanPreferencesKey("calendar_widget_saved")

    /** [CalendarWidgetConfig.calendarApp]; absent while the widget follows the Calendar Events setting. */
    val CALENDAR_APP = stringPreferencesKey("calendar_widget_calendar_app")

    /** The month the arrows moved to, as [YearMonth] months since year 0; see [CalendarWidgetKeys.NAVIGATED_AT]. */
    val DISPLAYED_MONTH = longPreferencesKey("calendar_widget_displayed_month")

    /** When the arrows were last used; [CalendarWidgetDefaults.MONTH_RESET_MILLIS] later the current month returns. */
    val NAVIGATED_AT = longPreferencesKey("calendar_widget_navigated_at")
}

internal object CalendarWidgetDefaults {
    /** Instances read for one grid; RemoteViews would drop a grid that drew far more than this anyway. */
    const val MAX_EVENTS = 400

    /** How long a month moved to with the arrows stays before the widget returns to the current one. */
    const val MONTH_RESET_MILLIS = 5L * 60L * 1000L
}

/**
 * A Calendar widget's settings: which app its taps open, and the Note widget's background, text
 * color, corner radius and transparency plus a text size.
 */
@Parcelize
data class CalendarWidgetConfig(
    val style: WidgetPreferences = WidgetPreferences.Default.withNoteWidgetDefaults(),
    /**
     * The app taps open: null follows the Calendar Events setting, [SYSTEM_CALENDAR_APP] lets the
     * system pick, anything else is a package name.
     */
    val calendarApp: String? = null,
) : Parcelable {
    fun coerceToValidRanges(): CalendarWidgetConfig = copy(style = style.coerceToValidRanges())

    companion object {
        const val SYSTEM_CALENDAR_APP = ""
    }
}

/** Reads a Calendar widget's settings; a widget that was never saved gets the defaults. */
fun Preferences.toCalendarWidgetConfig(context: Context): CalendarWidgetConfig =
    if (this[CalendarWidgetKeys.SAVED] == true) {
        CalendarWidgetConfig(
            style = toWidgetPreferences(context),
            calendarApp = this[CalendarWidgetKeys.CALENDAR_APP],
        ).coerceToValidRanges()
    } else {
        CalendarWidgetConfig()
    }

fun MutablePreferences.applyCalendarWidgetConfig(
    config: CalendarWidgetConfig,
    context: Context,
) {
    applyWidgetPreferences(config.coerceToValidRanges().style, context)
    val calendarApp = config.calendarApp
    if (calendarApp == null) remove(CalendarWidgetKeys.CALENDAR_APP) else this[CalendarWidgetKeys.CALENDAR_APP] = calendarApp
    this[CalendarWidgetKeys.SAVED] = true
}

/** When the month moved to with the arrows gives way to the current one, or null when it already has. */
internal fun Preferences.monthResetMillis(nowMillis: Long): Long? {
    val navigatedAt = this[CalendarWidgetKeys.NAVIGATED_AT] ?: return null
    if (this[CalendarWidgetKeys.DISPLAYED_MONTH] == null) return null
    return (navigatedAt + CalendarWidgetDefaults.MONTH_RESET_MILLIS).takeIf { it > nowMillis && navigatedAt <= nowMillis }
}

/** The month the widget shows: the one the arrows moved to in the last few minutes, else the current month. */
internal fun Preferences.displayedMonth(
    today: LocalDate,
    nowMillis: Long = System.currentTimeMillis(),
): YearMonth {
    val stored = this[CalendarWidgetKeys.DISPLAYED_MONTH]
    return if (stored != null && monthResetMillis(nowMillis) != null) monthFromIndex(stored) else YearMonth.from(today)
}

internal fun YearMonth.toIndex(): Long = year * 12L + (monthValue - 1)

internal fun monthFromIndex(index: Long): YearMonth = YearMonth.of(Math.floorDiv(index, 12L).toInt(), Math.floorMod(index, 12L).toInt() + 1)

/** One event as a grid cell draws it. */
internal data class CalendarWidgetEvent(
    val eventId: Long,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    /** ARGB, or null to use the widget's text color. */
    val color: Int?,
)

/** The weeks of a month grid, each seven days long and starting on the locale's first day of the week. */
internal fun monthWeeks(
    month: YearMonth,
    firstDayOfWeek: DayOfWeek,
): List<List<LocalDate>> {
    val first = month.atDay(1).with(TemporalAdjusters.previousOrSame(firstDayOfWeek))
    val last = month.atEndOfMonth().with(TemporalAdjusters.nextOrSame(firstDayOfWeek.plus(6)))
    val days = generateSequence(first) { it.plusDays(1) }.takeWhile { !it.isAfter(last) }.toList()
    return days.chunked(7)
}

internal fun firstDayOfWeek(locale: Locale): DayOfWeek = WeekFields.of(locale).firstDayOfWeek

/**
 * Events on each day from [firstDay] through [lastDay]. An event shows on every day it covers;
 * all-day events come first. Empty without calendar permission. Blocking; call off the main thread.
 */
internal fun loadCalendarWidgetEvents(
    context: Context,
    firstDay: LocalDate,
    lastDay: LocalDate,
): Map<LocalDate, List<CalendarWidgetEvent>> =
    CalendarWidgetQueryMemo.get("range|$firstDay|$lastDay") { queryCalendarWidgetEvents(context, firstDay, lastDay) }

private fun queryCalendarWidgetEvents(
    context: Context,
    firstDay: LocalDate,
    lastDay: LocalDate,
): Map<LocalDate, List<CalendarWidgetEvent>> {
    val repository = CalendarRepository(context.applicationContext)
    val instances =
        runCatching { repository.getEventsBetween(firstDay, lastDay, CalendarWidgetDefaults.MAX_EVENTS) }
            .getOrDefault(emptyList())
    if (instances.isEmpty()) return emptyMap()
    val colors = repository.getEventDisplayColors(instances.mapTo(HashSet()) { it.eventId })
    val zone = ZoneId.systemDefault()
    val byDay = HashMap<LocalDate, MutableList<CalendarWidgetEvent>>()
    instances.forEach { instance ->
        val event =
            CalendarWidgetEvent(
                eventId = instance.eventId,
                title = instance.title,
                startMillis = instance.startMillis,
                endMillis = instance.endMillis,
                allDay = instance.allDay,
                color = colors[instance.eventId],
            )
        val startDay = Instant.ofEpochMilli(instance.startMillis).atZone(zone).toLocalDate()
        // The end is exclusive: an event ending at midnight doesn't reach the next day.
        val endDay =
            Instant
                .ofEpochMilli(maxOf(instance.startMillis, instance.endMillis - 1))
                .atZone(zone)
                .toLocalDate()
        var day = maxOf(startDay, firstDay)
        val last = minOf(endDay, lastDay)
        while (!day.isAfter(last)) {
            byDay.getOrPut(day) { mutableListOf() }.add(event)
            day = day.plusDays(1)
        }
    }
    return byDay.mapValues { (_, events) ->
        events.sortedWith(compareByDescending<CalendarWidgetEvent> { it.allDay || it.endMillis - it.startMillis >= DAY_MILLIS }.thenBy { it.startMillis })
    }
}

/**
 * Today's events that haven't ended yet, soonest first: all-day ones and those still running
 * included. Blocking; call off the main thread.
 */
internal fun loadTodayCalendarWidgetEvents(
    context: Context,
    today: LocalDate,
    nowMillis: Long = System.currentTimeMillis(),
): List<CalendarWidgetEvent> =
    CalendarWidgetQueryMemo.get("today|$today|${nowMillis / 60_000L}") { queryTodayCalendarWidgetEvents(context, today, nowMillis) }

private fun queryTodayCalendarWidgetEvents(
    context: Context,
    today: LocalDate,
    nowMillis: Long,
): List<CalendarWidgetEvent> {
    val repository = CalendarRepository(context.applicationContext)
    val remaining =
        runCatching { repository.getEventsBetween(today, today, CalendarWidgetDefaults.MAX_EVENTS) }
            .getOrDefault(emptyList())
            .filter { it.endMillis > nowMillis || it.startMillis >= nowMillis }
            .distinctBy { it.eventId to it.startMillis }
    if (remaining.isEmpty()) return emptyList()
    val colors = repository.getEventDisplayColors(remaining.mapTo(HashSet()) { it.eventId })
    return remaining.map {
        CalendarWidgetEvent(it.eventId, it.title, it.startMillis, it.endMillis, it.allDay, colors[it.eventId])
    }
}

private const val DAY_MILLIS = 24L * 60L * 60L * 1000L

/**
 * The widget draws every one of its prepared sizes in one pass, each asking for the same events;
 * this answers repeats from the first query for a moment instead of querying again per size.
 */
private object CalendarWidgetQueryMemo {
    /** Shorter than the 2s calendar-change debounce, so a redraw after a change always queries afresh. */
    private const val TTL_MILLIS = 1_500L
    private val entries = HashMap<String, Pair<Long, Any>>()

    @Suppress("UNCHECKED_CAST")
    @Synchronized
    fun <T : Any> get(
        key: String,
        load: () -> T,
    ): T {
        val now = android.os.SystemClock.elapsedRealtime()
        entries.entries.removeAll { now - it.value.first > TTL_MILLIS }
        entries[key]?.let { return it.second as T }
        return load().also { entries[key] = now to it }
    }
}
