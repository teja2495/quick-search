package com.tk.quicksearch.search.apps.speedBump

import java.time.LocalDate

/**
 * Per-day pause counts and the extra wait they add. The first few pauses of an app each
 * day are immediate; later ones need a wait, so pausing stays possible but stops being a reflex.
 */
internal object SpeedBumpPauseHistory {
    private const val ImmediatePausesPerDay = 3
    private const val RepeatWaitMillis = 30_000L

    /** How long to wait before another pause, given the app was already paused [pausesToday] times. */
    fun waitMillis(pausesToday: Int): Long =
        if (pausesToday < ImmediatePausesPerDay) 0L else RepeatWaitMillis

    fun encode(day: LocalDate, count: Int): String = "${day.toEpochDay()}:$count"

    /** The stored count if it belongs to [day], otherwise 0. */
    fun countOn(day: LocalDate, stored: String?): Int {
        val (storedDay, count) = stored?.split(":")?.takeIf { it.size == 2 } ?: return 0
        return if (storedDay.toLongOrNull() == day.toEpochDay()) count.toIntOrNull() ?: 0 else 0
    }
}
