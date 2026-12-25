package com.tk.quicksearch.search.core

import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.search.data.preferences.SwipeDirection
import com.tk.quicksearch.overlay.OverlayModeController
import com.tk.quicksearch.search.data.preferences.SwipeGestureAction
import com.tk.quicksearch.search.data.preferences.CompactLayoutPriorUi
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderRegistry
import com.tk.quicksearch.tools.quickAnswer.LlmDefaultModels
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource
import com.tk.quicksearch.tools.quickAnswer.isAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun SearchPreferencesDelegate.setAliasSuffixEnabled(enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            userPreferences.setAliasSuffixEnabled(enabled)
            updateFeatureState { it.copy(isAliasSuffixEnabled = enabled) }
            rerunSecondarySearchIfNeeded()
        }
    }

internal fun SearchPreferencesDelegate.setAliasTriggerAfterSpaceEnabled(enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            userPreferences.setAliasTriggerAfterSpaceEnabled(enabled)
            updateFeatureState { it.copy(isAliasTriggerAfterSpaceEnabled = enabled) }
        }
    }

internal fun SearchPreferencesDelegate.setFileTypeEnabled(fileType: FileType, enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            val updated =
                stateAccess.enabledFileTypes.toMutableSet().apply {
                    if (enabled) add(fileType) else remove(fileType)
                }
            stateAccess.enabledFileTypes = updated
            userPreferences.setEnabledFileTypes(stateAccess.enabledFileTypes)
            updateUiState { it.copy(enabledFileTypes = stateAccess.enabledFileTypes) }
            rerunSecondarySearchIfNeeded()
        }
    }

internal fun SearchPreferencesDelegate.setShowFolders(show: Boolean) {
        scope.launch(Dispatchers.IO) {
            userPreferences.setShowFoldersInResults(show)
            stateAccess.showFolders = show
            updateUiState { it.copy(showFolders = show) }
            rerunSecondarySearchIfNeeded()
        }
    }

internal fun SearchPreferencesDelegate.setShowSystemFiles(show: Boolean) {
        scope.launch(Dispatchers.IO) {
            userPreferences.setShowSystemFiles(show)
            stateAccess.showSystemFiles = show
            updateUiState { it.copy(showSystemFiles = show) }
            rerunSecondarySearchIfNeeded()
        }
    }

internal fun SearchPreferencesDelegate.setFolderWhitelistPatterns(patterns: Set<String>) {
        scope.launch(Dispatchers.IO) {
            userPreferences.setFolderWhitelistPatterns(patterns)
            stateAccess.folderWhitelistPatterns = userPreferences.getFolderWhitelistPatterns()
            updateUiState { it.copy(folderWhitelistPatterns = stateAccess.folderWhitelistPatterns) }
            rerunSecondarySearchIfNeeded()
        }
    }

internal fun SearchPreferencesDelegate.setFolderBlacklistPatterns(patterns: Set<String>) {
        scope.launch(Dispatchers.IO) {
            userPreferences.setFolderBlacklistPatterns(patterns)
            stateAccess.folderBlacklistPatterns = userPreferences.getFolderBlacklistPatterns()
            updateUiState { it.copy(folderBlacklistPatterns = stateAccess.folderBlacklistPatterns) }
            rerunSecondarySearchIfNeeded()
        }
    }

internal fun SearchPreferencesDelegate.setOneHandedMode(enabled: Boolean) {
        updateBooleanPreference(
            value = enabled,
            preferenceSetter = userPreferences::setOneHandedMode,
            stateUpdater = {
                stateAccess.oneHandedMode = it
                updateUiState { state -> state.copy(oneHandedMode = it) }
                stateAccess.saveStartupSurfaceSnapshotAsync(allowDuringQuery = true)
            },
        )
    }

internal fun SearchPreferencesDelegate.setBottomSearchBarEnabled(enabled: Boolean) {
        updateBooleanPreference(
            value = enabled,
            preferenceSetter = userPreferences::setBottomSearchBarEnabled,
            stateUpdater = {
                stateAccess.bottomSearchBarEnabled = it
                updateUiState { state -> state.copy(bottomSearchBarEnabled = it) }
                stateAccess.saveStartupSurfaceSnapshotAsync(allowDuringQuery = true)
            },
        )
    }

internal fun SearchPreferencesDelegate.setUnifiedPinnedItemsEnabled(enabled: Boolean) {
        updateBooleanPreference(
            value = enabled,
            preferenceSetter = userPreferences::setUnifiedPinnedItemsEnabled,
            stateUpdater = {
                stateAccess.unifiedPinnedItemsEnabled = it
                updateUiState { state -> state.copy(unifiedPinnedItemsEnabled = it) }
            },
        )
    }

