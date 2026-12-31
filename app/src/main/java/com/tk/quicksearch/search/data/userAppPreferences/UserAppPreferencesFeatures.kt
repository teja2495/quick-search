package com.tk.quicksearch.search.data.userAppPreferences

import android.content.Context
import com.tk.quicksearch.search.contacts.models.ContactButtonAction
import com.tk.quicksearch.search.core.CustomSearchEngine
import com.tk.quicksearch.search.core.CustomTool
import com.tk.quicksearch.search.core.BackgroundSource
import com.tk.quicksearch.search.core.AppTheme
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.data.preferences.*
import com.tk.quicksearch.shared.util.isPhysicalKeyboardConnected
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import com.tk.quicksearch.tools.quickAnswer.CustomLlmProviderConfig
import com.tk.quicksearch.tools.quickAnswer.LlmModelSelection
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource
import com.tk.quicksearch.tools.quickAnswer.isAvailable
import com.tk.quicksearch.tools.quickAnswer.DecisionModelCatalog
import com.tk.quicksearch.tools.quickAnswer.WebSearchCredentials
import com.tk.quicksearch.tools.quickAnswer.WebSearchMode
import com.tk.quicksearch.tools.quickAnswer.WebSearchProviderId
import com.tk.quicksearch.tools.tasker.TaskerIntentTool

open class UserAppPreferencesFeatures(context: Context) : UserAppPreferencesCore(context) {
    // Search Engine Preferences
    // ============================================================================

    fun hasDisabledSearchEnginesPreference(): Boolean =
            searchEnginePreferences.hasDisabledSearchEnginesPreference()

    fun getDisabledSearchEngines(): Set<String> = searchEnginePreferences.getDisabledSearchEngines()

    fun setDisabledSearchEngines(disabled: Set<String>) =
            searchEnginePreferences.setDisabledSearchEngines(disabled)

    fun getSearchEngineOrder(): List<String> = searchEnginePreferences.getSearchEngineOrder()

    fun setSearchEngineOrder(order: List<String>) =
            searchEnginePreferences.setSearchEngineOrder(order)

    fun isSearchEngineCompactMode(): Boolean = searchEnginePreferences.isSearchEngineCompactMode()

    fun setSearchEngineCompactMode(enabled: Boolean) =
            searchEnginePreferences.setSearchEngineCompactMode(enabled)

    fun getSearchEngineCompactRowCount(): Int = searchEnginePreferences.getSearchEngineCompactRowCount()

    fun setSearchEngineCompactRowCount(rowCount: Int) =
            searchEnginePreferences.setSearchEngineCompactRowCount(rowCount)

    fun isAliasSuffixEnabled(): Boolean =
            searchEnginePreferences.isAliasSuffixEnabled()

    fun setAliasSuffixEnabled(enabled: Boolean) =
            searchEnginePreferences.setAliasSuffixEnabled(enabled)

    fun isAliasTriggerAfterSpaceEnabled(): Boolean =
            searchEnginePreferences.isAliasTriggerAfterSpaceEnabled()

    fun setAliasTriggerAfterSpaceEnabled(enabled: Boolean) =
            searchEnginePreferences.setAliasTriggerAfterSpaceEnabled(enabled)

    fun getCustomSearchEngines(): List<CustomSearchEngine> =
            searchEnginePreferences.getCustomSearchEngines()

    fun setCustomSearchEngines(engines: List<CustomSearchEngine>) =
            searchEnginePreferences.setCustomSearchEngines(engines)

    fun getCustomTools(): List<CustomTool> = searchEnginePreferences.getCustomTools()

    fun setCustomTools(tools: List<CustomTool>) = searchEnginePreferences.setCustomTools(tools)

    fun getDisabledCustomTools(): Set<String> = searchEnginePreferences.getDisabledCustomTools()

    fun setDisabledCustomTools(disabled: Set<String>) =
            searchEnginePreferences.setDisabledCustomTools(disabled)

    fun getTaskerIntentTools(): List<TaskerIntentTool> = taskerIntentPreferences.getTools()

    fun setTaskerIntentTools(tools: List<TaskerIntentTool>) = taskerIntentPreferences.setTools(tools)

    // ============================================================================
    // Alias Preferences
    // ============================================================================

    fun getAliasCode(engine: SearchEngine): String = aliasPreferences.getAliasCode(engine)

