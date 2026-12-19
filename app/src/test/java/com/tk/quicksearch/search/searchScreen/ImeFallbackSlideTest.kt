package com.tk.quicksearch.search.searchScreen

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ImeFallbackSlideTest {
    private val reports = ImeFrameReports()
    private val slide = ImeFallbackSlide(reports)
    private var live = 0

    private fun TestScope.clock() = object : MonotonicFrameClock {
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            delay(16)
            return onFrame(testScheduler.currentTime * 1_000_000)
        }
    }

    private fun TestScope.follow(target: Int) = launch(clock()) { slide.follow(target) { live } }

    private fun TestScope.advance(millis: Long) {
        advanceTimeBy(millis)
        runCurrent()
    }

    @Test
    fun leavesReportedKeyboardAlone() = runTest {
        val job = follow(1000)
        advance(33)
        live = 200
        advance(500)
        assertNull(slide.bottom)
        assertEquals(true, reports.works)
        assertTrue(job.isCompleted)
    }

    @Test
    fun slidesWhenNothingIsReported() = runTest {
        val job = follow(1000)
        advance(60)
        assertNull(slide.bottom)
        advance(120)
        assertTrue(slide.bottom!! in 1..999)
        // Holds at the target until the reported height catches up.
        advance(700)
        assertEquals(1000, slide.bottom)
        live = 1000
        advance(40)
        assertNull(slide.bottom)
        assertTrue(job.isCompleted)
        assertEquals(false, reports.works)
    }

    @Test
    fun finishesItsSlideWhenTheHeightJumpsFirst() = runTest {
        reports.works = false
        follow(1000)
        advance(60)
        live = 1000
        advance(17)
        assertTrue(slide.bottom!! in 1..999)
        assertEquals(false, reports.works)
        advance(1000)
        assertNull(slide.bottom)
    }

    @Test
    fun lateReportEndsTheFallback() = runTest {
        reports.works = false
        follow(1000)
        advance(60)
        live = 300
        advance(17)
        assertNull(slide.bottom)
        assertEquals(true, reports.works)
    }

    @Test
    fun newTargetContinuesFromTheCurrentPosition() = runTest {
        reports.works = false
        val opening = follow(1000)
        advance(60)
        val reached = slide.bottom!!
        opening.cancel()
        follow(0)
        advance(33)
        assertTrue(slide.bottom!! in 1..reached)
        advance(1000)
        assertNull(slide.bottom)
    }

    @Test
    fun unchangedKeyboardNeedsNoSlide() = runTest {
        live = 1000
        assertTrue(follow(1000).also { runCurrent() }.isCompleted)
        assertNull(slide.bottom)
        assertNull(reports.works)
    }
}
