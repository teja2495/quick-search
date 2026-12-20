package com.tk.quicksearch.search.pm

import android.content.Context
import com.tk.quicksearch.search.data.preferences.BasePreferences

/** The user's own name for PM; nothing from the vault. */
internal class PMPreferences(context: Context) : BasePreferences(context) {
    fun getName(): String? = prefs.getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }

    /** Null removes the saved name. */
    fun setName(name: String?) = prefs.edit().putString(KEY_NAME, name).apply()

    private companion object {
        const val KEY_NAME = "pm_custom_name"
    }
}
