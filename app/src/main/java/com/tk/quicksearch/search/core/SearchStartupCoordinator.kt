package com.tk.quicksearch.search.core

import kotlinx.coroutines.CoroutineDispatcher
import android.os.SystemClock
import android.os.Trace
import com.tk.quicksearch.search.apps.AppSearchPerformanceLogger
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext

internal class SearchStartupCoordinator(
    private val scope: CoroutineScope,
    private val hasStartedStartupPhases: AtomicBoolean,
    private val updateStartupPhase: (StartupPhase) -> Unit,
    private val shouldReserveKeyboardStartupWindow: () -> Boolean,
    private val loadCacheAndMinimalPrefsBlock: suspend () -> Unit,
    private val loadRemainingStartupPreferencesBlock: suspend () -> Unit,
    private val launchDeferredInitializationBlock: () -> Unit,
    /** Pure IO prefetch launched after phase 1 so it overlaps with the keyboard slide-in window. */
    private val onStartBackgroundPrefetchBlock: () -> Unit = {},
    /** Main thread, once the keyboard has settled (or right after phase 1 without one). */
    private val onKeyboardWindowEndBlock: () -> Unit = {},
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val elapsedRealtimeProvider: () -> Long = SystemClock::elapsedRealtime,
    private val beginTrace: (String) -> Unit = Trace::beginSection,
    private val endTrace: () -> Unit = Trace::endSection,
    private val log: (() -> String) -> Unit = AppSearchPerformanceLogger::log,
) {
    private companion object {
        /** Cap on waiting for the keyboard to reach full height, so a slow IME can't stall startup. */
        const val KeyboardStartupMaxWaitMs = 600L
    }

    private val startupKeyboardVisible = CompletableDeferred<Unit>()

    fun notifyStartupKeyboardVisible() {
        startupKeyboardVisible.complete(Unit)
    }

    fun startStartupPhases() {
        if (!hasStartedStartupPhases.compareAndSet(false, true)) return

        scope.launch(Dispatchers.Main.immediate) {
            val startedAtMs = elapsedRealtimeProvider()
            log { "startupPinned phase1Start" }
            updateStartupPhase(StartupPhase.PHASE_1_CACHE_PREFS)
            beginTrace("QS.Startup.Phase1.CachePrefs")
            try {
                withContext(ioDispatcher) { loadCacheAndMinimalPrefs() }
            } finally {
                endTrace()
            }

            log {
                "startupPinned phase1Done atMs=${elapsedRealtimeProvider() - startedAtMs}"
            }
            // Start pure background IO prefetch now so Home data warms in parallel while the main
            // thread drives the keyboard slide-in animation.
            onStartBackgroundPrefetchBlock()
            kotlinx.coroutines.yield()
            if (shouldReserveKeyboardStartupWindow()) {
                withTimeoutOrNull(KeyboardStartupMaxWaitMs) { startupKeyboardVisible.await() }
            }

            log {
                "startupPinned keyboardWaitDone atMs=${elapsedRealtimeProvider() - startedAtMs}"
            }
            onKeyboardWindowEndBlock()
            updateStartupPhase(StartupPhase.PHASE_2_HEAVY_FEATURES)
            beginTrace("QS.Startup.Phase2.HeavyInit")
            try {
                withContext(ioDispatcher) { loadRemainingStartupPreferences() }
            } finally {
                endTrace()
            }

            log {
                "startupPinned phase2Done atMs=${elapsedRealtimeProvider() - startedAtMs}"
            }
            beginTrace("QS.Startup.Phase3.DeferredInit")
            try {
                launchDeferredInitialization()
            } finally {
                endTrace()
            }
        }
    }

    private suspend fun loadCacheAndMinimalPrefs() {
        loadCacheAndMinimalPrefsBlock()
    }

    private suspend fun loadRemainingStartupPreferences() {
        loadRemainingStartupPreferencesBlock()
    }

    private fun launchDeferredInitialization() {
        launchDeferredInitializationBlock()
    }
}
