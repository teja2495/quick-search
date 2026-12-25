package com.tk.quicksearch.tools.quickAnswer

/**
 * Shared Perplexity Agent API model configuration. Model ids are `vendor/model`, covering
 * Perplexity's own models and ones it hosts from OpenAI, Anthropic, Google, and xAI.
 */
object PerplexityModelCatalog {
    const val SONAR_MODEL_ID = "perplexity/sonar"
    private const val PERPLEXITY_PREFIX = "perplexity/"

    // Declared before FALLBACK_TEXT_MODELS, whose names are built with them during initialization.
    private val grokRegex = Regex("^grok-(\\d+(?:\\.\\d+)*)$")
    private val sizeRegex = Regex("^a?\\d+b$", RegexOption.IGNORE_CASE)
    private val dashedVersionRegex = Regex("(?<=-\\d{1,2})-(?=\\d{1,2}(?:-|$))")

    /** Used when the catalog cannot be loaded. */
    val FALLBACK_TEXT_MODELS: List<LlmTextModel> =
        listOf(
            textModel(SONAR_MODEL_ID),
            textModel("perplexity/hydra-1-flash"),
            textModel("openai/gpt-6-luna"),
            textModel("anthropic/claude-sonnet-5-6"),
            textModel("google/gemini-helium"),
        )

    /** The Agent API's `web_search` tool works with every model it lists. */
    fun textModel(id: String): LlmTextModel = LlmTextModel(id = id, displayName = displayNameFor(id))

    /** Models hosted under Perplexity's own name, plus the latest of each other vendor's families. */
    fun pickerModels(models: List<LlmTextModel>): List<LlmTextModel> {
        val featuredIds =
            models
                .groupBy { it.id.substringBefore('/', missingDelimiterValue = "") }
                .flatMap { (vendor, vendorModels) ->
                    val prefix = "$vendor/"
                    val unprefixed = vendorModels.map { it.copy(id = it.id.removePrefix(prefix)) }
                    latestOfVendor(vendor, unprefixed).map { prefix + it.id }
                }.toSet()
        return models.filter { it.id in featuredIds }.ifEmpty { models }
    }

    private fun latestOfVendor(
        vendor: String,
        models: List<LlmTextModel>,
    ): List<LlmTextModel> =
        when (vendor) {
            "openai" -> OpenAiModelCatalog.pickerModels(models)
            "anthropic" -> AnthropicModelCatalog.pickerModels(models)
            "google" -> GeminiModelCatalog.pickerModels(models)
            "xai" ->
                LlmModelVersions.filterLatest(models) { id ->
                    grokRegex.find(id)?.let { LlmModelVersions.familyVersion("grok", it.groupValues[1].split('.')) }
                }
            else -> models
        }

    /** Sonar, Perplexity's own search model, else any other model it hosts. */
    fun preferredModel(models: List<LlmTextModel>): String? =
        models.firstOrNull { it.id == SONAR_MODEL_ID }?.id
            ?: models.firstOrNull { it.id.startsWith(PERPLEXITY_PREFIX) }?.id

    /** Sonar and the explicit non-reasoning variants have no reasoning to turn on. */
    fun supportsThinking(modelId: String): Boolean {
        val id = modelId.trim().lowercase()
        return id != SONAR_MODEL_ID && !id.endsWith("-non-reasoning")
    }

    /** The model list has no names, so "anthropic/claude-opus-5-6" becomes "Claude Opus 5.6". */
    fun displayNameFor(modelId: String): String =
        modelId
            .trim()
            .substringAfter('/')
            .replace(dashedVersionRegex, ".")
            .split('-')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                when {
                    part.equals("gpt", ignoreCase = true) || part.equals("glm", ignoreCase = true) -> part.uppercase()
                    part.equals("deepseek", ignoreCase = true) -> "DeepSeek"
                    sizeRegex.matches(part) -> part.uppercase()
                    else -> part.replaceFirstChar { it.uppercaseChar() }
                }
            }
}
