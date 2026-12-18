package com.tk.quicksearch.tools.quickAnswer

/** Shared Gemini model configuration defaults. */
object GeminiModelCatalog {
        const val DEFAULT_GROUNDING_ENABLED = true

        /**
         * Fallback list used when the model catalog cannot be fetched from the API. This list is
         * text-focused and excludes image/audio-only variants.
         */
        val FALLBACK_TEXT_MODELS: List<LlmTextModel> =
                listOf(
                                LlmTextModel(
                                        id = "gemini-helium",
                                        displayName = "Gemini Helium",
                                ),
                                LlmTextModel(
                                        id = "gemini-flash-latest",
                                        displayName = "Gemini Flash Latest",
                                ),
                                LlmTextModel(
                                        id = "gemini-flash-lite-latest",
                                        displayName = "Gemini Flash Lite Latest",
                                ),
                                LlmTextModel(
                                        id = "gemini-pro-latest",
                                        displayName = "Gemini Pro Latest",
                                ),
                        )
                        .distinctBy { it.id }
                        .filter { isLikelyTextModel(it.id) }

        private val pickerFamilyRegex =
                Regex("^gemini-(?:(\\d+(?:\\.\\d+)*)-)?(helium|carbon|neon)(?:-preview)?$")

        /**
         * Picker list: only the newest Helium, Carbon, and Neon. Every other Gemini and Gemma
         * model stays reachable through search. Ids without a version (gemini-helium) rank as 0.
         */
        fun pickerModels(models: List<LlmTextModel>): List<LlmTextModel> =
                LlmModelVersions.filterLatest(models) { id ->
                        pickerFamilyRegex.find(id)?.groupValues?.let {
                                LlmModelVersions.familyVersion(it[2], it[1].ifEmpty { "0" }.split('.'))
                        }
                }

        /** Heuristic filter for text-first Gemini models. */
        fun isLikelyTextModel(modelId: String): Boolean {
                val lowerId = modelId.lowercase()
                if (!lowerId.startsWith("gemini-") && !lowerId.startsWith("gemma-")) return false

                val nonTextMarkers =
                        listOf(
                                "image",
                                "tts",
                                "native-audio",
                                "realtime",
                                "embedding",
                                "aqa",
                                "-exp",
                                "-001",
                                "robotics",
                                "computer-use",
                        )
                return nonTextMarkers.none(lowerId::contains)
        }
}