internal fun SearchPreferencesDelegate.setAllAppsColumns(columns: AppColumns) {
        scope.launch(Dispatchers.IO) {
            userPreferences.uiPreferences.setAllAppsColumns(columns)
            updateConfigState { state -> state.copy(allAppsColumns = columns) }
        }
    }

internal fun SearchPreferencesDelegate.setCardLayoutEnabled(enabled: Boolean) {
        val layoutChanged = userPreferences.isCardLayoutEnabled() != enabled
        updateBooleanPreference(
            value = enabled,
            preferenceSetter = userPreferences::setCardLayoutEnabled,
            stateUpdater = {
                updateUiState { state -> state.copy(cardLayoutEnabled = it) }
            },
        )
        if (!layoutChanged) return
        // Compact layout starts with a denser app grid and small text; all stay adjustable afterwards.
        // Turning it off restores each previous value the user hasn't changed since.
        if (!enabled) {
            userPreferences.saveCompactLayoutPriorUi(
                CompactLayoutPriorUi(
                    appGridColumns = userPreferences.getAppGridColumns(),
                    appIconSizeStep = userPreferences.getAppIconSizeStep(),
                    fontScaleMultiplier = userPreferences.getFontScaleMultiplier(),
                    lightWallpaperBackgroundAlpha = userPreferences.getWallpaperBackgroundAlpha(isDarkMode = false),
                ),
            )
            setAppGridColumns(AppColumns.Densest)
            setAppIconSizeStep(UiPreferences.COMPACT_LAYOUT_APP_ICON_SIZE_STEP)
            setFontScaleMultiplier(UiPreferences.COMPACT_LAYOUT_FONT_SCALE_MULTIPLIER)
            setLightWallpaperBackgroundAlpha(UiPreferences.COMPACT_LAYOUT_LIGHT_WALLPAPER_BACKGROUND_ALPHA)
        } else {
            val prior = userPreferences.takeCompactLayoutPriorUi() ?: return
            setAppGridColumns(userPreferences.getAppGridColumns().restoredFromDensest(prior.appGridColumns))
            if (userPreferences.getAppIconSizeStep() == UiPreferences.COMPACT_LAYOUT_APP_ICON_SIZE_STEP) {
                setAppIconSizeStep(prior.appIconSizeStep)
            }
            if (userPreferences.getFontScaleMultiplier() == UiPreferences.COMPACT_LAYOUT_FONT_SCALE_MULTIPLIER) {
                setFontScaleMultiplier(prior.fontScaleMultiplier)
            }
            if (
                userPreferences.getWallpaperBackgroundAlpha(isDarkMode = false) ==
                    UiPreferences.COMPACT_LAYOUT_LIGHT_WALLPAPER_BACKGROUND_ALPHA
            ) {
                setLightWallpaperBackgroundAlpha(prior.lightWallpaperBackgroundAlpha)
            }
        }
    }

/** Writes the light-mode wallpaper transparency, refreshing the live value only while in light mode. */
private fun SearchPreferencesDelegate.setLightWallpaperBackgroundAlpha(alpha: Float) {
        if (stateAccess.computeEffectiveIsDarkMode()) {
            userPreferences.setWallpaperBackgroundAlpha(alpha, isDarkMode = false)
        } else {
            setWallpaperBackgroundAlpha(alpha)
        }
    }

internal fun SearchPreferencesDelegate.setSearchHintsEnabled(enabled: Boolean) {
        updateBooleanPreference(
            value = enabled,
            preferenceSetter = userPreferences::setSearchHintsEnabled,
            stateUpdater = {
                updateUiState { state -> state.copy(searchHintsEnabled = it) }
            },
        )
    }

internal fun SearchPreferencesDelegate.setSettingsIconEnabled(enabled: Boolean) {
        if (!enabled && userPreferences.actionFor(SwipeDirection.LEFT) != SwipeGestureAction.SETTINGS) {
            return
        }
        updateBooleanPreference(
            value = enabled,
            preferenceSetter = userPreferences::setSettingsIconEnabled,
            stateUpdater = {
                stateAccess.settingsIconEnabled = it
                updateUiState { state -> state.copy(settingsIconEnabled = it) }
            },
        )
    }

internal fun SearchPreferencesDelegate.setOpenKeyboardOnLaunchEnabled(enabled: Boolean) {
        updateBooleanPreference(
            value = enabled,
            preferenceSetter = userPreferences::setOpenKeyboardOnLaunchEnabled,
            stateUpdater = {
                stateAccess.openKeyboardOnLaunch = it
                updateUiState { state -> state.copy(openKeyboardOnLaunch = it) }
                stateAccess.saveStartupSurfaceSnapshotAsync(allowDuringQuery = true)
            },
        )
    }

