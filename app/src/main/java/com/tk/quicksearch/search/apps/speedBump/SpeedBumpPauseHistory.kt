package com.tk.quicksearch.search.apps.speedBump

import java.time.LocalDate

/** Stores how many times an app was paused on a given day. */
internal object SpeedBumpPauseHistory {
    fun encode(day: LocalDate, count: Int): String = "${day.toEpochDay()}:$count"

    /** The stored count if it belongs to [day], otherwise 0. */
    fun countOn(day: LocalDate, stored: String?): Int {
        val (storedDay, count) = stored?.split(":")?.takeIf { it.size == 2 } ?: return 0
        return if (storedDay.toLongOrNull() == day.toEpochDay()) count.toIntOrNull() ?: 0 else 0
    }
}
