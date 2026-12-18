package com.tk.quicksearch.search.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.tk.quicksearch.search.core.CustomSearchEngine
import com.tk.quicksearch.search.core.CustomTool
import com.tk.quicksearch.search.data.assets.ManagedAssetStore
import org.json.JSONArray
import org.json.JSONObject

/**
 * Preferences for search engine-related settings such as disabled engines and ordering.
 */
class SearchEnginePreferences(
    context: Context,
) : BasePreferences(context) {
    private val assetStore = ManagedAssetStore(context)
    companion object {
        const val ONE_ROW = 1
        const val TWO_ROWS = 2
        private val customEnginesLock = Any()
        private val aliasFlagCacheLock = Any()

        @Volatile
        private var cachedAliasFlags: AliasFlagsCache? = null

        // Strong reference so SharedPreferences doesn't GC the listener; invalidates on restore/edits.
        private val aliasFlagChangeListener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null ||
                    key == BasePreferences.KEY_SEARCH_ENGINE_ALIAS_SUFFIX_ENABLED ||
                    key == BasePreferences.KEY_ALIAS_TRIGGER_AFTER_SPACE
                ) {
                    cachedAliasFlags = null
                }
            }

        @Volatile
        private var listenerRegisteredOn: SharedPreferences? = null

        private class AliasFlagsCache(
            val source: SharedPreferences,
            val suffixEnabled: Boolean,
            val triggerAfterSpaceEnabled: Boolean,
        )

        /**
         * A blank stored `browserPackage` is "Default browser" (a null package). Versions 4.0 to 5.3
         * read blank as the in-app browser, which reset engines set to "Default browser" on reload;
         * those engines kept the blank value until another save, so they come back here.
         */
        internal fun decodeCustomEngineBrowserPackage(stored: String): String? = stored.ifBlank { null }

        internal fun encodeCustomEngineBrowserPackage(browserPackage: String?): String = browserPackage.orEmpty()
    }

    // ============================================================================
    // Search Engine Preferences
    // ============================================================================

    fun hasDisabledSearchEnginesPreference(): Boolean = prefs.contains(BasePreferences.KEY_DISABLED_SEARCH_ENGINES)

    fun getDisabledSearchEngines(): Set<String> {
        // Create a defensive copy to avoid SharedPreferences StringSet bugs
        return getStringSet(BasePreferences.KEY_DISABLED_SEARCH_ENGINES).toSet()
    }

    fun setDisabledSearchEngines(disabled: Set<String>) {
        // Create a new HashSet to ensure Android persists the changes correctly
        // This is required due to a known Android bug with StringSet in SharedPreferences
        prefs.edit().putStringSet(BasePreferences.KEY_DISABLED_SEARCH_ENGINES, HashSet(disabled)).apply()
    }

    fun getSearchEngineOrder(): List<String> = getStringListPref(BasePreferences.KEY_SEARCH_ENGINE_ORDER)

    fun setSearchEngineOrder(order: List<String>) {
        setStringListPref(BasePreferences.KEY_SEARCH_ENGINE_ORDER, order)
    }

    fun isSearchEngineCompactMode(): Boolean = getBooleanPref(BasePreferences.KEY_SEARCH_ENGINE_COMPACT_MODE, false)

    fun setSearchEngineCompactMode(enabled: Boolean) {
        setBooleanPref(BasePreferences.KEY_SEARCH_ENGINE_COMPACT_MODE, enabled)
    }

    fun getSearchEngineCompactRowCount(): Int =
        prefs
            .getInt(BasePreferences.KEY_SEARCH_ENGINE_COMPACT_ROW_COUNT, ONE_ROW)
            .coerceIn(ONE_ROW, TWO_ROWS)

    fun setSearchEngineCompactRowCount(rowCount: Int) {
        prefs.edit()
            .putInt(
                BasePreferences.KEY_SEARCH_ENGINE_COMPACT_ROW_COUNT,
                rowCount.coerceIn(ONE_ROW, TWO_ROWS),
            )
            .apply()
    }

    private fun aliasFlags(): AliasFlagsCache {
        val current = cachedAliasFlags
        if (current != null && current.source === prefs) return current
        return synchronized(aliasFlagCacheLock) {
            val rechecked = cachedAliasFlags
            if (rechecked != null && rechecked.source === prefs) return@synchronized rechecked
            if (listenerRegisteredOn !== prefs) {
                prefs.registerOnSharedPreferenceChangeListener(aliasFlagChangeListener)
                listenerRegisteredOn = prefs
            }
            AliasFlagsCache(
                source = prefs,
                suffixEnabled = getBooleanPref(BasePreferences.KEY_SEARCH_ENGINE_ALIAS_SUFFIX_ENABLED, false),
                triggerAfterSpaceEnabled = getBooleanPref(BasePreferences.KEY_ALIAS_TRIGGER_AFTER_SPACE, true),
            ).also { cachedAliasFlags = it }
        }
    }

    fun isAliasSuffixEnabled(): Boolean = aliasFlags().suffixEnabled

    fun setAliasSuffixEnabled(enabled: Boolean) {
        setBooleanPref(BasePreferences.KEY_SEARCH_ENGINE_ALIAS_SUFFIX_ENABLED, enabled)
        cachedAliasFlags = null
    }

    fun isAliasTriggerAfterSpaceEnabled(): Boolean = aliasFlags().triggerAfterSpaceEnabled

    fun setAliasTriggerAfterSpaceEnabled(enabled: Boolean) {
        setBooleanPref(BasePreferences.KEY_ALIAS_TRIGGER_AFTER_SPACE, enabled)
        cachedAliasFlags = null
    }

    /**
     * Favicons live in [ManagedAssetStore]. One still inline in the stored JSON comes from an
     * older build or a restored backup, so it wins and is moved to the asset store.
     */
    fun getCustomSearchEngines(): List<CustomSearchEngine> {
        val stored = prefs.getString(BasePreferences.KEY_CUSTOM_SEARCH_ENGINES, null)
        if (stored.isNullOrBlank()) return emptyList()

        return runCatching {
            val array = JSONArray(stored)
            var movedInlineFavicon = false
            val engines =
                buildList {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val id = item.optString("id")
                        val name = item.optString("name")
                        val urlTemplate = item.optString("urlTemplate")
                        if (id.isBlank() || name.isBlank() || urlTemplate.isBlank()) continue
                        val inlineFavicon = item.optString("faviconBase64").ifBlank { null }
                        if (inlineFavicon != null && assetStore.putBase64(faviconAssetId(id), inlineFavicon)) {
                            item.put("faviconBase64", "")
                            movedInlineFavicon = true
                        }
                        add(
                            CustomSearchEngine(
                                id = id,
                                name = name,
                                urlTemplate = urlTemplate,
                                faviconBase64 = inlineFavicon ?: assetStore.getBase64(faviconAssetId(id)),
                                browserPackage =
                                    decodeCustomEngineBrowserPackage(item.optString("browserPackage")),
                                browserReset = item.optBoolean("browserReset"),
                            ),
                        )
                    }
                }
            if (movedInlineFavicon) {
                synchronized(customEnginesLock) {
                    // Skip if the engines were saved meanwhile; that save stored its own favicons.
                    if (prefs.getString(BasePreferences.KEY_CUSTOM_SEARCH_ENGINES, null) == stored) {
                        prefs.edit().putString(BasePreferences.KEY_CUSTOM_SEARCH_ENGINES, array.toString()).apply()
                    }
                }
            }
            engines
        }.getOrDefault(emptyList())
    }

    // ============================================================================
    // Custom Tool Preferences
    // ============================================================================

    fun getCustomTools(): List<CustomTool> {
        val stored = prefs.getString(BasePreferences.KEY_CUSTOM_TOOLS, null)
        if (stored.isNullOrBlank()) return emptyList()

        return runCatching {
            val array = JSONArray(stored)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("id")
                    val name = item.optString("name")
                    val prompt = item.optString("prompt")
                    val modelId = item.optString("modelId")
                    val providerId =
                        com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId.fromStorageValue(
                            item.optString("providerId").takeIf { it.isNotBlank() },
                        )
                    if (id.isBlank() || name.isBlank()) continue
                    add(
                        CustomTool(
                            id = id,
                            name = name,
                            prompt = prompt,
                            modelId = modelId,
                            providerId = providerId,
                            groundingEnabled = item.optBoolean("groundingEnabled", false),
                            thinkingEnabled = item.optBoolean("thinkingEnabled", false),
                            advancedPayload = item.optString("advancedPayload").takeIf { it.isNotBlank() },
                            advancedPayloadEnabled = item.optBoolean("advancedPayloadEnabled", false),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun setCustomTools(tools: List<CustomTool>) {
        val array = JSONArray()
        tools.forEach { tool ->
            val item =
                JSONObject().apply {
                    put("id", tool.id)
                    put("name", tool.name)
                    put("prompt", tool.prompt)
                    put("modelId", tool.modelId)
                    put("providerId", tool.providerId.storageValue)
                    put("groundingEnabled", tool.groundingEnabled)
                    put("thinkingEnabled", tool.thinkingEnabled)
                    put("advancedPayload", tool.advancedPayload.orEmpty())
                    put("advancedPayloadEnabled", tool.advancedPayloadEnabled)
                }
            array.put(item)
        }
        prefs.edit().putString(BasePreferences.KEY_CUSTOM_TOOLS, array.toString()).apply()
    }

    fun getDisabledCustomTools(): Set<String> =
        getStringSet(BasePreferences.KEY_DISABLED_CUSTOM_TOOLS).toSet()

    fun setDisabledCustomTools(disabled: Set<String>) {
        prefs.edit().putStringSet(BasePreferences.KEY_DISABLED_CUSTOM_TOOLS, HashSet(disabled)).apply()
    }

    fun setCustomSearchEngines(engines: List<CustomSearchEngine>) {
        val array = JSONArray()
        engines.forEach { engine ->
            val assetId = faviconAssetId(engine.id)
            // Kept inline only when the asset store can't take it.
            val inlineFavicon =
                if (engine.faviconBase64.isNullOrBlank()) {
                    assetStore.remove(assetId)
                    ""
                } else if (assetStore.putBase64(assetId, engine.faviconBase64)) {
                    ""
                } else {
                    engine.faviconBase64
                }
            val item =
                JSONObject().apply {
                    put("id", engine.id)
                    put("name", engine.name)
                    put("urlTemplate", engine.urlTemplate)
                    put("faviconBase64", inlineFavicon)
                    put("browserPackage", encodeCustomEngineBrowserPackage(engine.browserPackage))
                    if (engine.browserReset) put("browserReset", true)
                }
            array.put(item)
        }
        synchronized(customEnginesLock) {
            prefs.edit().putString(BasePreferences.KEY_CUSTOM_SEARCH_ENGINES, array.toString()).apply()
        }
    }

    private fun faviconAssetId(engineId: String): String =
        "${ManagedAssetStore.SEARCH_ENGINE_ICON_PREFIX}$engineId"
}
