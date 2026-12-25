package com.tk.quicksearch.tools.quickAnswer

import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Prompt and native-search flag for one request after the web search setting is applied. */
data class PreparedWebSearch(
    val prompt: String,
    val useNativeSearch: Boolean,
)

/** Whether the provider can run its own web search as part of an answer request. */
fun providerSupportsNativeSearch(providerId: QuickAnswerLlmProviderId): Boolean =
    QuickAnswerLlmProviderRegistry.definition(providerId)?.supportsNativeSearch ?: false

/** Whether the provider searches the web for every answer, whatever the saved web search setting says. */
fun alwaysSearchesWeb(providerId: QuickAnswerLlmProviderId): Boolean =
    QuickAnswerLlmProviderRegistry.definition(providerId)?.alwaysSearchesWeb ?: false

/** Whether the provider offers a faster web search, shown as Fast Mode in place of Web Search. */
fun supportsFastMode(providerId: QuickAnswerLlmProviderId): Boolean =
    QuickAnswerLlmProviderRegistry.definition(providerId)?.supportsFastMode ?: false

/** Whether this provider/model exposes a user-controllable thinking mode. */
fun supportsThinkingControl(
    providerId: QuickAnswerLlmProviderId,
    modelId: String,
): Boolean {
    val definition = QuickAnswerLlmProviderRegistry.definition(providerId) ?: return false
    return modelId.isNotBlank() && definition.supportsThinkingRequest && definition.supportsModelThinking(modelId)
}

/** Whether a request to this provider may carry the thinking flag at all. */
fun isThinkingRequestSupported(providerId: QuickAnswerLlmProviderId): Boolean =
    QuickAnswerLlmProviderRegistry.definition(providerId)?.supportsThinkingRequest ?: false

/** Whether web search can be requested for this provider/model combination. */
fun isWebSearchAvailable(
    providerId: QuickAnswerLlmProviderId,
    modelSupportsGrounding: Boolean,
    hasWebSearchKey: Boolean,
): Boolean =
    hasWebSearchKey ||
        (providerSupportsNativeSearch(providerId) && modelSupportsGrounding)

/** Whether [modelId] can ground answers itself, including when no live catalog entry is available. */
fun modelSupportsGrounding(
    modelId: String,
    models: List<LlmTextModel>,
    providerId: QuickAnswerLlmProviderId,
): Boolean =
    modelId.isNotBlank() &&
        (models.firstOrNull { it.id == modelId }?.supportsGrounding
            ?: QuickAnswerLlmProviderRegistry.definition(providerId)?.supportsGroundingWithoutCatalog?.invoke(modelId)
            ?: false)

/**
 * Applies the web search setting to one request. If the web search provider fails, the prompt is
 * sent unchanged and the model's own web search is used when it is available and turned on.
 *
 * @param onWebSearchFailure invoked when the provider call fails, so callers can surface a toast.
 * @param sharedWebSearch runs the provider lookup; requests for the same question can share one.
 */
suspend fun prepareWebSearch(
    userPreferences: UserAppPreferences,
    searchQuery: String,
    prompt: String,
    nativeSearchSupported: Boolean,
    nativeSearchRequested: Boolean,
    onWebSearchFailure: () -> Unit = {},
    sharedWebSearch: (suspend () -> Result<List<WebSearchResult>>)? = null,
): PreparedWebSearch {
    val (mode, credentials) =
        withContext(Dispatchers.IO) {
            userPreferences.getWebSearchMode() to userPreferences.getActiveWebSearchCredentials()
        }
    val plan =
        resolveWebSearchPlan(
            mode = mode,
            hasWebSearchKey = credentials != null,
            nativeSearchSupported = nativeSearchSupported,
            nativeSearchRequested = nativeSearchRequested,
        )
    if (!plan.useWebSearchProvider || credentials == null) {
        return PreparedWebSearch(prompt = prompt, useNativeSearch = plan.useNativeSearch)
    }
    return (sharedWebSearch?.invoke() ?: searchWeb(credentials, searchQuery))
        .fold(
            onSuccess = { results ->
                PreparedWebSearch(
                    prompt = buildPromptWithWebResults(prompt, results),
                    useNativeSearch = false,
                )
            },
            onFailure = { error ->
                if (error is CancellationException) throw error
                onWebSearchFailure()
                PreparedWebSearch(
                    prompt = prompt,
                    useNativeSearch = nativeSearchSupported && nativeSearchRequested,
                )
            },
        )
}
