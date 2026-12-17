package com.tk.quicksearch.search.models

import com.tk.quicksearch.shared.time.ScheduleRepeat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * A reminder created in Quick Search. The date and optional time are stored as wall-clock values so a
 * reminder keeps its local time when the time zone changes; [dueMillis] resolves them in the current zone.
 */
data class ReminderInfo(
    val reminderId: Long,
    val title: String,
    val date: LocalDate,
    /** Minutes after midnight, or null when the reminder has no time. */
    val timeMinutes: Int?,
    val isDone: Boolean = false,
    val isDismissedFromHome: Boolean = false,
    /** The local day on which this reminder was dismissed from the Home card. */
    val dismissedFromHomeDate: LocalDate? = null,
    /** How often the reminder comes back; marking a repeating reminder done moves it to its next date. */
    val repeat: ScheduleRepeat? = null,
    /** Plays the device ringtone, until the notification is dismissed or opened, when the reminder is due. */
    val playRingtone: Boolean = false,
    /** Set when this stands in for a Noted task in a reminders list; never saved. */
    val notedItem: NotedItem? = null,
) {
    val hasTime: Boolean get() = timeMinutes != null

    val dueMillis: Long
        get() = dueMillis(ZoneId.systemDefault())

    fun dueMillis(zoneId: ZoneId): Long =
        date.atTime(effectiveTime).atZone(zoneId).toInstant().toEpochMilli()

    /** Start of the reminder's day, used to show time-less reminders as all-day items. */
    val dayStartMillis: Long
        get() = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    /** Undone and past due; a reminder without a time is only overdue once its day has passed. */
    fun isOverdue(nowMillis: Long = System.currentTimeMillis()): Boolean =
        !isDone &&
            if (hasTime) {
                dueMillis < nowMillis
            } else {
                date.isBefore(Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).toLocalDate())
            }

    /** A Home dismissal lasts only for the local calendar day on which it was requested. */
    fun isDismissedFromHomeToday(nowMillis: Long = System.currentTimeMillis()): Boolean =
        dismissedFromHomeDate ==
            Instant.ofEpochMilli(nowMillis).atZone(ZoneId.systemDefault()).toLocalDate()

    private val effectiveTime: LocalTime
        get() = LocalTime.ofSecondOfDay((timeMinutes ?: DEFAULT_TIME_MINUTES) * 60L)

    companion object {
        /** Reminders without a time notify at 9:00 AM. */
        const val DEFAULT_TIME_MINUTES = 9 * 60
    }
}
