package com.tk.quicksearch.tools.quickAnswer

import android.content.Context
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.QuickAnswerState
import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class QuickAnswerHandler(
    private val context: Context,
    private val userPreferences: UserAppPreferences,
    private val scope: CoroutineScope,
    private val showToastCallback: (Int) -> Unit,
) {
    private val _quickAnswerState = MutableStateFlow(QuickAnswerState())
    val quickAnswerState: StateFlow<QuickAnswerState> = _quickAnswerState.asStateFlow()

    // Written on the startup/IO threads and read on Main, so every field is @Volatile and
    // initialization runs under [initLock].
    @Volatile private var activeProviderId: QuickAnswerLlmProviderId = QuickAnswerLlmProviderId.GEMINI
    @Volatile private var activeProvider: QuickAnswerLlmProvider =
        QuickAnswerLlmProviderRegistry.get(QuickAnswerLlmProviderId.GEMINI, context)
    @Volatile private var llmApiKey: String? = null
    @Volatile private var personalContext: String = ""
    @Volatile private var selectedModelId: String = ""
    @Volatile private var groundingEnabled: Boolean = GeminiModelCatalog.DEFAULT_GROUNDING_ENABLED
    @Volatile private var thinkingEnabled: Boolean = false
    @Volatile private var availableModels: List<LlmTextModel> = emptyList()
    /** The user's pick in settings; null until they pick, so the source follows the API key. */
    @Volatile private var chosenQuickAnswerSource: QuickAnswerSource? = null
    private val initLock = Any()

    @Volatile private var hasAnyLlmApiKey: Boolean = false
    @Volatile private var hasLoadedApiKeyCache: Boolean = false
    @Volatile private var isInitialized = false
    private var quickAnswerJob: Job? = null
    /** A request waiting for first-time initialization to finish off the main thread. */
    private var pendingInitRequest: Job? = null
    private val conversationTurns = mutableListOf<AiConversationTurn>()
    /** Shared by every request of the current conversation; replaced when a new one starts. */
    private var conversationSessionId: String? = null
    private var isQuickSearchHelpConversation = false
    /** A source picked for this conversation only (long-press menu, no-match card); follow-ups keep it. */
    private var conversationSource: QuickAnswerSource? = null

    private fun ensureInitialized(configuredApiKey: Boolean? = null) {
        if (isInitialized) return
        synchronized(initLock) {
            if (isInitialized) return
            activeProviderId = userPreferences.getQuickAnswerProviderId()
            activeProvider = QuickAnswerLlmProviderRegistry.get(activeProviderId, context)
            llmApiKey = userPreferences.getLlmApiKey(activeProviderId)
            personalContext = userPreferences.getLlmPersonalContext(activeProviderId).orEmpty()
            selectedModelId = userPreferences.getLlmModel(activeProviderId)
            groundingEnabled = userPreferences.isLlmGroundingEnabled(activeProviderId)
            thinkingEnabled = userPreferences.isLlmThinkingEnabled(activeProviderId)
            availableModels = emptyList()
            hasAnyLlmApiKey = configuredApiKey ?: userPreferences.hasAnyLlmApiKey()
            chosenQuickAnswerSource = userPreferences.getQuickAnswerSourceChoice()
            hasLoadedApiKeyCache = true
            isInitialized = true
        }
    }

    /** Reuses the authoritative key check performed by deferred startup. Call off Main. */
    fun initializeForStartup(hasApiKey: Boolean) {
        LlmModelCatalogCache.restore(context)
        ensureInitialized(hasApiKey)
        synchronized(initLock) {
            if (availableModels.isEmpty()) {
                availableModels = LlmModelCatalogCache.get(activeProviderId).orEmpty()
            }
        }
    }

    fun getQuickAnswerProviderId(): QuickAnswerLlmProviderId {
        ensureInitialized()
        return activeProviderId
    }

    fun setQuickAnswerProviderId(providerId: QuickAnswerLlmProviderId) {
        ensureInitialized()
        if (providerId == activeProviderId) return

        activeProviderId = providerId
        activeProvider = QuickAnswerLlmProviderRegistry.get(providerId, context)
        userPreferences.setQuickAnswerProviderId(providerId)

        llmApiKey = userPreferences.getLlmApiKey(providerId)
        personalContext = userPreferences.getLlmPersonalContext(providerId).orEmpty()
        selectedModelId = userPreferences.getLlmModel(providerId)
        groundingEnabled = userPreferences.isLlmGroundingEnabled(providerId)
        thinkingEnabled = userPreferences.isLlmThinkingEnabled(providerId)
        availableModels = emptyList()
        clearQuickAnswerState()
    }

    fun getLlmApiKey(): String? {
        ensureInitialized()
        return llmApiKey
    }

    fun setLlmApiKey(apiKey: String?) {
        ensureInitialized()
        val normalized = apiKey?.trim().takeUnless { it.isNullOrBlank() }
        if (normalized == llmApiKey) return

        llmApiKey = normalized
        userPreferences.setLlmApiKey(activeProviderId, normalized)

        hasAnyLlmApiKey = userPreferences.hasAnyLlmApiKey()
        if (llmApiKey == null) {
            availableModels = emptyList()
            clearQuickAnswerState()
        }
    }

    fun setLlmApiKey(
        providerId: QuickAnswerLlmProviderId,
        apiKey: String?,
    ) {
        ensureInitialized()
        val normalized = apiKey?.trim().takeUnless { it.isNullOrBlank() }
        val isNewKey = normalized != null && userPreferences.getLlmApiKey(providerId).isNullOrBlank()
        userPreferences.setLlmApiKey(providerId, normalized)

        when {
            normalized != null &&
                (providerId == activeProviderId || llmApiKey.isNullOrBlank() ||
                    (isNewKey && outranksActiveProvider(providerId))) -> {
                setQuickAnswerProviderId(providerId)
                llmApiKey = normalized
            }
            providerId == activeProviderId && normalized == null -> {
                val nextProvider =
                    QuickAnswerLlmProviderId.preferredOf(
                        userPreferences.getConfiguredLlmProviderIds().filter {
                            !userPreferences.getLlmApiKey(it).isNullOrBlank()
                        },
                    )
                if (nextProvider != null) {
                    setQuickAnswerProviderId(nextProvider)
                } else {
                    llmApiKey = null
                    availableModels = emptyList()
                    clearQuickAnswerState()
                }
            }
        }
        // Quick Answer's source is resolved from the key on read: an unpicked source switches to the
        // AI provider when a key is added, and any source falls back to Wikipedia without one.
        hasAnyLlmApiKey = userPreferences.hasAnyLlmApiKey()
    }

    fun getQuickAnswerSource(): QuickAnswerSource {
        ensureInitialized()
        return QuickAnswerSource.resolve(chosenQuickAnswerSource, hasAnyLlmApiKey)
    }

    private fun currentQuickAnswerSource(): QuickAnswerSource =
        QuickAnswerSource.resolve(chosenQuickAnswerSource, hasAnyLlmApiKey)

    /** Saves the user's pick, which then no longer follows the API key. */
    fun setQuickAnswerSource(source: QuickAnswerSource) {
        ensureInitialized()
        if (source == chosenQuickAnswerSource) return
        val previous = getQuickAnswerSource()
        chosenQuickAnswerSource = source
        userPreferences.setQuickAnswerSource(source)
        if (getQuickAnswerSource() != previous) clearQuickAnswerState()
    }

    fun getSelectedModelId(): String {
        ensureInitialized()
        return selectedModelId
    }

    fun setSelectedModelId(modelId: String?) {
        ensureInitialized()
        val normalized = modelId?.trim().orEmpty()
        if (normalized == selectedModelId) return

        selectedModelId = normalized
        userPreferences.setLlmModel(activeProviderId, normalized)
        availableModels = ensureModelExists(availableModels)
    }

    /** Makes [providerId] active when no provider is usable or it outranks the active one. */
    fun activateIfPreferred(providerId: QuickAnswerLlmProviderId) {
        ensureInitialized()
        if (llmApiKey.isNullOrBlank() || outranksActiveProvider(providerId)) {
            setQuickAnswerProviderId(providerId)
        }
    }

    private fun outranksActiveProvider(providerId: QuickAnswerLlmProviderId): Boolean =
        QuickAnswerLlmProviderId.defaultPriority(providerId) <
            QuickAnswerLlmProviderId.defaultPriority(activeProviderId)

    fun setSelectedModelId(
        providerId: QuickAnswerLlmProviderId,
        modelId: String?,
    ) {
        ensureInitialized()
        if (providerId != activeProviderId) {
            setQuickAnswerProviderId(providerId)
        }
        setSelectedModelId(modelId)
    }

    fun isGroundingEnabled(): Boolean {
        ensureInitialized()
        return groundingEnabled
    }

    fun setGroundingEnabled(enabled: Boolean) {
        ensureInitialized()
        if (enabled == groundingEnabled) return

        groundingEnabled = enabled
        userPreferences.setLlmGroundingEnabled(activeProviderId, enabled)
    }

    fun isThinkingEnabled(): Boolean {
        ensureInitialized()
        if (!isThinkingRequestSupported(activeProviderId)) return false
        return thinkingEnabled
    }

    fun setThinkingEnabled(enabled: Boolean) {
        ensureInitialized()
        if (!isThinkingRequestSupported(activeProviderId)) return
        if (enabled == thinkingEnabled) return

        thinkingEnabled = enabled
        userPreferences.setLlmThinkingEnabled(activeProviderId, enabled)
    }

    /**
     * Returns the cached active-provider API key state without triggering [ensureInitialized].
     * Safe to call from the main thread. Treats an unknown cache as available so startup alias
     * parsing does not hide AI targets before background preference initialization completes.
     */
    fun hasLlmApiKeyCached(): Boolean = !hasLoadedApiKeyCache || !llmApiKey.isNullOrBlank()

    /**
     * Returns whether any LLM provider has a cached API key without triggering [ensureInitialized].
     * Safe to call from the main thread. Treats an unknown cache as available so startup alias
     * parsing does not hide AI targets before background preference initialization completes.
     */
    fun hasAnyLlmApiKeyCached(): Boolean = !hasLoadedApiKeyCache || hasAnyLlmApiKey

    /** Like [hasLlmApiKeyCached], for Quick Answer: Wikipedia needs no key. */
    fun isQuickAnswerAvailableCached(): Boolean =
        !hasLoadedApiKeyCache || currentQuickAnswerSource() == QuickAnswerSource.WIKIPEDIA || !llmApiKey.isNullOrBlank()

    fun getPersonalContext(): String {
        ensureInitialized()
        return personalContext
    }

    fun getAvailableModels(): List<LlmTextModel> {
        ensureInitialized()
        return availableModels
    }

    fun reloadFromPreferences() {
        synchronized(initLock) {
            isInitialized = false
            hasLoadedApiKeyCache = false
            ensureInitialized()
        }
        clearQuickAnswerState()
    }

    fun setPersonalContext(context: String?) {
        ensureInitialized()
        val normalized = context?.trim().orEmpty()
        if (normalized == personalContext) return

        personalContext = normalized
        userPreferences.setLlmPersonalContext(
            providerId = activeProviderId,
            context = normalized.takeUnless { it.isBlank() },
        )
    }

    suspend fun refreshAvailableModels(forceRefresh: Boolean = false): List<LlmTextModel> {
        ensureInitialized()

        val providerId = activeProviderId
        val provider = activeProvider
        val apiKey = llmApiKey ?: return availableModels
        val result = LlmModelCatalogCache.fetchIfNeeded(
            context, providerId, if (forceRefresh) 0L else LlmModelCatalogCache.STARTUP_MAX_AGE_MS,
        ) { provider.fetchAvailableTextModels(apiKey, context) }
        synchronized(initLock) {
            // Settings may have switched providers while this request was in flight.
            if (activeProviderId != providerId || llmApiKey != apiKey) return availableModels
            val fetched = result.getOrNull() ?: LlmModelCatalogCache.get(providerId) ?: return availableModels
            if (result.isSuccess) {
                val resolvedModelId = resolveModelSelectionOrDefault(providerId, selectedModelId, fetched)
                if (resolvedModelId != selectedModelId) setSelectedModelId(resolvedModelId)
            }
            availableModels = ensureModelExists(fetched)
            return availableModels
        }
    }

    /** Reuses a catalog already fetched by settings instead of issuing a second network request. */
    fun updateAvailableModels(models: List<LlmTextModel>) {
        ensureInitialized()
        availableModels = ensureModelExists(models)
    }

    fun requestQuickAnswer(query: String, source: QuickAnswerSource? = null) {
        isQuickSearchHelpConversation = false
        conversationSource = source
        requestQuickAnswerInternal(query = query, isFollowUp = false)
    }

    /** Sends [query] to every model in [selections] at once; each answer becomes a page of the card. */
    fun requestMultiModelQuickAnswer(
        query: String,
        selections: List<LlmModelSelection>,
    ) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) {
            showToastCallback(R.string.quick_answer_enter_query)
            return
        }
        if (selections.isEmpty()) return
        clearQuickAnswerState()
        quickAnswerJob =
            scope.launchMultiModelQuickAnswer(
                context = context,
                userPreferences = userPreferences,
                state = _quickAnswerState,
                query = trimmedQuery,
                selections = selections.take(MAX_MULTI_MODEL_SELECTIONS),
                showToast = showToastCallback,
            )
    }

    /** Answers a `@help` question from the bundled feature docs, without web search. */
    fun requestQuickSearchHelp(query: String) {
        if (QuickSearchHelp.stripAlias(query).isEmpty()) {
            // Bare `@help`: show the intro card (Success with no answer) without calling the model.
            clearQuickAnswerState()
            _quickAnswerState.update {
                QuickAnswerState(
                    status = QuickAnswerStatus.Success,
                    activeQuery = query.trim(),
                    isQuickSearchHelp = true,
                )
            }
            return
        }
        isQuickSearchHelpConversation = true
        requestQuickAnswerInternal(query = query, isFollowUp = false)
    }

    fun requestAiFollowUp(
        query: String,
        previousQuestion: String,
        previousAnswer: String,
        isQuickSearchHelp: Boolean = false,
    ) {
        isQuickSearchHelpConversation = isQuickSearchHelp
        if (conversationTurns.isEmpty()) {
            val seedQuestion =
                if (isQuickSearchHelp) {
                    QuickSearchHelp.stripAlias(previousQuestion)
                } else {
                    previousQuestion.trim()
                }
            val seedAnswer = previousAnswer.trim()
            if (seedQuestion.isNotEmpty() && seedAnswer.isNotEmpty()) {
                conversationTurns.add(AiConversationTurn(seedQuestion, seedAnswer))
            }
        }
        requestQuickAnswerInternal(query = query, isFollowUp = true)
    }

    /**
     * Runs [block] on Main once the handler is initialized. The first request after a cold start
     * reads (and decrypts) preferences on IO instead of blocking the main thread.
     */
    private fun runWhenInitialized(block: () -> Unit) {
        pendingInitRequest?.cancel()
        pendingInitRequest = null
        if (isInitialized) {
            block()
            return
        }
        pendingInitRequest =
            scope.launch {
                withContext(Dispatchers.IO) { ensureInitialized() }
                pendingInitRequest = null
                block()
            }
    }

    private fun startWikipediaAnswer(query: String) {
        quickAnswerJob?.cancel()
        conversationTurns.clear()
        quickAnswerJob = scope.launchWikipediaAnswer(context = context, state = _quickAnswerState, query = query)
    }

    private fun requestQuickAnswerInternal(
        query: String,
        isFollowUp: Boolean,
    ) = runWhenInitialized { startQuickAnswer(query, isFollowUp) }

    private fun startQuickAnswer(
        query: String,
        isFollowUp: Boolean,
    ) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) {
            showToastCallback(R.string.quick_answer_enter_query)
            clearQuickAnswerState()
            return
        }

        if (!isFollowUp) {
            conversationTurns.clear()
        }
        if (!isFollowUp || conversationSessionId == null) {
            conversationSessionId = UUID.randomUUID().toString()
        }
        val sessionId = conversationSessionId
        val isHelp = isQuickSearchHelpConversation
        // activeQuery keeps the typed `@help` text so query-change clearing and history still match.
        val questionText = if (isHelp) QuickSearchHelp.stripAlias(trimmedQuery) else trimmedQuery

        if ((conversationSource ?: currentQuickAnswerSource()) == QuickAnswerSource.WIKIPEDIA && !isHelp) {
            startWikipediaAnswer(trimmedQuery)
            return
        }

        val apiKey = llmApiKey
        if (apiKey.isNullOrBlank()) {
            _quickAnswerState.update {
                QuickAnswerState(
                    status = QuickAnswerStatus.Error,
                    isFollowUp = isFollowUp,
                    errorMessage =
                        context.getString(
                            if (isHelp) {
                                R.string.quick_search_help_no_api_key
                            } else {
                                R.string.quick_answer_error_no_key
                            },
                        ),
                    activeQuery = trimmedQuery,
                    canRetry = false,
                    llmProviderId = activeProviderId,
                    isQuickSearchHelp = isHelp,
                )
            }
            return
        }
        if (selectedModelId.isBlank()) {
            _quickAnswerState.update {
                QuickAnswerState(
                    status = QuickAnswerStatus.Error,
                    isFollowUp = isFollowUp,
                    errorMessage = context.getString(R.string.ai_error_selected_model_unavailable),
                    activeQuery = trimmedQuery,
                    canRetry = false,
                    llmProviderId = activeProviderId,
                    isQuickSearchHelp = isHelp,
                )
            }
            return
        }

        quickAnswerJob?.cancel()
        val previousTurns = conversationTurns.toList()
        quickAnswerJob =
            scope.launch {
                _quickAnswerState.update {
                    QuickAnswerState(
                        status = QuickAnswerStatus.Loading,
                        isFollowUp = isFollowUp,
                        activeQuery = trimmedQuery,
                        llmProviderId = activeProviderId,
                        isQuickSearchHelp = isHelp,
                    )
                }

                val selectedModel = availableModels.find { it.id == selectedModelId }
                val nativeSearchSupported =
                    providerSupportsNativeSearch(activeProviderId) &&
                        selectedModel?.supportsGrounding != false
                val webSearch =
                    if (isHelp) {
                        // Only the model's own search: it decides to search the source repository when
                        // the documentation falls short. A web search provider would run before the model
                        // reads the documentation, on every question.
                        PreparedWebSearch(
                            prompt = questionText,
                            useNativeSearch = nativeSearchSupported && groundingEnabled,
                        )
                    } else {
                        prepareWebSearch(
                            userPreferences = userPreferences,
                            searchQuery = trimmedQuery,
                            prompt = questionText,
                            nativeSearchSupported = nativeSearchSupported,
                            nativeSearchRequested = groundingEnabled,
                            onWebSearchFailure = { showToastCallback(R.string.web_search_failed_toast) },
                        )
                    }
                val result =
                    activeProvider.fetchAnswer(
                        apiKey = apiKey,
                        context = context,
                        request =
                            LlmRequest(
                                query = webSearch.prompt,
                                personalContext =
                                    if (isHelp || selectedModel?.supportsSystemInstructions == false) {
                                        null
                                    } else {
                                        personalContextWithLocation(personalContext, aiLocationContext(context, userPreferences))
                                    },
                                modelId = selectedModelId,
                                useGroundingWithGoogleSearch = webSearch.useNativeSearch,
                                thinkingEnabled =
                                    thinkingEnabled && isThinkingRequestSupported(activeProviderId),
                                useSystemInstruction =
                                    selectedModel?.supportsSystemInstructions != false,
                                systemInstruction =
                                    if (isHelp) QuickSearchHelp.systemInstruction(context) else null,
                                // Sent as real messages (not folded into the prompt) so web search
                                // results wrap only the new question and earlier turns stay a
                                // stable prefix that providers can serve from their prompt cache.
                                history = if (isFollowUp) previousTurns else emptyList(),
                                sessionId = sessionId,
                            ),
                    )

                result
                    .onSuccess { response ->
                        if (isFollowUp) {
                            conversationTurns.add(AiConversationTurn(questionText, response.text))
                        } else {
                            conversationTurns.clear()
                            conversationTurns.add(AiConversationTurn(questionText, response.text))
                        }
                        val showWebSearchFallbackTip =
                            response.webSearchDisabledForRequest &&
                                userPreferences.shouldShowWebSearchFallbackTip()
                        if (showWebSearchFallbackTip) {
                            userPreferences.recordWebSearchFallbackTipShown()
                        }
                        _quickAnswerState.update {
                            QuickAnswerState(
                                status = QuickAnswerStatus.Success,
                                answer = response.text,
                                isFollowUp = isFollowUp,
                                webSearchDisabledForRequest =
                                    response.webSearchDisabledForRequest,
                                showWebSearchFallbackTip = showWebSearchFallbackTip,
                                activeQuery = trimmedQuery,
                                usedModelId = selectedModelId,
                                llmProviderId = activeProviderId,
                                isQuickSearchHelp = isHelp,
                            )
                        }
                    }
                    .onFailure { error ->
                        if (error is CancellationException) return@onFailure
                        val message =
                            when {
                                error.message?.startsWith("Request failed") == true -> {
                                    val code =
                                        error.message
                                            ?.substringAfter("Request failed (")
                                            ?.substringBefore(")")
                                            ?.toIntOrNull()
                                    if (code != null) {
                                        context.getString(R.string.error_gemini_request_failed, code)
                                    } else {
                                        error.message
                                    }
                                }

                                error.message == "Unable to load Gemini models" ->
                                    context.getString(R.string.error_gemini_load_models_failed)
                                error.message == "Empty response from Gemini" ->
                                    context.getString(R.string.error_gemini_empty_response)
                                else -> error.message ?: context.getString(R.string.quick_answer_error_generic)
                            }
                        _quickAnswerState.update {
                            QuickAnswerState(
                                status = QuickAnswerStatus.Error,
                                isFollowUp = isFollowUp,
                                errorMessage = message,
                                activeQuery = trimmedQuery,
                                llmProviderId = activeProviderId,
                                isQuickSearchHelp = isHelp,
                            )
                        }
                    }
            }
    }

    fun requestCustomToolSearch(
        query: String,
        systemInstruction: String,
        providerId: QuickAnswerLlmProviderId,
        modelId: String,
        groundingEnabled: Boolean,
        thinkingEnabled: Boolean = false,
        advancedPayloadJson: String? = null,
    ) = runWhenInitialized {
        startCustomToolSearch(
            query, systemInstruction, providerId, modelId, groundingEnabled, thinkingEnabled, advancedPayloadJson,
        )
    }

    private fun startCustomToolSearch(
        query: String,
        systemInstruction: String,
        providerId: QuickAnswerLlmProviderId,
        modelId: String,
        groundingEnabled: Boolean,
        thinkingEnabled: Boolean,
        advancedPayloadJson: String?,
    ) {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isBlank()) return
        val resolvedSystemInstruction = expandCustomToolPrompt(systemInstruction)

        quickAnswerJob?.cancel()
        quickAnswerJob =
            scope.launch {
                // Provider lookup and key decryption read encrypted preferences; keep them off Main.
                val (provider, apiKey) =
                    withContext(Dispatchers.IO) {
                        QuickAnswerLlmProviderRegistry.get(providerId, context) to
                            userPreferences.getLlmApiKey(providerId)?.trim()
                    }
                if (apiKey.isNullOrBlank()) {
                    _quickAnswerState.update {
                        QuickAnswerState(
                            status = QuickAnswerStatus.Error,
                            errorMessage = context.getString(R.string.quick_answer_error_no_key),
                            activeQuery = trimmedQuery,
                            canRetry = false,
                            llmProviderId = providerId,
                        )
                    }
                    return@launch
                }
                if (modelId.isBlank()) {
                    _quickAnswerState.update {
                        QuickAnswerState(
                            status = QuickAnswerStatus.Error,
                            errorMessage = context.getString(R.string.ai_error_selected_model_unavailable),
                            activeQuery = trimmedQuery,
                            canRetry = false,
                            llmProviderId = providerId,
                        )
                    }
                    return@launch
                }
                _quickAnswerState.update {
                    QuickAnswerState(
                        status = QuickAnswerStatus.Loading,
                        activeQuery = trimmedQuery,
                        llmProviderId = providerId,
                    )
                }

                val providerModels =
                    if (providerId == activeProviderId) availableModels else provider.fallbackTextModels
                val useSystemInstruction =
                    providerModels.firstOrNull { it.id == modelId }?.supportsSystemInstructions
                        ?: !modelId.lowercase().startsWith("gemma-")
                val supportsGrounding =
                    modelSupportsGrounding(modelId, providerModels, providerId)
                val webSearch =
                    prepareWebSearch(
                        userPreferences = userPreferences,
                        searchQuery = trimmedQuery,
                        prompt = trimmedQuery,
                        nativeSearchSupported = providerSupportsNativeSearch(providerId) && supportsGrounding,
                        nativeSearchRequested = groundingEnabled || alwaysSearchesWeb(providerId),
                        onWebSearchFailure = { showToastCallback(R.string.web_search_failed_toast) },
                    )
                val result =
                    provider.fetchAnswer(
                        apiKey = apiKey,
                        context = context,
                        request =
                            LlmRequest(
                                query = webSearch.prompt,
                                personalContext = null,
                                modelId = modelId,
                                useGroundingWithGoogleSearch = webSearch.useNativeSearch,
                                thinkingEnabled =
                                    thinkingEnabled && isThinkingRequestSupported(providerId),
                                useSystemInstruction = useSystemInstruction,
                                systemInstruction = resolvedSystemInstruction,
                                advancedPayloadJson = advancedPayloadJson,
                                // Custom tool runs are single questions, so each is its own session.
                                sessionId = UUID.randomUUID().toString(),
                            ),
                    )

                result
                    .onSuccess { response ->
                        val showWebSearchFallbackTip =
                            response.webSearchDisabledForRequest &&
                                userPreferences.shouldShowWebSearchFallbackTip()
                        if (showWebSearchFallbackTip) {
                            userPreferences.recordWebSearchFallbackTipShown()
                        }
                        _quickAnswerState.update {
                            QuickAnswerState(
                                status = QuickAnswerStatus.Success,
                                answer = response.text,
                                webSearchDisabledForRequest =
                                    response.webSearchDisabledForRequest,
                                showWebSearchFallbackTip = showWebSearchFallbackTip,
                                activeQuery = trimmedQuery,
                                usedModelId = modelId,
                                llmProviderId = providerId,
                            )
                        }
                    }
                    .onFailure { error ->
                        if (error is CancellationException) return@onFailure
                        val message =
                            when {
                                error.message?.startsWith("Request failed") == true -> {
                                    val code =
                                        error.message
                                            ?.substringAfter("Request failed (")
                                            ?.substringBefore(")")
                                            ?.toIntOrNull()
                                    if (code != null) {
                                        context.getString(R.string.error_gemini_request_failed, code)
                                    } else {
                                        error.message
                                    }
                                }

                                error.message == "Unable to load Gemini models" ->
                                    context.getString(R.string.error_gemini_load_models_failed)
                                error.message == "Empty response from Gemini" ->
                                    context.getString(R.string.error_gemini_empty_response)
                                else -> error.message ?: context.getString(R.string.quick_answer_error_generic)
                            }
                        _quickAnswerState.update {
                            QuickAnswerState(
                                status = QuickAnswerStatus.Error,
                                errorMessage = message,
                                activeQuery = trimmedQuery,
                                llmProviderId = providerId,
                            )
                        }
                    }
            }
    }

    fun clearQuickAnswerState() {
        pendingInitRequest?.cancel()
        pendingInitRequest = null
        quickAnswerJob?.cancel()
        quickAnswerJob = null
        conversationTurns.clear()
        conversationSessionId = null
        isQuickSearchHelpConversation = false
        conversationSource = null
        _quickAnswerState.update { QuickAnswerState() }
    }

    private fun ensureModelExists(models: List<LlmTextModel>): List<LlmTextModel> =
        models.distinctBy { it.id }

}
