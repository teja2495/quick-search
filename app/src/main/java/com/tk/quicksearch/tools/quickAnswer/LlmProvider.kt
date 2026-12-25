package com.tk.quicksearch.tools.quickAnswer

import android.content.Context

/** Generic model option for UI selection and request routing across LLM providers. */
data class LlmTextModel(
    val id: String,
    val displayName: String,
    val supportsSystemInstructions: Boolean = true,
    val supportsGrounding: Boolean = true,
)

/** Keeps a selection only when it is present in a successfully loaded live catalog. */
fun resolveModelSelection(
    selectedModelId: String,
    availableModels: List<LlmTextModel>,
): String =
    selectedModelId.trim().takeIf { selected ->
        selected.isNotEmpty() && availableModels.any { it.id == selected }
    }.orEmpty()

/** Keeps a still-available selection; otherwise picks the provider's default from the live catalog. */
fun resolveModelSelectionOrDefault(
    providerId: QuickAnswerLlmProviderId,
    selectedModelId: String,
    availableModels: List<LlmTextModel>,
): String =
    resolveModelSelection(selectedModelId, availableModels)
        .ifEmpty { LlmDefaultModels.pick(providerId, availableModels) }

/** Shared request contract so callers don't depend on provider-specific payload formats. */
data class LlmRequest(
    val query: String,
    val personalContext: String? = null,
    val modelId: String,
    val useGroundingWithGoogleSearch: Boolean,
    val thinkingEnabled: Boolean = false,
    /** Trades some search depth for speed; set by providers that support it. */
    val fastModeEnabled: Boolean = false,
    val useSystemInstruction: Boolean,
    val systemInstruction: String? = null,
    val responseMimeType: String = "text/plain",
    val advancedPayloadJson: String? = null,
    /** Earlier turns of the conversation, sent as real messages before [query]. */
    val history: List<AiConversationTurn> = emptyList(),
    /** Stable for every request of one conversation, for providers that route or cache by session. */
    val sessionId: String? = null,
)

/** Provider response plus request-level delivery details needed by the result UI. */
data class LlmResponse(
    val text: String,
    val webSearchDisabledForRequest: Boolean = false,
)

/** Current Quick Answer LLM providers. */
data class QuickAnswerLlmProviderId(
    val storageValue: String,
) {
    val isCustom: Boolean
        get() = storageValue.startsWith(CUSTOM_PREFIX)

    val customId: String?
        get() = storageValue.removePrefix(CUSTOM_PREFIX).takeIf { isCustom && it.isNotBlank() }

    companion object {
        private const val CUSTOM_PREFIX = "custom:"

        val GEMINI = QuickAnswerLlmProviderId("gemini")
        val PERPLEXITY = QuickAnswerLlmProviderId("perplexity")
        val OPENAI = QuickAnswerLlmProviderId("openai")
        val ANTHROPIC = QuickAnswerLlmProviderId("anthropic")
        val GROQ = QuickAnswerLlmProviderId("groq")
        val META = QuickAnswerLlmProviderId("meta")
        val OPENCODE = QuickAnswerLlmProviderId("opencode")
        val OPENROUTER = QuickAnswerLlmProviderId("openrouter")
        val entries: List<QuickAnswerLlmProviderId>
            get() = QuickAnswerLlmProviderRegistry.ids

        fun defaultPriority(id: QuickAnswerLlmProviderId): Int =
            if (id.isCustom) QuickAnswerLlmProviderRegistry.CUSTOM_PRIORITY
            else QuickAnswerLlmProviderRegistry.definition(id)?.priority ?: Int.MAX_VALUE

        /** Highest-priority provider in [ids]; ties keep the original order. */
        fun preferredOf(ids: Iterable<QuickAnswerLlmProviderId>): QuickAnswerLlmProviderId? =
            ids.minByOrNull(::defaultPriority)

        fun custom(id: String): QuickAnswerLlmProviderId =
            QuickAnswerLlmProviderId("$CUSTOM_PREFIX${id.trim()}")

        fun fromStorageValue(value: String?): QuickAnswerLlmProviderId =
            when {
                value.isNullOrBlank() -> GEMINI
                value.startsWith(CUSTOM_PREFIX) -> QuickAnswerLlmProviderId(value)
                else -> entries.firstOrNull { it.storageValue == value } ?: GEMINI
            }

        fun detectFromApiKey(apiKey: String?): QuickAnswerLlmProviderId =
            apiKey?.trim()?.takeIf { it.isNotEmpty() }
                ?.let(QuickAnswerLlmProviderRegistry::detect) ?: GEMINI
    }
}

/** Provider abstraction for Quick Answer style LLM requests. */
interface QuickAnswerLlmProvider {
    val id: QuickAnswerLlmProviderId
    val fallbackTextModels: List<LlmTextModel>

    /** Model used when nothing is selected: the provider's preferred pick from its fallback list. */
    val defaultModelId: String
        get() = LlmDefaultModels.pick(id, fallbackTextModels)

    suspend fun fetchAvailableTextModels(
        apiKey: String,
        context: Context,
    ): Result<List<LlmTextModel>>

    suspend fun fetchAnswer(
        apiKey: String,
        context: Context,
        request: LlmRequest,
    ): Result<LlmResponse>
}
