package com.tk.quicksearch.search.core

import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.search.nudge.Nudge
import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.app.LauncherAppIcon
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.apps.AppSuggestionTabType
import com.tk.quicksearch.search.contacts.models.ContactActionProvider
import com.tk.quicksearch.search.contacts.models.ContactButtonAction
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.search.appSettings.AppSettingResult
import com.tk.quicksearch.search.appSettings.BooleanSetting
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.search.models.BookmarkInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.searchHistory.RecentSearchItem
import com.tk.quicksearch.search.searchHistory.SearchHistoryTab
import com.tk.quicksearch.search.utils.RecentResultRankingUtils
import com.tk.quicksearch.tools.extensions.ExtensionState
import com.tk.quicksearch.tools.extensions.ExtensionType
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerLlmProviderId
import com.tk.quicksearch.tools.quickAnswer.GeminiModelCatalog
import com.tk.quicksearch.tools.quickAnswer.LlmTextModel
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource
import com.tk.quicksearch.tools.placeFinder.PlaceFinderState
import com.tk.quicksearch.tools.speedTest.SpeedTestState
import com.tk.quicksearch.tools.tasker.TaskerIntentTool

sealed class ScreenVisibilityState {
        object Initializing : ScreenVisibilityState()

        object Loading : ScreenVisibilityState()

        data class Error(
                val message: String,
                val canRetry: Boolean = false,
        ) : ScreenVisibilityState()

        object Empty : ScreenVisibilityState()

        object Content : ScreenVisibilityState()

        object NoPermissions : ScreenVisibilityState()
}

sealed class AppsSectionVisibility {
        object Hidden : AppsSectionVisibility()

        object Loading : AppsSectionVisibility()

        object NoResults : AppsSectionVisibility()

        data class ShowingResults(
                val hasPinned: Boolean = false,
        ) : AppsSectionVisibility()
}

sealed class AppShortcutsSectionVisibility {
        object Hidden : AppShortcutsSectionVisibility()

        object NoResults : AppShortcutsSectionVisibility()

        data class ShowingResults(
                val hasPinned: Boolean = false,
        ) : AppShortcutsSectionVisibility()
}

sealed class ContactsSectionVisibility {
        object Hidden : ContactsSectionVisibility()

        object NoPermission : ContactsSectionVisibility()

        object NoResults : ContactsSectionVisibility()

        data class ShowingResults(
                val hasPinned: Boolean = false,
        ) : ContactsSectionVisibility()
}

sealed class FilesSectionVisibility {
        object Hidden : FilesSectionVisibility()

        object NoPermission : FilesSectionVisibility()

        object NoResults : FilesSectionVisibility()

        data class ShowingResults(
                val hasPinned: Boolean = false,
        ) : FilesSectionVisibility()
}

sealed class SettingsSectionVisibility {
        object Hidden : SettingsSectionVisibility()

        object NoResults : SettingsSectionVisibility()

        data class ShowingResults(
                val hasPinned: Boolean = false,
        ) : SettingsSectionVisibility()
}

sealed class CalendarSectionVisibility {
        object Hidden : CalendarSectionVisibility()

        object NoPermission : CalendarSectionVisibility()

        object NoResults : CalendarSectionVisibility()

        data class ShowingResults(
                val hasPinned: Boolean = false,
        ) : CalendarSectionVisibility()
}

sealed class RemindersSectionVisibility {
        object Hidden : RemindersSectionVisibility()

        object NoResults : RemindersSectionVisibility()

        data class ShowingResults(
                val hasPinned: Boolean = false,
        ) : RemindersSectionVisibility()
}

sealed class BookmarksSectionVisibility {
        object Hidden : BookmarksSectionVisibility()

        object NoResults : BookmarksSectionVisibility()

        object ShowingResults : BookmarksSectionVisibility()
}

sealed class NotedSectionVisibility {
        object Hidden : NotedSectionVisibility()

        object NoResults : NotedSectionVisibility()

        object ShowingResults : NotedSectionVisibility()
}

sealed class NotesSectionVisibility {
        object Hidden : NotesSectionVisibility()

        object NoResults : NotesSectionVisibility()

        data class ShowingResults(
                val hasPinned: Boolean = false,
        ) : NotesSectionVisibility()
}

sealed class SearchEnginesVisibility {
        object Hidden : SearchEnginesVisibility()

        object Compact : SearchEnginesVisibility()

        data class ShortcutDetected(
                val target: SearchTarget,
        ) : SearchEnginesVisibility()
}

// Flat view of the four sub-states in SearchStateModels.kt, built by SearchViewModel.uiState.
// Prefer the per-sub-state updaters on hot paths; a whole-state update copies every field.