internal fun SearchPreferencesDelegate.setTopResultIndicatorEnabled(enabled: Boolean) {
        if (!enabled && userPreferences.isPhysicalKeyboardConnected()) {
            return
        }
        scope.launch(Dispatchers.IO) {
            if (stateAccess.topResultIndicatorEnabled == enabled) return@launch
            userPreferences.setTopResultIndicatorEnabled(enabled)
            userPreferences.setTopResultIndicatorManuallyDisabled(!enabled)
            stateAccess.topResultIndicatorEnabled = enabled
            updateUiState { state -> state.copy(topResultIndicatorEnabled = enabled) }
            stateAccess.saveStartupSurfaceSnapshotAsync(allowDuringQuery = true)
        }
    }

internal fun SearchPreferencesDelegate.setOpenTopResultUsingKeyboardEnabled(enabled: Boolean) {
        scope.launch(Dispatchers.IO) {
            if (stateAccess.openTopResultUsingKeyboardEnabled == enabled) return@launch

            userPreferences.setOpenTopResultUsingKeyboardEnabled(enabled)
            val restoreTopResultIndicator =
                enabled && !userPreferences.isTopResultIndicatorManuallyDisabled()
            if (!enabled || restoreTopResultIndicator) {
                userPreferences.setTopResultIndicatorEnabled(enabled)
            }

            stateAccess.openTopResultUsingKeyboardEnabled = enabled
            stateAccess.topResultIndicatorEnabled = if (!enabled) false else restoreTopResultIndicator || stateAccess.topResultIndicatorEnabled
            updateUiState { state ->
                state.copy(
                    openTopResultUsingKeyboardEnabled = enabled,
                    topResultIndicatorEnabled =
                        if (!enabled) false else restoreTopResultIndicator || state.topResultIndicatorEnabled,
                )
            }
            stateAccess.saveStartupSurfaceSnapshotAsync(allowDuringQuery = true)
        }
    }

internal fun SearchPreferencesDelegate.setAccentColorMode(mode: AccentColorMode) {
        scope.launch(Dispatchers.IO) {
            if (stateAccess.accentColorMode == mode) return@launch
            userPreferences.setAccentColorMode(mode)
            com.tk.quicksearch.widgets.utils.requestAccentWidgetsRefresh(applicationProvider())
            stateAccess.accentColorMode = mode
            updateConfigState { it.copy(accentColorMode = mode) }
            stateAccess.saveStartupSurfaceSnapshotAsync(allowDuringQuery = true)
        }
    }

internal fun SearchPreferencesDelegate.setCustomAccentColorArgb(argb: Int) {
        scope.launch(Dispatchers.IO) {
            if (stateAccess.customAccentColorArgb == argb) return@launch
            userPreferences.setCustomAccentColorArgb(argb)
            com.tk.quicksearch.widgets.utils.requestAccentWidgetsRefresh(applicationProvider())
            stateAccess.customAccentColorArgb = argb
            updateConfigState { it.copy(customAccentColorArgb = argb) }
            stateAccess.saveStartupSurfaceSnapshotAsync(allowDuringQuery = true)
        }
    }

internal fun SearchPreferencesDelegate.setClearQueryOnLaunchEnabled(enabled: Boolean) {
        updateBooleanPreference(
            value = enabled,
            preferenceSetter = userPreferences::setClearQueryOnLaunchEnabled,
            stateUpdater = {
                stateAccess.clearQueryOnLaunch = it
                updateUiState { state -> state.copy(clearQueryOnLaunch = it) }
            },
        )
    }

internal fun SearchPreferencesDelegate.setAutoCloseOverlayEnabled(enabled: Boolean) {
        updateBooleanPreference(
            value = enabled,
            preferenceSetter = userPreferences::setAutoCloseOverlayEnabled,
            stateUpdater = {
                stateAccess.autoCloseOverlay = it
                updateUiState { state -> state.copy(autoCloseOverlay = it) }
            },
        )
    }

internal fun SearchPreferencesDelegate.setOverlayModeEnabled(
    enabled: Boolean,
    onModeChanged: (() -> Unit)? = null,
) {
    scope.launch(Dispatchers.IO) {
        userPreferences.setOverlayModeEnabled(enabled)
        stateAccess.overlayModeEnabled = enabled
        updateUiState { state ->
            state.copy(
                overlayModeEnabled = enabled,
                wallpaperBackgroundAlpha = stateAccess.wallpaperBackgroundAlpha,
                wallpaperBlurRadius = stateAccess.wallpaperBlurRadius,
            )
        }
        withContext(Dispatchers.Main) {
            onModeChanged?.invoke()
            if (!enabled) {
                OverlayModeController.stopOverlay()
            }
        }
    }
}

