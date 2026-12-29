package com.tk.quicksearch.tools.placeFinder

import android.content.Context
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.location.UserLocation
import com.tk.quicksearch.tools.quickAnswer.LlmModelCatalogCache
import com.tk.quicksearch.tools.quickAnswer.LlmRequest
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderRegistry
import com.tk.quicksearch.tools.quickAnswer.isThinkingRequestSupported
import com.tk.quicksearch.tools.quickAnswer.isWebSearchAvailable
import com.tk.quicksearch.tools.quickAnswer.modelSupportsGrounding
import com.tk.quicksearch.tools.quickAnswer.prepareWebSearch
import com.tk.quicksearch.tools.quickAnswer.providerSupportsNativeSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Asks the user's AI provider, with web search, for the details of one place. */
class PlaceFinderHandler(
    private val context: Context,
    private val userPreferences: UserAppPreferences,
) {
    suspend fun find(query: String): Result<PlaceDetails> =
        withContext(Dispatchers.IO) {
            val providerId = configuredProviderId() ?: return@withContext failure(R.string.quick_answer_error_no_key)
            val apiKey = userPreferences.getLlmApiKey(providerId)?.trim().orEmpty()
            val modelId = userPreferences.getLlmModel(providerId)
            if (modelId.isBlank()) return@withContext failure(R.string.ai_error_selected_model_unavailable)

            LlmModelCatalogCache.restore(context)
            val provider = QuickAnswerLlmProviderRegistry.get(providerId, context)
            val models = LlmModelCatalogCache.get(providerId) ?: provider.fallbackTextModels
            val groundingSupported = modelSupportsGrounding(modelId, models, providerId)
            val hasWebSearchKey = userPreferences.getActiveWebSearchCredentials() != null
            if (!isWebSearchAvailable(providerId, groundingSupported, hasWebSearchKey)) {
                return@withContext failure(R.string.place_finder_error_no_web_search)
            }

            val userLocation = currentLocation()
            val prompt = buildPlacePrompt(query, userLocation)
            val webSearch =
                prepareWebSearch(
                    userPreferences = userPreferences,
                    // Only the town goes to the search provider; the model gets the position too.
                    searchQuery =
                        listOfNotNull(query, userLocation?.placeName?.let { "near $it" }, "address phone rating hours")
                            .joinToString(" "),
                    prompt = prompt,
                    nativeSearchSupported = providerSupportsNativeSearch(providerId) && groundingSupported,
                    nativeSearchRequested = true,
                )
            val customPayload = userPreferences.getCustomLlmAdvancedPayloadByProvider()[providerId]
            val instruction = placeInstruction(Locale.getDefault().getDisplayLanguage(Locale.ENGLISH))
            val useSystemInstruction = models.firstOrNull { it.id == modelId }?.supportsSystemInstructions != false
            provider
                .fetchAnswer(
                    apiKey = apiKey,
                    context = context,
                    request =
                        LlmRequest(
                            query =
                                if (useSystemInstruction) webSearch.prompt else "$instruction\n\n${webSearch.prompt}",
                            modelId = modelId,
                            useGroundingWithGoogleSearch = webSearch.useNativeSearch,
                            thinkingEnabled =
                                userPreferences.isLlmThinkingEnabled(providerId) &&
                                    isThinkingRequestSupported(providerId),
                            useSystemInstruction = useSystemInstruction,
                            systemInstruction = instruction.takeIf { useSystemInstruction },
                            advancedPayloadJson = customPayload?.second?.takeIf { customPayload.first },
                        ),
                ).fold(
                    onSuccess = { response ->
                        val searched = webSearch.useNativeSearch || webSearch.prompt != prompt
                        parsePlaceDetails(response.text)
                            ?.let {
                                val usedWebSearch = searched && !response.webSearchDisabledForRequest
                                Result.success(
                                    it.copy(
                                        // Without a search, a URL is only the model's guess.
                                        websiteUrl = it.websiteUrl.takeIf { usedWebSearch },
                                        usedWebSearch = usedWebSearch,
                                        llmProviderId = providerId,
                                        usedModelId = modelId,
                                    ),
                                )
                            } ?: failure(R.string.place_finder_error_not_found)
                    },
                    onFailure = { Result.failure(it) },
                )
        }

    /** Null while the setting is off or no location is available. */
    private suspend fun currentLocation(): UserLocation? =
        if (BuildConfig.DEVICE_LOCATION &&
            userPreferences.isBooleanSettingEnabled(BooleanSettings.PLACE_FINDER_CURRENT_LOCATION.setting)
        ) {
            UserLocation.current(context)
        } else {
            null
        }

    /** The provider picked for Quick Answers, or another one with a key when that one has none. */
    private fun configuredProviderId(): QuickAnswerLlmProviderId? =
        (listOf(userPreferences.getQuickAnswerProviderId()) + userPreferences.getConfiguredLlmProviderIds())
            .firstOrNull { !userPreferences.getLlmApiKey(it).isNullOrBlank() }

    private fun failure(messageRes: Int): Result<PlaceDetails> =
        Result.failure(IllegalStateException(context.getString(messageRes)))
}

private val PromptDate = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.ENGLISH)

internal fun buildPlacePrompt(
    query: String,
    location: UserLocation?,
    today: LocalDate = LocalDate.now(),
): String =
    buildString {
        append("Find this place: ").append(query)
        append("\nToday is ").append(today.format(PromptDate)).append('.')
        if (location != null) {
            append("\nThe user is currently at ").append(location.promptText())
            append(". Prefer the closest match unless the request names another area.")
        }
    }

private fun placeInstruction(language: String): String =
    """
    You look up one real place, such as a business, landmark, or address. Search the web for its current details.
    If several places match, pick the single best one. Reply with only one JSON object and nothing else, in this shape:
    {"name": string, "address": string, "tagline": string, "rating": number, "phone": string, "hours_today": string[], "next_open": string, "website": string}
    - name: the place's name.
    - address: the full street address, including city and region.
    - tagline: what kind of place it is, in $language, in two to four words, such as "Movie theater" or "Indian restaurant". Not a sentence, and without the place's name or city.
    - rating: the average visitor rating out of 5.
    - phone: the phone number in international format, starting with +.
    - hours_today: the opening hours for today's date, in the place's local time, as 24-hour "HH:mm-HH:mm" ranges, such as ["11:30-14:30", "17:00-22:00"]. Account for holidays. Use ["closed"] only if it is closed all day today, and ["00:00-24:00"] if it is open around the clock.
    - next_open: only when hours_today is ["closed"], the date and time it next opens, in the place's local time, as "yyyy-MM-dd HH:mm". Account for holidays. Otherwise null.
    - website: the place's own official website, copied exactly from a search result that is clearly about this place. Never build a URL from the place's name, complete a partial one, or recall one from memory. Not a review, map, delivery, directory, or social media page. Many places have no website: if you didn't see one in the search results, or aren't sure it belongs to this place, use null.
    Use null for anything you can't find. Never guess an address, rating, phone number, opening hours, or URL.
    If no place matches, reply {"name": null}. Don't add citations, Markdown, or links other than website.
    """.trimIndent()
