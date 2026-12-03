package com.tk.quicksearch.floatingButton

import android.content.Intent

/**
 * Decides whether the lock screen should hide the floating button.
 *
 * `KeyguardManager.isKeyguardLocked` can still report the keyguard as locked when
 * `ACTION_USER_PRESENT` arrives, because the keyguard is still animating away (common with
 * fingerprint or face unlock, or when the broadcast is delivered late). Checking it alone at that
 * moment hid the button after unlock, and nothing showed it again until Quick Search was opened.
 * `ACTION_USER_PRESENT` is the system's own signal that the user unlocked, so it is trusted until
 * the screen turns off again.
 */
internal class FloatingButtonLockState {
    private var userPresent: Boolean? = null

    /** Records a screen broadcast. */
    fun onScreenAction(action: String?) {
        when (action) {
            Intent.ACTION_USER_PRESENT -> userPresent = true
            Intent.ACTION_SCREEN_OFF -> userPresent = false
        }
    }

    /** Forgets broadcast history, e.g. when the receiver is unregistered. */
    fun reset() {
        userPresent = null
    }

    fun isLocked(
        interactive: Boolean,
        keyguardLocked: Boolean,
    ): Boolean {
        if (!interactive) return true
        if (!keyguardLocked) return false
        return userPresent != true
    }
}