    fun setAliasCode(
            engine: SearchEngine,
            code: String,
    ) = aliasPreferences.setAliasCode(engine, code)

    fun getAliasCode(targetId: String): String? = aliasPreferences.getAliasCode(targetId)

    fun getAliasCodeAllowSingleChar(targetId: String): String? =
            aliasPreferences.getAliasCodeAllowSingleChar(targetId)

    fun setAliasCode(
            targetId: String,
            code: String,
    ) = aliasPreferences.setAliasCode(targetId, code)

    fun clearAliasCode(targetId: String) = aliasPreferences.clearAliasCode(targetId)

    fun setAliasCodeAllowSingleChar(
            targetId: String,
            code: String,
    ) = aliasPreferences.setAliasCodeAllowSingleChar(targetId, code)

    fun getAllAliasCodes(): Map<SearchEngine, String> = aliasPreferences.getAllAliasCodes()

    // ============================================================================
    // Amazon Domain Preferences
    // ============================================================================

    fun getAmazonDomain(): String? = amazonPreferences.getAmazonDomain()

    fun setAmazonDomain(domain: String?) = amazonPreferences.setAmazonDomain(domain)

    fun hasDetectedAmazonRegion(): Boolean = amazonPreferences.hasDetectedAmazonRegion()

    fun markAmazonRegionDetected() = amazonPreferences.markAmazonRegionDetected()

    // ============================================================================
    // AI Provider Preferences
    // ============================================================================

    fun getQuickAnswerProviderId(): QuickAnswerLlmProviderId =
            llmPreferences.getQuickAnswerProviderId()

    fun setQuickAnswerProviderId(providerId: QuickAnswerLlmProviderId) =
            llmPreferences.setQuickAnswerProviderId(providerId)

    /** [hasApiKey] must come from [hasAnyLlmApiKey]: it decides the default for users who never chose. */
    fun getQuickAnswerSource(hasApiKey: Boolean): QuickAnswerSource =
            llmPreferences.getQuickAnswerSource(hasApiKey)

    fun getQuickAnswerSourceChoice(): QuickAnswerSource? =
            llmPreferences.getQuickAnswerSourceChoice()

    fun setQuickAnswerSource(source: QuickAnswerSource) =
            llmPreferences.setQuickAnswerSource(source)

    /** Whether Quick Answer can answer; opens encrypted storage unless [hasApiKey] is given. */
    fun isQuickAnswerAvailable(hasApiKey: Boolean = hasAnyLlmApiKey()): Boolean =
            getQuickAnswerSource(hasApiKey).isAvailable(hasApiKey)

    fun shouldShowWebSearchFallbackTip(): Boolean =
            uiPreferences.shouldShowWebSearchFallbackTip()

    fun recordWebSearchFallbackTipShown() =
            uiPreferences.recordWebSearchFallbackTipShown()

    fun getLlmApiKey(providerId: QuickAnswerLlmProviderId): String? =
        if (providerId.isCustom) {
            customLlmProviderPreferences.getProvider(providerId)?.apiKey?.takeIf { it.isNotBlank() }
        } else {
            llmPreferences.getApiKey(providerId)
        }

    fun setLlmApiKey(providerId: QuickAnswerLlmProviderId, key: String?) {
        when {
            !providerId.isCustom -> llmPreferences.setApiKey(providerId, key)
            key.isNullOrBlank() -> customLlmProviderPreferences.removeProvider(providerId)
            else -> customLlmProviderPreferences.setProviderApiKey(providerId, key)
        }
        refreshConfiguredAiProviderHint()
    }

    fun getLlmModel(providerId: QuickAnswerLlmProviderId): String =
        if (providerId.isCustom) {
            customLlmProviderPreferences.getProvider(providerId)?.modelId.orEmpty()
        } else {
            llmPreferences.getModel(providerId)
        }

    fun setLlmModel(providerId: QuickAnswerLlmProviderId, modelId: String?) {
        if (providerId.isCustom) {
            customLlmProviderPreferences.setProviderModel(providerId, modelId)
        } else {
            llmPreferences.setModel(providerId, modelId)
        }
    }

    fun getMultiModelSelections(): List<LlmModelSelection> = llmPreferences.getMultiModelSelections()

    fun setMultiModelSelections(selections: List<LlmModelSelection>) =
        llmPreferences.setMultiModelSelections(selections)

    fun getDecisionModelSelection(): LlmModelSelection? = llmPreferences.getDecisionModelSelection()

