package com.tk.quicksearch.search.nudge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NudgePolicyTest {
    private val day = 24 * 60 * 60 * 1000L
    private val now = 1_000 * day

    private fun resolve(
        eligible: Set<Nudge>,
        answeredDaysAgo: Map<Nudge, Int> = emptyMap(),
        completed: Set<Nudge> = emptySet(),
    ): Nudge? =
        NudgePolicy.resolve(
            now = now,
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
    fun everyNudgeHasItsOwnPreferenceKey() {
        assertEquals(Nudge.entries.size, Nudge.entries.map { it.lastAnsweredKey }.toSet().size)
    }
}