internal fun SearchPreferencesDelegate.setAmazonDomain(domain: String?) {
        stateAccess.amazonDomain = domain
        userPreferences.setAmazonDomain(domain)
        // Any explicit choice (including saving amazon.com) stops region auto-detection.
        userPreferences.markAmazonRegionDetected()
        updateFeatureState { state -> state.copy(amazonDomain = stateAccess.amazonDomain) }
    }

internal fun SearchPreferencesDelegate.setQuickAnswerSource(source: QuickAnswerSource) {
        scope.launch(Dispatchers.IO) {
            quickAnswerHandler.setQuickAnswerSource(source)
            val activeSource = quickAnswerHandler.getQuickAnswerSource()
            searchEngineManager.updateSearchTargetsForQuickAnswerAvailability(
                activeSource.isAvailable(userPreferences.hasAnyLlmApiKey()),
            )
            updateFeatureState { it.copy(quickAnswerSource = activeSource) }
        }
    }

internal fun SearchPreferencesDelegate.setLlmApiKeyForDetectedProvider(apiKey: String?) {
        val providerId =
            apiKey?.takeIf { it.isNotBlank() }?.let(QuickAnswerLlmProviderId::detectFromApiKey)
                ?: quickAnswerHandler.getQuickAnswerProviderId()
        setLlmApiKey(providerId, apiKey)
    }

internal fun SearchPreferencesDelegate.setLlmApiKey(
        providerId: QuickAnswerLlmProviderId,
        apiKey: String?,
    ) {
        scope.launch(Dispatchers.IO) {
            updateFeatureState { it.copy(isSavingLlmApiKey = true) }
            try {
                val hasKey = !apiKey.isNullOrBlank()
                val isNewKey = hasKey && userPreferences.getLlmApiKey(providerId).isNullOrBlank()

                quickAnswerHandler.setLlmApiKey(providerId, apiKey)

                val hasAnyKey = userPreferences.hasAnyLlmApiKey()
                searchEngineManager.updateSearchTargetsForQuickAnswerAvailability(
                    quickAnswerHandler.getQuickAnswerSource().isAvailable(hasAnyKey),
                )

                val providerModels =
                    if (hasKey) {
                        requestLocalNetworkAccess(providerId)
                        fetchAvailableModels(providerId, apiKey.orEmpty()).getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }
                if (isNewKey) {
                    val defaultModelId = LlmDefaultModels.pick(providerId, providerModels)
                    userPreferences.setLlmModel(providerId, defaultModelId)
                    val groundingEnabled =
                        QuickAnswerLlmProviderRegistry.definition(providerId)?.defaultGroundingEnabled ?: true
                    userPreferences.setLlmGroundingEnabled(providerId, groundingEnabled)
                    userPreferences.setLlmThinkingEnabled(providerId, false)
                    if (providerId == quickAnswerHandler.getQuickAnswerProviderId()) {
                        quickAnswerHandler.setSelectedModelId(defaultModelId)
                        quickAnswerHandler.setGroundingEnabled(groundingEnabled)
                        quickAnswerHandler.setThinkingEnabled(false)
                    }
                }
                val availableModels =
                    if (hasKey && providerId == quickAnswerHandler.getQuickAnswerProviderId()) {
                        quickAnswerHandler.updateAvailableModels(providerModels)
                        quickAnswerHandler.getAvailableModels()
                    } else {
                        quickAnswerHandler.getAvailableModels()
                    }

                updateFeatureState {
                    val modelMap =
                        if (hasKey) {
                            it.availableLlmModelsByProvider + (providerId to providerModels)
                        } else {
                            it.availableLlmModelsByProvider - providerId
                        }
                    it.copy(
                        hasApiKey = hasAnyKey,
                        quickAnswerSource = quickAnswerHandler.getQuickAnswerSource(),
                        activeLlmApiKeyLast4 = quickAnswerHandler.getLlmApiKey()?.trim()?.takeLast(4),
                        llmApiKeyLast4ByProvider = userPreferences.getLlmApiKeyLast4ByProvider(),
                        customLlmBaseUrlByProvider = userPreferences.getCustomLlmBaseUrlByProvider(),
                        customLlmAdvancedPayloadByProvider = userPreferences.getCustomLlmAdvancedPayloadByProvider(),
                        quickAnswerLlmProviderId = quickAnswerHandler.getQuickAnswerProviderId(),
                        personalContext = quickAnswerHandler.getPersonalContext(),
                        activeLlmModel = quickAnswerHandler.getSelectedModelId(),
                        activeLlmGroundingEnabled = quickAnswerHandler.isGroundingEnabled(),
                        activeLlmThinkingEnabled = quickAnswerHandler.isThinkingEnabled(),
                        activeLlmAvailableModels = availableModels,
                        availableLlmModelsByProvider =
                            modelMap + (quickAnswerHandler.getQuickAnswerProviderId() to availableModels),
                    )
                }
            } finally {
                updateFeatureState { it.copy(isSavingLlmApiKey = false) }
            }
        }
    }

