package com.tk.quicksearch.search.data

import com.tk.quicksearch.search.data.preferences.AppLaunchStats
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemAppUsageTest {
    @Test
    fun systemUsageReplacesInAppLaunchesInOwnProfile() {
        val merged =
            mergeSystemUsage(
                systemStats = mapOf("a" to AppLaunchStats(100L, 40)),
                inAppStats = mapOf("a" to AppLaunchStats(200L, 3), "b" to AppLaunchStats(50L, 1)),
            )

        assertEquals(mapOf("a" to AppLaunchStats(100L, 40)), merged)
    }

    @Test
    fun otherProfileAppsKeepInAppLaunches() {
        val merged =
            mergeSystemUsage(
                systemStats = mapOf("a" to AppLaunchStats(100L, 40)),
                inAppStats = mapOf("a:10" to AppLaunchStats(70L, 2)),
            )

        assertEquals(AppLaunchStats(100L, 40), merged["a"])
        assertEquals(AppLaunchStats(70L, 2), merged["a:10"])
    }

    @Test
    fun missingSystemLaunchCountFallsBackToInAppCount() {
        val merged =
            mergeSystemUsage(
                systemStats = mapOf("a" to AppLaunchStats(100L, 0), "b" to AppLaunchStats(90L, 0)),
                inAppStats = mapOf("a" to AppLaunchStats(80L, 3)),
            )

        assertEquals(AppLaunchStats(100L, 3), merged["a"])
        assertEquals(AppLaunchStats(90L, 0), merged["b"])
    }

    @Test
    fun newerEventsMoveLastUsedForwardAndKeepCounts() {
        val updated =
            withLastUsedTimes(
                stats = mapOf("a" to AppLaunchStats(100L, 5), "b" to AppLaunchStats(300L, 2)),
                lastUsedByPackage = mapOf("a" to 200L, "b" to 250L, "c" to 400L),
            )

        assertEquals(
            mapOf("a" to AppLaunchStats(200L, 5), "b" to AppLaunchStats(300L, 2), "c" to AppLaunchStats(400L, 0)),
            updated,
        )
    }
}
