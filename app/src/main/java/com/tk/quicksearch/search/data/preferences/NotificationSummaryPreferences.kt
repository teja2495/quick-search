package com.tk.quicksearch.search.data.preferences

import android.content.Context
import com.tk.quicksearch.tools.quickAnswer.LlmModelSelection

/** Settings of the notification summary tool. */
class NotificationSummaryPreferences(context: Context) : BasePreferences(context) {
    /** The user's own system prompt, or null to use the default one. */
    fun getSystemPrompt(): String? = prefs.getString(KEY_SYSTEM_PROMPT, null)?.takeIf { it.isNotBlank() }

    fun setSystemPrompt(prompt: String?) =
        prefs.edit().putString(KEY_SYSTEM_PROMPT, prompt?.trim()?.takeIf { it.isNotEmpty() }).apply()

    /** Packages whose notifications are read; empty means every app. */
    fun getApps(): Set<String> = prefs.getStringSet(KEY_APPS, null).orEmpty().toSet()

    fun setApps(packages: Set<String>) =
        prefs.edit().putStringSet(KEY_APPS, packages.toSet().takeIf { it.isNotEmpty() }).apply()

    /** The model picked for summaries, or null to use the Quick Answer model. */
    fun getModel(): LlmModelSelection? = prefs.getString(KEY_MODEL, null)?.let(LlmModelSelection::decode)

    fun setModel(selection: LlmModelSelection) = prefs.edit().putString(KEY_MODEL, selection.encode()).apply()

    private companion object {
        const val KEY_SYSTEM_PROMPT = "notification_summary_system_prompt"
        const val KEY_APPS = "notification_summary_apps"
        const val KEY_MODEL = "notification_summary_model"
    }
}
