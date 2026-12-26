package com.tk.quicksearch.search.nudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NudgePolicyTest {
    private val day = 24 * 60 * 60 * 1000L
    private val now = 1_000 * day

    private fun resolve(
        eligible: Set<Nudge>,
        answeredDaysAgo: Map<Nudge, Int> = emptyMap(),
        completed: Set<Nudge> = emptySet(),
        daysUsed: Int = 900,
        appLaunches: Int = 900,
        reviewedDaysAgo: Int? = null,
    ): Nudge? =
        NudgePolicy.resolve(
            now = now,
            usage = AppUsage(firstOpenedAt = now - daysUsed * day, appLaunchCount = appLaunches),
            lastInAppReviewRequestedAt = reviewedDaysAgo?.let { now - it * day } ?: 0L,
            lastAnsweredAt = { nudge -> answeredDaysAgo[nudge]?.let { now - it * day } ?: 0L },
            isCompleted = { it in completed },
            isEligible = { it in eligible },
        )

    @Test
    fun showsNothingWhenNothingApplies() {
        assertNull(resolve(emptySet()))
    }

    @Test
    fun showsTheHighestPriorityNudge() {
        assertEquals(Nudge.UPDATE_READY, resolve(Nudge.entries.toSet()))
        assertEquals(Nudge.UPDATE_AVAILABLE, resolve(setOf(Nudge.RATE_APP, Nudge.UPDATE_AVAILABLE)))
    }

    @Test
    fun answeredNudgeWaitsOutItsCooldown() {
        val rate = setOf(Nudge.RATE_APP)
        assertNull(resolve(rate, mapOf(Nudge.RATE_APP to 89)))
        assertEquals(Nudge.RATE_APP, resolve(rate, mapOf(Nudge.RATE_APP to 90)))
        val update = setOf(Nudge.UPDATE_AVAILABLE)
        assertNull(resolve(update, mapOf(Nudge.UPDATE_AVAILABLE to 3)))
        assertEquals(Nudge.UPDATE_AVAILABLE, resolve(update, mapOf(Nudge.UPDATE_AVAILABLE to 4)))
    }

    @Test
    fun invitationDoesNotFollowRightAfterAnotherNudge() {
        val both = setOf(Nudge.UPDATE_AVAILABLE, Nudge.RATE_APP)
        assertNull(resolve(both, mapOf(Nudge.UPDATE_AVAILABLE to 0)))
        assertEquals(Nudge.RATE_APP, resolve(both, mapOf(Nudge.UPDATE_AVAILABLE to 1)))
    }

    @Test
    fun completedNudgeNeverComesBack() {
        val rate = setOf(Nudge.RATE_APP)
        assertNull(resolve(rate, mapOf(Nudge.RATE_APP to 900), completed = rate))
    }

    @Test
    fun redditWaitsBehindRatingAndItsOwnCooldown() {
        val reddit = setOf(Nudge.FOLLOW_ON_REDDIT)
        assertEquals(Nudge.RATE_APP, resolve(reddit + Nudge.RATE_APP))
        assertNull(resolve(reddit, mapOf(Nudge.FOLLOW_ON_REDDIT to 29)))
        assertEquals(Nudge.FOLLOW_ON_REDDIT, resolve(reddit, mapOf(Nudge.FOLLOW_ON_REDDIT to 30)))
    }

    @Test
    fun updatesIgnoreTheQuietPeriod() {
        assertEquals(
            Nudge.UPDATE_AVAILABLE,
            resolve(setOf(Nudge.UPDATE_AVAILABLE), mapOf(Nudge.RATE_APP to 0)),
        )
    }

    @Test
    fun invitationsKeepAWeekApart() {
        val reddit = setOf(Nudge.FOLLOW_ON_REDDIT)
        assertNull(resolve(reddit, mapOf(Nudge.DISCOVER_FEATURES to 6)))
        assertEquals(Nudge.FOLLOW_ON_REDDIT, resolve(reddit, mapOf(Nudge.DISCOVER_FEATURES to 7)))
        assertNull(resolve(reddit, reviewedDaysAgo = 6))
        assertEquals(Nudge.FOLLOW_ON_REDDIT, resolve(reddit, reviewedDaysAgo = 7))
    }

    @Test
    fun invitationWaitsForEnoughUse() {
        val features = setOf(Nudge.DISCOVER_FEATURES)
        assertNull(resolve(features, daysUsed = 2))
        assertNull(resolve(features, appLaunches = 4))
        assertEquals(Nudge.DISCOVER_FEATURES, resolve(features, daysUsed = 3, appLaunches = 5))
        assertEquals(
            Nudge.UPDATE_AVAILABLE,
            resolve(setOf(Nudge.UPDATE_AVAILABLE), daysUsed = 0, appLaunches = 0),
        )
    }

    @Test
    fun unknownFirstOpenIsNotEnoughUse() {
        val usage = AppUsage(firstOpenedAt = 0L, appLaunchCount = 900)
        assertFalse(NudgePolicy.hasUsedAppEnough(Nudge.DISCOVER_FEATURES, usage, now))
    }

    @Test
    fun featuresComeBeforeRatingAndReddit() {
        assertEquals(Nudge.DISCOVER_FEATURES, resolve(Nudge.entries.filter { it.isInvitation }.toSet()))
    }

    @Test
    fun nudgeIsIgnoredOnceItsLastDayEnds() {
        fun isIgnored(daysShown: Int, lastShownDay: Long, nudge: Nudge = Nudge.DISCOVER_FEATURES) =
            NudgePolicy.isIgnored(nudge, daysShown, lastShownDay, today = 100L)
        assertFalse(isIgnored(daysShown = 4, lastShownDay = 99L))
        assertFalse(isIgnored(daysShown = 5, lastShownDay = 100L))
        assertTrue(isIgnored(daysShown = 5, lastShownDay = 99L))
        // Home was still open from the day before, so the card showed again before the check ran.
        assertTrue(isIgnored(daysShown = 6, lastShownDay = 100L))
        assertFalse(isIgnored(daysShown = 50, lastShownDay = 99L, nudge = Nudge.UPDATE_AVAILABLE))
    }

    @Test
    fun everyInvitationLeavesWhenIgnored() {
        Nudge.entries.filter { it.isInvitation }.forEach { nudge ->
            assertTrue(nudge.name, NudgePolicy.isIgnored(nudge, daysShown = 5, lastShownDay = 99L, today = 100L))
        }
    }

    @Test
    fun dismissedRestartWaitsADay() {
        val ready = setOf(Nudge.UPDATE_READY)
        assertNull(resolve(ready, mapOf(Nudge.UPDATE_READY to 0)))
        assertEquals(Nudge.UPDATE_READY, resolve(ready, mapOf(Nudge.UPDATE_READY to 1)))
    }

    @Test
    fun everyNudgeHasItsOwnPreferenceKey() {
        assertEquals(Nudge.entries.size, Nudge.entries.map { it.lastAnsweredKey }.toSet().size)
    }
}
