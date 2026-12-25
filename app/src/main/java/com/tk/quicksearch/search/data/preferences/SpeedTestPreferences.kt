package com.tk.quicksearch.search.data.preferences

import android.content.Context

class SpeedTestPreferences(context: Context) : BasePreferences(context) {
    /** Whether the user agreed to M-Lab publishing their IP address and results, which it requires. */
    fun hasConsent(): Boolean = getBooleanPref(KEY_CONSENT, false)

    fun setConsent() = setBooleanPref(KEY_CONSENT, true)

    private companion object {
        const val KEY_CONSENT = "speed_test_consent_accepted"
    }
}
