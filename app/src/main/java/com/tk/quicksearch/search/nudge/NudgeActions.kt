package com.tk.quicksearch.search.nudge

import android.app.Activity
import com.tk.quicksearch.app.AppUpdateState
import com.tk.quicksearch.app.UpdateHelper
import com.tk.quicksearch.app.navigation.launchRateQuickSearch
import com.tk.quicksearch.app.navigation.launchSubreddit
import com.tk.quicksearch.search.appSettings.AppSettingsTarget
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType

/** Does what tapping [nudge] promises. */
internal fun performNudgeAction(
    nudge: Nudge,
    activity: Activity,
    onUpdateStateChanged: (AppUpdateState) -> Unit,
    onOpenDestination: (AppSettingsTarget.Host) -> Unit,
) {
    when (nudge) {
        Nudge.UPDATE_READY -> UpdateHelper.completeUpdate(activity)
        Nudge.UPDATE_AVAILABLE -> UpdateHelper.startUpdate(activity, onUpdateStateChanged)
        Nudge.DISCOVER_FEATURES -> onOpenDestination(AppSettingsTarget.Page(SettingsDetailType.FEATURES_LIST))
        Nudge.RATE_APP -> launchRateQuickSearch(activity)
        Nudge.FOLLOW_ON_REDDIT -> launchSubreddit(activity)
    }
}
