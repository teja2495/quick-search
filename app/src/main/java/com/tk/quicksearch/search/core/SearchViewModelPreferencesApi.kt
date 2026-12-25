package com.tk.quicksearch.search.core

import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.app.LauncherAppIcon
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.apps.AppSuggestionTabType
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource
import com.tk.quicksearch.settings.toolsSettings.AiBackedToolConfigId

internal interface SearchViewModelPreferencesApi {
    val preferencesApiDelegate: SearchViewModelPreferencesApiDelegate

    fun setCurrencyConverterEnabled(enabled: Boolean) =
        preferencesApiDelegate.setCurrencyConverterEnabled(enabled)

    fun setWorldClockEnabled(enabled: Boolean) = preferencesApiDelegate.setWorldClockEnabled(enabled)

    fun setDictionaryEnabled(enabled: Boolean) = preferencesApiDelegate.setDictionaryEnabled(enabled)

    fun setWeatherEnabled(enabled: Boolean) = preferencesApiDelegate.setWeatherEnabled(enabled)

    fun addCustomTool(
        name: String,
        prompt: String,
        providerId: QuickAnswerLlmProviderId,
        modelId: String,
        groundingEnabled: Boolean = false,
        aliasCode: String = "",
        thinkingEnabled: Boolean = false,
        advancedPayload: String? = null,
        advancedPayloadEnabled: Boolean = false,
    ) = preferencesApiDelegate.addCustomTool(name, prompt, providerId, modelId, groundingEnabled, aliasCode, thinkingEnabled, advancedPayload, advancedPayloadEnabled)

    fun updateCustomTool(
        id: String,
        name: String,
        prompt: String,
        providerId: QuickAnswerLlmProviderId,
        modelId: String,
        groundingEnabled: Boolean = false,
        thinkingEnabled: Boolean = false,
        advancedPayload: String? = null,
        advancedPayloadEnabled: Boolean = false,
    ) = preferencesApiDelegate.updateCustomTool(id, name, prompt, providerId, modelId, groundingEnabled, thinkingEnabled, advancedPayload, advancedPayloadEnabled)

    fun deleteCustomTool(id: String) = preferencesApiDelegate.deleteCustomTool(id)

    fun setCustomToolEnabled(
        id: String,
        enabled: Boolean,
    ) = preferencesApiDelegate.setCustomToolEnabled(id, enabled)

    fun dismissOverlayAssistantTip() = preferencesApiDelegate.dismissOverlayAssistantTip()

    fun setAppSuggestionsEnabled(enabled: Boolean) =
        preferencesApiDelegate.setAppSuggestionsEnabled(enabled)

    fun setShowAllAppsButton(enabled: Boolean) =
        preferencesApiDelegate.setShowAllAppsButton(enabled)

    fun setIncludeNonLaunchableAppsInSearch(enabled: Boolean) =
        preferencesApiDelegate.setIncludeNonLaunchableAppsInSearch(enabled)

    fun setIncludeArchivedAppsInSearch(enabled: Boolean) =
        preferencesApiDelegate.setIncludeArchivedAppsInSearch(enabled)

    fun setShowInRecents(enabled: Boolean) = preferencesApiDelegate.setShowInRecents(enabled)

    fun setNotificationDotsEnabled(enabled: Boolean) =
        preferencesApiDelegate.setNotificationDotsEnabled(enabled)

    fun setNotificationCountsEnabled(enabled: Boolean) =
        preferencesApiDelegate.setNotificationCountsEnabled(enabled)

    fun setSelectedAppSuggestionTab(tab: AppSuggestionTabType) =
        preferencesApiDelegate.setSelectedAppSuggestionTab(tab)

    fun setAppSuggestionTabEnabled(
        tab: AppSuggestionTabType,
        enabled: Boolean,
    ) = preferencesApiDelegate.setAppSuggestionTabEnabled(tab, enabled)

