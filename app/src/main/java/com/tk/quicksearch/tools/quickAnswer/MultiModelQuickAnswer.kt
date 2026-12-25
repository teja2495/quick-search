package com.tk.quicksearch.tools.quickAnswer

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.QuickAnswerState
import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.location.UserLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** The most models one multi-model Quick Answer asks at once. */
const val MAX_MULTI_MODEL_SELECTIONS = 5

/** One provider and model checked in the multi-model picker. */
data class LlmModelSelection(
    val providerId: QuickAnswerLlmProviderId,
    val modelId: String,
) {
    internal fun encode(): String = "${providerId.storageValue}$SEPARATOR$modelId"

    companion object {
        // Custom provider IDs contain ':', so a control character separates provider and model.
        private const val SEPARATOR = '\u001F'

        internal fun decode(raw: String): LlmModelSelection? {
            val provider = raw.substringBefore(SEPARATOR, "").trim()
            val model = raw.substringAfter(SEPARATOR, "").trim()
            if (provider.isEmpty() || model.isEmpty()) return null
            return LlmModelSelection(QuickAnswerLlmProviderId.fromStorageValue(provider), model)
        }
    }
}

/** The answer from one model in a multi-model Quick Answer, shown as one page of the result card. */
data class AiModelAnswerPage(
    val providerId: QuickAnswerLlmProviderId,
    val modelId: String,
    val modelDisplayName: String,
    val status: QuickAnswerStatus = QuickAnswerStatus.Loading,
    val answer: String? = null,
    val errorMessage: String? = null,
)

/**
 * Asks every model in [selections] the same question at once. Each page of [state] updates as its
 * model answers; the card's overall status turns Success once the first model finishes.
 */
internal fun CoroutineScope.launchMultiModelQuickAnswer(
    context: Context,
    userPreferences: UserAppPreferences,
    state: MutableStateFlow<QuickAnswerState>,
    query: String,
    selections: List<LlmModelSelection>,
    showToast: (Int) -> Unit,
) = launch {
    val pages =
        selections.map { selection ->
            val model = LlmModelCatalogCache.get(selection.providerId)?.firstOrNull { it.id == selection.modelId }
            AiModelAnswerPage(
                providerId = selection.providerId,
                modelId = selection.modelId,
                modelDisplayName = model?.displayName ?: selection.modelId,
            )
        }
    state.update {
        QuickAnswerState(
            status = QuickAnswerStatus.Loading,
            activeQuery = query,
            llmProviderId = selections.first().providerId,
            canRetry = false,
            modelPages = pages,
        )
    }

    // Models without their own web search share one provider lookup instead of one each.
    val sharedWebSearch: Deferred<Result<List<WebSearchResult>>>? =
        withContext(Dispatchers.IO) { userPreferences.getActiveWebSearchCredentials() }
            ?.let { credentials -> async(start = CoroutineStart.LAZY) { searchWeb(credentials, query) } }
    // One position for every model.
    val location = async { aiLocationContext(context, userPreferences) }
    var webSearchFailureShown = false

    coroutineScope {
        selections.forEachIndexed { index, selection ->
            launch {
                val startedAt = SystemClock.elapsedRealtime()
                if (BuildConfig.DEBUG) Log.d(LOG_TAG, "start ${selection.encodeForLog()}")
                val result =
                    fetchModelAnswer(
                        context = context,
                        userPreferences = userPreferences,
                        query = query,
                        selection = selection,
                        location = location,
                        sharedWebSearch = sharedWebSearch?.let { deferred -> { deferred.await() } },
                        onWebSearchFailure = {
                            if (!webSearchFailureShown) {
                                webSearchFailureShown = true
                                showToast(R.string.web_search_failed_toast)
                            }
                        },
                    )
                if (BuildConfig.DEBUG) {
                    val elapsed = SystemClock.elapsedRealtime() - startedAt
                    Log.d(LOG_TAG, "done ${selection.encodeForLog()} in ${elapsed}ms ok=${result.isSuccess}")
                }
                // A cancelled request can come back as a failed Result; drop it rather than show it.
                (result.exceptionOrNull() as? CancellationException)?.let { throw it }
                ensureActive()
                state.update { current ->
                    if (current.activeQuery != query || index !in current.modelPages.indices) return@update current
                    val page =
                        result.fold(
                            onSuccess = { answer ->
                                current.modelPages[index].copy(status = QuickAnswerStatus.Success, answer = answer)
                            },
                            onFailure = { error ->
                                current.modelPages[index].copy(
                                    status = QuickAnswerStatus.Error,
                                    errorMessage = aiErrorMessage(context, error),
                                )
                            },
                        )
                    current.copy(
                        status = QuickAnswerStatus.Success,
                        modelPages = current.modelPages.toMutableList().also { it[index] = page },
                    )
                }
            }
        }
    }
    // Unused when every model searches the web itself; a lazy child never started would keep
    // this job from completing.
    sharedWebSearch?.cancel()
}

