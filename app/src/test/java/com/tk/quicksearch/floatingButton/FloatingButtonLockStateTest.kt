package com.tk.quicksearch.floatingButton

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingButtonLockStateTest {
    @Test
    fun screenOff_isLocked() {
        val state = FloatingButtonLockState()
        state.onScreenAction(Intent.ACTION_SCREEN_OFF)
        assertTrue(state.isLocked(interactive = false, keyguardLocked = false))
    }

    @Test
    fun screenOnOverKeyguard_isLocked() {
        val state = FloatingButtonLockState()
        state.onScreenAction(Intent.ACTION_SCREEN_OFF)
        state.onScreenAction(Intent.ACTION_SCREEN_ON)
        assertTrue(state.isLocked(interactive = true, keyguardLocked = true))
    }

    @Test
    fun userPresent_unlocksEvenWhileKeyguardStillReportsLocked() {
        val state = FloatingButtonLockState()
        state.onScreenAction(Intent.ACTION_SCREEN_OFF)
        state.onScreenAction(Intent.ACTION_SCREEN_ON)
        state.onScreenAction(Intent.ACTION_USER_PRESENT)
        assertFalse(state.isLocked(interactive = true, keyguardLocked = true))
    }

    @Test
    fun screenOffAfterUserPresent_locksAgain() {
        val state = FloatingButtonLockState()
        state.onScreenAction(Intent.ACTION_USER_PRESENT)
        state.onScreenAction(Intent.ACTION_SCREEN_OFF)
        state.onScreenAction(Intent.ACTION_SCREEN_ON)
        assertTrue(state.isLocked(interactive = true, keyguardLocked = true))
    }

    @Test
    fun screenOnWithoutKeyguard_isUnlocked() {
        val state = FloatingButtonLockState()
        state.onScreenAction(Intent.ACTION_SCREEN_OFF)
        state.onScreenAction(Intent.ACTION_SCREEN_ON)
        assertFalse(state.isLocked(interactive = true, keyguardLocked = false))
    }

    @Test
    fun noBroadcastYet_followsKeyguard() {
        val state = FloatingButtonLockState()
        assertTrue(state.isLocked(interactive = true, keyguardLocked = true))
        assertFalse(state.isLocked(interactive = true, keyguardLocked = false))
    }

    @Test
    fun reset_forgetsUserPresent() {
        val state = FloatingButtonLockState()
        state.onScreenAction(Intent.ACTION_USER_PRESENT)
        state.reset()
        assertTrue(state.isLocked(interactive = true, keyguardLocked = true))
    }
}
