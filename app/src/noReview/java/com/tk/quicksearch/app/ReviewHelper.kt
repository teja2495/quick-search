package com.tk.quicksearch.app

import android.app.Activity

/** No-op for every build except Google Play's, which don't ask for a Play review. */
object ReviewHelper {
    /** Whether this build asks users to rate it on Google Play. */
    const val OFFERS_REVIEW = false

    fun launchInAppReview(activity: Activity) = Unit
}
