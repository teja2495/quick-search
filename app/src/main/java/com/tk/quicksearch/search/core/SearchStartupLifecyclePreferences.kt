package com.tk.quicksearch.search.core

import com.tk.quicksearch.search.apps.AppSuggestionTabType
import com.tk.quicksearch.search.data.userAppPreferences.StartupPreferencesFacade
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.apps.AppSearchPerformanceLogger
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.tk.quicksearch.app.startup.StartupTrace
import com.tk.quicksearch.widgetsPanel.WidgetsPanelStore
import android.os.SystemClock

internal fun SearchStartupLifecycleDelegate.onSettingsImported(
        applyStartupPreferences: (StartupPreferencesFacade.StartupPreferences) -> Unit,
        handleOnResume: () -> Unit,
        onAfterSettingsImportMain: () -> Unit = {},
    ) {
        scope.launch(Dispatchers.IO) {
            userPreferences.reloadNicknameCaches()
            WidgetsPanelStore.invalidate()
            WidgetsPanelStore.loadAndValidate(applicationProvider())
            val startupPrefs = userPreferences.getStartupPreferences()

            searchEngineManager.reloadFromPreferences()
            val shortcutsState = aliasHandler.reloadFromPreferences()
            quickAnswerHandler.reloadFromPreferences()
            val webSuggestionsEnabled = webSuggestionHandler.reloadFromPreferences()
            iconPackHandler.reloadFromPreferences()

            val activeLlmApiKey = quickAnswerHandler.getLlmApiKey()
            val personalContext = quickAnswerHandler.getPersonalContext()
            val activeLlmModel = quickAnswerHandler.getSelectedModelId()
            val activeLlmGroundingEnabled = quickAnswerHandler.isGroundingEnabled()
            val activeLlmThinkingEnabled = quickAnswerHandler.isThinkingEnabled()
            val activeLlmAvailableModels = quickAnswerHandler.getAvailableModels()
            val hasApiKey = userPreferences.hasAnyLlmApiKey()
            val overlayTransparency = userPreferences.getOverlayTransparency()
            val customTools = normalizeCustomToolModels(userPreferences.getCustomTools())
            // Rebuilds the searchable app-settings catalog (string lookups) off the main thread.
            loadAppSettings()

            withContext(Dispatchers.Main) {
                applyStartupPreferences(startupPrefs)
                updateConfigState { it.copy(overlayTransparency = overlayTransparency) }
                updateFeatureState { state ->
                    state.copy(
                        searchTargetsOrder = searchEngineManager.searchTargetsOrder,
                        defaultBrowserPackage = searchEngineManager.defaultBrowserPackage,
                        disabledSearchTargetIds = searchEngineManager.disabledSearchTargetIds,
                        isSearchEngineCompactMode = searchEngineManager.isSearchEngineCompactMode,
                        searchEngineCompactRowCount = searchEngineManager.searchEngineCompactRowCount,
                        isAliasSuffixEnabled = userPreferences.isAliasSuffixEnabled(),
                        isAliasTriggerAfterSpaceEnabled = userPreferences.isAliasTriggerAfterSpaceEnabled(),
                        shortcutsEnabled = shortcutsState.shortcutsEnabled,
                        shortcutCodes = shortcutsState.shortcutCodes,
                        shortcutEnabled = shortcutsState.shortcutEnabled,
                        webSuggestionsEnabled = webSuggestionsEnabled,
                        currencyConverterEnabled = userPreferences.isCurrencyConverterEnabled(),
                        worldClockEnabled = userPreferences.isWorldClockEnabled(),
                        dictionaryEnabled = userPreferences.isDictionaryEnabled(),
                        weatherEnabled = userPreferences.isWeatherEnabled(),
                        weatherLocationConfigured = userPreferences.getWeatherLocation().isNotBlank(),
                        weatherLocation = userPreferences.getWeatherLocationLabel(),
                        customTools = customTools,
                        disabledCustomToolIds = userPreferences.getDisabledCustomTools(),
                        taskerIntentTools = userPreferences.getTaskerIntentTools(),
                        hasApiKey = hasApiKey,
                        quickAnswerSource = quickAnswerHandler.getQuickAnswerSource(),
                        activeLlmApiKeyLast4 = activeLlmApiKey?.takeLast(4),
                        llmApiKeyLast4ByProvider = userPreferences.getLlmApiKeyLast4ByProvider(),
                        customLlmBaseUrlByProvider = userPreferences.getCustomLlmBaseUrlByProvider(),
                        customLlmAdvancedPayloadByProvider = userPreferences.getCustomLlmAdvancedPayloadByProvider(),
                        quickAnswerLlmProviderId = quickAnswerHandler.getQuickAnswerProviderId(),
                        personalContext = personalContext,
                        activeLlmModel = activeLlmModel,
                        activeLlmGroundingEnabled = activeLlmGroundingEnabled,
                        activeLlmThinkingEnabled = activeLlmThinkingEnabled,
                        activeLlmAvailableModels = activeLlmAvailableModels,
                        // Keep loaded catalogs so open model pickers don't fall back to "Loading Models...".
                        availableLlmModelsByProvider = state.availableLlmModelsByProvider,
                    )
                }
                handleOnResume()
                updateUiState { applyVisibilityStates(it) }
                onAfterSettingsImportMain()
            }
        }
    }