data class SearchUiState(
        // Core state
        val query: String = "",
        val hasUsagePermission: Boolean = false,
        val hasContactPermission: Boolean = false,
        val hasFilePermission: Boolean = false,
        val hasCalendarPermission: Boolean = false,
        val hasCallPermission: Boolean = false,
        val hasWallpaperPermission: Boolean = false,
        val wallpaperAvailable: Boolean = false,
        // Visibility states (computed from sub-state data)
        val screenState: ScreenVisibilityState = ScreenVisibilityState.Initializing,
        val appsSectionState: AppsSectionVisibility = AppsSectionVisibility.Hidden,
        val appShortcutsSectionState: AppShortcutsSectionVisibility =
                AppShortcutsSectionVisibility.Hidden,
        val contactsSectionState: ContactsSectionVisibility = ContactsSectionVisibility.Hidden,
        val filesSectionState: FilesSectionVisibility = FilesSectionVisibility.Hidden,
        val settingsSectionState: SettingsSectionVisibility = SettingsSectionVisibility.Hidden,
        val calendarSectionState: CalendarSectionVisibility = CalendarSectionVisibility.Hidden,
        val remindersSectionState: RemindersSectionVisibility = RemindersSectionVisibility.Hidden,
        val notesSectionState: NotesSectionVisibility = NotesSectionVisibility.Hidden,
        val bookmarksSectionState: BookmarksSectionVisibility = BookmarksSectionVisibility.Hidden,
        val notedSectionState: NotedSectionVisibility = NotedSectionVisibility.Hidden,
        val searchEnginesState: SearchEnginesVisibility = SearchEnginesVisibility.Hidden,
        // App results
        val recentApps: List<AppInfo> = emptyList(),
        val keyboardRecentApps: List<AppInfo> = emptyList(),
        val newOrUpdatedApps: List<AppInfo> = emptyList(),
        val mostUsedApps: List<AppInfo> = emptyList(),
        val searchResults: List<AppInfo> = emptyList(),
        // Internal staging buffer for app results (normally unused in write-through flow).
        // Not read by any UI composable directly.
        val pendingSearchResults: List<AppInfo>? = null,
        val allApps: List<AppInfo> = emptyList(),
        val pinnedApps: List<AppInfo> = emptyList(),
        val pinnedNonAppItemOrder: List<String> = emptyList(),
        val excludedOtherItemIds: Set<String> = emptySet(),
        val suggestionExcludedApps: List<AppInfo> = emptyList(),
        val resultExcludedApps: List<AppInfo> = emptyList(),
        val allAppsExcludedApps: List<AppInfo> = emptyList(),
        val indexedAppCount: Int = 0,
        val cacheLastUpdatedMillis: Long = 0L,
        // App shortcut results
        val appShortcutResults: List<StaticShortcut> = emptyList(),
        val allAppShortcuts: List<StaticShortcut> = emptyList(),
        val pinnedAppShortcuts: List<StaticShortcut> = emptyList(),
        val excludedAppShortcuts: List<StaticShortcut> = emptyList(),
        // Contact results
        val contactResults: List<ContactInfo> = emptyList(),
        val pinnedContacts: List<ContactInfo> = emptyList(),
        val excludedContacts: List<ContactInfo> = emptyList(),
        // File results
        val fileResults: List<DeviceFile> = emptyList(),
        val pinnedFiles: List<DeviceFile> = emptyList(),
        val excludedFiles: List<DeviceFile> = emptyList(),
        // Settings results
        val settingResults: List<DeviceSetting> = emptyList(),
        val appSettingResults: List<AppSettingResult> = emptyList(),
        val allDeviceSettings: List<DeviceSetting> = emptyList(),
        val pinnedSettings: List<DeviceSetting> = emptyList(),
        val excludedSettings: List<DeviceSetting> = emptyList(),
        // Calendar results
        val calendarEvents: List<CalendarEventInfo> = emptyList(),
        val pinnedCalendarEvents: List<CalendarEventInfo> = emptyList(),
        val excludedCalendarEvents: List<CalendarEventInfo> = emptyList(),
        val todayCalendarEvents: List<CalendarEventInfo> = emptyList(),
        // Reminder results
        val reminderResults: List<ReminderInfo> = emptyList(),
        val pinnedReminders: List<ReminderInfo> = emptyList(),
        // Notes results
        val noteResults: List<NoteInfo> = emptyList(),
        val pinnedNotes: List<NoteInfo> = emptyList(),
        // Bookmark results
        val bookmarkResults: List<BookmarkInfo> = emptyList(),
        val notedResults: List<com.tk.quicksearch.search.models.NotedItem> = emptyList(),
        // Lifecycle / loading
        val startupPhase: StartupPhase = StartupPhase.PHASE_1_CACHE_PREFS,
        val isInitializing: Boolean = true,
        val isLoading: Boolean = true,
        val errorMessage: String? = null,
        val isStartupCoreSurfaceReady: Boolean = false,
        // Search engine configuration
        val searchTargetsOrder: List<SearchTarget> = emptyList(),
        val defaultBrowserPackage: String? = null,
        val disabledSearchTargetIds: Set<String> = emptySet(),
        val isSearchEngineCompactMode: Boolean = false,
        val searchEngineCompactRowCount: Int = 1,
        val isAliasSuffixEnabled: Boolean = false,
        val isAliasTriggerAfterSpaceEnabled: Boolean = true,
        val amazonDomain: String? = null,
        // Dialog state (transient, not part of query hot-path)
        val phoneNumberSelection: PhoneNumberSelection? = null,
        val directDialChoice: DirectDialChoice? = null,
        val contactMethodsBottomSheet: ContactInfo? = null,
        val contactActionPickerRequest: ContactActionPickerRequest? = null,
        val pendingDirectCallNumber: String? = null,
        val pendingThirdPartyCall: PendingThirdPartyCall? = null,
        val directDialEnabled: Boolean = false,
        val numberSearchEnabled: Boolean = false,
        val assistantLaunchVoiceModeEnabled: Boolean = false,
        // File display preferences
        val booleanSettings: Map<String, Boolean> = emptyMap(),
        val autoOpenTopResultDelayMs: Int = UiPreferences.DEFAULT_AUTO_OPEN_TOP_RESULT_DELAY_MS,
        val enabledFileTypes: Set<com.tk.quicksearch.search.models.FileType> =
                com.tk.quicksearch.search.models.FileType.values().toSet(),
        val showFolders: Boolean = false,
        val showSystemFiles: Boolean = false,
        val folderWhitelistPatterns: Set<String> = emptySet(),
        val folderBlacklistPatterns: Set<String> = emptySet(),
        val excludedFileExtensions: Set<String> = emptySet(),
        // Layout preferences
        val oneHandedMode: Boolean = false,
        val bottomSearchBarEnabled: Boolean = false,
        val unifiedPinnedItemsEnabled: Boolean = false,
        val searchHintsEnabled: Boolean = true,
        val cardLayoutEnabled: Boolean = true,
        val settingsIconEnabled: Boolean = true,
        val topResultIndicatorEnabled: Boolean = false,
        val openTopResultUsingKeyboardEnabled: Boolean = true,
        val openKeyboardOnLaunch: Boolean = true,
        val clearQueryOnLaunch: Boolean = true,
        val autoCloseOverlay: Boolean = true,
        val selectRetainedQuery: Boolean = false,
        val restoreSearchKeyboard: Boolean = false,
        val overlayModeEnabled: Boolean = false,
        // Shortcuts configuration
        val shortcutsEnabled: Boolean = true,
        val shortcutCodes: Map<String, String> = emptyMap(),
        val shortcutEnabled: Map<String, Boolean> = emptyMap(),
        val disabledAppShortcutIds: Set<String> = emptySet(),
        // Messaging / calling
        val primaryContactButton: ContactButtonAction = ContactButtonAction.CALL,
        val secondaryContactButton: ContactButtonAction = ContactButtonAction.SMS,
        val installedContactProviders: Set<ContactActionProvider> = emptySet(),
        // Wallpaper / appearance
        val showWallpaperBackground: Boolean = true,
        val wallpaperBackgroundAlpha: Float = UiPreferences.DEFAULT_WALLPAPER_BACKGROUND_ALPHA,
        val wallpaperBlurRadius: Float = UiPreferences.DEFAULT_WALLPAPER_BLUR_RADIUS,
        val appTheme: AppTheme = AppTheme.MONOCHROME,
        val overlayThemeIntensity: Float = UiPreferences.DEFAULT_OVERLAY_THEME_INTENSITY,
        val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
        val fontScaleMultiplier: Float = UiPreferences.DEFAULT_FONT_SCALE_MULTIPLIER,
        val useSystemFont: Boolean = false,
        val homeTextColorOverride: HomeTextColor? = null,
        val searchBarStyle: SearchBarStyle = SearchBarStyle(),
        val resultCardStyle: ResultCardStyle = ResultCardStyle(),
        /** How see-through the overlay's surfaces are, 0 (solid) to 1. */
        val overlayTransparency: Float = UiPreferences.DEFAULT_OVERLAY_TRANSPARENCY,
        val backgroundSource: BackgroundSource = BackgroundSource.THEME,
        val accentColorMode: AccentColorMode = AccentColorMode.FROM_WALLPAPER,
        val customAccentColorArgb: Int = UiPreferences.DEFAULT_CUSTOM_ACCENT_COLOR_ARGB,
        val customImageUri: String? = null,
        val startupBackgroundPreviewPath: String? = null,
        // Icon pack
        val selectedIconPackPackage: String? = null,
        val availableIconPacks: List<IconPackInfo> = emptyList(),
        val maskUnsupportedIconPackIcons: Boolean = true,
        // App display
        val showAppLabels: Boolean = true,
        val appGridColumns: AppColumns = AppColumns.Default,
        val allAppsColumns: AppColumns = AppColumns.Default,
        val appIconSizeStep: Int = com.tk.quicksearch.search.data.preferences.UiPreferences.DEFAULT_APP_ICON_SIZE_STEP,
        val appIconShape: AppIconShape = AppIconShape.DEFAULT,
        val launcherAppIcon: LauncherAppIcon = LauncherAppIcon.DEFAULT,
        val themedIconsEnabled: Boolean = true,
        val deviceThemeEnabled: Boolean = false,
        val amoledThemeEnabled: Boolean = false,
        val searchChromeBlurEnabled: Boolean = true,
        val appSuggestionsEnabled: Boolean = true,
        val showAllAppsButton: Boolean = false,
        val includeNonLaunchableAppsInSearch: Boolean = false,
        val includeArchivedAppsInSearch: Boolean = true,
        val showInRecents: Boolean = false,
        val notificationDotsEnabled: Boolean = false,
        val notificationCountsEnabled: Boolean = false,
        val selectedAppSuggestionTab: AppSuggestionTabType = AppSuggestionTabType.RECENTS,
        val enabledAppSuggestionTabs: Set<AppSuggestionTabType> = AppSuggestionTabType.DefaultEnabledTabs,
        // Section visibility preferences
        val disabledSections: Set<SearchSection> = emptySet(),
        // Web suggestions
        val webSuggestionsEnabled: Boolean = BuildConfig.WEB_SUGGESTIONS_ON_BY_DEFAULT,
        val webSuggestionsCount: Int = 3,
        // Calculator / Quick Answer
        val currencyConverterEnabled: Boolean = true,
        val worldClockEnabled: Boolean = true,
        val dictionaryEnabled: Boolean = true,
        val weatherEnabled: Boolean = true,
        val weatherLocationConfigured: Boolean = false,
        val weatherLocation: String = "",
        val customTools: List<CustomTool> = emptyList(),
        val disabledCustomToolIds: Set<String> = emptySet(),
        val taskerIntentTools: List<TaskerIntentTool> = emptyList(),
        val QuickAnswerState: QuickAnswerState = QuickAnswerState(),
        // Quick Answer
        val hasApiKey: Boolean = false,
        val quickAnswerSource: QuickAnswerSource = QuickAnswerSource.WIKIPEDIA,
        val activeLlmApiKeyLast4: String? = null,
        val llmApiKeyLast4ByProvider: Map<QuickAnswerLlmProviderId, String> = emptyMap(),
        val customLlmBaseUrlByProvider: Map<QuickAnswerLlmProviderId, String> = emptyMap(),
        val customLlmAdvancedPayloadByProvider: Map<QuickAnswerLlmProviderId, Pair<Boolean, String>> = emptyMap(),
        val quickAnswerLlmProviderId: QuickAnswerLlmProviderId = QuickAnswerLlmProviderId.GEMINI,
        val isSavingLlmApiKey: Boolean = false,
        val personalContext: String = "",
        val activeLlmModel: String = "",
        val activeLlmGroundingEnabled: Boolean = GeminiModelCatalog.DEFAULT_GROUNDING_ENABLED,
        val activeLlmThinkingEnabled: Boolean = false,
        val activeLlmAvailableModels: List<LlmTextModel> = emptyList(),
        val availableLlmModelsByProvider: Map<QuickAnswerLlmProviderId, List<LlmTextModel>> = emptyMap(),
        // Release notes dialog
        val showReleaseNotesDialog: Boolean = false,
        val releaseNotesVersionName: String? = null,
        val showAccessibilityPermissionDisclaimer: Boolean = false,
        // Transient search state
        val calculatorState: CalculatorState = CalculatorState(),
        val currencyConverterState: CurrencyConverterState = CurrencyConverterState(),
        val worldClockState: WorldClockState = WorldClockState(),
        val dictionaryState: DictionaryState = DictionaryState(),
        val weatherState: WeatherState = WeatherState(),
        val speedTestState: SpeedTestState = SpeedTestState(),
        val placeFinderState: PlaceFinderState = PlaceFinderState(),
        val extensionState: ExtensionState = ExtensionState(),
        val screenTimeState: ScreenTimeState = ScreenTimeState.Hidden,
        val webSuggestions: List<String> = emptyList(),
        val webSuggestionsLoading: Boolean = false,
        val isAppSearchInProgress: Boolean = false,
        val isSecondarySearchInProgress: Boolean = false,
        val secondarySearchSectionsInProgress: Set<SearchSection> = emptySet(),
        val detectedShortcutTarget: SearchTarget? = null,
        val detectedAliasSearchSection: SearchSection? = null,
        val isCurrencyConverterAliasMode: Boolean = false,
        val isWorldClockAliasMode: Boolean = false,
        val isDictionaryAliasMode: Boolean = false,
        val isWeatherAliasMode: Boolean = false,
        val isPlaceFinderAliasMode: Boolean = false,
        val detectedCustomToolId: String? = null,
        val detectedTaskerIntentId: String? = null,
        val detectedExtension: ExtensionType? = null,
        val webSuggestionWasSelected: Boolean = false,
        // Onboarding / hints
        val showSearchBarWelcomeAnimation: Boolean = false,
        val showContactActionHint: Boolean = false,
        val hasSeenOverlayAssistantTip: Boolean = true,
        // Recent items
        val recentItems: List<RecentSearchItem> = emptyList(),
        val searchHistorySelectedTab: SearchHistoryTab = SearchHistoryTab.SEARCHES,
        val aliasRecentItems: List<RecentSearchItem> = emptyList(),
        val aliasRecentRemovableKeys: Set<String> = emptySet(),
        val aliasFileTypeFilter: com.tk.quicksearch.search.models.FileType? = null,
        val recentResultRecencyIndex: RecentResultRankingUtils.RecencyIndex =
                RecentResultRankingUtils.RecencyIndex(),
        val recentQueriesEnabled: Boolean = true,
        val recentQueriesDisplayCount: Int = UiPreferences.DEFAULT_RECENT_QUERIES_DISPLAY_COUNT,
        val appResultRowCount: Int = UiPreferences.DEFAULT_APP_RESULT_ROW_COUNT,
        val fuzzySearchEnabled: Boolean = true,
        val fuzzySearchAvailable: Boolean = true,
        val secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
        val topMatchesEnabled: Boolean = false,
        val topMatchesLimit: Int = UiPreferences.DEFAULT_TOP_MATCHES_LIMIT,
        val topMatchesSectionOrder: List<SearchSection> = UiPreferences.DEFAULT_TOP_MATCHES_SECTION_ORDER,
        val disabledTopMatchesSections: Set<SearchSection> = emptySet(),
        val homePinnedSectionOrder: List<SearchSection> = UiPreferences.DEFAULT_HOME_PINNED_SECTION_ORDER,
        val pinnedAppShortcutsInAppGrid: Boolean = false,
        val showStatusBar: Boolean = true,
        val pinnedAppGridOrder: List<String> = emptyList(),
        val appFolders: List<com.tk.quicksearch.search.folders.AppFolder> = emptyList(),
        // Calendar
        val showTodayEvents: Boolean = true,
        // Home nudge card
        val nudge: Nudge? = null,
        // Versioning for cache invalidation
        val contactActionsVersion: Int = 0,
        val nicknameUpdateVersion: Int = 0,
) {
        fun isBooleanSettingEnabled(setting: BooleanSetting): Boolean = setting.valueIn(booleanSettings)

        /**
         * File types a query searches: only the chip picked in the Files alias view while that
         * alias is active, otherwise every type enabled in settings.
         */
        fun fileTypesForSearch(aliasSection: SearchSection?): Set<com.tk.quicksearch.search.models.FileType> =
                aliasFileTypeFilter?.takeIf { aliasSection == SearchSection.FILES }?.let(::setOf) ?: enabledFileTypes
}