    fun setShowAppLabels(show: Boolean) = preferencesApiDelegate.setShowAppLabels(show)

    fun setAppGridColumns(columns: AppColumns) = preferencesApiDelegate.setAppGridColumns(columns)

    fun setAllAppsColumns(columns: AppColumns) = preferencesApiDelegate.setAllAppsColumns(columns)

    fun setAppIconSizeStep(step: Int) = preferencesApiDelegate.setAppIconSizeStep(step)

    fun setWebSuggestionsEnabled(enabled: Boolean) =
        preferencesApiDelegate.setWebSuggestionsEnabled(enabled)

    fun setWebSuggestionsCount(count: Int) = preferencesApiDelegate.setWebSuggestionsCount(count)

    fun setRecentQueriesEnabled(enabled: Boolean) =
        preferencesApiDelegate.setRecentQueriesEnabled(enabled)

    fun setRecentQueriesDisplayCount(count: Int) =
        preferencesApiDelegate.setRecentQueriesDisplayCount(count)

    fun setAppResultRowCount(rowCount: Int) =
        preferencesApiDelegate.setAppResultRowCount(rowCount)

    fun setFuzzySearchEnabled(enabled: Boolean) =
        preferencesApiDelegate.setFuzzySearchEnabled(enabled)

    fun setSecondaryRankingSignal(signal: com.tk.quicksearch.search.models.SecondaryRankingSignal) =
        preferencesApiDelegate.setSecondaryRankingSignal(signal)

    fun setTopMatchesEnabled(enabled: Boolean) =
        preferencesApiDelegate.setTopMatchesEnabled(enabled)

    fun setTopMatchesLimit(limit: Int) = preferencesApiDelegate.setTopMatchesLimit(limit)

    fun setTopMatchesSectionOrder(order: List<SearchSection>) =
        preferencesApiDelegate.setTopMatchesSectionOrder(order)

    fun setTopMatchesSectionEnabled(section: SearchSection, enabled: Boolean) =
        preferencesApiDelegate.setTopMatchesSectionEnabled(section, enabled)

    fun setHomePinnedSectionOrder(order: List<SearchSection>) =
        preferencesApiDelegate.setHomePinnedSectionOrder(order)

    fun setPinnedAppShortcutsInAppGridEnabled(enabled: Boolean) =
        preferencesApiDelegate.setPinnedAppShortcutsInAppGridEnabled(enabled)

    fun setStatusBarVisible(visible: Boolean) =
        preferencesApiDelegate.setStatusBarVisible(visible)

    fun setShowTodayEvents(enabled: Boolean) = preferencesApiDelegate.setShowTodayEvents(enabled)


    fun setWallpaperBackgroundAlpha(alpha: Float) =
        preferencesApiDelegate.setWallpaperBackgroundAlpha(alpha)

    fun setWallpaperBlurRadius(radius: Float) = preferencesApiDelegate.setWallpaperBlurRadius(radius)

    fun setAppTheme(theme: AppTheme) = preferencesApiDelegate.setAppTheme(theme)

    fun setAppThemeMode(theme: AppThemeMode) = preferencesApiDelegate.setAppThemeMode(theme)

    fun setOverlayThemeIntensity(intensity: Float) =
        preferencesApiDelegate.setOverlayThemeIntensity(intensity)

    fun setFontScaleMultiplier(multiplier: Float) =
        preferencesApiDelegate.setFontScaleMultiplier(multiplier)

    fun setUseSystemFont(enabled: Boolean) =
        preferencesApiDelegate.setUseSystemFont(enabled)

    fun setHomeTextColorOverride(color: HomeTextColor) =
        preferencesApiDelegate.setHomeTextColorOverride(color)

    fun resetHomeTextColorForNewWallpaper() =
        preferencesApiDelegate.resetHomeTextColorForNewWallpaper()

