package com.tk.quicksearch.tools.aiSearch

/** Shared Anthropic (Claude) model configuration defaults. */
object AnthropicModelCatalog {
    const val DEFAULT_MODEL_ID = "claude-haiku-5-5"
    const val DEFAULT_GROUNDING_ENABLED = true

    /**
     * Fallback list used when the model catalog cannot be fetched from the API.
     * Web search is supported via web_search_20250305 server-side tool.
     */
    val FALLBACK_TEXT_MODELS: List<LlmTextModel> =
        listOf(
            LlmTextModel(id = "claude-fable-5-2", displayName = "Claude Fable 5.2", supportsGrounding = true),
            LlmTextModel(id = "claude-opus-5-5", displayName = "Claude Opus 5.5", supportsGrounding = true),
            LlmTextModel(id = "claude-sonnet-5-5", displayName = "Claude Sonnet 5.5", supportsGrounding = true),
            LlmTextModel(id = "claude-haiku-5-5", displayName = "Claude Haiku 5.5", supportsGrounding = true),
        )

    private val familyModelRegex = Regex("^claude-(opus|sonnet|haiku|fable)-(\\d+(?:-\\d+)*)$")
    private val datedSnapshotSuffixRegex = Regex("-\\d{8}$")

    /** Picker list: the latest Opus, Sonnet, Haiku, and Fable. */
    fun pickerModels(models: List<LlmTextModel>): List<LlmTextModel> =
        LlmModelVersions.filterLatest(models) { id ->
            familyModelRegex.find(id.replace(datedSnapshotSuffixRegex, ""))?.groupValues?.let {
                LlmModelVersions.familyVersion(it[1], it[2].split('-'))
            }
        }

    /** All Claude models support system instructions and web search. */
    fun isLikelyTextModel(modelId: String): Boolean =
        modelId.lowercase().startsWith("claude-")
}
