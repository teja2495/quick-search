package com.tk.quicksearch.search.data.preferences

import android.content.Context

/**
 * Remembers whether voice search has asked for the mic once: when launched from outside the app,
 * and when the search bar's mic button is tapped without the permission (users who turned the mic
 * icon on before it asked for the permission).
 */
object VoiceSearchPreferences {
    private const val PREFS_NAME = "voice_search_preferences"
    private const val KEY_EXTERNAL_LAUNCH_MIC_ASKED = "external_launch_mic_permission_asked"
    private const val KEY_MIC_BUTTON_MIC_ASKED = "mic_button_mic_permission_asked"

    fun wasExternalLaunchMicPermissionAsked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_EXTERNAL_LAUNCH_MIC_ASKED, false)

    fun markExternalLaunchMicPermissionAsked(context: Context) {
        prefs(context).edit().putBoolean(KEY_EXTERNAL_LAUNCH_MIC_ASKED, true).apply()
    }

    fun wasMicButtonPermissionAsked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_MIC_BUTTON_MIC_ASKED, false)

    fun markMicButtonPermissionAsked(context: Context) {
        prefs(context).edit().putBoolean(KEY_MIC_BUTTON_MIC_ASKED, true).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
