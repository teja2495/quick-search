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
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.FileType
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

// SearchViewModel keeps its state in these four classes so each keystroke only copies
// SearchResultsState. SearchViewModel.uiState combines them into a flat SearchUiState.

// ---------------------------------------------------------------------------
// 1. SearchResultsState: updated on every keystroke, so keep it small.
// ---------------------------------------------------------------------------

data class SearchResultsState(
        // Active query
        val query: String = "",
        // App results (updated by refreshDerivedState on each query change)
        val recentApps: List<AppInfo> = emptyList(),
        // Recents for the keyboard-open grid; filled even when app suggestions are turned off.
        val keyboardRecentApps: List<AppInfo> = emptyList(),
        val newOrUpdatedApps: List<AppInfo> = emptyList(),
        val mostUsedApps: List<AppInfo> = emptyList(),
        val searchResults: List<AppInfo> = emptyList(),
        // Optional staging buffer for app results.
        // null = no staged results (normal write-through path).
        val pendingSearchResults: List<AppInfo>? = null,
        val pinnedApps: List<AppInfo> = emptyList(),
        val pinnedNonAppItemOrder: List<String> = emptyList(),
        val excludedOtherItemIds: Set<String> = emptySet(),
        val allApps: List<AppInfo> = emptyList(),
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
        // Contact results (debounced secondary search)
        val contactResults: List<ContactInfo> = emptyList(),
        val pinnedContacts: List<ContactInfo> = emptyList(),
        val excludedContacts: List<ContactInfo> = emptyList(),
        // File results (debounced secondary search)
        val fileResults: List<DeviceFile> = emptyList(),
        val pinnedFiles: List<DeviceFile> = emptyList(),
        val excludedFiles: List<DeviceFile> = emptyList(),
        // Settings results (debounced secondary search)
        val settingResults: List<DeviceSetting> = emptyList(),
        val appSettingResults: List<AppSettingResult> = emptyList(),
        val allDeviceSettings: List<DeviceSetting> = emptyList(),
        val pinnedSettings: List<DeviceSetting> = emptyList(),
        val excludedSettings: List<DeviceSetting> = emptyList(),
        // Calendar results (debounced secondary search)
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
        // Computed visibility states (derived from results above)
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
        // Transient search state (calculator answer, Quick Answer, web suggestions)
        val calculatorState: CalculatorState = CalculatorState(),
        val currencyConverterState: CurrencyConverterState = CurrencyConverterState(),
        val worldClockState: WorldClockState = WorldClockState(),
        val dictionaryState: DictionaryState = DictionaryState(),
        val weatherState: WeatherState = WeatherState(),
        val speedTestState: SpeedTestState = SpeedTestState(),
        val placeFinderState: PlaceFinderState = PlaceFinderState(),
        val extensionState: ExtensionState = ExtensionState(),
        val screenTimeState: ScreenTimeState = ScreenTimeState.Hidden,
        val QuickAnswerState: QuickAnswerState = QuickAnswerState(),
        val webSuggestions: List<String> = emptyList(),
        val webSuggestionsLoading: Boolean = false,
        val webSuggestionWasSelected: Boolean = false,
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
        // Recent items (shown when query is blank)
        val recentItems: List<RecentSearchItem> = emptyList(),
        // Saved search history tab, loaded with recentItems
        val searchHistorySelectedTab: SearchHistoryTab = SearchHistoryTab.SEARCHES,
        // Recently opened items filtered to the active alias section (shown when alias detected + query blank)
        val aliasRecentItems: List<RecentSearchItem> = emptyList(),
        // Keys of the alias items that came from history (the rest only fill the list)
        val aliasRecentRemovableKeys: Set<String> = emptySet(),
        // File type chip selected in the blank-query Files alias view (null = All)
        val aliasFileTypeFilter: FileType? = null,
        val recentResultRecencyIndex: RecentResultRankingUtils.RecencyIndex =
                RecentResultRankingUtils.RecencyIndex(),
        // Cache invalidation counters
        val nicknameUpdateVersion: Int = 0,
        val contactActionsVersion: Int = 0,
)

