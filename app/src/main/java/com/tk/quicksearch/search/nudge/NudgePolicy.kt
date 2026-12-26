package com.tk.quicksearch.search.nudge

/** How much the app has been used. [firstOpenedAt] is 0 when unknown. */
internal data class AppUsage(
    val firstOpenedAt: Long,
    val appLaunchCount: Int,
)

/** Picks the nudge to show from what applies now, app usage, and when each one was last answered. */
internal object NudgePolicy {
    const val QUIET_DAYS = 1
    const val INVITATION_GAP_DAYS = 7
    private const val DAY_IN_MILLIS = 24 * 60 * 60 * 1000L

    /**
     * [lastAnsweredAt] returns 0 for a nudge the user has never answered, and
     * [lastInAppReviewRequestedAt] is 0 if the review sheet was never requested.
     */
    fun resolve(
        now: Long,
        usage: AppUsage,
        lastInAppReviewRequestedAt: Long,
        lastAnsweredAt: (Nudge) -> Long,
        isCompleted: (Nudge) -> Boolean,
        isEligible: (Nudge) -> Boolean,
    ): Nudge? {
        val lastAnyAnsweredAt = Nudge.entries.maxOf(lastAnsweredAt)
        val lastInvitationAt = maxOf(lastInAppReviewRequestedAt, lastInvitationAnsweredAt(lastAnsweredAt))
        val canInvite =
            hasPassed(lastAnyAnsweredAt, QUIET_DAYS, now) &&
                hasPassed(lastInvitationAt, INVITATION_GAP_DAYS, now)
        return Nudge.entries.firstOrNull { nudge ->
            !isCompleted(nudge) &&
                hasPassed(lastAnsweredAt(nudge), nudge.cooldownDays, now) &&
                (!nudge.isInvitation || canInvite) &&
                hasUsedAppEnough(nudge, usage, now) &&
                isEligible(nudge)
        }
    }

    fun lastInvitationAnsweredAt(lastAnsweredAt: (Nudge) -> Long): Long =
        Nudge.entries.filter { it.isInvitation }.maxOf(lastAnsweredAt)

    fun hasUsedAppEnough(
        nudge: Nudge,
        usage: AppUsage,
        now: Long,
    ): Boolean =
        usage.appLaunchCount >= nudge.minAppLaunches &&
            (nudge.minDaysUsed == 0 ||
                (usage.firstOpenedAt != 0L && hasPassed(usage.firstOpenedAt, nudge.minDaysUsed, now)))

    /** Whether [nudge] has had all its days on Home without an answer. Its last day runs to midnight. */
    fun isIgnored(
        nudge: Nudge,
        daysShown: Int,
        lastShownDay: Long,
        today: Long,
    ): Boolean {
        val maxDaysShown = nudge.maxDaysShown ?: return false
        return daysShown > maxDaysShown || (daysShown == maxDaysShown && lastShownDay != today)
    }

    fun hasPassed(
        since: Long,
        days: Int,
        now: Long,
    ): Boolean = since == 0L || now - since >= days * DAY_IN_MILLIS
}