/** Explicit text colour for Home content. A null preference keeps wallpaper-aware colouring. */
enum class HomeTextColor {
        WHITE,
        BLACK,
}

// ---------------------------------------------------------------------------
// Factory function: assembles a SearchUiState from the 4 focused sub-states.
// SearchViewModel.combine() calls this whenever any sub-state changes.
// ---------------------------------------------------------------------------

fun SearchUiState(
        results: SearchResultsState,
        permissions: SearchPermissionState,
        features: SearchFeatureState,
        config: SearchUiConfigState,
): SearchUiState =
        SearchUiState(
                // ── SearchResultsState ────────────────────────────────────────────
                query = results.query,
                recentApps = results.recentApps,
                keyboardRecentApps = results.keyboardRecentApps,
                newOrUpdatedApps = results.newOrUpdatedApps,
                mostUsedApps = results.mostUsedApps,
                searchResults = results.searchResults,
                pendingSearchResults = results.pendingSearchResults,
                pinnedApps = results.pinnedApps,
                pinnedNonAppItemOrder = results.pinnedNonAppItemOrder,
                excludedOtherItemIds = results.excludedOtherItemIds,
                allApps = results.allApps,
                suggestionExcludedApps = results.suggestionExcludedApps,
                resultExcludedApps = results.resultExcludedApps,
                allAppsExcludedApps = results.allAppsExcludedApps,
                indexedAppCount = results.indexedAppCount,
                cacheLastUpdatedMillis = results.cacheLastUpdatedMillis,
                appShortcutResults = results.appShortcutResults,
                allAppShortcuts = results.allAppShortcuts,
                pinnedAppShortcuts = results.pinnedAppShortcuts,
                excludedAppShortcuts = results.excludedAppShortcuts,
                contactResults = results.contactResults,
                pinnedContacts = results.pinnedContacts,
                excludedContacts = results.excludedContacts,
                fileResults = results.fileResults,
                pinnedFiles = results.pinnedFiles,
                excludedFiles = results.excludedFiles,
                settingResults = results.settingResults,
                appSettingResults = results.appSettingResults,
                allDeviceSettings = results.allDeviceSettings,
                pinnedSettings = results.pinnedSettings,
                excludedSettings = results.excludedSettings,
                calendarEvents = results.calendarEvents,
                pinnedCalendarEvents = results.pinnedCalendarEvents,
                excludedCalendarEvents = results.excludedCalendarEvents,
                todayCalendarEvents = results.todayCalendarEvents,
                reminderResults = results.reminderResults,
                pinnedReminders = results.pinnedReminders,
                noteResults = results.noteResults,
                pinnedNotes = results.pinnedNotes,
                bookmarkResults = results.bookmarkResults,
                notedResults = results.notedResults,
                screenState = results.screenState,
                appsSectionState = results.appsSectionState,
                appShortcutsSectionState = results.appShortcutsSectionState,
                contactsSectionState = results.contactsSectionState,
                filesSectionState = results.filesSectionState,
                settingsSectionState = results.settingsSectionState,
                calendarSectionState = results.calendarSectionState,
                remindersSectionState = results.remindersSectionState,
                notesSectionState = results.notesSectionState,
                bookmarksSectionState = results.bookmarksSectionState,
                notedSectionState = results.notedSectionState,
                searchEnginesState = results.searchEnginesState,
                calculatorState = results.calculatorState,
                currencyConverterState = results.currencyConverterState,
                worldClockState = results.worldClockState,
                dictionaryState = results.dictionaryState,
                weatherState = results.weatherState,
                speedTestState = results.speedTestState,
                placeFinderState = results.placeFinderState,
                extensionState = results.extensionState,
                screenTimeState = results.screenTimeState,
                QuickAnswerState = results.QuickAnswerState,
                webSuggestions = results.webSuggestions,
                webSuggestionsLoading = results.webSuggestionsLoading,
                isAppSearchInProgress = results.isAppSearchInProgress,
                isSecondarySearchInProgress = results.isSecondarySearchInProgress,
                secondarySearchSectionsInProgress = results.secondarySearchSectionsInProgress,
                webSuggestionWasSelected = results.webSuggestionWasSelected,
                detectedShortcutTarget = results.detectedShortcutTarget,
                detectedAliasSearchSection = results.detectedAliasSearchSection,
                isCurrencyConverterAliasMode = results.isCurrencyConverterAliasMode,
                isWorldClockAliasMode = results.isWorldClockAliasMode,
                isDictionaryAliasMode = results.isDictionaryAliasMode,
                isWeatherAliasMode = results.isWeatherAliasMode,
                isPlaceFinderAliasMode = results.isPlaceFinderAliasMode,
                detectedCustomToolId = results.detectedCustomToolId,
                detectedTaskerIntentId = results.detectedTaskerIntentId,
                detectedExtension = results.detectedExtension,
                recentItems = results.recentItems,
                searchHistorySelectedTab = results.searchHistorySelectedTab,
                aliasRecentItems = results.aliasRecentItems,
                aliasRecentRemovableKeys = results.aliasRecentRemovableKeys,
                aliasFileTypeFilter = results.aliasFileTypeFilter,
                recentResultRecencyIndex = results.recentResultRecencyIndex,
                nicknameUpdateVersion = results.nicknameUpdateVersion,
                contactActionsVersion = results.contactActionsVersion,
                // ── SearchPermissionState ─────────────────────────────────────────
                hasUsagePermission = permissions.hasUsagePermission,
                hasContactPermission = permissions.hasContactPermission,
                hasFilePermission = permissions.hasFilePermission,
                hasCalendarPermission = permissions.hasCalendarPermission,
                hasCallPermission = permissions.hasCallPermission,
                hasWallpaperPermission = permissions.hasWallpaperPermission,
                wallpaperAvailable = permissions.wallpaperAvailable,
                primaryContactButton = permissions.primaryContactButton,
                secondaryContactButton = permissions.secondaryContactButton,
                installedContactProviders = permissions.installedContactProviders,
                // ── SearchFeatureState ────────────────────────────────────────────
                searchTargetsOrder = features.searchTargetsOrder,
                defaultBrowserPackage = features.defaultBrowserPackage,
                disabledSearchTargetIds = features.disabledSearchTargetIds,
                isSearchEngineCompactMode = features.isSearchEngineCompactMode,
                searchEngineCompactRowCount = features.searchEngineCompactRowCount,
                isAliasSuffixEnabled = features.isAliasSuffixEnabled,
                isAliasTriggerAfterSpaceEnabled = features.isAliasTriggerAfterSpaceEnabled,
                amazonDomain = features.amazonDomain,
                shortcutsEnabled = features.shortcutsEnabled,
                shortcutCodes = features.shortcutCodes,
                shortcutEnabled = features.shortcutEnabled,
                disabledAppShortcutIds = features.disabledAppShortcutIds,
                disabledSections = features.disabledSections,
                hasApiKey = features.hasApiKey,
                quickAnswerSource = features.quickAnswerSource,
                activeLlmApiKeyLast4 = features.activeLlmApiKeyLast4,
                llmApiKeyLast4ByProvider = features.llmApiKeyLast4ByProvider,
                customLlmBaseUrlByProvider = features.customLlmBaseUrlByProvider,
                customLlmAdvancedPayloadByProvider = features.customLlmAdvancedPayloadByProvider,
                quickAnswerLlmProviderId = features.quickAnswerLlmProviderId,
                isSavingLlmApiKey = features.isSavingLlmApiKey,
                personalContext = features.personalContext,
                activeLlmModel = features.activeLlmModel,
                activeLlmGroundingEnabled = features.activeLlmGroundingEnabled,
                activeLlmThinkingEnabled = features.activeLlmThinkingEnabled,
                activeLlmAvailableModels = features.activeLlmAvailableModels,
                availableLlmModelsByProvider = features.availableLlmModelsByProvider,
                webSuggestionsEnabled = features.webSuggestionsEnabled,
                webSuggestionsCount = features.webSuggestionsCount,
                currencyConverterEnabled = features.currencyConverterEnabled,
                worldClockEnabled = features.worldClockEnabled,
                dictionaryEnabled = features.dictionaryEnabled,
                weatherEnabled = features.weatherEnabled,
                weatherLocationConfigured = features.weatherLocationConfigured,
                weatherLocation = features.weatherLocation,
                customTools = features.customTools,
                disabledCustomToolIds = features.disabledCustomToolIds,
                taskerIntentTools = features.taskerIntentTools,
                recentQueriesEnabled = features.recentQueriesEnabled,
                recentQueriesDisplayCount = features.recentQueriesDisplayCount,
                appResultRowCount = features.appResultRowCount,
                fuzzySearchEnabled = features.fuzzySearchEnabled,
                fuzzySearchAvailable = features.fuzzySearchAvailable,
                secondaryRankingSignal = features.secondaryRankingSignal,
                topMatchesEnabled = features.topMatchesEnabled,
                topMatchesLimit = features.topMatchesLimit,
                topMatchesSectionOrder = features.topMatchesSectionOrder,
                disabledTopMatchesSections = features.disabledTopMatchesSections,
                homePinnedSectionOrder = features.homePinnedSectionOrder,
                pinnedAppShortcutsInAppGrid = features.pinnedAppShortcutsInAppGrid,
                showStatusBar = features.showStatusBar,
                pinnedAppGridOrder = features.pinnedAppGridOrder,
                appFolders = features.appFolders,
                showTodayEvents = features.showTodayEvents,
                directDialEnabled = features.directDialEnabled,
                numberSearchEnabled = features.numberSearchEnabled,
                assistantLaunchVoiceModeEnabled = features.assistantLaunchVoiceModeEnabled,
                nudge = features.nudge,
                // ── SearchUiConfigState ───────────────────────────────────────────
                startupPhase = config.startupPhase,
                isInitializing = config.isInitializing,
                isLoading = config.isLoading,
                errorMessage = config.errorMessage,
                isStartupCoreSurfaceReady = config.isStartupCoreSurfaceReady,
                showWallpaperBackground = config.showWallpaperBackground,
                wallpaperBackgroundAlpha = config.wallpaperBackgroundAlpha,
                wallpaperBlurRadius = config.wallpaperBlurRadius,
                appTheme = config.appTheme,
                overlayThemeIntensity = config.overlayThemeIntensity,
                appThemeMode = config.appThemeMode,
                backgroundSource = config.backgroundSource,
                customImageUri = config.customImageUri,
                startupBackgroundPreviewPath = config.startupBackgroundPreviewPath,
                overlayModeEnabled = config.overlayModeEnabled,
                oneHandedMode = config.oneHandedMode,
                bottomSearchBarEnabled = config.bottomSearchBarEnabled,
                unifiedPinnedItemsEnabled = config.unifiedPinnedItemsEnabled,
                searchHintsEnabled = config.searchHintsEnabled,
                cardLayoutEnabled = config.cardLayoutEnabled,
                settingsIconEnabled = config.settingsIconEnabled,
                topResultIndicatorEnabled = config.topResultIndicatorEnabled,
                openTopResultUsingKeyboardEnabled = config.openTopResultUsingKeyboardEnabled,
                accentColorMode = config.accentColorMode,
                customAccentColorArgb = config.customAccentColorArgb,
                openKeyboardOnLaunch = config.openKeyboardOnLaunch,
                clearQueryOnLaunch = config.clearQueryOnLaunch,
                autoCloseOverlay = config.autoCloseOverlay,
                selectRetainedQuery = config.selectRetainedQuery,
                restoreSearchKeyboard = config.restoreSearchKeyboard,
                fontScaleMultiplier = config.fontScaleMultiplier,
                useSystemFont = config.useSystemFont,
                homeTextColorOverride = config.homeTextColorOverride,
                searchBarStyle = config.searchBarStyle,
                resultCardStyle = config.resultCardStyle,
                overlayTransparency = config.overlayTransparency,
                showAppLabels = config.showAppLabels,
                appGridColumns = config.appGridColumns,
                allAppsColumns = config.allAppsColumns,
                appIconSizeStep = config.appIconSizeStep,
                appIconShape = config.appIconShape,
                launcherAppIcon = config.launcherAppIcon,
                themedIconsEnabled = config.themedIconsEnabled,
                deviceThemeEnabled = config.deviceThemeEnabled,
                amoledThemeEnabled = config.amoledThemeEnabled,
                searchChromeBlurEnabled = config.searchChromeBlurEnabled,
                appSuggestionsEnabled = config.appSuggestionsEnabled,
                showAllAppsButton = config.showAllAppsButton,
                includeNonLaunchableAppsInSearch = config.includeNonLaunchableAppsInSearch,
                includeArchivedAppsInSearch = config.includeArchivedAppsInSearch,
                showInRecents = config.showInRecents,
                notificationDotsEnabled = config.notificationDotsEnabled,
                notificationCountsEnabled = config.notificationCountsEnabled,
                selectedAppSuggestionTab = config.selectedAppSuggestionTab,
                enabledAppSuggestionTabs = config.enabledAppSuggestionTabs,
                selectedIconPackPackage = config.selectedIconPackPackage,
                availableIconPacks = config.availableIconPacks,
                maskUnsupportedIconPackIcons = config.maskUnsupportedIconPackIcons,
                enabledFileTypes = config.enabledFileTypes,
                showFolders = config.showFolders,
                booleanSettings = config.booleanSettings,
                autoOpenTopResultDelayMs = config.autoOpenTopResultDelayMs,
                showSystemFiles = config.showSystemFiles,
                folderWhitelistPatterns = config.folderWhitelistPatterns,
                folderBlacklistPatterns = config.folderBlacklistPatterns,
                excludedFileExtensions = config.excludedFileExtensions,
                showSearchBarWelcomeAnimation = config.showSearchBarWelcomeAnimation,
                showContactActionHint = config.showContactActionHint,
                hasSeenOverlayAssistantTip = config.hasSeenOverlayAssistantTip,
                showReleaseNotesDialog = config.showReleaseNotesDialog,
                releaseNotesVersionName = config.releaseNotesVersionName,
                showAccessibilityPermissionDisclaimer =
                    config.showAccessibilityPermissionDisclaimer,
                phoneNumberSelection = config.phoneNumberSelection,
                directDialChoice = config.directDialChoice,
                contactMethodsBottomSheet = config.contactMethodsBottomSheet,
                contactActionPickerRequest = config.contactActionPickerRequest,
                pendingDirectCallNumber = config.pendingDirectCallNumber,
                pendingThirdPartyCall = config.pendingThirdPartyCall,
        )
