package com.tk.quicksearch.search.voiceAssistant

import android.content.Context
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.tools.extensions.ExtensionType
import com.tk.quicksearch.tools.quickAnswer.DecisionModelCatalog
import com.tk.quicksearch.tools.quickAnswer.DecisionModelStore
import com.tk.quicksearch.tools.quickAnswer.LlmModelCatalogCache
import com.tk.quicksearch.tools.quickAnswer.LlmRequest
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * Understands requests the rules don't. The decision model picks what answers the request, and the text model is only
 * asked for the detail that choice needs, such as the place name. Providers without a decision model use the text model
 * for both. Only the spoken words and the names of the search engines are sent.
 */
internal class VoiceIntentAi(
    private val context: Context,
    private val userPreferences: UserAppPreferences,
) {
    /** Null when no AI provider is set up, nothing was understood in time, or the request failed. */
    suspend fun understand(
        transcript: String,
        tools: Set<VoiceTool>,
        extensions: Set<ExtensionType>,
        engines: List<VoiceEngine>,
    ): VoiceIntent? =
        withTimeoutOrNull(TIMEOUT_MS) {
            withContext(Dispatchers.IO) {
                val choices = VoiceAiChoices.available(tools, extensions, engines)
                val picked = decide(transcript, choices.map(VoiceAiChoice::option))
                val choice = choices.firstOrNull { it.option.id == picked }
                when {
                    choice == null -> askTextModel(transcript, choices)
                    choice.detail == null -> choice.toIntent(transcript)
                    else -> askTextModel(transcript, listOf(choice))
                }
            }
        }

    suspend fun warmUp() {
        val providerIds = decisionProviderIds()
        if (providerIds.isNotEmpty()) DecisionModelStore.load(context, providerIds)
    }

    private suspend fun decisionProviderIds() =
        withContext(Dispatchers.IO) {
            userPreferences.getConfiguredLlmProviderIds().filterTo(mutableSetOf()) {
                DecisionModelCatalog.supports(it) && !userPreferences.getLlmApiKey(it).isNullOrBlank()
            }
        }

    private suspend fun decide(transcript: String, options: List<VoiceAiOption>): String? {
        val providerIds = decisionProviderIds()
        if (providerIds.isEmpty()) return null
        val snapshot =
            coroutineScope {
                // The saved lists are enough here, so the refresh of the live ones isn't waited for.
                val loading = launch { DecisionModelStore.load(context, providerIds) }
                DecisionModelStore.snapshot.first { it.isLoaded }.also { loading.cancel() }
            }
        val selection =
            DecisionModelCatalog.resolveSelection(snapshot.selection, providerIds, snapshot.modelsByProvider)
                ?: return null
        val apiKey = userPreferences.getLlmApiKey(selection.providerId)?.trim().orEmpty()
        return VoiceDecisionClient
            .choose(selection, apiKey, transcript, options)
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull()
    }

    private suspend fun askTextModel(transcript: String, choices: List<VoiceAiChoice>): VoiceIntent? {
        val providerId =
            (listOf(userPreferences.getQuickAnswerProviderId()) + userPreferences.getConfiguredLlmProviderIds())
                .firstOrNull { !userPreferences.getLlmApiKey(it).isNullOrBlank() } ?: return null
        val modelId = userPreferences.getLlmModel(providerId).takeIf(String::isNotBlank) ?: return null
        LlmModelCatalogCache.restore(context)
        val provider = QuickAnswerLlmProviderRegistry.get(providerId, context)
        val models = LlmModelCatalogCache.get(providerId) ?: provider.fallbackTextModels
        val useSystemInstruction = models.firstOrNull { it.id == modelId }?.supportsSystemInstructions != false
        val customPayload = userPreferences.getCustomLlmAdvancedPayloadByProvider()[providerId]
        val instruction = VoiceAiChoices.instruction(choices)
        val response =
            provider
                .fetchAnswer(
                    apiKey = userPreferences.getLlmApiKey(providerId)?.trim().orEmpty(),
                    context = context,
                    request =
                        LlmRequest(
                            query = if (useSystemInstruction) transcript else "$instruction\n\nRequest: $transcript",
                            modelId = modelId,
                            useGroundingWithGoogleSearch = false,
                            thinkingEnabled = false,
                            useSystemInstruction = useSystemInstruction,
                            systemInstruction = instruction.takeIf { useSystemInstruction },
                            advancedPayloadJson = customPayload?.second?.takeIf { customPayload.first },
                        ),
                ).onFailure { if (it is CancellationException) throw it }
                .getOrNull() ?: return null
        return VoiceAiChoices.parse(response.text, choices, transcript)
    }

    private companion object {
        const val TIMEOUT_MS = 8000L
    }
}

/** One option offered to the models. [detail] says what to pull out of the request, or is null when nothing is needed. */
internal class VoiceAiChoice(
    id: String,
    description: String,
    val detail: String? = null,
    private val intent: (transcript: String, detail: String) -> VoiceIntent?,
) {
    val option = VoiceAiOption(id, description)

    fun toIntent(transcript: String, detail: String = ""): VoiceIntent? = intent(transcript, detail.trim())
}

internal object VoiceAiChoices {
    private const val TITLE_DETAIL = "only the title or name to look up"

