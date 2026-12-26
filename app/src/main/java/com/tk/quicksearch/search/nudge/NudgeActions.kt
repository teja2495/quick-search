package com.tk.quicksearch.search.nudge

import android.app.Activity
import com.tk.quicksearch.app.AppUpdateState
import com.tk.quicksearch.app.UpdateHelper
import com.tk.quicksearch.app.navigation.launchRateQuickSearch
import com.tk.quicksearch.app.navigation.launchSubreddit

/** Does what tapping [nudge] promises. */
internal fun performNudgeAction(
    nudge: Nudge,
    activity: Activity,
    onUpdateStateChanged: (AppUpdateState) -> Unit,
) {
    when (nudge) {
        Nudge.UPDATE_READY -> UpdateHelper.completeUpdate(activity)
        Nudge.UPDATE_AVAILABLE -> UpdateHelper.startUpdate(activity, onUpdateStateChanged)
        Nudge.RATE_APP -> launchRateQuickSearch(activity)
        Nudge.FOLLOW_ON_REDDIT -> launchSubreddit(activity)
    }
}
