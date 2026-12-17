package com.tk.quicksearch.tools.quickAnswer

import android.content.Context

object OpenRouterQuickAnswerLlmProvider : QuickAnswerLlmProvider {
    override val id: QuickAnswerLlmProviderId = QuickAnswerLlmProviderId.OPENROUTER
    override val fallbackTextModels: List<LlmTextModel> = OpenRouterModelCatalog.FALLBACK_TEXT_MODELS

    override suspend fun fetchAvailableTextModels(
        apiKey: String,
        context: Context,
    ): Result<List<LlmTextModel>> = OpenRouterClient.fetchAvailableTextModels(apiKey, context)

    override suspend fun fetchAnswer(
        apiKey: String,
        context: Context,
        request: LlmRequest,
    ): Result<LlmResponse> =
        OpenRouterClient(apiKey = apiKey).fetchAnswer(
            query = request.query,
            personalContext = request.personalContext,
            modelId = request.modelId,
            useWebSearch = request.useGroundingWithGoogleSearch,
            thinkingEnabled = request.thinkingEnabled,
            useSystemInstruction = request.useSystemInstruction,
            systemInstruction = request.systemInstruction,
            history = request.history,
            advancedPayloadJson = request.advancedPayloadJson,
        ).map(::LlmResponse)
}
