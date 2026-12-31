package com.tk.quicksearch.search.data.preferences

import android.content.Context
import android.util.Log
import com.tk.quicksearch.shared.featureFlags.FeatureFlag
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderRegistry
import com.tk.quicksearch.tools.quickAnswer.LegacyPersonalContext
import com.tk.quicksearch.tools.quickAnswer.LlmModelSelection
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource

/** Provider selection and built-in provider settings, keyed by stable provider ID. */
class LlmPreferences(
    context: Context,
) : BasePreferences(context) {
    fun getQuickAnswerProviderId(): QuickAnswerLlmProviderId {
        val raw = prefs.getString(BasePreferences.KEY_QUICK_ANSWER_LLM_PROVIDER, null)
        return QuickAnswerLlmProviderId.fromStorageValue(raw)
    }

    fun setQuickAnswerProviderId(providerId: QuickAnswerLlmProviderId) {
        prefs.edit().putString(BasePreferences.KEY_QUICK_ANSWER_LLM_PROVIDER, providerId.storageValue).apply()
    }

    fun getApiKey(id: QuickAnswerLlmProviderId): String? {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return null
        return encryptedPrefs?.getString(definition.apiKeyPreference, null)?.takeIf { it.isNotBlank() }
    }

    fun setApiKey(id: QuickAnswerLlmProviderId, value: String?) {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return
        val securePrefs = encryptedPrefs ?: run {
            Log.e("LlmPreferences", "Encrypted storage unavailable; API key for ${id.storageValue} not saved")
            return
        }
        val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
        securePrefs.edit().putString(definition.apiKeyPreference, normalized).apply()
    }

    fun getPersonalContext(id: QuickAnswerLlmProviderId): String? {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return null
        val key = definition.personalContextPreference
        return encryptedPrefs?.getString(key, null)?.takeIf { it.isNotBlank() }
            ?: when (definition.legacyPersonalContext) {
                LegacyPersonalContext.NONE -> null
                LegacyPersonalContext.KEEP_PLAINTEXT_FALLBACK ->
                    prefs.getString(key, null)?.takeIf { it.isNotBlank() }
                LegacyPersonalContext.CLEAR_PLAINTEXT_ON_ENCRYPTED_WRITE -> prefs.getString(key, null)
            }
    }

    fun setPersonalContext(id: QuickAnswerLlmProviderId, value: String?) {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return
        val key = definition.personalContextPreference
        val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
        val securePrefs = encryptedPrefs
        when {
            normalized == null -> {
                securePrefs?.edit()?.remove(key)?.apply()
                prefs.edit().remove(key).apply()
            }
            securePrefs != null -> {
                securePrefs.edit().putString(key, normalized).apply()
                if (definition.legacyPersonalContext == LegacyPersonalContext.CLEAR_PLAINTEXT_ON_ENCRYPTED_WRITE) {
                    prefs.edit().remove(key).apply()
                }
            }
            definition.legacyPersonalContext != LegacyPersonalContext.NONE ->
                prefs.edit().putString(key, normalized).apply()
            else -> Log.e("LlmPreferences", "Encrypted storage unavailable; personal context for ${id.storageValue} not saved")
        }
    }

    fun getModel(id: QuickAnswerLlmProviderId): String {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return ""
        return prefs.getString(definition.modelPreference, null)?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let(definition.normalizeSavedModel)
            .orEmpty()
    }

    fun setModel(id: QuickAnswerLlmProviderId, value: String?) {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return
        val normalized = value?.trim()?.takeIf { it.isNotEmpty() }
        prefs.edit().putString(definition.modelPreference, normalized).apply()
    }

    fun isGroundingEnabled(id: QuickAnswerLlmProviderId): Boolean {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return false
        return definition.alwaysSearchesWeb ||
            prefs.getBoolean(definition.groundingPreference, definition.defaultGroundingEnabled)
    }

    fun setGroundingEnabled(id: QuickAnswerLlmProviderId, value: Boolean) {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return
        prefs.edit().putBoolean(definition.groundingPreference, value).apply()
    }

    fun isThinkingEnabled(id: QuickAnswerLlmProviderId): Boolean {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return false
        return definition.supportsThinkingRequest && prefs.getBoolean(definition.thinkingPreference, false)
    }

    fun setThinkingEnabled(id: QuickAnswerLlmProviderId, value: Boolean) {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return
        if (definition.supportsThinkingRequest) {
            prefs.edit().putBoolean(definition.thinkingPreference, value).apply()
        }
    }

    fun isFastModeEnabled(id: QuickAnswerLlmProviderId): Boolean {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return false
        return definition.supportsFastMode && prefs.getBoolean(definition.fastModePreference, false)
    }

    fun setFastModeEnabled(id: QuickAnswerLlmProviderId, value: Boolean) {
        val definition = QuickAnswerLlmProviderRegistry.definition(id) ?: return
        if (definition.supportsFastMode) {
            prefs.edit().putBoolean(definition.fastModePreference, value).apply()
        }
    }

    /** Models last checked in the multi-model picker, in the order they were saved. */
    fun getMultiModelSelections(): List<LlmModelSelection> =
        prefs.getString(KEY_MULTI_MODEL_SELECTIONS, null)
            ?.lineSequence()
            ?.mapNotNull(LlmModelSelection::decode)
            ?.distinct()
            ?.toList()
            .orEmpty()

    fun setMultiModelSelections(selections: List<LlmModelSelection>) {
        val encoded = selections.distinct().joinToString("\n") { it.encode() }
        prefs.edit().putString(KEY_MULTI_MODEL_SELECTIONS, encoded.takeIf { it.isNotEmpty() }).apply()
    }

    /** The decision model the user picked, or null to follow the default. */
    fun getDecisionModelSelection(): LlmModelSelection? =
        if (FeatureFlag.DECISION_MODEL.isEnabled) {
            prefs.getString(KEY_DECISION_MODEL, null)?.let(LlmModelSelection::decode)
        } else {
            null
        }

    fun setDecisionModelSelection(selection: LlmModelSelection) =
        prefs.edit().putString(KEY_DECISION_MODEL, selection.encode()).apply()

    /**
     * The Quick Answer source the user picked in settings, or null if they never picked one. Only a
     * pick is saved, so an unpicked source can follow the API key ([QuickAnswerSource.resolve]).
     */
    fun getQuickAnswerSourceChoice(): QuickAnswerSource? =
        QuickAnswerSource.fromStorageValue(prefs.getString(KEY_QUICK_ANSWER_SOURCE, null))

    fun getQuickAnswerSource(hasApiKey: Boolean): QuickAnswerSource =
        QuickAnswerSource.resolve(getQuickAnswerSourceChoice(), hasApiKey)

    fun setQuickAnswerSource(source: QuickAnswerSource) {
        prefs.edit().putString(KEY_QUICK_ANSWER_SOURCE, source.storageValue).apply()
    }

    private companion object {
        const val KEY_MULTI_MODEL_SELECTIONS = "ai_search_multi_model_selections"
        const val KEY_QUICK_ANSWER_SOURCE = "quick_answer_source_choice"
    }
}