internal fun SearchStartupLifecycleDelegate.refreshAppsForUsageAccessChange(hasUsageAccess: Boolean) {
        if (hasUsageAccess) {
            refreshApps()
        } else {
            refreshAppSuggestions()
            // Recents and Most Used fall back to Quick Search's own launches.
            refreshAppUsageMetadata()
        }
    }

internal fun SearchStartupLifecycleDelegate.handleOptionalPermissionChangeInternal(allowAppRefresh: Boolean) {
        val previousUsagePermission = permissionStateProvider().hasUsagePermission
        val latestUsagePermission = repository.hasUsageAccess()
        val usagePermissionChanged = previousUsagePermission != latestUsagePermission

        if (usagePermissionChanged) {
            updatePermissionState { it.copy(hasUsagePermission = latestUsagePermission) }
            if (allowAppRefresh) refreshAppsForUsageAccessChange(latestUsagePermission)
        }

        val optionalChanged = refreshOptionalPermissions()
        val query = resultsStateProvider().query
        if ((optionalChanged || usagePermissionChanged) && query.isNotBlank()) {
            secondarySearchOrchestrator.performSecondarySearches(query)
        }
    }

internal fun SearchStartupLifecycleDelegate.shouldRetainDirectOrGeminiQueryOnStop(): Boolean {
        val state = resultsStateProvider()
        if (state.query.isBlank()) return false
        return state.QuickAnswerState.status != QuickAnswerStatus.Idle ||
            state.currencyConverterState.status != CurrencyConverterStatus.Idle ||
            state.worldClockState.status != WorldClockStatus.Idle ||
            state.dictionaryState.status != DictionaryStatus.Idle ||
            // Its buttons open the dialer or Maps; the place is still there when the user comes back.
            state.placeFinderState.status != com.tk.quicksearch.tools.placeFinder.PlaceFinderStatus.Idle ||
            state.extensionState.status != com.tk.quicksearch.tools.extensions.ExtensionStatus.Idle
    }

internal fun SearchStartupLifecycleDelegate.refreshAppsUsageAndPermissions() {
        updatePermissionState { it.copy(hasUsagePermission = repository.hasUsageAccess()) }
        refreshOptionalPermissions()
    }

internal fun SearchStartupLifecycleDelegate.initializeWithCacheMinimal(
        cachedAppsList: List<AppInfo>,
    ) {
        val startupSnapshot = readStartupPreferencesSnapshot()
        appSearchManager.initCache(cachedAppsList)
        val lastUpdated = repository.cacheLastUpdatedMillis()
        val suggestionsEnabled = userPreferences.areAppSuggestionsEnabled()
        val startupPrefs = getStartupConfig()?.startupPreferences
        val labelsEnabled = startupPrefs?.showAppLabels ?: userPreferences.shouldShowAppLabels()
        val columnsForPhone =
            startupPrefs?.appGridColumns ?: userPreferences.getAppGridColumns()
        val appIconSizeStep =
            startupPrefs?.appIconSizeStep ?: userPreferences.getAppIconSizeStep()

        updateResultsState {
            it.copy(
                cacheLastUpdatedMillis = lastUpdated,
                // The cached order is kept off-screen until usage metadata and any required app
                // catalog reconciliation are complete.
                recentApps = emptyList(),
                indexedAppCount = cachedAppsList.size,
            )
        }
        updateConfigState {
            it.copy(
                oneHandedMode = startupSnapshot.oneHandedMode,
                bottomSearchBarEnabled = startupSnapshot.bottomSearchBarEnabled,
                openKeyboardOnLaunch = startupSnapshot.openKeyboardOnLaunch,
                appSuggestionsEnabled = suggestionsEnabled,
                showAllAppsButton = userPreferences.shouldShowAllAppsButton(),
                includeNonLaunchableAppsInSearch =
                    userPreferences.shouldIncludeNonLaunchableAppsInSearch(),
                includeArchivedAppsInSearch = userPreferences.shouldIncludeArchivedAppsInSearch(),
                selectedAppSuggestionTab = userPreferences.getSelectedAppSuggestionTab(),
                enabledAppSuggestionTabs = userPreferences.getEnabledAppSuggestionTabs(),
                showAppLabels = labelsEnabled,
                appGridColumns = columnsForPhone,
                appIconSizeStep = appIconSizeStep,
                isStartupCoreSurfaceReady = true,
            )
        }
    }

