package com.tk.quicksearch.tools.quickAnswer

/**
 * Picks the model selected automatically when a provider has no valid selection, based on the live
 * catalog so new model versions are chosen without an app update. Falls back to the first listed
 * model when the preferred family is missing.
 */
object LlmDefaultModels {
    private const val GEMINI_FLASH_LATEST_ID = "gemini-flash-latest"
    /** The version is optional: Helium shipped as plain "gemini-helium", which ranks as version 0. */
    private val geminiHeliumRegex =
        Regex("^gemini-(?:(\\d+(?:\\.\\d+)*)-)?helium(?:-preview)?$", RegexOption.IGNORE_CASE)
    private val metaMuseSparkRegex = Regex("^muse-spark-(\\d+(?:\\.\\d+)*)$", RegexOption.IGNORE_CASE)
    private val anthropicSonnetRegex = Regex("^claude-sonnet-(\\d+(?:-\\d+)*)$", RegexOption.IGNORE_CASE)
    private val openAiLunaRegex = Regex("^gpt-(\\d+(?:\\.\\d+)*)-luna$", RegexOption.IGNORE_CASE)
    private val datedSnapshotSuffixRegex = Regex("-\\d{8}$")

    fun pick(
        providerId: QuickAnswerLlmProviderId,
        models: List<LlmTextModel>,
    ): String =
        QuickAnswerLlmProviderRegistry.definition(providerId)?.preferredModel?.invoke(models)
            ?: models.firstOrNull()?.id.orEmpty()

    /** Latest Gemini Helium (stable over preview of the same version), else Flash Latest. */
    internal fun gemini(models: List<LlmTextModel>): String? =
        latestVersion(models) { id -> geminiHeliumRegex.find(id)?.groupValues?.get(1)?.ifEmpty { "0" }?.split('.') }
            ?: models.firstOrNull { it.id == GEMINI_FLASH_LATEST_ID }?.id

    internal fun meta(models: List<LlmTextModel>): String? =
        latestVersion(models) { id -> metaMuseSparkRegex.find(id)?.groupValues?.get(1)?.split('.') }

    internal fun anthropic(models: List<LlmTextModel>): String? =
        latestVersion(models) { id ->
            anthropicSonnetRegex
                .find(id.replace(datedSnapshotSuffixRegex, ""))
                ?.groupValues
                ?.get(1)
                ?.split('-')
        }

    internal fun openAi(models: List<LlmTextModel>): String? =
        latestVersion(models) { id -> openAiLunaRegex.find(id)?.groupValues?.get(1)?.split('.') }

    /** Highest numeric version among matching ids; ties prefer the shorter (alias) id. */
    internal fun latestVersion(
        models: List<LlmTextModel>,
        versionParts: (String) -> List<String>?,
    ): String? =
        models
            .mapNotNull { model ->
                val parts = versionParts(model.id.trim()) ?: return@mapNotNull null
                val version = parts.map { it.toIntOrNull() ?: return@mapNotNull null }
                model.id to version
            }.maxWithOrNull(
                Comparator<Pair<String, List<Int>>> { a, b -> compareVersions(a.second, b.second) }
                    .thenByDescending { it.first.length },
            )?.first

    private fun compareVersions(
        a: List<Int>,
        b: List<Int>,
    ): Int {
        for (index in 0 until maxOf(a.size, b.size)) {
            val diff = a.getOrElse(index) { 0 }.compareTo(b.getOrElse(index) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }
}
