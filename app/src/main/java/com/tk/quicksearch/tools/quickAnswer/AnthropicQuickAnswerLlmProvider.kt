package com.tk.quicksearch.tools.quickAnswer

import android.content.Context

object AnthropicQuickAnswerLlmProvider : QuickAnswerLlmProvider {
    override val id: QuickAnswerLlmProviderId = QuickAnswerLlmProviderId.ANTHROPIC
    override val fallbackTextModels: List<LlmTextModel> = AnthropicModelCatalog.FALLBACK_TEXT_MODELS

    override suspend fun fetchAvailableTextModels(
        apiKey: String,
        context: Context,
    ): Result<List<LlmTextModel>> = AnthropicClient.fetchAvailableTextModels(apiKey, context)

    override suspend fun fetchAnswer(
        apiKey: String,
        context: Context,
        request: LlmRequest,
    ): Result<LlmResponse> {
        val client = AnthropicClient(apiKey = apiKey, context = context)
        return client.fetchAnswer(
            query = request.query,
            personalContext = request.personalContext,
            modelId = request.modelId,
            useGroundingWithGoogleSearch = request.useGroundingWithGoogleSearch,
            thinkingEnabled = request.thinkingEnabled,
            useSystemInstruction = request.useSystemInstruction,
            systemInstruction = request.systemInstruction,
            history = request.history,
        ).map(::LlmResponse)
    }
}
