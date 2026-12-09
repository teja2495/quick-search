package com.tk.quicksearch.app

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** Task id and value last passed to setExcludeFromRecents, process-wide. */
@Volatile private var appliedRecentsVisibility: Pair<Int, Boolean>? = null

/**
 * Shows or hides this activity's task in Recents. The flag lives on the task, so a relaunch into
 * the same task skips the ActivityManager query when the value hasn't changed.
 */
internal fun Activity.applyRecentsVisibility(showInRecents: Boolean) {
    val applied = taskId to showInRecents
    if (appliedRecentsVisibility == applied) return
    val appTask =
        (getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
            .appTasks
            .firstOrNull { appTask ->
                val taskInfo = appTask.taskInfo ?: return@firstOrNull false
                val appTaskId =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        taskInfo.taskId
                    } else {
                        @Suppress("DEPRECATION")
                        taskInfo.id
                    }
                appTaskId == taskId
            }
    appTask?.setExcludeFromRecents(!showInRecents)
    if (appTask != null) appliedRecentsVisibility = applied
}
