package com.tk.quicksearch.app

import android.app.Activity

/** No-op for the F-Droid and personal builds, which don't ask for a Play review. */
object ReviewHelper {
    fun launchInAppReview(activity: Activity) = Unit
}