    fun setSearchBarStyle(style: SearchBarStyle) =
        preferencesApiDelegate.setSearchBarStyle(style)

    fun setResultCardStyle(style: ResultCardStyle) =
        preferencesApiDelegate.setResultCardStyle(style)

    fun setBackgroundSource(source: BackgroundSource) =
        preferencesApiDelegate.setBackgroundSource(source)

    fun setCustomImageUri(uri: String?) = preferencesApiDelegate.setCustomImageUri(uri)

    fun refreshIconPacks() = preferencesApiDelegate.refreshIconPacks()

    fun setIconPackPackage(packageName: String?) =
        preferencesApiDelegate.setIconPackPackage(packageName)

    fun resetAllAppIconsToDefault() = preferencesApiDelegate.resetAllAppIconsToDefault()

    fun setIconPackUnsupportedIconMaskEnabled(enabled: Boolean) =
        preferencesApiDelegate.setIconPackUnsupportedIconMaskEnabled(enabled)

    fun setAppIconShape(shape: AppIconShape) = preferencesApiDelegate.setAppIconShape(shape)

    fun setAppIconCornerPercent(percent: Int) = preferencesApiDelegate.setAppIconCornerPercent(percent)

    fun setLauncherAppIcon(selection: LauncherAppIcon) =
        preferencesApiDelegate.setLauncherAppIcon(selection)


    fun setThemedIconsEnabled(enabled: Boolean) = preferencesApiDelegate.setThemedIconsEnabled(enabled)

    fun setDeviceThemeEnabled(enabled: Boolean) = preferencesApiDelegate.setDeviceThemeEnabled(enabled)

    fun setAmoledThemeEnabled(enabled: Boolean) = preferencesApiDelegate.setAmoledThemeEnabled(enabled)
    fun setSearchChromeBlurEnabled(enabled: Boolean) = preferencesApiDelegate.setSearchChromeBlurEnabled(enabled)

    fun setAliasSuffixEnabled(enabled: Boolean) =
        preferencesApiDelegate.setAliasSuffixEnabled(enabled)

    fun setAliasTriggerAfterSpaceEnabled(enabled: Boolean) =
        preferencesApiDelegate.setAliasTriggerAfterSpaceEnabled(enabled)

    fun setFileTypeEnabled(fileType: com.tk.quicksearch.search.models.FileType, enabled: Boolean) =
        preferencesApiDelegate.setFileTypeEnabled(fileType, enabled)

    fun setShowFolders(show: Boolean) = preferencesApiDelegate.setShowFolders(show)

    fun setShowSystemFiles(show: Boolean) = preferencesApiDelegate.setShowSystemFiles(show)

    fun setFolderWhitelistPatterns(patterns: Set<String>) =
        preferencesApiDelegate.setFolderWhitelistPatterns(patterns)

    fun setFolderBlacklistPatterns(patterns: Set<String>) =
        preferencesApiDelegate.setFolderBlacklistPatterns(patterns)

    fun setOneHandedMode(enabled: Boolean) = preferencesApiDelegate.setOneHandedMode(enabled)

    fun setBottomSearchBarEnabled(enabled: Boolean) =
        preferencesApiDelegate.setBottomSearchBarEnabled(enabled)

    fun setUnifiedPinnedItemsEnabled(enabled: Boolean) =
        preferencesApiDelegate.setUnifiedPinnedItemsEnabled(enabled)

    fun setSearchHintsEnabled(enabled: Boolean) =
        preferencesApiDelegate.setSearchHintsEnabled(enabled)

    fun setCardLayoutEnabled(enabled: Boolean) =
        preferencesApiDelegate.setCardLayoutEnabled(enabled)

    fun setSettingsIconEnabled(enabled: Boolean) =
        preferencesApiDelegate.setSettingsIconEnabled(enabled)

    fun setOpenKeyboardOnLaunchEnabled(enabled: Boolean) =
        preferencesApiDelegate.setOpenKeyboardOnLaunchEnabled(enabled)

