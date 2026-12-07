package com.tk.quicksearch.search.data.preferences

import android.content.Context
import com.tk.quicksearch.tools.aiSearch.LlmModelSelection

/**
 * Remembers whether voice search has asked for the mic once: when launched from outside the app,
 * and when the search bar's mic button is tapped without the permission (users who turned the mic
 * icon on before it asked for the permission). Also holds whether voice search stays in English
 * instead of the app language, and the AI model used for voice typing when turned on.
 */
object VoiceSearchPreferences {
    private const val PREFS_NAME = "voice_search_preferences"
    private const val KEY_EXTERNAL_LAUNCH_MIC_ASKED = "external_launch_mic_permission_asked"
    private const val KEY_MIC_BUTTON_MIC_ASKED = "mic_button_mic_permission_asked"
    private const val KEY_USES_ENGLISH = "voice_search_uses_english"
    private const val KEY_AI_TRANSCRIPTION_ENABLED = "voice_transcription_enabled"
    private const val KEY_AI_TRANSCRIPTION_MODEL = "voice_transcription_model"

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

    /**
     * Whether voice search stays on the recognizer's default (English) instead of the app language.
     * Kept in the main user preferences file so backups carry it with the app language.
     */
    fun usesEnglish(context: Context): Boolean =
        userPrefs(context).getBoolean(KEY_USES_ENGLISH, false)

    fun setUsesEnglish(context: Context, enabled: Boolean) {
        userPrefs(context).edit().putBoolean(KEY_USES_ENGLISH, enabled).apply()
    }

    /** Whether the search bar's mic sends speech to the chosen AI model instead of the device. */
    fun isAiTranscriptionEnabled(context: Context): Boolean =
        userPrefs(context).getBoolean(KEY_AI_TRANSCRIPTION_ENABLED, false)

    fun setAiTranscriptionEnabled(context: Context, enabled: Boolean) {
        userPrefs(context).edit().putBoolean(KEY_AI_TRANSCRIPTION_ENABLED, enabled).apply()
    }

    /** The provider and model chosen for voice typing, or null when none was picked. */
    fun getAiTranscriptionModel(context: Context): LlmModelSelection? =
        userPrefs(context).getString(KEY_AI_TRANSCRIPTION_MODEL, null)?.let(LlmModelSelection::decode)

    fun setAiTranscriptionModel(context: Context, selection: LlmModelSelection?) {
        userPrefs(context).edit().putString(KEY_AI_TRANSCRIPTION_MODEL, selection?.encode()).apply()
    }

    private fun userPrefs(context: Context) =
        context.applicationContext.getSharedPreferences(BasePreferences.PREFS_NAME, Context.MODE_PRIVATE)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
