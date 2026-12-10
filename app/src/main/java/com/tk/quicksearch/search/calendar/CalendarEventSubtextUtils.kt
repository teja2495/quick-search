package com.tk.quicksearch.search.calendar

import android.content.res.Resources
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.shared.time.RelativeTimeFormatter
import com.tk.quicksearch.shared.time.RelativeTimeStrings
import com.tk.quicksearch.shared.time.RelativeTimeUnit
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private const val MILLIS_PER_MINUTE = 60_000L

/**
 * Shared date/time formatters hoisted above row loops so [DateFormat.getTimeFormat] (which reads
 * system 12/24h settings and allocates a formatter) isn't called per row or per keystroke.
 */
class CalendarDateTimeFormatters internal constructor(
    internal val dateFormat: SimpleDateFormat,
    internal val timeFormat: java.text.DateFormat,
)

@Composable
fun rememberCalendarDateTimeFormatters(): CalendarDateTimeFormatters {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val resumeRefreshKey = rememberResumeRefreshKey()
    val timeZoneId = TimeZone.getDefault().id
    return remember(context, configuration, resumeRefreshKey, timeZoneId) {
        val locale = configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
        CalendarDateTimeFormatters(
            dateFormat = SimpleDateFormat("EEE, MMM d", locale),
            timeFormat = DateFormat.getTimeFormat(context),
        )
    }
}

@Composable
fun calendarHomeScheduleLabel(
    event: CalendarEventInfo,
    nowMillis: Long = System.currentTimeMillis(),
    formatters: CalendarDateTimeFormatters = rememberCalendarDateTimeFormatters(),
): String {
    if (event.allDay) return stringResource(R.string.calendar_relative_today)
    val startTimeText = remember(event.startMillis, formatters) { formatters.timeFormat.format(Date(event.startMillis)) }
    if (nowMillis in event.startMillis..event.endMillis) {
        return "$startTimeText • ${stringResource(R.string.calendar_relative_now)}"
    }

    return "$startTimeText • ${calendarRelativeTimeLabel(event.startMillis, nowMillis)}"
}

fun isCalendarEventCurrentlyRelevant(
    event: CalendarEventInfo,
    nowMillis: Long = System.currentTimeMillis(),
): Boolean =
    !event.allDay &&
        nowMillis in (event.startMillis - (15L * MILLIS_PER_MINUTE))..event.endMillis

internal enum class CalendarRecurrenceFrequency(
    @StringRes val repeatsSingularResId: Int,
    val repeatsPluralResId: Int,
) {
    DAILY(
        repeatsSingularResId = R.string.calendar_repeats_daily,
        repeatsPluralResId = R.plurals.calendar_repeats_every_days,
    ),
    WEEKLY(
        repeatsSingularResId = R.string.calendar_repeats_weekly,
        repeatsPluralResId = R.plurals.calendar_repeats_every_weeks,
    ),
    MONTHLY(
        repeatsSingularResId = R.string.calendar_repeats_monthly,
        repeatsPluralResId = R.plurals.calendar_repeats_every_months,
    ),
    YEARLY(
        repeatsSingularResId = R.string.calendar_repeats_yearly,
        repeatsPluralResId = R.plurals.calendar_repeats_every_years,
    ),
}

internal data class CalendarRecurrenceInfo(
    val frequency: CalendarRecurrenceFrequency,
    val interval: Int,
)

/** Returns the full day-of-week name (e.g. "Monday") for the given epoch millis. */
fun getDayOfWeekName(millis: Long): String {
    val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    return date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
}

/** Returns a formatted absolute date string (e.g. "20th March, 2024") for the given epoch millis. */
fun formatAbsoluteDate(millis: Long): String {
    val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    val month = date.month.getDisplayName(TextStyle.FULL, Locale.getDefault())
    val day = date.dayOfMonth
    val suffix = when {
        day in 11..13 -> "th"
        day % 10 == 1 -> "st"
        day % 10 == 2 -> "nd"
        day % 10 == 3 -> "rd"
        else -> "th"
    }
    return "${day}${suffix} ${month}, ${date.year}"
}

@Composable
fun formatCalendarEventDate(
    event: CalendarEventInfo,
    formatters: CalendarDateTimeFormatters = rememberCalendarDateTimeFormatters(),
): String =
    remember(event.startMillis, event.allDay, formatters) {
        val date = Date(event.startMillis)
        val dateText = formatters.dateFormat.format(date)
        if (event.allDay) {
            dateText
        } else {
            "$dateText • ${formatters.timeFormat.format(date)}"
        }
    }

@Composable
fun calendarRecurrenceLabel(
    recurrenceRule: String?,
    instanceCount: Int = 1,
): String? {
    val recurrenceInfo = remember(recurrenceRule) { parseRecurrenceRule(recurrenceRule) }
    if (recurrenceInfo == null) {
        return if (instanceCount > 1) {
            stringResource(R.string.calendar_repeats_generic)
        } else {
            null
        }
    }

    val interval = recurrenceInfo.interval.coerceAtLeast(1)
    if (interval == 1) {
        return stringResource(recurrenceInfo.frequency.repeatsSingularResId)
    }

    return pluralStringResource(
        recurrenceInfo.frequency.repeatsPluralResId,
        interval,
        interval,
    )
}

