package com.tk.quicksearch.app

import android.app.Activity

/** Only Google Play builds use the native review sheet. */
object ReviewHelper {
    /** Whether this build supports the native Play review sheet. */
    const val OFFERS_REVIEW = false

    fun launchInAppReview(activity: Activity) = Unit
}
