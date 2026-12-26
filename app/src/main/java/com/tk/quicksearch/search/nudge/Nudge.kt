package com.tk.quicksearch.search.nudge

import androidx.annotation.StringRes
import com.tk.quicksearch.R

/**
 * A card on Home that asks the user to do something. Only one shows at a time: the first eligible
 * entry, so the order here is the priority.
 *
 * To add a nudge:
 * 1. Add an entry here, with its text in string resources and its timing. [NudgePolicy] applies the
 *    timing, so it needs no code of its own.
 * 2. Say what else it depends on, if anything, in [NudgeCoordinator.isEligible].
 * 3. Say what its button does in [performNudgeAction].
 *
 * Steps 2 and 3 are exhaustive `when`s, so the build fails until both are handled.
 */
enum class Nudge(
    @param:StringRes val titleRes: Int,
    @param:StringRes val descriptionRes: Int? = null,
    /** The button's label. */
    @param:StringRes val actionRes: Int,
    /** Preference key for when the user last answered it. Never reuse or rename one. */
    val lastAnsweredKey: String,
    /** How long it stays away after the user answers it. */
    val cooldownDays: Int,
    /**
     * An optional ask, such as rating the app. Tapping anywhere on its card acts on it. Once the user acts on it, it never comes back,
     * and it waits [NudgePolicy.QUIET_DAYS] after any other nudge, and [NudgePolicy.INVITATION_GAP_DAYS]
     * after another invitation or the in-app review sheet, so requests don't come back to back.
     */
    val isInvitation: Boolean,
    /** How long they must have used the app before it first shows. */
    val minDaysUsed: Int = 0,
    /** How many apps they must have launched before it first shows. */
    val minAppLaunches: Int = 0,
    /** After this many dismissals it never comes back. Null means it always does. */
    val maxDismissals: Int? = null,
    /**
     * After showing on this many different days without an answer, it counts as dismissed, so it
     * doesn't fade into the background or hold back the nudges below it. Null means it waits for an answer.
     */
    val maxDaysShown: Int? = null,
) {
    UPDATE_READY(
        titleRes = R.string.update_card_ready_title,
        actionRes = R.string.action_restart,
        lastAnsweredKey = "nudge_update_ready_last_answered_at",
        cooldownDays = 1,
        isInvitation = false,
    ),
    UPDATE_AVAILABLE(
        titleRes = R.string.update_card_title,
        actionRes = R.string.action_update,
        lastAnsweredKey = "update_card_last_dismissed_at",
        cooldownDays = 4,
        isInvitation = false,
    ),
    DISCOVER_FEATURES(
        titleRes = R.string.nudge_features_title,
        descriptionRes = R.string.nudge_features_desc,
        actionRes = R.string.nudge_features_action,
        lastAnsweredKey = "nudge_features_last_answered_at",
        cooldownDays = 30,
        isInvitation = true,
        minDaysUsed = 3,
        minAppLaunches = 5,
        maxDismissals = 2,
        maxDaysShown = 5,
    ),
    RATE_APP(
        titleRes = R.string.settings_feedback_rate_title,
        descriptionRes = R.string.settings_feedback_rate_desc,
        actionRes = R.string.action_rate,
        lastAnsweredKey = "nudge_rate_app_last_answered_at",
        cooldownDays = 90,
        isInvitation = true,
        minDaysUsed = 7,
        minAppLaunches = 10,
        maxDismissals = 2,
        maxDaysShown = 5,
    ),
    FOLLOW_ON_REDDIT(
        titleRes = R.string.nudge_reddit_title,
        descriptionRes = R.string.nudge_reddit_desc,
        actionRes = R.string.nudge_reddit_action,
        lastAnsweredKey = "nudge_reddit_last_answered_at",
        cooldownDays = 30,
        isInvitation = true,
        minDaysUsed = 21,
        minAppLaunches = 20,
        maxDismissals = 2,
        maxDaysShown = 5,
    ),
}