    fun available(
        tools: Set<VoiceTool>,
        extensions: Set<ExtensionType>,
        engines: List<VoiceEngine>,
    ): List<VoiceAiChoice> =
        tools.map(::toolChoice) +
            extensions.map(::extensionChoice) +
            contactChoice() +
            listOfNotNull(engines.takeIf { it.isNotEmpty() }?.let(::engineChoice)) +
            VoiceAiChoice(
                id = "on_device",
                description =
                    "Something saved on this phone: an installed app, contact, file, photo, note, reminder, calendar " +
                        "event, bookmark, or phone setting",
            ) { transcript, _ -> VoiceIntent.Find(transcript) } +
            VoiceAiChoice(
                id = "answer",
                description =
                    "Anything else, including general knowledge, news, advice, opinions, and questions that need reasoning",
            ) { _, _ -> VoiceIntent.Question }

    /** One choice for every way to reach someone, as the models pick better from a short list. */
    private fun contactChoice(): VoiceAiChoice {
        val apps = VoiceContactApp.entries.filter { it != VoiceContactApp.EMAIL }.joinToString { it.spokenName }
        return VoiceAiChoice(
            id = "contact_person",
            description = "Calling, video calling, messaging, or emailing a person, by phone or in an app ($apps)",
            detail =
                "it in the form \"action | app | person | text\", where action is call, video call, message, or email, " +
                    "and app and text are empty when not said, such as \"call | WhatsApp | Sam |\"",
        ) { _, value -> VoiceContactRules.parse(value) }
    }

    private fun engineChoice(engines: List<VoiceEngine>): VoiceAiChoice {
        val names = engines.joinToString { it.name }
        return VoiceAiChoice(
            id = "search_engine",
            description =
                "Searching in a specific search engine, AI assistant, app, or browser that the request names: $names",
            detail =
                "it in the form \"engine | query\", with the engine's name exactly as listed and only the words to " +
                    "search for, such as \"${engines.first().name} | why is the sky blue\"",
        ) { _, value -> VoiceEngineRules.parse(value, engines) }
    }

    private fun toolChoice(tool: VoiceTool): VoiceAiChoice {
        fun choice(
            description: String,
            detail: String? = null,
            blankQuery: String? = null,
            query: (transcript: String, detail: String) -> String,
        ) = VoiceAiChoice(tool.name.lowercase(), description, detail) { transcript, value ->
            when {
                detail == null || value.isNotEmpty() -> VoiceIntent.Tool(tool, query(transcript, value))
                blankQuery != null -> VoiceIntent.Tool(tool, blankQuery)
                else -> null
            }
        }
        return when (tool) {
            VoiceTool.INLINE ->
                choice(
                    "A calculation, a unit conversion, or the time between two dates",
                    "it in the form \"12*(3+4)\", \"20% of 50\", \"10 km to miles\", or \"days until December 25\"",
                ) { _, value -> value }
            VoiceTool.WEATHER ->
                choice(
                    "Current weather or the forecast for the coming days",
                    "the city or place, or empty when none is named",
                    blankQuery = "weather",
                ) { _, value -> "weather in $value" }
            VoiceTool.WORLD_CLOCK ->
                choice("The current time in another city or country", "the city or country") { _, value -> "time in $value" }
            VoiceTool.CURRENCY ->
                choice("Converting an amount of money to another currency", "it in the form \"10 USD to EUR\"") { _, value ->
                    value
                }
            VoiceTool.DICTIONARY ->
                choice("The meaning of a single word", "the word") { _, value -> "define $value" }
            VoiceTool.SPEED_TEST ->
                choice("Measuring this phone's internet speed") { _, _ -> VoiceIntentRules.SPEED_TEST_QUERY }
            VoiceTool.NOTIFICATION_SUMMARY ->
                choice("Summarizing the notifications on this phone") { _, _ ->
                    VoiceIntentRules.NOTIFICATION_SUMMARY_QUERY
                }
            VoiceTool.PLACE_FINDER ->
                choice("The address, phone number, rating, or opening hours of one business or place") { transcript, _ ->
                    VoiceIntentRules.clean(transcript)
                }
        }
    }

    private fun extensionChoice(type: ExtensionType): VoiceAiChoice {
        val description =
            when (type) {
                ExtensionType.BOOKS -> "Looking up a specific book or an author's books"
                ExtensionType.MOVIES_TV -> "Looking up a specific movie or TV show, such as its cast, rating, or year"
                ExtensionType.GITHUB -> "Finding a code repository on GitHub"
                ExtensionType.GAMES -> "Looking up a specific video game on Steam, such as its price"
            }
        return VoiceAiChoice("extension_${type.name.lowercase()}", description, TITLE_DETAIL) { _, value ->
            value.takeIf(String::isNotEmpty)?.let { VoiceIntent.Extension(type, it) }
        }
    }

    fun instruction(choices: List<VoiceAiChoice>): String =
        buildString {
            append("You route requests spoken to a phone's search assistant. Never answer the request itself.\n")
            append("Pick the one action that would answer it best:\n")
            choices.forEach { choice ->
                append("- ").append(choice.option.id).append(": ").append(choice.option.description)
                append(". detail: ").append(choice.detail ?: "empty").append('\n')
            }
            append("Reply with only one JSON object: {\"action\": string, \"detail\": string}")
        }

    fun parse(reply: String, choices: List<VoiceAiChoice>, transcript: String): VoiceIntent? {
        val start = reply.indexOf('{')
        val end = reply.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val json = runCatching { JSONObject(reply.substring(start, end + 1)) }.getOrNull() ?: return null
        val detail = if (json.isNull("detail")) "" else json.optString("detail")
        return choices.firstOrNull { it.option.id == json.optString("action") }?.toIntent(transcript, detail)
    }
}
