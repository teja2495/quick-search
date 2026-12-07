package com.tk.quicksearch.tools.aiSearch

/** Speech-to-text models of the AI providers that offer them, for voice typing. */
object VoiceTranscriptionModelCatalog {
    /** OpenAI's `/v1/audio/transcriptions` models. */
    private val OPENAI_MODELS: List<LlmTextModel> =
        listOf(
            LlmTextModel(id = "gpt-4o-transcribe", displayName = "GPT-4o Transcribe"),
            LlmTextModel(id = "gpt-4o-mini-transcribe", displayName = "GPT-4o Mini Transcribe"),
            LlmTextModel(id = "whisper-1", displayName = "Whisper"),
        )

    /** Groq's OpenAI-compatible `/audio/transcriptions` models. */
    private val GROQ_MODELS: List<LlmTextModel> =
        listOf(
            LlmTextModel(id = "whisper-large-v3-turbo", displayName = "Whisper Large v3 Turbo"),
            LlmTextModel(id = "whisper-large-v3", displayName = "Whisper Large v3"),
        )

    /**
     * Voice models of each configured provider that has them. Gemini has no dedicated
     * transcription model; its text models accept audio, so its latest loaded ones are offered.
     */
    fun modelsByProvider(
        configuredProviderIds: Set<AiSearchLlmProviderId>,
        textModelsByProvider: Map<AiSearchLlmProviderId, List<LlmTextModel>>,
    ): Map<AiSearchLlmProviderId, List<LlmTextModel>> =
        configuredProviderIds
            .sortedBy(AiSearchLlmProviderRegistry::pickerOrder)
            .mapNotNull { providerId ->
                val models =
                    when (providerId) {
                        AiSearchLlmProviderId.OPENAI -> OPENAI_MODELS
                        AiSearchLlmProviderId.GROQ -> GROQ_MODELS
                        AiSearchLlmProviderId.GEMINI ->
                            textModelsByProvider[providerId]
                                ?.let { GeminiModelCatalog.pickerModels(it) }
                                .orEmpty()
                        else -> emptyList()
                    }
                models.takeIf { it.isNotEmpty() }?.let { providerId to it }
            }.toMap()

    /** The saved selection while it is still offered; otherwise the first offered model. */
    fun resolve(
        saved: LlmModelSelection?,
        modelsByProvider: Map<AiSearchLlmProviderId, List<LlmTextModel>>,
    ): LlmModelSelection? {
        if (saved != null && modelsByProvider[saved.providerId]?.any { it.id == saved.modelId } == true) {
            return saved
        }
        val (providerId, models) = modelsByProvider.entries.firstOrNull() ?: return null
        return LlmModelSelection(providerId, models.first().id)
    }
}