    fun setDecisionModelSelection(selection: LlmModelSelection) =
        llmPreferences.setDecisionModelSelection(selection)

    fun isLlmGroundingEnabled(providerId: QuickAnswerLlmProviderId): Boolean =
        if (providerId.isCustom) {
            customLlmProviderPreferences.getProvider(providerId)?.groundingEnabled ?: true
        } else {
            llmPreferences.isGroundingEnabled(providerId)
        }

    fun setLlmGroundingEnabled(providerId: QuickAnswerLlmProviderId, enabled: Boolean) {
        if (providerId.isCustom) {
            customLlmProviderPreferences.setProviderGroundingEnabled(providerId, enabled)
        } else {
            llmPreferences.setGroundingEnabled(providerId, enabled)
        }
    }

    fun isLlmThinkingEnabled(providerId: QuickAnswerLlmProviderId): Boolean =
        llmPreferences.isThinkingEnabled(providerId)

    fun setLlmThinkingEnabled(providerId: QuickAnswerLlmProviderId, enabled: Boolean) =
        llmPreferences.setThinkingEnabled(providerId, enabled)

    fun isLlmFastModeEnabled(providerId: QuickAnswerLlmProviderId): Boolean =
        llmPreferences.isFastModeEnabled(providerId)

    fun setLlmFastModeEnabled(providerId: QuickAnswerLlmProviderId, enabled: Boolean) =
        llmPreferences.setFastModeEnabled(providerId, enabled)

    fun getLlmPersonalContext(providerId: QuickAnswerLlmProviderId): String? =
        llmPreferences.getPersonalContext(if (providerId.isCustom) QuickAnswerLlmProviderId.OPENAI else providerId)

    fun setLlmPersonalContext(providerId: QuickAnswerLlmProviderId, context: String?) =
        llmPreferences.setPersonalContext(if (providerId.isCustom) QuickAnswerLlmProviderId.OPENAI else providerId, context)

    /** Returns true if any supported LLM provider has a stored API key. */
    fun hasAnyLlmApiKey(): Boolean =
        QuickAnswerLlmProviderId.entries.any { !llmPreferences.getApiKey(it).isNullOrBlank() } ||
            customLlmProviderPreferences.getProviders().any { it.apiKey.isNotBlank() }

    /** Cheap cached hint of [hasAnyLlmApiKey]; does not open encrypted storage. */
    fun hasConfiguredAiProviderHint(): Boolean =
        aiStartupPreferences.getBoolean(KEY_HAS_CONFIGURED_AI_PROVIDER, false)

    /** Cheap cached hint that a provider with a Decisions API has a stored API key. */
    fun hasDecisionModelProviderHint(): Boolean =
        aiStartupPreferences.getBoolean(KEY_HAS_DECISION_MODEL_PROVIDER, false)

    /** Opens encrypted storage only from an AI/settings or long-idle path. */
    fun refreshConfiguredAiProviderHint(): Boolean =
        hasAnyLlmApiKey().also { configured ->
            val hasDecisionProvider =
                DecisionModelCatalog.PROVIDER_ORDER.any { !llmPreferences.getApiKey(it).isNullOrBlank() }
            aiStartupPreferences.edit()
                    .putBoolean(KEY_HAS_CONFIGURED_AI_PROVIDER, configured)
                    .putBoolean(KEY_HAS_DECISION_MODEL_PROVIDER, hasDecisionProvider)
                    .apply()
        }

    fun getWebSearchApiKey(providerId: WebSearchProviderId): String? = webSearchPreferences.getApiKey(providerId)

    fun setWebSearchApiKey(
        providerId: WebSearchProviderId,
        key: String?,
    ) = webSearchPreferences.setApiKey(providerId, key)

    fun getSelectedWebSearchProvider(): WebSearchProviderId? = webSearchPreferences.getSelectedProvider()

    fun setSelectedWebSearchProvider(providerId: WebSearchProviderId) = webSearchPreferences.setSelectedProvider(providerId)

    /** The web search provider Quick Answer uses and its key, or null when none has a key. */
    fun getActiveWebSearchCredentials(): WebSearchCredentials? = webSearchPreferences.getActiveCredentials()

    fun getWebSearchMode(): WebSearchMode = webSearchPreferences.getWebSearchMode()

    fun setWebSearchMode(mode: WebSearchMode) = webSearchPreferences.setWebSearchMode(mode)

