package com.tk.quicksearch.search.nudge

/** Picks the nudge to show from what applies now and when each one was last answered. */
internal object NudgePolicy {
    const val QUIET_DAYS = 1
    private const val DAY_IN_MILLIS = 24 * 60 * 60 * 1000L

    /** [lastAnsweredAt] returns 0 for a nudge the user has never answered. */
    fun resolve(
        now: Long,
        lastAnsweredAt: (Nudge) -> Long,
        isCompleted: (Nudge) -> Boolean,
        isEligible: (Nudge) -> Boolean,
    ): Nudge? {
        val lastAnyAnsweredAt = Nudge.entries.maxOf(lastAnsweredAt)
        return Nudge.entries.firstOrNull { nudge ->
            !isCompleted(nudge) &&
                hasPassed(lastAnsweredAt(nudge), nudge.cooldownDays, now) &&
                (!nudge.isInvitation || hasPassed(lastAnyAnsweredAt, QUIET_DAYS, now)) &&
                isEligible(nudge)
        }
    }

    fun hasPassed(
        since: Long,
        days: Int,
        now: Long,
    ): Boolean = since == 0L || now - since >= days * DAY_IN_MILLIS
}