/** A time-less date: "Today", "Tomorrow", "in 1 month 4 days". */
@Composable
fun calendarRelativeDateLabel(
    eventStartMillis: Long,
    nowMillis: Long = System.currentTimeMillis(),
): String = calendarRelativeDateLabel(eventStartMillis, isAllDay = true, nowMillis)

/** An event: "Now" while it runs, otherwise as for its start. */
@Composable
fun calendarRelativeDateLabel(
    event: CalendarEventInfo,
    nowMillis: Long = System.currentTimeMillis(),
): String = calendarRelativeDateLabel(event.startMillis, event.allDay, nowMillis, endMillis = event.endMillis)

/**
 * The shared relative label ([RelativeTimeFormatter]) in this app's translated strings: minutes or
 * hours for timed items that are today or a few hours away, otherwise "Today", "Tomorrow",
 * "Yesterday", or days, months and years.
 */
@Composable
fun calendarRelativeDateLabel(
    eventStartMillis: Long,
    isAllDay: Boolean,
    nowMillis: Long = System.currentTimeMillis(),
    endMillis: Long? = null,
): String {
    // Read so the label follows locale and timezone changes, as stringResource does.
    val configuration = LocalConfiguration.current
    val resources = LocalContext.current.resources
    val timeZoneId = TimeZone.getDefault().id
    val nowMinute = nowMillis / MILLIS_PER_MINUTE
    return remember(eventStartMillis, isAllDay, endMillis, nowMinute, configuration, timeZoneId) {
        RelativeTimeFormatter.label(
            date = Instant.ofEpochMilli(eventStartMillis),
            hasTime = !isAllDay,
            now = Instant.ofEpochMilli(nowMillis),
            endDate = endMillis?.let(Instant::ofEpochMilli),
            strings = ResourceRelativeTimeStrings(resources),
        )
    }
}

@Composable
internal fun calendarRelativeTimeLabel(
    eventStartMillis: Long,
    nowMillis: Long,
): String {
    // Read so the label follows locale changes, as stringResource does.
    val configuration = LocalConfiguration.current
    val resources = LocalContext.current.resources
    val nowMinute = nowMillis / MILLIS_PER_MINUTE
    return remember(eventStartMillis, nowMinute, configuration) {
        calendarRelativeTimeLabel(resources, eventStartMillis, nowMillis)
    }
}

/** "Now", "in 5 minutes" or "2 hours ago": whole minutes, or whole hours from an hour away. */
internal fun calendarRelativeTimeLabel(
    resources: Resources,
    eventStartMillis: Long,
    nowMillis: Long,
): String =
    RelativeTimeFormatter.format(
        RelativeTimeFormatter.timeDistance(Instant.ofEpochMilli(eventStartMillis), Instant.ofEpochMilli(nowMillis)),
        ResourceRelativeTimeStrings(resources),
    )

/** The shared relative-time wording, read from this app's translated resources. */
internal class ResourceRelativeTimeStrings(private val resources: Resources) : RelativeTimeStrings {
    override val now: String get() = resources.getString(R.string.calendar_relative_now)
    override val today: String get() = resources.getString(R.string.calendar_relative_today)
    override val tomorrow: String get() = resources.getString(R.string.calendar_relative_tomorrow)
    override val yesterday: String get() = resources.getString(R.string.calendar_relative_yesterday)

    override fun unit(value: Int, unit: RelativeTimeUnit): String =
        resources.getQuantityString(
            when (unit) {
                RelativeTimeUnit.Minute -> R.plurals.calendar_relative_minutes
                RelativeTimeUnit.Hour -> R.plurals.calendar_relative_hours
                RelativeTimeUnit.Day -> R.plurals.calendar_relative_days
                RelativeTimeUnit.Month -> R.plurals.calendar_relative_months
                RelativeTimeUnit.Year -> R.plurals.calendar_relative_years
            },
            value,
            value,
        )

    override fun future(duration: String): String = resources.getString(R.string.calendar_relative_in_format, duration)

    override fun past(duration: String): String = resources.getString(R.string.calendar_relative_ago_format, duration)
}

internal fun parseRecurrenceRule(rule: String?): CalendarRecurrenceInfo? {
    if (rule.isNullOrBlank()) return null

    var frequency: CalendarRecurrenceFrequency? = null
    var interval = 1
    var start = 0
    val length = rule.length
    while (start < length) {
        val nextSemi = rule.indexOf(';', start)
        val end = if (nextSemi < 0) length else nextSemi
        val eq = rule.indexOf('=', start)
        if (eq in (start + 1) until end) {
            val key = rule.substring(start, eq).trim()
            if (key.equals("FREQ", ignoreCase = true)) {
                val value = rule.substring(eq + 1, end).trim()
                frequency =
                    when {
                        value.equals("DAILY", ignoreCase = true) -> CalendarRecurrenceFrequency.DAILY
                        value.equals("WEEKLY", ignoreCase = true) -> CalendarRecurrenceFrequency.WEEKLY
                        value.equals("MONTHLY", ignoreCase = true) -> CalendarRecurrenceFrequency.MONTHLY
                        value.equals("YEARLY", ignoreCase = true) -> CalendarRecurrenceFrequency.YEARLY
                        else -> null
                    }
            } else if (key.equals("INTERVAL", ignoreCase = true)) {
                interval = rule.substring(eq + 1, end).trim().toIntOrNull() ?: 1
            }
        }
        start = end + 1
    }

    val resolvedFrequency = frequency ?: return null
    return CalendarRecurrenceInfo(frequency = resolvedFrequency, interval = interval)
}