// ---------------------------------------------------------------------------
// 2. SearchPermissionState — updated only when the OS grants/revokes a perm.
// ---------------------------------------------------------------------------

data class SearchPermissionState(
        val hasUsagePermission: Boolean = false,
        val hasContactPermission: Boolean = false,
        val hasFilePermission: Boolean = false,
        val hasCalendarPermission: Boolean = false,
        val hasCallPermission: Boolean = false,
        val hasWallpaperPermission: Boolean = false,
        /** Wallpaper bitmap pixels are available to app-rendered surfaces/features. */
        val wallpaperAvailable: Boolean = false,
        // Contact card button actions (depend on installed apps)
        val primaryContactButton: ContactButtonAction = ContactButtonAction.CALL,
        val secondaryContactButton: ContactButtonAction = ContactButtonAction.SMS,
        val installedContactProviders: Set<ContactActionProvider> = emptySet(),
)

// ---------------------------------------------------------------------------
// 3. SearchFeatureState — updated only when the user changes settings pages.
// ---------------------------------------------------------------------------

data class SearchFeatureState(
        // Search engine targets & configuration
        val searchTargetsOrder: List<SearchTarget> = emptyList(),
        val defaultBrowserPackage: String? = null,
        val disabledSearchTargetIds: Set<String> = emptySet(),
        val isSearchEngineCompactMode: Boolean = false,
        val searchEngineCompactRowCount: Int = 1,
        val isAliasSuffixEnabled: Boolean = false,
        val isAliasTriggerAfterSpaceEnabled: Boolean = true,
        val amazonDomain: String? = null,
        // App shortcuts
        val shortcutsEnabled: Boolean = true,
        val shortcutCodes: Map<String, String> = emptyMap(),
        val shortcutEnabled: Map<String, Boolean> = emptyMap(),
        val disabledAppShortcutIds: Set<String> = emptySet(),
        // Section visibility preferences (which sections are enabled/disabled)
        val disabledSections: Set<SearchSection> = emptySet(),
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
        // Web suggestions
        val webSuggestionsEnabled: Boolean = BuildConfig.WEB_SUGGESTIONS_ON_BY_DEFAULT,
        val webSuggestionsCount: Int = 3,
        // Calculator
        val currencyConverterEnabled: Boolean = true,
        val worldClockEnabled: Boolean = true,
        val dictionaryEnabled: Boolean = true,
        val weatherEnabled: Boolean = true,
        val weatherLocationConfigured: Boolean = false,
        val weatherLocation: String = "",
        // Custom tools
        val customTools: List<CustomTool> = emptyList(),
        val disabledCustomToolIds: Set<String> = emptySet(),
        val taskerIntentTools: List<TaskerIntentTool> = emptyList(),
        // Search history
        val recentQueriesEnabled: Boolean = true,
        val recentQueriesDisplayCount: Int = UiPreferences.DEFAULT_RECENT_QUERIES_DISPLAY_COUNT,
        val appResultRowCount: Int = UiPreferences.DEFAULT_APP_RESULT_ROW_COUNT,
        val fuzzySearchEnabled: Boolean = true,
        val fuzzySearchAvailable: Boolean = true,
        val secondaryRankingSignal: SecondaryRankingSignal = SecondaryRankingSignal.DEFAULT,
        // Top matches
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
        // Direct dial
        val directDialEnabled: Boolean = false,
        val numberSearchEnabled: Boolean = false,
        // Assistant launch voice mode
        val assistantLaunchVoiceModeEnabled: Boolean = false,
        // Home nudge card
        val nudge: Nudge? = null,
)

// ---------------------------------------------------------------------------
// 4. SearchUiConfigState — updated only on display preference changes.
// ---------------------------------------------------------------------------