    fun getLlmApiKeyLast4ByProvider(): Map<QuickAnswerLlmProviderId, String> =
        getConfiguredLlmProviderIds().mapNotNull { providerId ->
            getLlmApiKey(providerId)?.trim()?.takeIf { it.isNotBlank() }?.takeLast(4)?.let { last4 ->
                providerId to last4
            }
        }.toMap()

    fun getCustomLlmBaseUrlByProvider(): Map<QuickAnswerLlmProviderId, String> =
        customLlmProviderPreferences.getProviders().associate { provider ->
            QuickAnswerLlmProviderId.custom(provider.id) to provider.baseUrl
        }

    fun getCustomLlmAdvancedPayloadByProvider(): Map<QuickAnswerLlmProviderId, Pair<Boolean, String>> =
        customLlmProviderPreferences.getProviders().mapNotNull { provider ->
            val payload = provider.advancedPayload?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            QuickAnswerLlmProviderId.custom(provider.id) to (provider.advancedPayloadEnabled to payload)
        }.toMap()

    fun getConfiguredLlmProviderIds(): List<QuickAnswerLlmProviderId> =
        QuickAnswerLlmProviderId.entries +
            customLlmProviderPreferences.getProviders().map { QuickAnswerLlmProviderId.custom(it.id) }

    fun getCustomLlmProvider(providerId: QuickAnswerLlmProviderId): CustomLlmProviderConfig? =
        customLlmProviderPreferences.getProvider(providerId)

    fun addCustomLlmProvider(
        baseUrl: String,
        apiKey: String,
    ): CustomLlmProviderConfig? =
        customLlmProviderPreferences.addProvider(baseUrl, apiKey).also {
            if (it != null) refreshConfiguredAiProviderHint()
        }

    fun setCustomLlmAdvancedPayload(
        providerId: QuickAnswerLlmProviderId,
        payload: String?,
        enabled: Boolean,
    ) = customLlmProviderPreferences.setProviderAdvancedPayload(providerId, payload, enabled)

    // ============================================================================
    // UI Preferences
    // ============================================================================

    fun isOneHandedMode(): Boolean = uiPreferences.isOneHandedMode()

    fun setOneHandedMode(enabled: Boolean) = uiPreferences.setOneHandedMode(enabled)

    fun isBottomSearchBarEnabled(): Boolean = uiPreferences.isBottomSearchBarEnabled()

    fun setBottomSearchBarEnabled(enabled: Boolean) =
            uiPreferences.setBottomSearchBarEnabled(enabled)

    fun isUnifiedPinnedItemsEnabled(): Boolean = uiPreferences.isUnifiedPinnedItemsEnabled()

    fun setUnifiedPinnedItemsEnabled(enabled: Boolean) =
            uiPreferences.setUnifiedPinnedItemsEnabled(enabled)

    fun isSearchHintsEnabled(): Boolean = uiPreferences.isSearchHintsEnabled()

    fun setSearchHintsEnabled(enabled: Boolean) = uiPreferences.setSearchHintsEnabled(enabled)

    fun isCardLayoutEnabled(): Boolean = uiPreferences.isCardLayoutEnabled()

    fun setCardLayoutEnabled(enabled: Boolean) = uiPreferences.setCardLayoutEnabled(enabled)

    fun saveCompactLayoutPriorUi(prior: CompactLayoutPriorUi) = uiPreferences.saveCompactLayoutPriorUi(prior)

    fun takeCompactLayoutPriorUi(): CompactLayoutPriorUi? = uiPreferences.takeCompactLayoutPriorUi()

    fun isSettingsIconEnabled(): Boolean = uiPreferences.isSettingsIconEnabled()

    fun setSettingsIconEnabled(enabled: Boolean) = uiPreferences.setSettingsIconEnabled(enabled)

    fun isOpenKeyboardOnLaunchEnabled(): Boolean = uiPreferences.isOpenKeyboardOnLaunchEnabled()

    fun setOpenKeyboardOnLaunchEnabled(enabled: Boolean) =
            uiPreferences.setOpenKeyboardOnLaunchEnabled(enabled)

    fun getReservedKeyboardHeightDp(isLandscape: Boolean): Float =
            uiPreferences.getReservedKeyboardHeightDp(isLandscape)

    fun setReservedKeyboardHeightDp(isLandscape: Boolean, dp: Float) =
            uiPreferences.setReservedKeyboardHeightDp(isLandscape, dp)