private const val LOG_TAG = "MultiModelQuickAnswer"

private fun LlmModelSelection.encodeForLog(): String = "${providerId.storageValue}/$modelId"

private suspend fun fetchModelAnswer(
    context: Context,
    userPreferences: UserAppPreferences,
    query: String,
    selection: LlmModelSelection,
    location: Deferred<UserLocation?>,
    sharedWebSearch: (suspend () -> Result<List<WebSearchResult>>)?,
    onWebSearchFailure: () -> Unit,
): Result<String> {
    val providerId = selection.providerId
    val modelId = selection.modelId
    // Provider lookup and key decryption read encrypted preferences; keep them off Main.
    val settings =
        withContext(Dispatchers.IO) {
            ProviderRequestSettings(
                provider = QuickAnswerLlmProviderRegistry.get(providerId, context),
                apiKey = userPreferences.getLlmApiKey(providerId)?.trim(),
                personalContext = userPreferences.getLlmPersonalContext(providerId).orEmpty(),
                groundingEnabled = userPreferences.isLlmGroundingEnabled(providerId),
                thinkingEnabled = userPreferences.isLlmThinkingEnabled(providerId),
            )
        }
    if (settings.apiKey.isNullOrBlank()) {
        return Result.failure(IllegalStateException(context.getString(R.string.quick_answer_error_no_key)))
    }
    val models = LlmModelCatalogCache.get(providerId) ?: settings.provider.fallbackTextModels
    val model = models.firstOrNull { it.id == modelId }
    val webSearch =
        prepareWebSearch(
            userPreferences = userPreferences,
            searchQuery = query,
            prompt = query,
            nativeSearchSupported =
                providerSupportsNativeSearch(providerId) && modelSupportsGrounding(modelId, models, providerId),
            nativeSearchRequested = settings.groundingEnabled,
            onWebSearchFailure = onWebSearchFailure,
            sharedWebSearch = sharedWebSearch,
        )
    val useSystemInstruction = model?.supportsSystemInstructions != false
    return settings.provider
            .fetchAnswer(
                apiKey = settings.apiKey,
                context = context,
                request =
                    LlmRequest(
                        query = webSearch.prompt,
                        personalContext =
                            if (useSystemInstruction) {
                                personalContextWithLocation(settings.personalContext, location.await())
                            } else {
                                null
                            },
                        modelId = modelId,
                        useGroundingWithGoogleSearch = webSearch.useNativeSearch,
                        thinkingEnabled = settings.thinkingEnabled && isThinkingRequestSupported(providerId),
                        useSystemInstruction = useSystemInstruction,
                        sessionId = UUID.randomUUID().toString(),
                    ),
        ).map { it.text }
}

private class ProviderRequestSettings(
    val provider: QuickAnswerLlmProvider,
    val apiKey: String?,
    val personalContext: String,
    val groundingEnabled: Boolean,
    val thinkingEnabled: Boolean,
)

/** The message shown for a failed AI request; shared by single and multi-model searches. */
internal fun aiErrorMessage(
    context: Context,
    error: Throwable,
): String {
    val message = error.message
    return when {
        message?.startsWith("Request failed") == true -> {
            val code = message.substringAfter("Request failed (").substringBefore(")").toIntOrNull()
            if (code != null) context.getString(R.string.error_gemini_request_failed, code) else message
        }
        message == "Unable to load Gemini models" -> context.getString(R.string.error_gemini_load_models_failed)
        message == "Empty response from Gemini" -> context.getString(R.string.error_gemini_empty_response)
        else -> message ?: context.getString(R.string.quick_answer_error_generic)
    }
}
