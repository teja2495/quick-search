package com.tk.quicksearch.search.apps.appLock

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import com.tk.quicksearch.app.MainActivity
import com.tk.quicksearch.appNotifications.AppNotificationsActivity
import com.tk.quicksearch.customInfo.CustomInfoActivity
import com.tk.quicksearch.overlay.OverlayActivity
import com.tk.quicksearch.shared.util.isDefaultHomeApp

/**
 * Locks Quick Search itself. Its own screens ask for unlock as they open, so unlike other apps it
 * doesn't need Extend App Lock or the accessibility service. Once unlocked it stays open until the
 * user leaves it, like [AppLockLaunchWatcher] does for other apps.
 *
 * Never applies while Quick Search is the launcher: a locked Home would block the whole phone, and
 * backing out of the unlock screen would lead straight back to it.
 *
 * Fed by [AppLockGate]'s activity callbacks. Main thread only, except [needsUnlock].
 */
internal object OwnAppLock {
    @Volatile
    private var unlocked = false

    private val startedActivities = mutableSetOf<Activity>()

    /** Reads the lock switch first, so the launcher lookup only runs for users who turned it on. */
    fun needsUnlock(context: Context): Boolean =
        !unlocked &&
            AppLock.isLocked(context, context.packageName) &&
            !context.isDefaultHomeApp() &&
            // Without a screen lock nothing could unlock it again, leaving Quick Search unusable.
            context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure == true

    fun onUnlocked() {
        unlocked = true
    }

    fun onActivityStarted(activity: Activity) {
        startedActivities += activity
        // Keeps the content out of sight for the frames before the unlock screen covers it.
        if (activity.isLockable() && needsUnlock(activity)) activity.window.decorView.alpha = 0f
    }

    fun onActivityResumed(activity: Activity) {
        if (!activity.isLockable()) return
        if (needsUnlock(activity)) {
            activity.window.decorView.alpha = 0f
            AppLockActivity.start(activity, activity.packageName)
        } else {
            // Also covers turning the lock on from inside: it first applies after leaving.
            unlocked = true
            activity.window.decorView.alpha = 1f
        }
    }

    fun onActivityStopped(activity: Activity) {
        val wasStarted = startedActivities.remove(activity)
        if (wasStarted && startedActivities.isEmpty() && !activity.isChangingConfigurations) unlocked = false
    }

    private fun Activity.isLockable(): Boolean =
        this is MainActivity ||
            this is OverlayActivity ||
            this is CustomInfoActivity ||
            this is AppNotificationsActivity
}