    fun applyDefaultLauncherPreferencesIfNeeded(isDefaultLauncher: Boolean): Boolean =
            uiPreferences.applyDefaultLauncherPreferencesIfNeeded(isDefaultLauncher)

    fun isTopResultIndicatorEnabled(): Boolean = uiPreferences.isTopResultIndicatorEnabled()

    fun setTopResultIndicatorEnabled(enabled: Boolean) =
            uiPreferences.setTopResultIndicatorEnabled(enabled)

    fun isOpenTopResultUsingKeyboardEnabled(): Boolean =
            uiPreferences.isOpenTopResultUsingKeyboardEnabled()

    fun setOpenTopResultUsingKeyboardEnabled(enabled: Boolean) =
            uiPreferences.setOpenTopResultUsingKeyboardEnabled(enabled)

    fun isTopResultIndicatorManuallyDisabled(): Boolean =
            uiPreferences.isTopResultIndicatorManuallyDisabled()

    fun setTopResultIndicatorManuallyDisabled(disabled: Boolean) =
            uiPreferences.setTopResultIndicatorManuallyDisabled(disabled)

    fun isPhysicalKeyboardConnected(): Boolean = context.isPhysicalKeyboardConnected()

    fun isTopMatchesEnabled(): Boolean = uiPreferences.isTopMatchesEnabled()

    fun setTopMatchesEnabled(enabled: Boolean) = uiPreferences.setTopMatchesEnabled(enabled)

    fun getTopMatchesLimit(): Int = uiPreferences.getTopMatchesLimit()

    fun setTopMatchesLimit(limit: Int) = uiPreferences.setTopMatchesLimit(limit)

    fun setAutoOpenTopResultDelayMs(delayMs: Int) = uiPreferences.setAutoOpenTopResultDelayMs(delayMs)

    fun getTopMatchesSectionOrder(): List<SearchSection> =
            uiPreferences.getTopMatchesSectionOrder()

    fun setTopMatchesSectionOrder(order: List<SearchSection>) =
            uiPreferences.setTopMatchesSectionOrder(order)

    fun getHomePinnedSectionOrder(): List<SearchSection> =
            uiPreferences.getHomePinnedSectionOrder()

    fun setHomePinnedSectionOrder(order: List<SearchSection>) =
            uiPreferences.setHomePinnedSectionOrder(order)

    fun isPinnedAppShortcutsInAppGridEnabled(): Boolean =
            uiPreferences.isPinnedAppShortcutsInAppGridEnabled()

    fun setPinnedAppShortcutsInAppGridEnabled(enabled: Boolean) =
            uiPreferences.setPinnedAppShortcutsInAppGridEnabled(enabled)

    fun isStatusBarVisible(): Boolean = uiPreferences.isStatusBarVisible()

    fun setStatusBarVisible(visible: Boolean) = uiPreferences.setStatusBarVisible(visible)

    fun getPinnedAppGridOrder(): List<String> = uiPreferences.getPinnedAppGridOrder()

    fun setPinnedAppGridOrder(order: List<String>) = uiPreferences.setPinnedAppGridOrder(order)

    fun getAppFolders(): List<com.tk.quicksearch.search.folders.AppFolder> =
            folderPreferences.getAppFolders()

    fun setAppFolders(folders: List<com.tk.quicksearch.search.folders.AppFolder>) =
            folderPreferences.setAppFolders(folders)

    fun getAllAppsFolders(): List<com.tk.quicksearch.search.folders.AppFolder> =
            folderPreferences.getAllAppsFolders()

    fun setAllAppsFolders(folders: List<com.tk.quicksearch.search.folders.AppFolder>) =
            folderPreferences.setAllAppsFolders(folders)

    fun getDisabledTopMatchesSections(): Set<SearchSection> =
            uiPreferences.getDisabledTopMatchesSections()

    fun setDisabledTopMatchesSections(disabledSections: Set<SearchSection>) =
            uiPreferences.setDisabledTopMatchesSections(disabledSections)

    fun isClearQueryOnLaunchEnabled(): Boolean = uiPreferences.isClearQueryOnLaunchEnabled()

    fun setClearQueryOnLaunchEnabled(enabled: Boolean) =
            uiPreferences.setClearQueryOnLaunchEnabled(enabled)

    fun isAutoCloseOverlayEnabled(): Boolean = uiPreferences.isAutoCloseOverlayEnabled()