internal suspend fun SearchStartupLifecycleDelegate.publishCurrentStartupAppSuggestions() {
        val startedAtElapsedMs = SystemClock.elapsedRealtime()
        refreshAppSuggestions()
        publishStartupAppSuggestions()
        AppSearchPerformanceLogger.logTiming(
            event = "startupSuggestionsPublished",
            elapsedMs = SystemClock.elapsedRealtime() - startedAtElapsedMs,
            slowThresholdMs = 100L,
        ) {
            "recents=${resultsStateProvider().recentApps.size} pinned=${resultsStateProvider().pinnedApps.size}"
        }
    }

private fun SearchStartupLifecycleDelegate.canShowStartupPinnedTab(state: SearchResultsState): Boolean {
        val config = configStateProvider()
        return state.query.isBlank() &&
            state.pinnedApps.isNotEmpty() &&
            config.selectedAppSuggestionTab == AppSuggestionTabType.PINNED &&
            AppSuggestionTabType.PINNED in config.enabledAppSuggestionTabs
    }

internal suspend fun SearchStartupLifecycleDelegate.publishStartupAppSuggestions() {
        withContext(Dispatchers.Main.immediate) {
            updateResultsState { state ->
                val skip =
                    state.query.isNotBlank() ||
                        (state.recentApps.isEmpty() && !canShowStartupPinnedTab(state))
                AppSearchPerformanceLogger.log {
                    "startupPinned suggestionsPublish published=${!skip} " +
                        "appsSection=${state.appsSectionState::class.simpleName} " +
                        "pinned=${state.pinnedApps.size} recents=${state.recentApps.size}"
                }
                if (skip) {
                    state
                } else {
                    state.copy(
                        screenState = ScreenVisibilityState.Content,
                        appsSectionState =
                            AppsSectionVisibility.ShowingResults(
                                hasPinned = state.pinnedApps.isNotEmpty(),
                            ),
                    )
                }
            }
            StartupTrace.mark("QS.Home.AppSuggestionsPublished")
        }
    }

internal fun SearchStartupLifecycleDelegate.normalizeCustomToolModels(tools: List<CustomTool>): List<CustomTool> {
        val normalizedTools =
            tools.map { tool ->
                if (tool.modelId.isNotBlank()) {
                    tool
                } else {
                    tool.copy(
                        modelId =
                            QuickAnswerLlmProviderRegistry
                                .get(tool.providerId, applicationProvider())
                                .defaultModelId,
                    )
                }
            }

        if (normalizedTools != tools) {
            userPreferences.setCustomTools(normalizedTools)
        }
        return normalizedTools
    }

internal const val BROWSER_REFRESH_INTERVAL_MS = 5 * 60 * 1_000L
internal const val DEFERRED_QUICK_ANSWER_MODELS_DELAY_MS = 15_000L
internal const val OPTIONAL_STARTUP_DELAY_MS = 10_000L
internal const val OPTIONAL_STARTUP_QUERY_RECHECK_MS = 1_000L
internal const val APP_RECONCILIATION_FRESHNESS_MS = 24L * 60L * 60L * 1_000L
internal const val PERMISSION_SNAPSHOT_DEDUP_WINDOW_MS = 1_500L
internal const val MAX_STARTUP_SEARCH_TARGETS_TO_PREFETCH = 14
internal const val MAX_STARTUP_SEARCH_TARGET_ICON_PACKAGES = 30