data class SearchUiConfigState(
        // Lifecycle / loading coarse state
        val startupPhase: StartupPhase = StartupPhase.PHASE_1_CACHE_PREFS,
        val isInitializing: Boolean = true,
        val isLoading: Boolean = true,
        val errorMessage: String? = null,
        val isStartupCoreSurfaceReady: Boolean = false,
        // Wallpaper / background appearance
        val showWallpaperBackground: Boolean = false,
        val wallpaperBackgroundAlpha: Float = UiPreferences.DEFAULT_WALLPAPER_BACKGROUND_ALPHA,
        val wallpaperBlurRadius: Float = UiPreferences.DEFAULT_WALLPAPER_BLUR_RADIUS,
        val appTheme: AppTheme = AppTheme.MONOCHROME,
        val overlayThemeIntensity: Float = UiPreferences.DEFAULT_OVERLAY_THEME_INTENSITY,
        val appThemeMode: AppThemeMode = AppThemeMode.SYSTEM,
        val backgroundSource: BackgroundSource = BackgroundSource.THEME,
        val customImageUri: String? = null,
        val startupBackgroundPreviewPath: String? = null,
        // Layout preferences
        val overlayModeEnabled: Boolean = false,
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
        val fontScaleMultiplier: Float = UiPreferences.DEFAULT_FONT_SCALE_MULTIPLIER,
        val useSystemFont: Boolean = false,
        val homeTextColorOverride: HomeTextColor? = null,
        val searchBarStyle: SearchBarStyle = SearchBarStyle(),
        val resultCardStyle: ResultCardStyle = ResultCardStyle(),
        /** How see-through the overlay's surfaces are, 0 (solid) to 1. */
        val overlayTransparency: Float = UiPreferences.DEFAULT_OVERLAY_TRANSPARENCY,
        // App display preferences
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
        val accentColorMode: AccentColorMode = AccentColorMode.FROM_WALLPAPER,
        val customAccentColorArgb: Int = UiPreferences.DEFAULT_CUSTOM_ACCENT_COLOR_ARGB,
        val appSuggestionsEnabled: Boolean = true,
        val showAllAppsButton: Boolean = false,
        val includeNonLaunchableAppsInSearch: Boolean = false,
        val includeArchivedAppsInSearch: Boolean = true,
        val showInRecents: Boolean = false,
        val notificationDotsEnabled: Boolean = false,
        val notificationCountsEnabled: Boolean = false,
        val selectedAppSuggestionTab: AppSuggestionTabType = AppSuggestionTabType.RECENTS,
        val enabledAppSuggestionTabs: Set<AppSuggestionTabType> = AppSuggestionTabType.DefaultEnabledTabs,
        val selectedIconPackPackage: String? = null,
        val availableIconPacks: List<IconPackInfo> = emptyList(),
        val maskUnsupportedIconPackIcons: Boolean = true,
        val booleanSettings: Map<String, Boolean> = emptyMap(),
        val autoOpenTopResultDelayMs: Int = UiPreferences.DEFAULT_AUTO_OPEN_TOP_RESULT_DELAY_MS,
        // File display preferences
        val enabledFileTypes: Set<FileType> = FileType.values().toSet(),
        val showFolders: Boolean = false,
        val showSystemFiles: Boolean = false,
        val folderWhitelistPatterns: Set<String> = emptySet(),
        val folderBlacklistPatterns: Set<String> = emptySet(),
        val excludedFileExtensions: Set<String> = emptySet(),
        // Onboarding, hints, and dialog visibility
        val showSearchBarWelcomeAnimation: Boolean = false,
        val showContactActionHint: Boolean = false,
        val hasSeenOverlayAssistantTip: Boolean = true,
        val showReleaseNotesDialog: Boolean = false,
        val releaseNotesVersionName: String? = null,
        val showAccessibilityPermissionDisclaimer: Boolean = false,
        // Transient dialog state (ephemeral UI overlays unrelated to search query)
        val phoneNumberSelection: PhoneNumberSelection? = null,
        val directDialChoice: DirectDialChoice? = null,
        val contactMethodsBottomSheet: ContactInfo? = null,
        val contactActionPickerRequest: ContactActionPickerRequest? = null,
        val pendingDirectCallNumber: String? = null,
        val pendingThirdPartyCall: PendingThirdPartyCall? = null,
)
