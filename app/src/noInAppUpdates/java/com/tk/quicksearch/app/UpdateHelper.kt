package com.tk.quicksearch.app

import android.app.Activity

/** No-op for every build except Google Play, which alone uses Play in-app updates. */
object UpdateHelper {
    fun checkForUpdates(
        activity: Activity,
        onUpdateStateChanged: (AppUpdateState) -> Unit,
    ) = Unit

    fun checkForUpdatesIfDue(
        activity: Activity,
        onUpdateStateChanged: (AppUpdateState) -> Unit,
    ) = Unit

    fun startUpdate(
        activity: Activity,
        onUpdateStateChanged: (AppUpdateState) -> Unit,
    ) = Unit

    fun completeUpdate(activity: Activity) = Unit
}
