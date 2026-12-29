package com.tk.quicksearch.routines

import android.os.Parcelable
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import kotlinx.parcelize.Parcelize
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Search results Home shows At a Glance while every condition the user set holds: a time of day, days
 * of the week or one date, and a place. Unset conditions always hold, but at least one must be set.
 */
@Parcelize
internal data class Routine(
    val id: Int = 0,
    val name: String = "",
    val time: RoutineTime? = null,
    /** Empty for any day. Not used together with [date]. */
    val days: Set<DayOfWeek> = emptySet(),
    val date: LocalDate? = null,
    val place: RoutinePlace? = null,
    val items: List<CustomWidgetButtonAction> = emptyList(),
) : Parcelable {
    val hasCondition: Boolean get() = time != null || days.isNotEmpty() || date != null || place != null

    val isComplete: Boolean get() = name.isNotBlank() && hasCondition && items.isNotEmpty()

    /** Whether the time and date conditions hold at [now]. Being at [place] is checked separately. */
    fun isDue(now: LocalDateTime): Boolean {
        val timeNow = now.toLocalTime()
        if (time != null && timeNow !in time) return false
        // After midnight, an overnight period still belongs to the day it started on.
        val day = if (time?.startedYesterday(timeNow) == true) now.toLocalDate().minusDays(1) else now.toLocalDate()
        return (days.isEmpty() || day.dayOfWeek in days) && (date == null || day == date)
    }
}

/** From [start] up to [end]. It runs past midnight when [end] isn't later, so equal times mean a whole day. */
@Parcelize
internal data class RoutineTime(
    val start: LocalTime,
    val end: LocalTime,
) : Parcelable {
    private val isOvernight: Boolean get() = end <= start

    operator fun contains(time: LocalTime): Boolean = if (isOvernight) time >= start || time < end else time >= start && time < end

    fun startedYesterday(time: LocalTime): Boolean = isOvernight && time < end
}

@Parcelize
internal data class RoutinePlace(
    val label: String,
    val area: LocationArea,
) : Parcelable
