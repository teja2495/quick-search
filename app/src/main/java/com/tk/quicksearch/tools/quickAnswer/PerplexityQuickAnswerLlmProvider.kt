package com.tk.quicksearch.tools.quickAnswer

import android.content.Context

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
    ): Result<LlmResponse> = PerplexityClient(apiKey).fetchAnswer(request).map(::LlmResponse)
}