    fun setAutoCloseOverlayEnabled(enabled: Boolean) =
            uiPreferences.setAutoCloseOverlayEnabled(enabled)

    fun isOverlayModeEnabled(): Boolean = uiPreferences.isOverlayModeEnabled()

    fun setOverlayModeEnabled(enabled: Boolean) = uiPreferences.setOverlayModeEnabled(enabled)

    fun getPrimaryContactButton(): ContactButtonAction = uiPreferences.getPrimaryContactButton()

    fun setPrimaryContactButton(action: ContactButtonAction) = uiPreferences.setPrimaryContactButton(action)

    fun getSecondaryContactButton(): ContactButtonAction = uiPreferences.getSecondaryContactButton()

    fun setSecondaryContactButton(action: ContactButtonAction) = uiPreferences.setSecondaryContactButton(action)

    fun isFirstLaunch(): Boolean = uiPreferences.isFirstLaunch()

    fun setFirstLaunchCompleted() = uiPreferences.setFirstLaunchCompleted()

    fun getWallpaperBackgroundAlpha(isDarkMode: Boolean): Float =
            uiPreferences.getWallpaperBackgroundAlpha(isDarkMode)

    fun setWallpaperBackgroundAlpha(alpha: Float, isDarkMode: Boolean) =
            uiPreferences.setWallpaperBackgroundAlpha(alpha, isDarkMode)

    fun getWallpaperBlurRadius(isDarkMode: Boolean): Float =
            uiPreferences.getWallpaperBlurRadius(isDarkMode)

    fun setWallpaperBlurRadius(radius: Float, isDarkMode: Boolean) =
            uiPreferences.setWallpaperBlurRadius(radius, isDarkMode)

    fun getAppTheme(): AppTheme = uiPreferences.getAppTheme()

    fun setAppTheme(theme: AppTheme) =
            uiPreferences.setAppTheme(theme)

    fun getAppThemeMode(): com.tk.quicksearch.search.core.AppThemeMode = uiPreferences.getAppThemeMode()

    fun setAppThemeMode(theme: com.tk.quicksearch.search.core.AppThemeMode) =
            uiPreferences.setAppThemeMode(theme)

    fun getOverlayThemeIntensity(): Float = uiPreferences.getOverlayThemeIntensity()

    fun setOverlayThemeIntensity(intensity: Float) = uiPreferences.setOverlayThemeIntensity(intensity)

    fun getOverlayTransparency(): Float = uiPreferences.getOverlayTransparency()

    fun setOverlayTransparency(transparency: Float) = uiPreferences.setOverlayTransparency(transparency)

    fun getFontScaleMultiplier(): Float = uiPreferences.getFontScaleMultiplier()

    fun setFontScaleMultiplier(multiplier: Float) = uiPreferences.setFontScaleMultiplier(multiplier)

    fun shouldUseSystemFont(): Boolean = uiPreferences.shouldUseSystemFont()

    fun setUseSystemFont(enabled: Boolean) = uiPreferences.setUseSystemFont(enabled)

    fun getHomeTextColorOverride(): com.tk.quicksearch.search.core.HomeTextColor? =
            uiPreferences.getHomeTextColorOverride()

    fun setHomeTextColorOverride(color: com.tk.quicksearch.search.core.HomeTextColor) =
            uiPreferences.setHomeTextColorOverride(color)

    fun clearHomeTextColorOverride() = uiPreferences.clearHomeTextColorOverride()

    fun getSearchBarStyle(): com.tk.quicksearch.search.core.SearchBarStyle =
            uiPreferences.getSearchBarStyle()

    fun setSearchBarStyle(style: com.tk.quicksearch.search.core.SearchBarStyle) =
            uiPreferences.setSearchBarStyle(style)

    fun getResultCardStyle(): com.tk.quicksearch.search.core.ResultCardStyle =
            uiPreferences.getResultCardStyle()

    fun setResultCardStyle(style: com.tk.quicksearch.search.core.ResultCardStyle) =
            uiPreferences.setResultCardStyle(style)

    fun getAppLanguageTag(): String? = uiPreferences.getAppLanguageTag()

    fun setAppLanguageTag(languageTag: String?) = uiPreferences.setAppLanguageTag(languageTag)

    fun getBackgroundSource(): BackgroundSource = uiPreferences.getBackgroundSource()

    fun setBackgroundSource(source: BackgroundSource) =
            uiPreferences.setBackgroundSource(source)