    fun setTopResultIndicatorEnabled(enabled: Boolean) =
        preferencesApiDelegate.setTopResultIndicatorEnabled(enabled)

    fun setOpenTopResultUsingKeyboardEnabled(enabled: Boolean) =
        preferencesApiDelegate.setOpenTopResultUsingKeyboardEnabled(enabled)

    fun setAccentColorMode(mode: AccentColorMode) =
        preferencesApiDelegate.setAccentColorMode(mode)

    fun setCustomAccentColorArgb(argb: Int) =
        preferencesApiDelegate.setCustomAccentColorArgb(argb)

    fun setClearQueryOnLaunchEnabled(enabled: Boolean) =
        preferencesApiDelegate.setClearQueryOnLaunchEnabled(enabled)

    fun setAutoCloseOverlayEnabled(enabled: Boolean) =
        preferencesApiDelegate.setAutoCloseOverlayEnabled(enabled)

    fun setOverlayModeEnabled(enabled: Boolean, onModeChanged: (() -> Unit)? = null) =
        preferencesApiDelegate.setOverlayModeEnabled(enabled, onModeChanged)

    fun setAmazonDomain(domain: String?) = preferencesApiDelegate.setAmazonDomain(domain)

    fun setQuickAnswerSource(source: QuickAnswerSource) = preferencesApiDelegate.setQuickAnswerSource(source)

    fun setLlmApiKeyForDetectedProvider(apiKey: String?) = preferencesApiDelegate.setLlmApiKeyForDetectedProvider(apiKey)

    fun setLlmApiKey(
        providerId: QuickAnswerLlmProviderId,
        apiKey: String?,
    ) = preferencesApiDelegate.setLlmApiKey(providerId, apiKey)

    fun addCustomLlmProvider(
        baseUrl: String,
        apiKey: String,
    ) = preferencesApiDelegate.addCustomLlmProvider(baseUrl, apiKey)

    fun setPersonalContext(context: String?) = preferencesApiDelegate.setPersonalContext(context)

    fun setActiveLlmModel(modelId: String?) = preferencesApiDelegate.setActiveLlmModel(modelId)

    fun setLlmModel(
        providerId: QuickAnswerLlmProviderId,
        modelId: String?,
    ) = preferencesApiDelegate.setLlmModel(providerId, modelId)

    fun setCustomLlmAdvancedPayload(
        providerId: QuickAnswerLlmProviderId,
        payload: String?,
        enabled: Boolean,
    ) = preferencesApiDelegate.setCustomLlmAdvancedPayload(providerId, payload, enabled)

    fun setAiBackedToolSettings(
        toolId: AiBackedToolConfigId,
        providerId: QuickAnswerLlmProviderId,
        modelId: String,
        groundingEnabled: Boolean,
        thinkingEnabled: Boolean,
        advancedPayload: String?,
        advancedPayloadEnabled: Boolean,
        location: String = "",
        temperatureUnit: com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit =
            com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit.CELSIUS,
        windSpeedUnit: com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit =
            com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit.KILOMETERS_PER_HOUR,
    ) = preferencesApiDelegate.setAiBackedToolSettings(
        toolId,
        providerId,
        modelId,
        groundingEnabled,
        thinkingEnabled,
        advancedPayload,
        advancedPayloadEnabled,
        location,
        temperatureUnit,
        windSpeedUnit,
    )

    fun setActiveLlmGroundingEnabled(enabled: Boolean) =
        preferencesApiDelegate.setActiveLlmGroundingEnabled(enabled)

    fun setActiveLlmThinkingEnabled(enabled: Boolean) =
        preferencesApiDelegate.setActiveLlmThinkingEnabled(enabled)

    fun refreshAvailableLlmModels() = preferencesApiDelegate.refreshAvailableLlmModels()

