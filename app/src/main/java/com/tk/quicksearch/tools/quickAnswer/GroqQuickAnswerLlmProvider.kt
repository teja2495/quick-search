package com.tk.quicksearch.tools.quickAnswer

import android.content.Context

object GroqQuickAnswerLlmProvider : QuickAnswerLlmProvider {
    override val id: QuickAnswerLlmProviderId = QuickAnswerLlmProviderId.GROQ
    override val fallbackTextModels: List<LlmTextModel> = GroqModelCatalog.FALLBACK_TEXT_MODELS

    override suspend fun fetchAvailableTextModels(
        apiKey: String,
        context: Context,
    ): Result<List<LlmTextModel>> = GroqClient.fetchAvailableTextModels(apiKey, context)

    override suspend fun fetchAnswer(
        apiKey: String,
        context: Context,
        request: LlmRequest,
    ): Result<LlmResponse> {
        val client = GroqClient(apiKey = apiKey, context = context)
        return client.fetchAnswer(
            query = request.query,
            personalContext = request.personalContext,
            modelId = request.modelId,
            thinkingEnabled = request.thinkingEnabled,
            useSystemInstruction = request.useSystemInstruction,
            systemInstruction = request.systemInstruction,
            history = request.history,
            responseMimeType = request.responseMimeType,
            advancedPayloadJson = request.advancedPayloadJson,
        ).map(::LlmResponse)
    }
}
