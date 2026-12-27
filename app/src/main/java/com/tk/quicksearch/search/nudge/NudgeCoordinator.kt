package com.tk.quicksearch.search.nudge

import com.tk.quicksearch.BuildConfig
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
        userPreferences.recordNudgeDismissed(nudge)
        onAnswered(nudge)
    }

    /** The user did what [nudge] asks without using its card, so it has nothing left to ask. */
    fun onDoneElsewhere(nudge: Nudge) {
        if (userPreferences.isNudgeCompleted(nudge)) return
        userPreferences.recordNudgeCompleted(nudge)
        refresh()
    }

    fun onShown(nudge: Nudge) = userPreferences.recordNudgeShown(nudge)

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
                        userPreferences.dismissIgnoredNudges()
                        NudgePolicy.resolve(
                            now = System.currentTimeMillis(),
                            usage = userPreferences.getAppUsage(),
                            lastInAppReviewRequestedAt = userPreferences.getInAppReviewLastRequestedAt(),
                            lastAnsweredAt = userPreferences::getNudgeLastAnsweredAt,
                            isCompleted = userPreferences::isNudgeCompleted,
                            isEligible = { isEligible(it, currentUpdateState) },
                        )
                    }
                onNudgeChanged(nudge)
            }
    }

    /** What [nudge] depends on besides its timing, which [NudgePolicy] checks. */
    private fun isEligible(
        nudge: Nudge,
        updateState: AppUpdateState,
    ): Boolean =
        when (nudge) {
            Nudge.UPDATE_READY -> updateState == AppUpdateState.READY_TO_INSTALL
            Nudge.UPDATE_AVAILABLE -> updateState == AppUpdateState.AVAILABLE
            // GitHub skips the native Play review requests and uses the card directly.
            Nudge.RATE_APP ->
                BuildConfig.FLAVOR == "github" || (ReviewHelper.OFFERS_REVIEW && userPreferences.isRateNudgeDue())
            Nudge.DISCOVER_FEATURES, Nudge.FOLLOW_ON_REDDIT -> true
        }

    private companion object {
        const val RESUME_DELAY_MS = 1_000L
    }
}
