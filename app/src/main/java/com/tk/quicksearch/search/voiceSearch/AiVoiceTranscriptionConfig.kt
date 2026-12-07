package com.tk.quicksearch.search.voiceSearch

import android.content.Context
import com.tk.quicksearch.search.data.preferences.VoiceSearchPreferences
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.tools.aiSearch.AiSearchLlmProviderId

/** What the search bar's mic needs to send speech to the chosen AI model. */
internal data class AiVoiceTranscriptionConfig(
    val providerId: AiSearchLlmProviderId,
    val modelId: String,
    val apiKey: String,
) {
    companion object {
        /**
         * The config when AI voice typing is on, a model is chosen, and its provider still has a
         * key; otherwise null, so the mic uses the device's speech recognition. Reads encrypted
         * storage: call off the main thread.
         */
        fun load(context: Context): AiVoiceTranscriptionConfig? {
            if (!VoiceSearchPreferences.isAiTranscriptionEnabled(context)) return null
            val selection = VoiceSearchPreferences.getAiTranscriptionModel(context) ?: return null
            val apiKey =
                UserAppPreferences(context.applicationContext)
                    .getLlmApiKey(selection.providerId)
                    ?.takeIf { it.isNotBlank() }
                    ?: return null
            return AiVoiceTranscriptionConfig(selection.providerId, selection.modelId, apiKey)
        }
    }
}