internal fun SearchPreferencesDelegate.addCustomLlmProvider(
        baseUrl: String,
        apiKey: String,
    ) {
        scope.launch(Dispatchers.IO) {
            updateFeatureState { it.copy(isSavingLlmApiKey = true) }
            try {
                val provider = userPreferences.addCustomLlmProvider(baseUrl, apiKey) ?: return@launch
                val providerId = QuickAnswerLlmProviderId.custom(provider.id)
                quickAnswerHandler.setLlmApiKey(providerId, provider.apiKey)
                quickAnswerHandler.activateIfPreferred(providerId)

                requestLocalNetworkAccess(providerId)
                val modelsResult = fetchAvailableModels(providerId, provider.apiKey)
                modelsResult.exceptionOrNull()?.let { error ->
                    showCustomProviderModelsError(error)
                }
                val models = modelsResult.getOrDefault(emptyList())
                val defaultModelId = LlmDefaultModels.pick(providerId, models)
                userPreferences.setLlmModel(providerId, defaultModelId)
                userPreferences.setLlmGroundingEnabled(providerId, true)
                userPreferences.setLlmThinkingEnabled(providerId, false)
                if (providerId == quickAnswerHandler.getQuickAnswerProviderId()) {
                    quickAnswerHandler.setSelectedModelId(defaultModelId)
                    quickAnswerHandler.setGroundingEnabled(true)
                    quickAnswerHandler.setThinkingEnabled(false)
                    quickAnswerHandler.updateAvailableModels(models)
                }
                val hasAnyKey = userPreferences.hasAnyLlmApiKey()
                searchEngineManager.updateSearchTargetsForQuickAnswerAvailability(
                    quickAnswerHandler.getQuickAnswerSource().isAvailable(hasAnyKey),
                )

                updateFeatureState {
                    it.copy(
                        hasApiKey = hasAnyKey,
                        quickAnswerSource = quickAnswerHandler.getQuickAnswerSource(),
                        activeLlmApiKeyLast4 = quickAnswerHandler.getLlmApiKey()?.trim()?.takeLast(4),
                        llmApiKeyLast4ByProvider = userPreferences.getLlmApiKeyLast4ByProvider(),
                        customLlmBaseUrlByProvider = userPreferences.getCustomLlmBaseUrlByProvider(),
                        customLlmAdvancedPayloadByProvider = userPreferences.getCustomLlmAdvancedPayloadByProvider(),
                        quickAnswerLlmProviderId = quickAnswerHandler.getQuickAnswerProviderId(),
                        personalContext = quickAnswerHandler.getPersonalContext(),
                        activeLlmModel = quickAnswerHandler.getSelectedModelId(),
                        activeLlmGroundingEnabled = quickAnswerHandler.isGroundingEnabled(),
                        activeLlmThinkingEnabled = quickAnswerHandler.isThinkingEnabled(),
                        activeLlmAvailableModels = quickAnswerHandler.getAvailableModels(),
                        availableLlmModelsByProvider =
                            it.availableLlmModelsByProvider + (providerId to models),
                    )
                }
            } finally {
                updateFeatureState { it.copy(isSavingLlmApiKey = false) }
            }
        }
    }

internal fun SearchPreferencesDelegate.setPersonalContext(context: String?) {
        scope.launch(Dispatchers.IO) {
            quickAnswerHandler.setPersonalContext(context)
            updateFeatureState { it.copy(personalContext = context?.trim().orEmpty()) }
        }
    }

internal fun SearchPreferencesDelegate.setActiveLlmModel(modelId: String?) {
        scope.launch(Dispatchers.IO) {
            quickAnswerHandler.setSelectedModelId(modelId)
            val normalized = modelId?.trim().takeUnless { it.isNullOrBlank() }
            updateFeatureState {
                it.copy(
                    activeLlmModel = normalized.orEmpty(),
                )
            }
        }
    }
