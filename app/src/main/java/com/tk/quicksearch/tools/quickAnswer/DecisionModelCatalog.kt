package com.tk.quicksearch.tools.quickAnswer

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Last live decision model lists, kept apart from the text model lists of the same providers. */
internal object DecisionModelCatalogCache : LlmModelCatalogStore("decision_model_catalog_cache")

/**
 * Models served by the providers' Decisions APIs, which answer yes/no, choice, and score questions
 * instead of writing text. They can't answer in a chat, so they have their own list and selection.
 */
internal object DecisionModelCatalog {
    /** Providers with a Decisions API, in the order the default model is looked for. */
    val PROVIDER_ORDER: List<QuickAnswerLlmProviderId> =
        listOf(
            QuickAnswerLlmProviderId.PERPLEXITY,
            QuickAnswerLlmProviderId.GEMINI,
            QuickAnswerLlmProviderId.OPENAI,
            QuickAnswerLlmProviderId.OPENROUTER,
            QuickAnswerLlmProviderId.OPENCODE,
        )

    private const val PERPLEXITY_FLASH_ID = "pplx-decider-flash-latest"
    private val geminiRegex = Regex("^gemini-decision-(\\d+(?:\\.\\d+)*)$", RegexOption.IGNORE_CASE)

    /** Models that need no lookup, also used when a live list can't be loaded. */
    private val KNOWN_MODELS: Map<QuickAnswerLlmProviderId, List<LlmTextModel>> =
        mapOf(
            QuickAnswerLlmProviderId.PERPLEXITY to
                listOf(
                    model(PERPLEXITY_FLASH_ID, "Decider Flash Latest"),
                    model("pplx-decider-latest", "Decider Latest"),
                    model("pplx-decider-flash-v1.3", "Decider Flash v1.3"),
                    model("pplx-decider-v1.3", "Decider v1.3"),
                    model("pplx-decider-v1.2", "Decider v1.2"),
                ),
            QuickAnswerLlmProviderId.GEMINI to
                listOf(
                    model("gemini-decision-2", "Gemini Decision 2"),
                    model("gemini-decision-1", "Gemini Decision 1"),
                ),
            QuickAnswerLlmProviderId.OPENAI to listOf(model("gpt-6-luna", "GPT 6 Luna")),
        )

    fun supports(providerId: QuickAnswerLlmProviderId): Boolean = providerId in PROVIDER_ORDER

    fun knownModels(providerId: QuickAnswerLlmProviderId): List<LlmTextModel> =
        KNOWN_MODELS[providerId].orEmpty()

    /** Perplexity and OpenAI don't mark decision models in their lists, so theirs are fixed. */
    fun hasLiveCatalog(providerId: QuickAnswerLlmProviderId): Boolean =
        providerId == QuickAnswerLlmProviderId.GEMINI ||
            providerId == QuickAnswerLlmProviderId.OPENROUTER ||
            providerId == QuickAnswerLlmProviderId.OPENCODE

    /**
     * The saved [selection] while its provider still has a key and still lists the model, otherwise
     * the default of the first configured provider in [PROVIDER_ORDER]. Null while a list that
     * decides the answer is still missing from [modelsByProvider], or when nothing is available.
     */
    fun resolveSelection(
        selection: LlmModelSelection?,
        configuredProviderIds: Set<QuickAnswerLlmProviderId>,
        modelsByProvider: Map<QuickAnswerLlmProviderId, List<LlmTextModel>>,
    ): LlmModelSelection? {
        if (selection != null && supports(selection.providerId) && selection.providerId in configuredProviderIds) {
            // Keep it while its list is loading or could not be loaded.
            val models = modelsByProvider[selection.providerId]
            if (models.isNullOrEmpty() || models.any { it.id == selection.modelId }) return selection
        }
        for (providerId in PROVIDER_ORDER) {
            if (providerId !in configuredProviderIds) continue
            val models = modelsByProvider[providerId] ?: return null
            defaultModel(providerId, models)?.let { return LlmModelSelection(providerId, it) }
        }
        return null
    }