    fun markTodayCalendarEventDone(event: com.tk.quicksearch.search.models.CalendarEventInfo) =
        preferencesApiDelegate.markTodayCalendarEventDone(event)

    fun undoTodayCalendarEventDone(event: com.tk.quicksearch.search.models.CalendarEventInfo) =
        preferencesApiDelegate.undoTodayCalendarEventDone(event)
}

class SearchViewModelPreferencesApiDelegate internal constructor(
    private val preferencesDelegate: SearchPreferencesDelegate,
    private val webSuggestionHandler: com.tk.quicksearch.search.webSuggestions.WebSuggestionHandler,
    private val iconPackHandler: com.tk.quicksearch.search.apps.IconPackService,
    private val configStateProvider: () -> SearchUiConfigState,
) {
    fun setCurrencyConverterEnabled(enabled: Boolean) =
        preferencesDelegate.setCurrencyConverterEnabled(enabled)

    fun setWorldClockEnabled(enabled: Boolean) = preferencesDelegate.setWorldClockEnabled(enabled)

    fun setDictionaryEnabled(enabled: Boolean) = preferencesDelegate.setDictionaryEnabled(enabled)

    fun setWeatherEnabled(enabled: Boolean) = preferencesDelegate.setWeatherEnabled(enabled)

    fun addCustomTool(
        name: String,
        prompt: String,
        providerId: QuickAnswerLlmProviderId,
        modelId: String,
        groundingEnabled: Boolean = false,
        aliasCode: String = "",
        thinkingEnabled: Boolean = false,
        advancedPayload: String? = null,
        advancedPayloadEnabled: Boolean = false,
    ) = preferencesDelegate.addCustomTool(name, prompt, providerId, modelId, groundingEnabled, aliasCode, thinkingEnabled, advancedPayload, advancedPayloadEnabled)

    fun updateCustomTool(
        id: String,
        name: String,
        prompt: String,
        providerId: QuickAnswerLlmProviderId,
        modelId: String,
        groundingEnabled: Boolean = false,
        thinkingEnabled: Boolean = false,
        advancedPayload: String? = null,
        advancedPayloadEnabled: Boolean = false,
    ) = preferencesDelegate.updateCustomTool(id, name, prompt, providerId, modelId, groundingEnabled, thinkingEnabled, advancedPayload, advancedPayloadEnabled)

    fun deleteCustomTool(id: String) = preferencesDelegate.deleteCustomTool(id)

    fun setCustomToolEnabled(
        id: String,
        enabled: Boolean,
    ) = preferencesDelegate.setCustomToolEnabled(id, enabled)

    fun dismissOverlayAssistantTip() = preferencesDelegate.dismissOverlayAssistantTip()

    fun setAppSuggestionsEnabled(enabled: Boolean) =
        preferencesDelegate.setAppSuggestionsEnabled(enabled)

    fun setShowAllAppsButton(enabled: Boolean) =
        preferencesDelegate.setShowAllAppsButton(enabled)

    fun setIncludeNonLaunchableAppsInSearch(enabled: Boolean) =
        preferencesDelegate.setIncludeNonLaunchableAppsInSearch(enabled)

    fun setIncludeArchivedAppsInSearch(enabled: Boolean) =
        preferencesDelegate.setIncludeArchivedAppsInSearch(enabled)

    fun setShowInRecents(enabled: Boolean) = preferencesDelegate.setShowInRecents(enabled)

    fun setNotificationDotsEnabled(enabled: Boolean) =
        preferencesDelegate.setNotificationDotsEnabled(enabled)

    fun setNotificationCountsEnabled(enabled: Boolean) =
        preferencesDelegate.setNotificationCountsEnabled(enabled)

    fun setSelectedAppSuggestionTab(tab: AppSuggestionTabType) =
        preferencesDelegate.setSelectedAppSuggestionTab(tab)

    fun setAppSuggestionTabEnabled(
        tab: AppSuggestionTabType,
        enabled: Boolean,
    ) = preferencesDelegate.setAppSuggestionTabEnabled(tab, enabled)

    fun setShowAppLabels(show: Boolean) = preferencesDelegate.setShowAppLabels(show)

    fun setAppGridColumns(columns: AppColumns) = preferencesDelegate.setAppGridColumns(columns)

    fun setAllAppsColumns(columns: AppColumns) = preferencesDelegate.setAllAppsColumns(columns)

    fun setAppIconSizeStep(step: Int) = preferencesDelegate.setAppIconSizeStep(step)

    fun setWebSuggestionsEnabled(enabled: Boolean) = webSuggestionHandler.setEnabled(enabled)

    fun setWebSuggestionsCount(count: Int) = preferencesDelegate.setWebSuggestionsCount(count)

    fun setRecentQueriesEnabled(enabled: Boolean) = preferencesDelegate.setRecentQueriesEnabled(enabled)

    fun setRecentQueriesDisplayCount(count: Int) =
        preferencesDelegate.setRecentQueriesDisplayCount(count)

    fun setAppResultRowCount(rowCount: Int) =
        preferencesDelegate.setAppResultRowCount(rowCount)

    fun setFuzzySearchEnabled(enabled: Boolean) = preferencesDelegate.setFuzzySearchEnabled(enabled)

    fun setSecondaryRankingSignal(signal: com.tk.quicksearch.search.models.SecondaryRankingSignal) =
        preferencesDelegate.setSecondaryRankingSignal(signal)

    fun setShowTodayEvents(enabled: Boolean) = preferencesDelegate.setShowTodayEvents(enabled)

    fun markTodayCalendarEventDone(event: com.tk.quicksearch.search.models.CalendarEventInfo) =
        preferencesDelegate.markTodayCalendarEventDone(event)

    fun undoTodayCalendarEventDone(event: com.tk.quicksearch.search.models.CalendarEventInfo) =
        preferencesDelegate.undoTodayCalendarEventDone(event)


    fun setWallpaperBackgroundAlpha(alpha: Float) =
        preferencesDelegate.setWallpaperBackgroundAlpha(alpha)

    fun setWallpaperBlurRadius(radius: Float) = preferencesDelegate.setWallpaperBlurRadius(radius)

    fun setAppTheme(theme: AppTheme) = preferencesDelegate.setAppTheme(theme)

    fun setAppThemeMode(theme: AppThemeMode) = preferencesDelegate.setAppThemeMode(theme)

    fun setOverlayThemeIntensity(intensity: Float) =
        preferencesDelegate.setOverlayThemeIntensity(intensity)

    fun setFontScaleMultiplier(multiplier: Float) =
        preferencesDelegate.setFontScaleMultiplier(multiplier)

    fun setUseSystemFont(enabled: Boolean) =
        preferencesDelegate.setUseSystemFont(enabled)

    fun setHomeTextColorOverride(color: HomeTextColor) =
        preferencesDelegate.setHomeTextColorOverride(color)

    fun resetHomeTextColorForNewWallpaper() =
        preferencesDelegate.resetHomeTextColorForNewWallpaper()

    fun setSearchBarStyle(style: SearchBarStyle) = preferencesDelegate.setSearchBarStyle(style)

    fun setResultCardStyle(style: ResultCardStyle) = preferencesDelegate.setResultCardStyle(style)

    fun setBackgroundSource(source: BackgroundSource) = preferencesDelegate.setBackgroundSource(source)

    fun setCustomImageUri(uri: String?) = preferencesDelegate.setCustomImageUri(uri)

    fun refreshIconPacks() = iconPackHandler.refreshIconPacks()

    fun setIconPackPackage(packageName: String?) = preferencesDelegate.setIconPackPackage(packageName)

    fun resetAllAppIconsToDefault() = iconPackHandler.resetAllAppIconsToDefault()

    fun setIconPackUnsupportedIconMaskEnabled(enabled: Boolean) =
        preferencesDelegate.setIconPackUnsupportedIconMaskEnabled(enabled)

    fun setAppIconShape(shape: AppIconShape) = preferencesDelegate.setAppIconShape(shape)

    fun setAppIconCornerPercent(percent: Int) = preferencesDelegate.setAppIconCornerPercent(percent)

    fun setLauncherAppIcon(selection: LauncherAppIcon) =
        preferencesDelegate.setLauncherAppIcon(selection)


    fun setThemedIconsEnabled(enabled: Boolean) = preferencesDelegate.setThemedIconsEnabled(enabled)

    fun setDeviceThemeEnabled(enabled: Boolean) = preferencesDelegate.setDeviceThemeEnabled(enabled)

    fun setAmoledThemeEnabled(enabled: Boolean) = preferencesDelegate.setAmoledThemeEnabled(enabled)
    fun setSearchChromeBlurEnabled(enabled: Boolean) = preferencesDelegate.setSearchChromeBlurEnabled(enabled)

    fun setAliasSuffixEnabled(enabled: Boolean) =
        preferencesDelegate.setAliasSuffixEnabled(enabled)

    fun setAliasTriggerAfterSpaceEnabled(enabled: Boolean) =
        preferencesDelegate.setAliasTriggerAfterSpaceEnabled(enabled)

    fun setFileTypeEnabled(fileType: com.tk.quicksearch.search.models.FileType, enabled: Boolean) =
        preferencesDelegate.setFileTypeEnabled(fileType, enabled)

    fun setShowFolders(show: Boolean) = preferencesDelegate.setShowFolders(show)

    fun setShowSystemFiles(show: Boolean) = preferencesDelegate.setShowSystemFiles(show)

    fun setFolderWhitelistPatterns(patterns: Set<String>) =
        preferencesDelegate.setFolderWhitelistPatterns(patterns)

    fun setFolderBlacklistPatterns(patterns: Set<String>) =
        preferencesDelegate.setFolderBlacklistPatterns(patterns)

    fun setOneHandedMode(enabled: Boolean) = preferencesDelegate.setOneHandedMode(enabled)

    fun setBottomSearchBarEnabled(enabled: Boolean) =
        preferencesDelegate.setBottomSearchBarEnabled(enabled)

    fun setUnifiedPinnedItemsEnabled(enabled: Boolean) =
        preferencesDelegate.setUnifiedPinnedItemsEnabled(enabled)

    fun setSearchHintsEnabled(enabled: Boolean) =
        preferencesDelegate.setSearchHintsEnabled(enabled)

    fun setCardLayoutEnabled(enabled: Boolean) =
        preferencesDelegate.setCardLayoutEnabled(enabled)

    fun setSettingsIconEnabled(enabled: Boolean) =
        preferencesDelegate.setSettingsIconEnabled(enabled)

    fun setOpenKeyboardOnLaunchEnabled(enabled: Boolean) =
        preferencesDelegate.setOpenKeyboardOnLaunchEnabled(enabled)

    fun setTopResultIndicatorEnabled(enabled: Boolean) =
        preferencesDelegate.setTopResultIndicatorEnabled(enabled)

    fun setOpenTopResultUsingKeyboardEnabled(enabled: Boolean) =
        preferencesDelegate.setOpenTopResultUsingKeyboardEnabled(enabled)

    fun setTopMatchesEnabled(enabled: Boolean) = preferencesDelegate.setTopMatchesEnabled(enabled)

    fun setTopMatchesLimit(limit: Int) = preferencesDelegate.setTopMatchesLimit(limit)

    fun setTopMatchesSectionOrder(order: List<SearchSection>) =
        preferencesDelegate.setTopMatchesSectionOrder(order)

    fun setTopMatchesSectionEnabled(section: SearchSection, enabled: Boolean) =
        preferencesDelegate.setTopMatchesSectionEnabled(section, enabled)

    fun setHomePinnedSectionOrder(order: List<SearchSection>) =
        preferencesDelegate.setHomePinnedSectionOrder(order)

    fun setPinnedAppShortcutsInAppGridEnabled(enabled: Boolean) =
        preferencesDelegate.setPinnedAppShortcutsInAppGridEnabled(enabled)

    fun setStatusBarVisible(visible: Boolean) =
        preferencesDelegate.setStatusBarVisible(visible)

    fun setAccentColorMode(mode: AccentColorMode) =
        preferencesDelegate.setAccentColorMode(mode)

    fun setCustomAccentColorArgb(argb: Int) =
        preferencesDelegate.setCustomAccentColorArgb(argb)

    fun setClearQueryOnLaunchEnabled(enabled: Boolean) =
        preferencesDelegate.setClearQueryOnLaunchEnabled(enabled)

    fun setAutoCloseOverlayEnabled(enabled: Boolean) =
        preferencesDelegate.setAutoCloseOverlayEnabled(enabled)

    fun setOverlayModeEnabled(enabled: Boolean, onModeChanged: (() -> Unit)? = null) =
        preferencesDelegate.setOverlayModeEnabled(enabled, onModeChanged)

    fun setAmazonDomain(domain: String?) = preferencesDelegate.setAmazonDomain(domain)

    fun setQuickAnswerSource(source: QuickAnswerSource) = preferencesDelegate.setQuickAnswerSource(source)

    fun setLlmApiKeyForDetectedProvider(apiKey: String?) = preferencesDelegate.setLlmApiKeyForDetectedProvider(apiKey)

    fun setLlmApiKey(
        providerId: QuickAnswerLlmProviderId,
        apiKey: String?,
    ) = preferencesDelegate.setLlmApiKey(providerId, apiKey)

    fun addCustomLlmProvider(
        baseUrl: String,
        apiKey: String,
    ) = preferencesDelegate.addCustomLlmProvider(baseUrl, apiKey)

    fun setPersonalContext(context: String?) = preferencesDelegate.setPersonalContext(context)

    fun setActiveLlmModel(modelId: String?) = preferencesDelegate.setActiveLlmModel(modelId)

    fun setLlmModel(
        providerId: QuickAnswerLlmProviderId,
        modelId: String?,
    ) = preferencesDelegate.setLlmModel(providerId, modelId)

    fun setCustomLlmAdvancedPayload(
        providerId: QuickAnswerLlmProviderId,
        payload: String?,
        enabled: Boolean,
    ) = preferencesDelegate.setCustomLlmAdvancedPayload(providerId, payload, enabled)

    fun setAiBackedToolSettings(
        toolId: AiBackedToolConfigId,
        providerId: QuickAnswerLlmProviderId,
        modelId: String,
        groundingEnabled: Boolean,
        thinkingEnabled: Boolean,
        advancedPayload: String?,
        advancedPayloadEnabled: Boolean,
        location: String = "",
        temperatureUnit: com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit =
            com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit.CELSIUS,
        windSpeedUnit: com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit =
            com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit.KILOMETERS_PER_HOUR,
    ) = preferencesDelegate.setAiBackedToolSettings(
        toolId,
        providerId,
        modelId,
        groundingEnabled,
        thinkingEnabled,
        advancedPayload,
        advancedPayloadEnabled,
        location,
        temperatureUnit,
        windSpeedUnit,
    )

    fun setActiveLlmGroundingEnabled(enabled: Boolean) =
        preferencesDelegate.setActiveLlmGroundingEnabled(enabled)

    fun setActiveLlmThinkingEnabled(enabled: Boolean) =
        preferencesDelegate.setActiveLlmThinkingEnabled(enabled)

    fun refreshAvailableLlmModels() = preferencesDelegate.refreshAvailableLlmModels()
}
