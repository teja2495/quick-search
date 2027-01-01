package com.tk.quicksearch.search.searchScreen.searchRoute

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tk.quicksearch.search.appSettings.AiModelInlineState
import com.tk.quicksearch.search.appSettings.AppSettingInlineControls
import com.tk.quicksearch.search.appSettings.AppSettingsToggleKey
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.core.SearchResultsState
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.searchEngines.getId
import com.tk.quicksearch.settings.appearanceSettings.hasWallpaperColorSource
import com.tk.quicksearch.settings.shared.SettingsCommand
import com.tk.quicksearch.settings.shared.applySettingsCommand
import com.tk.quicksearch.settings.shared.isAppSettingToggleEnabled

/**
 * Binds the app-setting rows that edit their value inline to the current state and ViewModel setters.
 * Keyed on config, feature, and permission sub-states (never [SearchViewModel.resultsState]) so
 * typing does not recreate the controls object or invalidate [LocalAppSettingInlineControls] readers.
 */
@Composable
internal fun rememberAppSettingInlineControls(
    viewModel: SearchViewModel,
): AppSettingInlineControls {
    val configState by viewModel.configState.collectAsStateWithLifecycle()
    val featureState by viewModel.featureState.collectAsStateWithLifecycle()
    val permissionState by viewModel.permissionState.collectAsStateWithLifecycle()
    return remember(configState, featureState, permissionState, viewModel) {
        val settingsState =
            SearchUiState(
                results = SearchResultsState(),
                permissions = permissionState,
                features = featureState,
                config = configState,
            )
        appSettingInlineControls(settingsState, viewModel)
    }
}

