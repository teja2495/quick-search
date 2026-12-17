package com.tk.quicksearch.search.data.preferences

import android.content.Context
import android.util.Log
import com.tk.quicksearch.tools.quickAnswer.WebSearchCredentials
import com.tk.quicksearch.tools.quickAnswer.WebSearchMode
import com.tk.quicksearch.tools.quickAnswer.WebSearchProviderId
import com.tk.quicksearch.tools.quickAnswer.resolveActiveWebSearchProvider

/**
 * Preferences for Quick Answer's web search providers (Tavily, Keenable). Each provider keeps its own
 * API key in encrypted storage; the selected provider and the web search mode are plain prefs.
 */
class WebSearchPreferences(
    context: Context,
) : BasePreferences(context) {

    fun getApiKey(providerId: WebSearchProviderId): String? {
        val securePrefs =
            encryptedPrefs ?: run {
                Log.e(LOG_TAG, "EncryptedSharedPreferences unavailable; ${providerId.storageValue} API key not loaded")
                return null
            }
        return securePrefs.getString(apiKeyStorageKey(providerId), null)?.takeIf { it.isNotBlank() }
    }

    fun setApiKey(
        providerId: WebSearchProviderId,
        key: String?,
    ) {
        val securePrefs =
            encryptedPrefs ?: run {
                Log.e(LOG_TAG, "EncryptedSharedPreferences unavailable; ${providerId.storageValue} API key not persisted")
                return
            }
        val storageKey = apiKeyStorageKey(providerId)
        if (key.isNullOrBlank()) {
            securePrefs.edit().remove(storageKey).apply()
            return
        }
        securePrefs.edit().putString(storageKey, key.trim()).apply()
    }

    /** The provider the user picked, which may have no key; see [getActiveCredentials]. */
    fun getSelectedProvider(): WebSearchProviderId? =
        WebSearchProviderId.fromStorageValue(
            prefs.getString(BasePreferences.KEY_WEB_SEARCH_PROVIDER, null),
        )

    fun setSelectedProvider(providerId: WebSearchProviderId) {
        prefs.edit().putString(BasePreferences.KEY_WEB_SEARCH_PROVIDER, providerId.storageValue).apply()
    }

    /** The provider Quick Answer should use and its key, or null when no provider has a key. */
    fun getActiveCredentials(): WebSearchCredentials? {
        val keys = WebSearchProviderId.entries.mapNotNull { id -> getApiKey(id)?.let { id to it } }.toMap()
        val active = resolveActiveWebSearchProvider(getSelectedProvider(), keys.keys) ?: return null
        return WebSearchCredentials(active, keys.getValue(active))
    }

    fun getWebSearchMode(): WebSearchMode =
        WebSearchMode.fromStorageValue(
            prefs.getString(BasePreferences.KEY_TAVILY_WEB_SEARCH_MODE, null),
        )

    fun setWebSearchMode(mode: WebSearchMode) {
        prefs.edit().putString(BasePreferences.KEY_TAVILY_WEB_SEARCH_MODE, mode.storageValue).apply()
    }

    private fun apiKeyStorageKey(providerId: WebSearchProviderId): String =
        when (providerId) {
            WebSearchProviderId.TAVILY -> BasePreferences.KEY_TAVILY_API_KEY
            WebSearchProviderId.KEENABLE -> BasePreferences.KEY_KEENABLE_API_KEY
        }

    private companion object {
        const val LOG_TAG = "WebSearchPreferences"
    }
}
