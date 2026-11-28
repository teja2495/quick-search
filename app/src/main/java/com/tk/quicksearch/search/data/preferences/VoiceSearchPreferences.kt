package com.tk.quicksearch.search.data.preferences

import android.content.Context

/** Remembers whether voice search launched from outside the app has asked for the mic once. */
object VoiceSearchPreferences {
    private const val PREFS_NAME = "voice_search_preferences"
    private const val KEY_EXTERNAL_LAUNCH_MIC_ASKED = "external_launch_mic_permission_asked"

    fun wasExternalLaunchMicPermissionAsked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_EXTERNAL_LAUNCH_MIC_ASKED, false)

    fun markExternalLaunchMicPermissionAsked(context: Context) {
        prefs(context).edit().putBoolean(KEY_EXTERNAL_LAUNCH_MIC_ASKED, true).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