    fun getCustomImageUri(): String? = uiPreferences.getCustomImageUri()

    fun setCustomImageUri(uri: String?) = uiPreferences.setCustomImageUri(uri)

    fun getSelectedIconPackPackage(): String? = uiPreferences.getSelectedIconPackPackage()

    fun setSelectedIconPackPackage(packageName: String?) =
            uiPreferences.setSelectedIconPackPackage(packageName)

    fun isIconPackUnsupportedIconMaskEnabled(): Boolean =
            uiPreferences.isIconPackUnsupportedIconMaskEnabled()

    fun setIconPackUnsupportedIconMaskEnabled(enabled: Boolean) =
            uiPreferences.setIconPackUnsupportedIconMaskEnabled(enabled)

    fun getAppIconShape(): com.tk.quicksearch.search.apps.AppIconShape =
            uiPreferences.getAppIconShape()

    fun setAppIconShape(shape: com.tk.quicksearch.search.apps.AppIconShape) =
            uiPreferences.setAppIconShape(shape)

    fun getAppIconCornerPercent(): Int = uiPreferences.getAppIconCornerPercent()

    fun setAppIconCornerPercent(percent: Int) = uiPreferences.setAppIconCornerPercent(percent)

    fun getLauncherAppIcon(): com.tk.quicksearch.app.LauncherAppIcon =
            uiPreferences.getLauncherAppIcon()

    fun setLauncherAppIcon(selection: com.tk.quicksearch.app.LauncherAppIcon) =
            uiPreferences.setLauncherAppIcon(selection)

    fun isThemedIconsEnabled(): Boolean = uiPreferences.isThemedIconsEnabled()

    fun setThemedIconsEnabled(enabled: Boolean) = uiPreferences.setThemedIconsEnabled(enabled)

    fun isDeviceThemeEnabled(): Boolean = uiPreferences.isDeviceThemeEnabled()

    fun setDeviceThemeEnabled(enabled: Boolean) = uiPreferences.setDeviceThemeEnabled(enabled)

    fun isAmoledThemeEnabled(): Boolean = uiPreferences.isAmoledThemeEnabled()

    fun setAmoledThemeEnabled(enabled: Boolean) = uiPreferences.setAmoledThemeEnabled(enabled)

    fun isSearchChromeBlurEnabled(): Boolean = uiPreferences.isSearchChromeBlurEnabled()

    fun setSearchChromeBlurEnabled(enabled: Boolean) = uiPreferences.setSearchChromeBlurEnabled(enabled)

    fun isWallpaperAccentEnabled(): Boolean = uiPreferences.isWallpaperAccentEnabled()

    fun setWallpaperAccentEnabled(enabled: Boolean) = uiPreferences.setWallpaperAccentEnabled(enabled)

    fun getAccentColorMode(): com.tk.quicksearch.search.core.AccentColorMode =
            uiPreferences.getAccentColorMode()

    fun setAccentColorMode(mode: com.tk.quicksearch.search.core.AccentColorMode) =
            uiPreferences.setAccentColorMode(mode)

    fun getCustomAccentColorArgb(): Int = uiPreferences.getCustomAccentColorArgb()

    fun setCustomAccentColorArgb(argb: Int) = uiPreferences.setCustomAccentColorArgb(argb)

    fun isQuickAnswerSetupExpanded(): Boolean = uiPreferences.isQuickAnswerSetupExpanded()

    fun setQuickAnswerSetupExpanded(expanded: Boolean) =
            uiPreferences.setQuickAnswerSetupExpanded(expanded)

    fun isDisabledSearchEnginesExpanded(): Boolean = uiPreferences.isDisabledSearchEnginesExpanded()

    fun setDisabledSearchEnginesExpanded(expanded: Boolean) =
            uiPreferences.setDisabledSearchEnginesExpanded(expanded)

    fun isHomePinnedSectionExpanded(section: SearchSection): Boolean =
            uiPreferences.isHomePinnedSectionExpanded(section)

    fun setHomePinnedSectionExpanded(
            section: SearchSection,
            expanded: Boolean,
    ) = uiPreferences.setHomePinnedSectionExpanded(section, expanded)

    fun isUnifiedPinnedItemsExpanded(): Boolean = uiPreferences.isUnifiedPinnedItemsExpanded()

    fun setUnifiedPinnedItemsExpanded(expanded: Boolean) =
            uiPreferences.setUnifiedPinnedItemsExpanded(expanded)

