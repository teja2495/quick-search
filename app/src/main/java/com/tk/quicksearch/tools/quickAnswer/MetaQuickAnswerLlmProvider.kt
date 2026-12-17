package com.tk.quicksearch.tools.quickAnswer

import android.content.Context

object MetaQuickAnswerLlmProvider : QuickAnswerLlmProvider {
    override val id: QuickAnswerLlmProviderId = QuickAnswerLlmProviderId.META
    override val fallbackTextModels: List<LlmTextModel> = MetaModelCatalog.FALLBACK_TEXT_MODELS

    override suspend fun fetchAvailableTextModels(
        apiKey: String,
        context: Context,
    ): Result<List<LlmTextModel>> = MetaClient.fetchAvailableTextModels(apiKey, context)

    override suspend fun fetchAnswer(
        apiKey: String,
        context: Context,
        request: LlmRequest,
    ): Result<LlmResponse> =
        MetaClient(apiKey = apiKey, context = context).fetchAnswer(
            query = request.query,
            personalContext = request.personalContext,
            modelId = request.modelId,
            useGrounding = request.useGroundingWithGoogleSearch,
            thinkingEnabled = request.thinkingEnabled,
            useSystemInstruction = request.useSystemInstruction,
            systemInstruction = request.systemInstruction,
            history = request.history,
            responseMimeType = request.responseMimeType,
        ).map(::LlmResponse)
}
