package com.tk.quicksearch.search.nudge

import com.tk.quicksearch.app.AppUpdateState
import com.tk.quicksearch.app.ReviewHelper
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Decides which [Nudge] Home shows, and records the user's answers. Call it on the main thread. */
internal class NudgeCoordinator(
    private val scope: CoroutineScope,
    private val userPreferences: UserAppPreferences,
    private val onNudgeChanged: (Nudge?) -> Unit,
) {
    private var updateState = AppUpdateState.NONE
    private var refreshJob: Job? = null

    /** Waits a moment first, so the check stays out of the first frames. */
    fun onResume() = refresh(delayMs = RESUME_DELAY_MS)

    fun onUpdateStateChanged(state: AppUpdateState) {
        updateState = state
        refresh()
    }

    /** The user tapped the nudge's button, or anywhere on an invitation's card. */
    fun onActed(nudge: Nudge) {
        if (!nudge.isInvitation) return
        userPreferences.recordNudgeCompleted(nudge)
        onAnswered(nudge)
    }

    fun onDismissed(nudge: Nudge) {
        // A downloaded update comes back on the next update check.
        if (nudge == Nudge.UPDATE_READY) updateState = AppUpdateState.NONE
        userPreferences.recordNudgeDismissed(nudge)
        onAnswered(nudge)
    }

    private fun onAnswered(nudge: Nudge) {
        userPreferences.recordNudgeAnswered(nudge)
        onNudgeChanged(null)
        refresh()
    }

    private fun refresh(delayMs: Long = 0L) {
        refreshJob?.cancel()
        refreshJob =
            scope.launch {
                delay(delayMs)
                val currentUpdateState = updateState
                val nudge =
                    withContext(Dispatchers.IO) {
                        NudgePolicy.resolve(
                            now = System.currentTimeMillis(),
                            lastAnsweredAt = userPreferences::getNudgeLastAnsweredAt,
                            isCompleted = userPreferences::isNudgeCompleted,
                            isEligible = { isEligible(it, currentUpdateState) },
                        )
                    }
                onNudgeChanged(nudge)
            }
    }

    private fun isEligible(
        nudge: Nudge,
        updateState: AppUpdateState,
    ): Boolean =
        when (nudge) {
            Nudge.UPDATE_READY -> updateState == AppUpdateState.READY_TO_INSTALL
            Nudge.UPDATE_AVAILABLE -> updateState == AppUpdateState.AVAILABLE
            Nudge.RATE_APP ->
                ReviewHelper.OFFERS_REVIEW &&
                    userPreferences.isRateNudgeDue() &&
                    userPreferences.isEstablishedUser()
            Nudge.FOLLOW_ON_REDDIT -> userPreferences.isRedditNudgeDue()
        }

    private companion object {
        const val RESUME_DELAY_MS = 1_000L
    }
}