    fun defaultModel(
        providerId: QuickAnswerLlmProviderId,
        models: List<LlmTextModel>,
    ): String? {
        val preferred =
            when (providerId) {
                QuickAnswerLlmProviderId.PERPLEXITY ->
                    models.firstOrNull { it.id == PERPLEXITY_FLASH_ID } ?: models.firstOrNull { "flash" in it.id }
                QuickAnswerLlmProviderId.GEMINI ->
                    LlmDefaultModels
                        .latestVersion(models) { geminiRegex.find(it)?.groupValues?.get(1)?.split('.') }
                        ?.let { id -> models.firstOrNull { it.id == id } }
                QuickAnswerLlmProviderId.OPENROUTER,
                QuickAnswerLlmProviderId.OPENCODE,
                -> models.firstOrNull { isFree(it.id) }
                else -> null
            }
        return (preferred ?: models.firstOrNull())?.id
    }

    /** OpenRouter marks free models with `:free`, OpenCode with `-free`. */
    private fun isFree(modelId: String): Boolean = modelId.endsWith(":free") || modelId.endsWith("-free")

    /** OpenCode lists decision models beside text models, told apart only by their ids. */
    fun isOpenCodeDecisionModel(modelId: String): Boolean {
        val id = modelId.trim().lowercase()
        return id.startsWith("jev-") || id.startsWith("gemini-decision-") || "-decision" in id
    }

    /** Loads the live list, keeping the known models when a provider lists none of its own. */
    suspend fun fetch(
        providerId: QuickAnswerLlmProviderId,
        apiKey: String,
    ): Result<List<LlmTextModel>> =
        when (providerId) {
            QuickAnswerLlmProviderId.GEMINI ->
                getModels("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1000", "x-goog-api-key", apiKey)
                    .mapCatching { raw -> parseGeminiModels(raw).ifEmpty { knownModels(providerId) } }
            QuickAnswerLlmProviderId.OPENROUTER ->
                getModels(
                    "https://openrouter.ai/api/v1/models?output_modalities=decisions",
                    "Authorization",
                    "Bearer $apiKey",
                ).mapCatching(::parseOpenRouterModels)
            QuickAnswerLlmProviderId.OPENCODE -> OpenCodeClient.fetchAvailableDecisionModels(apiKey)
            else -> Result.success(knownModels(providerId))
        }

    internal fun parseGeminiModels(raw: String): List<LlmTextModel> {
        val data = JSONObject(raw).optJSONArray("models") ?: JSONArray()
        return (0 until data.length())
            .mapNotNull { index ->
                val item = data.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("name").removePrefix("models/")
                if (!geminiRegex.matches(id)) return@mapNotNull null
                model(id, item.optString("displayName").ifBlank { OpenAiModelCatalog.displayNameFor(id) })
            }.distinctBy { it.id }
    }

    internal fun parseOpenRouterModels(raw: String): List<LlmTextModel> {
        val data = JSONObject(raw).optJSONArray("data") ?: JSONArray()
        return (0 until data.length())
            .mapNotNull { index ->
                val item = data.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id").trim().ifEmpty { return@mapNotNull null }
                val outputs = item.optJSONObject("architecture")?.optJSONArray("output_modalities")
                val decides = outputs != null && (0 until outputs.length()).any { outputs.optString(it) == "decisions" }
                if (decides) model(id, item.optString("name").trim().ifEmpty { id }) else null
            }.distinctBy { it.id }
    }

    private suspend fun getModels(
        url: String,
        authHeader: String,
        authValue: String,
    ): Result<String> =
        withCancellableHttp {
            runCatching {
                val connection =
                    (URL(url).openConnection() as HttpURLConnection).trackCancellation().apply {
                        requestMethod = "GET"
                        setRequestProperty(authHeader, authValue)
                        connectTimeout = 15000
                        readTimeout = 20000
                    }
                try {
                    val code = connection.responseCode
                    if (code !in 200..299) throw IOException("Failed to load decision models ($code)")
                    connection.inputStream.bufferedReader().use { it.readText() }
                } finally {
                    connection.disconnect()
                }
            }
        }

    private fun model(
        id: String,
        name: String,
    ) = LlmTextModel(id = id, displayName = name, supportsSystemInstructions = false, supportsGrounding = false)
}
