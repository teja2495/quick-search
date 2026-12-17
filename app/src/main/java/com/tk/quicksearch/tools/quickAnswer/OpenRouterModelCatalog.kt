package com.tk.quicksearch.tools.quickAnswer

import java.util.concurrent.ConcurrentHashMap

/** Shared OpenRouter model configuration and per-model capabilities learned from the live catalog. */
object OpenRouterModelCatalog {
    private const val FREE_SUFFIX = ":free"
    const val FREE_ROUTER_MODEL_ID = "openrouter/free"
    const val AUTO_ROUTER_MODEL_ID = "openrouter/auto"

    /** Used when the catalog cannot be loaded; the free router always exists and needs no credits. */
    val FALLBACK_TEXT_MODELS: List<LlmTextModel> =
        listOf(
            textModel(FREE_ROUTER_MODEL_ID, "Free Models Router"),
            textModel(AUTO_ROUTER_MODEL_ID, "Auto Router"),
        )

    /** Models whose reasoning can be switched on and off, from the last catalog this process loaded. */
    private val toggleableReasoningModels: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun textModel(
        id: String,
        displayName: String,
    ): LlmTextModel =
        LlmTextModel(
            id = id,
            displayName = displayName,
            supportsSystemInstructions = true,
            // OpenRouter's web plugin grounds any model.
            supportsGrounding = true,
        )

    fun isFreeModel(modelId: String): Boolean = modelId.trim().endsWith(FREE_SUFFIX, ignoreCase = true)

    /** Free models plus the free router, shown before the user searches the full catalog. */
    fun pickerModels(models: List<LlmTextModel>): List<LlmTextModel> =
        models.filter { isFreeModel(it.id) || it.id == FREE_ROUTER_MODEL_ID }.ifEmpty { models }

    /** First free model in the catalog's display order. */
    fun preferredModel(models: List<LlmTextModel>): String? = models.firstOrNull { isFreeModel(it.id) }?.id

    fun recordReasoningSupport(toggleableModelIds: Set<String>) {
        toggleableReasoningModels.clear()
        toggleableReasoningModels.addAll(toggleableModelIds)
    }

    fun supportsReasoningToggle(modelId: String): Boolean = modelId.trim() in toggleableReasoningModels
}
