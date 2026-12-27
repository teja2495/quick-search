package com.tk.quicksearch.search.data.preferences

import android.content.Context

class SpeedTestPreferences(context: Context) : BasePreferences(context) {
    /** Keep consent to publish IP, inferred location and results local to this installation. */
    fun hasConsent(): Boolean = firstLaunchPrefs.getBoolean(KEY_CONSENT, false)

    fun setConsent() = firstLaunchPrefs.edit().putBoolean(KEY_CONSENT, true).apply()

    private companion object {
        const val KEY_CONSENT = "speed_test_ip_location_consent"
    }
}
