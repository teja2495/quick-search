package com.tk.quicksearch.app

import android.app.Activity

/** No-op for F-Droid, which updates apps itself, and personal builds. */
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