    fun isAtAGlanceExpanded(): Boolean = uiPreferences.isAtAGlanceExpanded()

    fun setAtAGlanceExpanded(expanded: Boolean) = uiPreferences.setAtAGlanceExpanded(expanded)

    fun isInstantStartupSurfaceEnabled(): Boolean = uiPreferences.isInstantStartupSurfaceEnabled()

    fun setInstantStartupSurfaceEnabled(enabled: Boolean) =
            uiPreferences.setInstantStartupSurfaceEnabled(enabled)

    fun hasSeenSearchBarWelcome(): Boolean = uiPreferences.hasSeenSearchBarWelcome()

    fun setHasSeenSearchBarWelcome(seen: Boolean) = uiPreferences.setHasSeenSearchBarWelcome(seen)

    fun shouldForceSearchBarWelcomeOnNextOpen(): Boolean =
            uiPreferences.shouldForceSearchBarWelcomeOnNextOpen()

    fun setForceSearchBarWelcomeOnNextOpen(force: Boolean) =
            uiPreferences.setForceSearchBarWelcomeOnNextOpen(force)

    fun consumeForceSearchBarWelcomeOnNextOpen(): Boolean {
        val shouldForce = uiPreferences.shouldForceSearchBarWelcomeOnNextOpen()
        if (shouldForce) {
            uiPreferences.setForceSearchBarWelcomeOnNextOpen(false)
        }
        return shouldForce
    }

    fun hasSeenContactActionHint(): Boolean = uiPreferences.hasSeenContactActionHint()

    fun setHasSeenContactActionHint(seen: Boolean) = uiPreferences.setHasSeenContactActionHint(seen)

    fun hasSeenOverlayAssistantTip(): Boolean = uiPreferences.hasSeenOverlayAssistantTip()

    fun setHasSeenOverlayAssistantTip(seen: Boolean) =
            uiPreferences.setHasSeenOverlayAssistantTip(seen)

    fun hasSeenSettingsSearchTip(): Boolean = uiPreferences.hasSeenSettingsSearchTip()

    fun setHasSeenSettingsSearchTip(seen: Boolean) =
            uiPreferences.setHasSeenSettingsSearchTip(seen)

    fun getOpenResultsNeverHintDismissCount(): Int = uiPreferences.getOpenResultsNeverHintDismissCount()

    fun setOpenResultsNeverHintDismissCount(count: Int) =
            uiPreferences.setOpenResultsNeverHintDismissCount(count)

    fun hasSeenAppMenuDetailsHint(): Boolean = uiPreferences.hasSeenAppMenuDetailsHint()

    fun setHasSeenAppMenuDetailsHint(seen: Boolean) =
            uiPreferences.setHasSeenAppMenuDetailsHint(seen)

    fun getLastSeenVersionName(): String? = uiPreferences.getLastSeenVersionName()

    fun setLastSeenVersionName(versionName: String?) =
            uiPreferences.setLastSeenVersionName(versionName)

    fun getLastSeenVersionCode(): Long? = uiPreferences.getLastSeenVersionCode()

    fun setLastSeenVersionCode(versionCode: Long) =
            uiPreferences.setLastSeenVersionCode(versionCode)

    fun isAccessibilityPermissionDisclaimerPending(): Boolean =
            uiPreferences.isAccessibilityPermissionDisclaimerPending()

    fun setAccessibilityPermissionDisclaimerPending(pending: Boolean) =
            uiPreferences.setAccessibilityPermissionDisclaimerPending(pending)

    fun hasSeenAccessibilityPermissionDisclaimer(): Boolean =
            uiPreferences.hasSeenAccessibilityPermissionDisclaimer()

    fun setHasSeenAccessibilityPermissionDisclaimer(seen: Boolean) =
            uiPreferences.setHasSeenAccessibilityPermissionDisclaimer(seen)

    fun hasSeenAnniversaryCelebration(): Boolean = uiPreferences.hasSeenAnniversaryCelebration()

    fun setHasSeenAnniversaryCelebration() = uiPreferences.setHasSeenAnniversaryCelebration()

    fun getAnniversaryCelebrationShowCount(): Int = uiPreferences.getAnniversaryCelebrationShowCount()

    fun incrementAnniversaryCelebrationShowCount() = uiPreferences.incrementAnniversaryCelebrationShowCount()

    // ============================================================================
}
