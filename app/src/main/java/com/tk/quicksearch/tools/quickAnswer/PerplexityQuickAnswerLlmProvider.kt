package com.tk.quicksearch.tools.quickAnswer

import android.content.Context
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object PerplexityQuickAnswerLlmProvider : QuickAnswerLlmProvider {
    override val id: QuickAnswerLlmProviderId = QuickAnswerLlmProviderId.PERPLEXITY
    override val fallbackTextModels: List<LlmTextModel> = PerplexityModelCatalog.FALLBACK_TEXT_MODELS

    override suspend fun fetchAvailableTextModels(
        apiKey: String,
        context: Context,
    ): Result<List<LlmTextModel>> = PerplexityClient.fetchAvailableTextModels(apiKey)

    override suspend fun fetchAnswer(
        apiKey: String,
        context: Context,
        request: LlmRequest,
    ): Result<LlmResponse> {
        val fastMode = withContext(Dispatchers.IO) { UserAppPreferences(context).isLlmFastModeEnabled(id) }
        return PerplexityClient(apiKey)
            .fetchAnswer(request.copy(fastModeEnabled = fastMode))
            .map(::LlmResponse)
    }
}
