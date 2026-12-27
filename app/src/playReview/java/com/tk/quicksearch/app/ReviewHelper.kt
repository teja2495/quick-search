package com.tk.quicksearch.app

import android.app.Activity
import com.google.android.play.core.review.ReviewManagerFactory

object ReviewHelper {
    /** Whether this build supports the native Play review sheet. */
    const val OFFERS_REVIEW = true

    fun launchInAppReview(activity: Activity) {
        val manager = ReviewManagerFactory.create(activity)
        manager.requestReviewFlow().addOnCompleteListener { requestTask ->
            if (!requestTask.isSuccessful) {
                return@addOnCompleteListener
            }

            manager.launchReviewFlow(activity, requestTask.result)
        }
    }
}
