package com.tk.quicksearch.app.startup

import android.os.Build
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import com.tk.quicksearch.BuildConfig
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight trace markers used to measure user-visible startup readiness milestones. Each marker
 * is also timed from the latest surface's onCreate; release builds log the ones that land late so
 * slow-startup reports from user devices show which milestone was delayed.
 */
object StartupTrace {
    private const val TAG = "QuickSearchStartup"
    private const val SLOW_MILESTONE_MILLIS = 1_000L

    @Volatile private var surfaceName: String? = null
    @Volatile private var surfaceStartElapsedMillis = 0L
    private val loggedMarks = ConcurrentHashMap.newKeySet<String>()

    /**
     * Async spans from a surface's onCreate to a milestone mark, so the macrobenchmark can report
     * launch-to-milestone durations with TraceSectionMetric. Keyed by the mark that ends each span.
     */
    private val launchSpans =
        mapOf(
            "QS.Home.KeyboardVisible" to "QS.Launch.ToKeyboardVisible",
            "QS.Home.KeyboardSettled" to "QS.Launch.ToKeyboardSettled",
            "QS.Home.SearchFieldFocused" to "QS.Launch.ToSearchFieldFocused",
            "QS.Home.AppGridComposed" to "QS.Launch.ToAppGridComposed",
        )
    private val openLaunchSpans = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var launchSpanCookie = 0

    /** Starts timing milestones for a newly created search surface. */
    fun beginSurface(name: String) {
        surfaceName = name
        surfaceStartElapsedMillis = SystemClock.elapsedRealtime()
        loggedMarks.clear()
        beginLaunchSpans()
    }

    /** Runs [block] inside a trace section named [name]. */
    inline fun <T> section(name: String, block: () -> T): T {
        Trace.beginSection(name)
        try {
            return block()
        } finally {
            Trace.endSection()
        }
    }

    fun mark(name: String) {
        Trace.beginSection(name)
        Trace.endSection()
        endLaunchSpan(name)
        logMilestone(name)
    }

    private fun beginLaunchSpans() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val cookie = ++launchSpanCookie
        launchSpans.values.forEach { span ->
            if (openLaunchSpans.remove(span)) Trace.endAsyncSection(span, cookie - 1)
            Trace.beginAsyncSection(span, cookie)
            openLaunchSpans.add(span)
        }
    }

    private fun endLaunchSpan(markName: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val span = launchSpans[markName] ?: return
        if (openLaunchSpans.remove(span)) Trace.endAsyncSection(span, launchSpanCookie)
    }

    private fun logMilestone(name: String) {
        val surface = surfaceName ?: return
        // Only the first time per surface: later marks come from re-renders, not startup.
        if (!loggedMarks.add(name)) return
        val sinceStartMillis = SystemClock.elapsedRealtime() - surfaceStartElapsedMillis
        val message = "$name at +${sinceStartMillis}ms since $surface onCreate"
        if (sinceStartMillis >= SLOW_MILESTONE_MILLIS) {
            Log.w(TAG, "Slow startup milestone: $message")
        } else if (BuildConfig.DEBUG) {
            Log.d(TAG, message)
        }
    }
}