internal fun appSettingInlineControls(
    uiState: SearchUiState,
    viewModel: SearchViewModel,
): AppSettingInlineControls =
    AppSettingInlineControls(
        fontScaleMultiplier = uiState.fontScaleMultiplier,
        onFontScaleMultiplierChange = viewModel::setFontScaleMultiplier,
        overlayTransparency = uiState.overlayTransparency,
        onOverlayTransparencyChange = { transparency ->
            viewModel.applySettingsCommand(SettingsCommand.OverlayTransparency(transparency))
        },
        appIconSizeStep = uiState.appIconSizeStep,
        onAppIconSizeStepChange = viewModel::setAppIconSizeStep,
        allAppsColumns = uiState.allAppsColumns,
        onAllAppsColumnsChange = viewModel::setAllAppsColumns,
        homeTextColorOverride = uiState.homeTextColorOverride,
        onHomeTextColorChange = viewModel::setHomeTextColorOverride,
        backgroundSource = uiState.backgroundSource,
        customImageUri = uiState.customImageUri,
        appThemeMode = uiState.appThemeMode,
        onAppThemeModeChange = viewModel::setAppThemeMode,
        topMatchesLimit = uiState.topMatchesLimit,
        onTopMatchesLimitChange = viewModel::setTopMatchesLimit,
        hasEnabledSearchEngines = uiState.searchTargetsOrder.any { target ->
            target.getId() !in uiState.disabledSearchTargetIds
        },
        searchEngineCompactMode = uiState.isSearchEngineCompactMode,
        onSearchEngineCompactModeChange = viewModel::setSearchEngineCompactMode,
        searchEngineCompactRowCount = uiState.searchEngineCompactRowCount,
        onSearchEngineCompactRowCountChange = viewModel::setSearchEngineCompactRowCount,
        recentQueriesDisplayCount = uiState.recentQueriesDisplayCount,
        onRecentQueriesDisplayCountChange = viewModel::setRecentQueriesDisplayCount,
        notificationCountsEnabled = uiState.notificationCountsEnabled,
        onNotificationCountsEnabledChange = viewModel::setNotificationCountsEnabled,
        onAppIconCornerPercentChange = viewModel::setAppIconCornerPercent,
        appTheme = uiState.appTheme,
        deviceThemeEnabled = uiState.deviceThemeEnabled,
        wallpaperAccentAvailable = hasWallpaperColorSource(
            backgroundSource = uiState.backgroundSource,
            hasWallpaperPermission = uiState.hasWallpaperPermission,
            wallpaperAvailable = uiState.wallpaperAvailable,
        ),
        accentColorMode = uiState.accentColorMode,
        customAccentColorArgb = uiState.customAccentColorArgb,
        onAccentColorModeChange = viewModel::setAccentColorMode,
        onCustomAccentColorChange = viewModel::setCustomAccentColorArgb,
        aiModel =
            AiModelInlineState(
                providerId = uiState.quickAnswerLlmProviderId,
                selectedModelId = uiState.activeLlmModel,
                availableModels = uiState.activeLlmAvailableModels,
                modelsByProvider = uiState.availableLlmModelsByProvider,
                configuredProviderIds = uiState.llmApiKeyLast4ByProvider.keys,
                thinkingEnabled = uiState.activeLlmThinkingEnabled,
                groundingEnabled = uiState.activeLlmGroundingEnabled,
                onThinkingChange = viewModel::setActiveLlmThinkingEnabled,
                onGroundingChange = viewModel::setActiveLlmGroundingEnabled,
                onRefreshModels = viewModel::refreshAvailableLlmModels,
            ),
        secondaryRankingSignal = uiState.secondaryRankingSignal,
        onSecondaryRankingSignalChange = { signal ->
            viewModel.setSecondaryRankingSignal(signal)
            // Re-run the query so the visible results take the new order.
            viewModel.onQueryChange(viewModel.resultsState.value.query)
        },
        enabledAppSuggestionTabs = uiState.enabledAppSuggestionTabs,
        onAppSuggestionTabEnabledChange = viewModel::setAppSuggestionTabEnabled,
        showAllAppsButton = uiState.isAppSettingToggleEnabled(AppSettingsToggleKey.SHOW_ALL_APPS_BUTTON),
        onShowAllAppsButtonChange = { enabled ->
            viewModel.applySettingsCommand(SettingsCommand.Toggle(AppSettingsToggleKey.SHOW_ALL_APPS_BUTTON, enabled))
        },
        voiceFloatingIcon = uiState.isBooleanSettingEnabled(BooleanSettings.VOICE_FLOATING_ICON.setting),
        onVoiceFloatingIconChange = { enabled ->
            viewModel.applySettingsCommand(
                SettingsCommand.SetBoolean(BooleanSettings.VOICE_FLOATING_ICON.setting, enabled),
            )
        },
        fullAppNames = uiState.isBooleanSettingEnabled(BooleanSettings.FULL_APP_NAMES.setting),
        onFullAppNamesChange = { enabled ->
            viewModel.applySettingsCommand(
                SettingsCommand.SetBoolean(BooleanSettings.FULL_APP_NAMES.setting, enabled),
            )
        },
        homeSectionTitles = uiState.isBooleanSettingEnabled(BooleanSettings.HOME_SECTION_TITLES.setting),
        onHomeSectionTitlesChange = { enabled ->
            viewModel.applySettingsCommand(
                SettingsCommand.SetBoolean(BooleanSettings.HOME_SECTION_TITLES.setting, enabled),
            )
        },
        compactPinnedContactLabels =
            uiState.isBooleanSettingEnabled(BooleanSettings.COMPACT_PINNED_CONTACT_LABELS.setting),
        onCompactPinnedContactLabelsChange = { enabled ->
            viewModel.applySettingsCommand(
                SettingsCommand.SetBoolean(BooleanSettings.COMPACT_PINNED_CONTACT_LABELS.setting, enabled),
            )
        },
        autoOpenVoiceOnly = uiState.isBooleanSettingEnabled(BooleanSettings.AUTO_OPEN_TOP_RESULT_VOICE_ONLY.setting),
        onAutoOpenVoiceOnlyChange = { enabled ->
            viewModel.applySettingsCommand(
                SettingsCommand.SetBoolean(BooleanSettings.AUTO_OPEN_TOP_RESULT_VOICE_ONLY.setting, enabled),
            )
        },
        autoOpenAppsOnly = uiState.isBooleanSettingEnabled(BooleanSettings.AUTO_OPEN_TOP_RESULT_APPS_ONLY.setting),
        onAutoOpenAppsOnlyChange = { enabled ->
            viewModel.applySettingsCommand(
                SettingsCommand.SetBoolean(BooleanSettings.AUTO_OPEN_TOP_RESULT_APPS_ONLY.setting, enabled),
            )
        },
        autoOpenDelayMs = uiState.autoOpenTopResultDelayMs,
        onAutoOpenDelayChange = { delayMs ->
            viewModel.applySettingsCommand(SettingsCommand.AutoOpenTopResultDelay(delayMs))
        },
        autoOpenSearchEngine =
            uiState.isBooleanSettingEnabled(BooleanSettings.AUTO_OPEN_TOP_RESULT_SEARCH_ENGINE.setting),
        onAutoOpenSearchEngineChange = { enabled ->
            viewModel.applySettingsCommand(
                SettingsCommand.SetBoolean(BooleanSettings.AUTO_OPEN_TOP_RESULT_SEARCH_ENGINE.setting, enabled),
            )
        },
        inAppBrowserFullScreen = uiState.isBooleanSettingEnabled(BooleanSettings.IN_APP_BROWSER_FULL_SCREEN.setting),
        onInAppBrowserFullScreenChange = { fullScreen ->
            viewModel.applySettingsCommand(
                SettingsCommand.SetBoolean(BooleanSettings.IN_APP_BROWSER_FULL_SCREEN.setting, fullScreen),
            )
        },
        appUsageFromSystem = uiState.isBooleanSettingEnabled(BooleanSettings.APP_USAGE_FROM_SYSTEM.setting),
        hasUsagePermission = uiState.hasUsagePermission,
        onAppUsageFromSystemChange = { fromSystem ->
            viewModel.applySettingsCommand(
                SettingsCommand.SetBoolean(BooleanSettings.APP_USAGE_FROM_SYSTEM.setting, fromSystem),
            )
            if (fromSystem && !uiState.hasUsagePermission) viewModel.openUsageAccessSettings()
        },
        placeFinderCurrentLocation =
            uiState.isBooleanSettingEnabled(BooleanSettings.PLACE_FINDER_CURRENT_LOCATION.setting),
        onPlaceFinderCurrentLocationChange = { enabled ->
            viewModel.applySettingsCommand(
                SettingsCommand.SetBoolean(BooleanSettings.PLACE_FINDER_CURRENT_LOCATION.setting, enabled),
            )
        },
        aliasTriggerAfterSpace = uiState.isAliasTriggerAfterSpaceEnabled,
        onAliasTriggerAfterSpaceChange = { enabled ->
            viewModel.applySettingsCommand(
                SettingsCommand.Toggle(AppSettingsToggleKey.ALIAS_TRIGGER_AFTER_SPACE, enabled),
            )
        },
    )
