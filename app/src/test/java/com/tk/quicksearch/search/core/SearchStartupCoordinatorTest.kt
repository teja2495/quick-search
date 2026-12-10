package com.tk.quicksearch.search.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

@OptIn(ExperimentalCoroutinesApi::class)
class SearchStartupCoordinatorTest {
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun backgroundPrefetchStartsBeforeKeyboardWaitCompletes() = runTest(testDispatcher) {
        val events = mutableListOf<String>()
        val phase2Started = AtomicBoolean(false)
        val coordinator =
            SearchStartupCoordinator(
                scope = this,
                hasStartedStartupPhases = AtomicBoolean(false),
                updateStartupPhase = { events += "phase:$it" },
                shouldReserveKeyboardStartupWindow = { true },
                loadCacheAndMinimalPrefsBlock = { events += "phase1" },
                loadRemainingStartupPreferencesBlock = {
                    phase2Started.set(true)
                    events += "phase2"
                },
                launchDeferredInitializationBlock = { events += "phase3" },
                onStartBackgroundPrefetchBlock = { events += "prefetch" },
                onKeyboardWindowEndBlock = { events += "keyboardEnd" },
                ioDispatcher = testDispatcher,
                elapsedRealtimeProvider = { 0L },
                beginTrace = {},
                endTrace = {},
                log = {},
            )

        coordinator.startStartupPhases()
        // Advance only past phase 1 + prefetch, NOT past the 600ms keyboard timeout.
        testScheduler.advanceTimeBy(100L)
        testScheduler.runCurrent()

        assertTrue("Prefetch should start immediately after phase 1", "prefetch" in events)
        assertFalse("Phase 2 must stay deferred while keyboard is still opening", phase2Started.get())

        coordinator.notifyStartupKeyboardVisible()
        advanceUntilIdle()

        assertEquals(
            listOf(
                "phase:PHASE_1_CACHE_PREFS",
                "phase1",
                "prefetch",
                "keyboardEnd",
                "phase:PHASE_2_HEAVY_FEATURES",
                "phase2",
                "phase3",
            ),
            events,
        )
    }

    @Test
    fun skipsKeyboardWaitWhenKeyboardNotOpenedOnLaunch() = runTest(testDispatcher) {
        val events = mutableListOf<String>()
        val coordinator =
            SearchStartupCoordinator(
                scope = this,
                hasStartedStartupPhases = AtomicBoolean(false),
                updateStartupPhase = { events += "phase:$it" },
                shouldReserveKeyboardStartupWindow = { false },
                loadCacheAndMinimalPrefsBlock = { events += "phase1" },
                loadRemainingStartupPreferencesBlock = { events += "phase2" },
                launchDeferredInitializationBlock = { events += "phase3" },
                onStartBackgroundPrefetchBlock = { events += "prefetch" },
                onKeyboardWindowEndBlock = { events += "keyboardEnd" },
                ioDispatcher = testDispatcher,
                elapsedRealtimeProvider = { 0L },
                beginTrace = {},
                endTrace = {},
                log = {},
            )

        coordinator.startStartupPhases()
        // Call twice to verify idempotency.
        coordinator.startStartupPhases()
        advanceUntilIdle()

        assertEquals(
            listOf(
                "phase:PHASE_1_CACHE_PREFS",
                "phase1",
                "prefetch",
                "keyboardEnd",
                "phase:PHASE_2_HEAVY_FEATURES",
                "phase2",
                "phase3",
            ),
            events,
        )
    }
}
