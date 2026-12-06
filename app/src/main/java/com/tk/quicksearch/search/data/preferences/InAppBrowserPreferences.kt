package com.tk.quicksearch.search.data.preferences

import android.content.Context

/** Preferences for the In-App Browser drawer. Read off the main thread. */
class InAppBrowserPreferences(
    context: Context,
) : BasePreferences(context) {
    /** Sites (hosts without `www.`) where the user turned the ad blocker off. */
    fun getAdAllowedSites(): Set<String> =
        PreferenceUtils.getStringSet(prefs, BasePreferences.KEY_IN_APP_BROWSER_AD_ALLOWED_SITES)

    fun setAdAllowedSites(sites: Set<String>) {
        prefs.edit().putStringSet(BasePreferences.KEY_IN_APP_BROWSER_AD_ALLOWED_SITES, sites).apply()
    }
}
