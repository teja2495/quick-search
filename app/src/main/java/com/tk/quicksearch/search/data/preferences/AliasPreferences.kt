package com.tk.quicksearch.search.data.preferences

import android.content.Context
import com.tk.quicksearch.searchEngines.AliasValidator.isValidGeneralAliasCode
import com.tk.quicksearch.searchEngines.AliasValidator.normalizeShortcutCodeInput
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.searchEngines.getDefaultShortcutCode

open class AliasPreferences(
    context: Context,
) : BasePreferences(context) {
    private val customizationStore = SearchCustomizationStore(context)

    private val index: AliasIndex get() = AliasIndexCache.get(customizationStore)

    fun getAliasCode(engine: SearchEngine): String {
        val current = index
        val targetId = engine.name
        val rawValue = current.rawByTargetId[targetId] ?: return engine.getDefaultShortcutCode()
        if (rawValue.isEmpty()) return ""
        val validNormalized = current.validWordsById[targetId]
        if (validNormalized != null) {
            if (rawValue != validNormalized) {
                customizationStore.putString("${BasePreferences.KEY_ALIAS_CODE_PREFIX}$targetId", validNormalized)
            }
            return validNormalized
        }
        customizationStore.putString("${BasePreferences.KEY_ALIAS_CODE_PREFIX}$targetId", null)
        return ""
    }

    fun setAliasCode(
        engine: SearchEngine,
        code: String,
    ) {
        val aliasKey = "${BasePreferences.KEY_ALIAS_CODE_PREFIX}${engine.name}"
        val normalizedCode = normalizeShortcutCodeInput(code)
        if (normalizedCode.isEmpty()) {
            customizationStore.putString(aliasKey, "")
            return
        }
        if (!isValidGeneralAliasCode(normalizedCode)) {
            return
        }
        customizationStore.putString(aliasKey, normalizedCode)
    }

    fun getAliasCode(targetId: String): String? {
        val current = index
        val rawValue = current.rawByTargetId[targetId] ?: return null
        if (rawValue.isEmpty()) return ""
        val validNormalized = current.validWordsById[targetId]
        if (validNormalized != null) return validNormalized
        customizationStore.putString("${BasePreferences.KEY_ALIAS_CODE_PREFIX}$targetId", null)
        return null
    }

    fun getAliasCodeAllowSingleChar(targetId: String): String? {
        val current = index
        if (targetId !in current.rawByTargetId) return null
        return current.validWordsById[targetId]
    }

    fun setAliasCode(
        targetId: String,
        code: String,
    ) {
        val aliasKey = "${BasePreferences.KEY_ALIAS_CODE_PREFIX}$targetId"
        val normalizedCode = normalizeShortcutCodeInput(code)
        if (normalizedCode.isEmpty()) {
            customizationStore.putString(aliasKey, "")
            return
        }
        if (!isValidGeneralAliasCode(normalizedCode)) {
            return
        }
        customizationStore.putString(aliasKey, normalizedCode)
    }

    fun clearAliasCode(targetId: String) {
        val aliasKey = "${BasePreferences.KEY_ALIAS_CODE_PREFIX}$targetId"
        customizationStore.putString(aliasKey, null)
    }

    fun setAliasCodeAllowSingleChar(
        targetId: String,
        code: String,
    ) {
        val aliasKey = "${BasePreferences.KEY_ALIAS_CODE_PREFIX}$targetId"
        val normalizedCode = normalizeShortcutCodeInput(code)
        if (normalizedCode.isEmpty()) {
            customizationStore.putString(aliasKey, null)
            return
        }
        customizationStore.putString(aliasKey, normalizedCode)
    }

    fun getAllAliasCodes(): Map<SearchEngine, String> =
        SearchEngine.values().associateWith { getAliasCode(it) }

    fun getAllAliasWordsById(): Map<String, String> = index.validWordsById

    private class AliasIndex(
        val version: Long,
        val source: Any,
        val rawByTargetId: Map<String, String>,
        val validWordsById: Map<String, String>,
    )

    private object AliasIndexCache {
        private val lock = Any()

        @Volatile
        private var index: AliasIndex? = null

        fun get(store: SearchCustomizationStore): AliasIndex {
            val current = index
            if (current != null && isCurrent(current, store)) return current
            return synchronized(lock) {
                index?.takeIf { isCurrent(it, store) }
                    ?: build(store).also { index = it }
            }
        }

        private fun isCurrent(
            index: AliasIndex,
            store: SearchCustomizationStore,
        ): Boolean = index.version == SearchCustomizationStore.version && index.source === store.preferencesIdentity

        private fun build(store: SearchCustomizationStore): AliasIndex {
            val version = SearchCustomizationStore.version
            val rawByTargetId = HashMap<String, String>()
            val validWordsById = HashMap<String, String>()
            for ((key, value) in store.rawSnapshot()) {
                if (value !is String || !key.startsWith(BasePreferences.KEY_ALIAS_CODE_PREFIX)) continue
                val targetId = key.removePrefix(BasePreferences.KEY_ALIAS_CODE_PREFIX)
                rawByTargetId[targetId] = value
                if (value.isNotEmpty()) {
                    val normalized = normalizeShortcutCodeInput(value)
                    if (isValidGeneralAliasCode(normalized)) {
                        validWordsById[targetId] = normalized
                    }
                }
            }
            return AliasIndex(
                version = version,
                source = store.preferencesIdentity,
                rawByTargetId = rawByTargetId,
                validWordsById = validWordsById,
            )
        }
    }
}
