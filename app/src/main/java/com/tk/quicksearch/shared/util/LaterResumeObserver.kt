package com.tk.quicksearch.shared.util

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * Calls [onResume] on ON_RESUME, except the one replayed when the observer is added to a
 * [lifecycle] that is already resumed. On launch that replay is the launch itself: the caller has
 * just read fresh state, so restarting its work a frame later is waste. Create the observer right
 * before adding it, so the state it checks is the one the replay comes from.
 */
fun laterResumeObserver(
    lifecycle: Lifecycle,
    onResume: () -> Unit,
): LifecycleEventObserver {
    var skipReplayedResume = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    return LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
            if (skipReplayedResume) {
                skipReplayedResume = false
            } else {
                onResume()
            }
        }
    }
}
