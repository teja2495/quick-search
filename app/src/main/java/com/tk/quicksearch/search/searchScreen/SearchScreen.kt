package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.nudge.Nudge
import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import com.tk.quicksearch.search.searchScreen.numberPad.ProvideSearchNumberPad
import com.tk.quicksearch.onboarding.welcomeContentReveal
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.tk.quicksearch.shared.ui.theme.LocalAmoledThemeActive
import com.tk.quicksearch.shared.ui.theme.LocalAmoledPopupsActive
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.tk.quicksearch.search.searchScreen.shared.LocalCompactLayoutEnabled
import com.tk.quicksearch.widgetsPanel.HomeWidgetEditGuard
import com.tk.quicksearch.widgetsPanel.LocalHomeWidgetEditGuard
import com.tk.quicksearch.widgetsPanel.homeWidgetEditTapGuard
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.GestureAllAppsDrawer
import com.tk.quicksearch.search.folders.FolderSearchResultsPopup
import com.tk.quicksearch.search.folders.LocalFolderSearchHost
import com.tk.quicksearch.search.folders.rememberFolderSearchHost
import com.tk.quicksearch.search.folders.rememberOpenAppOrFolder
import com.tk.quicksearch.shared.ui.theme.LocalImageBackgroundIsDark
import com.tk.quicksearch.shared.ui.theme.LocalHomeTextColorOverride
import com.tk.quicksearch.search.contacts.models.ContactCardAction
import com.tk.quicksearch.search.apps.AppSuggestionTabType
import com.tk.quicksearch.search.core.DirectDialOption
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.ContactMethod
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.appSettings.AppSettingResult
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.searchHistory.RecentSearchEntry
import com.tk.quicksearch.search.searchHistory.SearchHistoryActions
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.other.OtherSearchItemActionHandler
import com.tk.quicksearch.search.voiceAssistant.LocalVoiceAssistantController
import com.tk.quicksearch.search.voiceAssistant.VoiceAnswerActions
import com.tk.quicksearch.search.voiceAssistant.VoiceAssistantLayer
import com.tk.quicksearch.search.voiceAssistant.coveredByVoiceAssistant
import com.tk.quicksearch.search.voiceAssistant.rememberHeldWhile
import com.tk.quicksearch.search.voiceAssistant.rememberVoiceAssistantCover
import com.tk.quicksearch.search.searchScreen.searchRoute.SearchScreenStateManagement
import com.tk.quicksearch.search.searchScreen.searchRoute.SearchScreenDialogLogic
import com.tk.quicksearch.shared.util.ImageAppearanceUtils


@Composable
fun SearchScreen(
    modifier: Modifier = Modifier,
    state: SearchUiState,
    onQueryChanged: (String) -> Unit,
    onSelectRetainedQueryHandled: () -> Unit,
    onRestoreSearchKeyboardHandled: () -> Unit = {},
    onStartupKeyboardVisible: () -> Unit = {},
    onClearQuery: () -> Unit,
    onVoiceClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onRequestUsagePermission: () -> Unit,
    onOtherSearchItemAction: OtherSearchItemActionHandler,
    onAppClick: (AppInfo) -> Unit,
    onOpenInSplitScreen: (AppInfo) -> Unit,
    onAppInfoClick: (AppInfo) -> Unit,
    onUninstallClick: (AppInfo) -> Unit,
    onHideApp: (AppInfo) -> Unit,
    onHideAppFromAllApps: (AppInfo) -> Unit,
    onPinApp: (AppInfo) -> Unit,
    onUnpinApp: (AppInfo) -> Unit,
    onReorderPinnedApps: (List<AppInfo>) -> Unit,
    onReorderPinnedAppGrid: (List<String>, List<AppInfo>, List<StaticShortcut>) -> Unit = { _, _, _ -> },
    appFolderActions: com.tk.quicksearch.search.folders.AppGridFolderActions? = null,
    onSuggestionTabSelected: (AppSuggestionTabType) -> Unit,
    onNudgeClick: (Nudge) -> Unit,
    onNudgeDismiss: (Nudge) -> Unit,
    onNudgeShown: (Nudge) -> Unit,
    onContactClick: (ContactInfo) -> Unit,
    onShowContactMethods: (ContactInfo) -> Unit,
    onDismissContactMethods: () -> Unit,
    onCallContact: (ContactInfo) -> Unit,
    onSmsContact: (ContactInfo) -> Unit,
    onContactMethodClick: (ContactInfo, ContactMethod) -> Unit,
    onFileClick: (DeviceFile) -> Unit,
    onOpenFolder: (DeviceFile) -> Unit,
    onPinContact: (ContactInfo) -> Unit,
    onUnpinContact: (ContactInfo) -> Unit,
    onMovePinnedContact: (ContactInfo, Boolean) -> Unit = { _, _ -> },
    onReorderPinnedContacts: (List<ContactInfo>) -> Unit = {},
    onExcludeContact: (ContactInfo) -> Unit,
    onCalendarEventClick: (CalendarEventInfo) -> Unit,
    onPinCalendarEvent: (CalendarEventInfo) -> Unit,
    onUnpinCalendarEvent: (CalendarEventInfo) -> Unit,
    onMovePinnedCalendarEvent: (CalendarEventInfo, Boolean) -> Unit = { _, _ -> },
    onExcludeCalendarEvent: (CalendarEventInfo) -> Unit,
    onIncludeCalendarEvent: (CalendarEventInfo) -> Unit,
    onArchiveTodayCalendarEvent: (CalendarEventInfo) -> Unit,
    onUndoArchiveTodayCalendarEvent: (CalendarEventInfo) -> Unit,
    onNoteClick: (NoteInfo) -> Unit,
    onPinNote: (NoteInfo) -> Unit,
    onUnpinNote: (NoteInfo) -> Unit,
    onMovePinnedNote: (NoteInfo, Boolean) -> Unit = { _, _ -> },
    onDeleteNote: (NoteInfo) -> Unit,
    reminderActions: ReminderSectionActions = ReminderSectionActions(),
    onBookmarkClick: (com.tk.quicksearch.search.models.BookmarkInfo) -> Unit = {},
    onNotedItemClick: (com.tk.quicksearch.search.models.NotedItem) -> Unit = {},
    onPinFile: (DeviceFile) -> Unit,
    onUnpinFile: (DeviceFile) -> Unit,
    onMovePinnedFile: (DeviceFile, Boolean) -> Unit = { _, _ -> },
    onExcludeFile: (DeviceFile) -> Unit,
    onExcludeFileExtension: (DeviceFile) -> Unit,
    onAliasFileTypeFilterChange: (FileType?) -> Unit = {},
    onSettingClick: (DeviceSetting) -> Unit,
    onAppSettingClick: (AppSettingResult) -> Unit,
    onAppSettingToggle: (AppSettingResult, Boolean) -> Unit,
    onAppSettingWebSuggestionsCountChange: (Int) -> Unit,
    isAppSettingToggleChecked: (AppSettingResult) -> Boolean,
    appSettingWebSuggestionsCount: Int,
    appSettingAppGridColumns: AppColumns,
    onAppSettingAppGridColumnsChange: (AppColumns) -> Unit,
    appSettingAppResultRowCount: Int,
    onAppSettingAppResultRowCountChange: (Int) -> Unit,
    onPinSetting: (DeviceSetting) -> Unit,
    onUnpinSetting: (DeviceSetting) -> Unit,
    onMovePinnedSetting: (DeviceSetting, Boolean) -> Unit = { _, _ -> },
    onExcludeSetting: (DeviceSetting) -> Unit,
    onAppShortcutClick: (StaticShortcut) -> Unit,
    onUnavailableShortcutTrigger: ((com.tk.quicksearch.search.data.preferences.ResultTrigger) -> Boolean) -> Boolean = { false },
    onPinAppShortcut: (StaticShortcut) -> Unit,
    onUnpinAppShortcut: (StaticShortcut) -> Unit,
    onMovePinnedAppShortcut: (StaticShortcut, Boolean) -> Unit = { _, _ -> },
    onDisableAppShortcut: (StaticShortcut) -> Unit,
    onDisableAllAppShortcutsForApp: (StaticShortcut) -> Unit,
    onAppShortcutAppInfoClick: (StaticShortcut) -> Unit,
    onSearchTargetClick: (String, SearchTarget) -> Unit,
    onSearchEngineLongPress: () -> Unit,
    onQuickAnswerEmailClick: (String) -> Unit,
    onRecentQueryClick: (RecentSearchEntry.Query) -> Unit,
    onSetPersonalContext: (String?) -> Unit = {},
    onSetActiveLlmModel: (String?) -> Unit = {},
    onSetActiveLlmGroundingEnabled: (Boolean) -> Unit = {},
    onRefreshAvailableLlmModels: () -> Unit = {},
    onWelcomeAnimationCompleted: (() -> Unit)? = null,
    onWallpaperLoaded: (() -> Unit)? = null,
    onWallpaperUnavailable: (() -> Unit)? = null,
    onSystemWallpaperChanged: (() -> Unit)? = null,
    isOverlayPresentation: Boolean = false,
    onOpenAppSettings: () -> Unit,
    onOpenCalendarPermissionSettings: () -> Unit,
    onOpenStorageAccessSettings: () -> Unit,
    onPhoneNumberSelected: (String, Boolean) -> Unit,
    onDismissPhoneNumberSelection: () -> Unit,
    getAppNickname: (String) -> String?,
    getContactNickname: (Long) -> String?,
    getFileNickname: (String) -> String?,
    getAppShortcutNickname: (String) -> String?,
    getCalendarEventNickname: (Long) -> String?,
    getAppTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getContactTrigger: (Long) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getContactActionTrigger: (Long, ContactCardAction) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getAllContactActionTriggers: () -> Map<com.tk.quicksearch.search.data.preferences.ContactActionTriggerKey, com.tk.quicksearch.search.data.preferences.ResultTrigger>,
    getFileTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getAppShortcutTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getSettingTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getAllTriggerWordsById: () -> Map<String, String>,
    getAllAliasWordsById: () -> Map<String, String>,
    onSaveAppNickname: (AppInfo, String?) -> Unit,
    onSaveAppShortcutNickname: (StaticShortcut, String?) -> Unit,
    onSaveContactNickname: (ContactInfo, String?) -> Unit,
    onSaveFileNickname: (DeviceFile, String?) -> Unit,
    onSaveCalendarEventNickname: (CalendarEventInfo, String?) -> Unit,
    onSaveAppTrigger: (AppInfo, com.tk.quicksearch.search.data.preferences.ResultTrigger?) -> Unit,
    onSaveAppShortcutTrigger: (StaticShortcut, com.tk.quicksearch.search.data.preferences.ResultTrigger?) -> Unit,
    onSaveContactTrigger: (ContactInfo, com.tk.quicksearch.search.data.preferences.ResultTrigger?) -> Unit,
    onSaveContactActionTrigger: (ContactInfo, ContactCardAction, com.tk.quicksearch.search.data.preferences.ResultTrigger?) -> Unit,
    onSaveFileTrigger: (DeviceFile, com.tk.quicksearch.search.data.preferences.ResultTrigger?) -> Unit,
    onSaveSettingTrigger: (DeviceSetting, com.tk.quicksearch.search.data.preferences.ResultTrigger?) -> Unit,
    getNoteTrigger: (Long) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    onSaveNoteTrigger: (NoteInfo, com.tk.quicksearch.search.data.preferences.ResultTrigger?) -> Unit,
    getSettingNickname: (String) -> String?,
    onSaveSettingNickname: (DeviceSetting, String?) -> Unit,
    getAppShortcutIconOverride: (String) -> String?,
    onUpdateCustomAppShortcut: (StaticShortcut, String, String?, String?) -> Unit,
    onDeleteCustomAppShortcut: (StaticShortcut) -> Unit,
    onSetAppShortcutIconOverride: (StaticShortcut, String?) -> Unit,
    getLastShownPhoneNumber: (Long) -> String?,
    setLastShownPhoneNumber: (Long, String) -> Unit,
    onDirectDialChoiceSelected: (DirectDialOption, Boolean) -> Unit,
    onDismissDirectDialChoice: () -> Unit,
    onReleaseNotesAcknowledged: () -> Unit,
    onReleaseNotesOpenPage: (SettingsDetailType) -> Unit = {},
    onAccessibilityPermissionDisclaimerDismissed: () -> Unit = {},
    onWebSuggestionClick: (String) -> Unit = {},
    onContactActionHintDismissed: () -> Unit = {},
    onClearDetectedShortcut: () -> Unit = {},
    onSectionSelected: (com.tk.quicksearch.search.core.SearchSection) -> Unit = {},
    onCustomizeSearchEnginesClick: () -> Unit = {},
    onOpenQuickAnswerConfigure: () -> Unit = {},
    onSearchWithAiProvider: (String) -> Unit = {},
    onAiFollowUpSubmit: (String) -> Unit = {},
    onOpenToolsSettings: () -> Unit = {},
    onOpenCustomToolSettings: (String) -> Unit = {},
    onConsumeContactActionRequest: () -> Unit = {},
    searchHistoryActions: SearchHistoryActions = SearchHistoryActions(),
    onCurrencyConversionClick: () -> Unit = {},
    onDictionarySearchClick: () -> Unit = {},
    onWeatherSearchClick: () -> Unit = {},
    onWorldClockSearchClick: () -> Boolean = { false },
    onQuickSearchHelpClick: () -> Unit = {},
    onCustomToolSearchClick: () -> Unit = {},
    onTaskerIntentClick: () -> Unit = {},
    onCustomAction: (ContactInfo, ContactCardAction) -> Unit,
    onContactActionTrigger: (Long, ContactCardAction) -> Unit = { _, _ -> },
    getPrimaryContactCardAction: (Long) -> ContactCardAction?,
    getSecondaryContactCardAction: (Long) -> ContactCardAction?,
    onSavePrimaryContactCardAction: (Long, ContactCardAction) -> Unit,
    onSaveSecondaryContactCardAction: (Long, ContactCardAction) -> Unit,
    onOverlayScrollableContentChanged: ((Boolean) -> Unit)? = null,
    onOpenPermissionsSettings: () -> Unit = {},
    onHomePinnedSectionOrderChange: (List<com.tk.quicksearch.search.core.SearchSection>) -> Unit = {},
    onChangeWallpaperClick: () -> Unit = {},
    onOpenGesturesSettingsClick: () -> Unit = {},
    swipeUpAction: com.tk.quicksearch.search.data.preferences.SwipeGestureAction = com.tk.quicksearch.search.data.preferences.SwipeGestureAction.OPEN_KEYBOARD,
    swipeDownAction: com.tk.quicksearch.search.data.preferences.SwipeGestureAction = com.tk.quicksearch.search.data.preferences.SwipeGestureAction.CLOSE_KEYBOARD_OR_NOTIFICATIONS,
    swipeUpCustomActionJson: String? = null,
    swipeDownCustomActionJson: String? = null,
    swipeUpAliasTarget: String? = null,
    swipeDownAliasTarget: String? = null,
    homeSwipeUpAction: com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction = com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction.NONE,
    homeSwipeDownAction: com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction = com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction.NOTIFICATION_PANEL,
    homeSwipeUpCustomActionJson: String? = null,
    homeSwipeDownCustomActionJson: String? = null,
    homeDoubleTapAction: com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction = com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction.NONE,
    homeDoubleTapCustomActionJson: String? = null,
    homeSwipeUpAliasTarget: String? = null,
    homeSwipeDownAliasTarget: String? = null,
    homeDoubleTapAliasTarget: String? = null,
    onGestureAliasTarget: (Enum<*>, String) -> Unit = { _, _ -> },
    onCloseQuickSearch: () -> Unit = {},
) {
    val directAnswerContactName = stringResource(R.string.direct_answer_contact_name)

    val folderSearchHost = rememberFolderSearchHost()
    val onAppResultClick = folderSearchHost.rememberOpenAppOrFolder(onAppClick)

    val stateResult = SearchScreenStateManagement(
        state = state,
        onAppClick = onAppResultClick,
        onOpenInSplitScreen = onOpenInSplitScreen,
        onAppInfoClick = onAppInfoClick,
        onUninstallClick = onUninstallClick,
        onHideApp = onHideApp,
        onPinApp = onPinApp,
        onUnpinApp = onUnpinApp,
        onReorderPinnedApps = onReorderPinnedApps,
        onReorderPinnedAppGrid = onReorderPinnedAppGrid,
        appFolderActions = appFolderActions,
        onSuggestionTabSelected = onSuggestionTabSelected,
        onNudgeClick = onNudgeClick,
        onNudgeDismiss = onNudgeDismiss,
        onNudgeShown = onNudgeShown,
        onContactClick = onContactClick,
        onShowContactMethods = onShowContactMethods,
        onCallContact = onCallContact,
        onSmsContact = onSmsContact,
        onContactMethodClick = onContactMethodClick,
        onFileClick = onFileClick,
        onOpenFolder = onOpenFolder,
        onPinContact = onPinContact,
        onUnpinContact = onUnpinContact,
        onMovePinnedContact = onMovePinnedContact,
        onReorderPinnedContacts = onReorderPinnedContacts,
        onExcludeContact = onExcludeContact,
        onCalendarEventClick = onCalendarEventClick,
        onPinCalendarEvent = onPinCalendarEvent,
        onUnpinCalendarEvent = onUnpinCalendarEvent,
        onMovePinnedCalendarEvent = onMovePinnedCalendarEvent,
        onExcludeCalendarEvent = onExcludeCalendarEvent,
        onIncludeCalendarEvent = onIncludeCalendarEvent,
        onArchiveTodayCalendarEvent = onArchiveTodayCalendarEvent,
        onUndoArchiveTodayCalendarEvent = onUndoArchiveTodayCalendarEvent,
        onNoteClick = onNoteClick,
        onPinNote = onPinNote,
        onUnpinNote = onUnpinNote,
        onMovePinnedNote = onMovePinnedNote,
        onDeleteNote = onDeleteNote,
        reminderActions = reminderActions,
        onBookmarkClick = onBookmarkClick,
        onNotedItemClick = onNotedItemClick,
        onPinFile = onPinFile,
        onUnpinFile = onUnpinFile,
        onMovePinnedFile = onMovePinnedFile,
        onExcludeFile = onExcludeFile,
        onExcludeFileExtension = onExcludeFileExtension,
        onAliasFileTypeFilterChange = onAliasFileTypeFilterChange,
        onSettingClick = onSettingClick,
        onAppSettingClick = onAppSettingClick,
        onAppSettingToggle = onAppSettingToggle,
        onAppSettingWebSuggestionsCountChange = onAppSettingWebSuggestionsCountChange,
        isAppSettingToggleChecked = isAppSettingToggleChecked,
        appSettingWebSuggestionsCount = appSettingWebSuggestionsCount,
        appSettingAppGridColumns = appSettingAppGridColumns,
        onAppSettingAppGridColumnsChange = onAppSettingAppGridColumnsChange,
        appSettingAppResultRowCount = appSettingAppResultRowCount,
        onAppSettingAppResultRowCountChange = onAppSettingAppResultRowCountChange,
        onPinSetting = onPinSetting,
        onUnpinSetting = onUnpinSetting,
        onMovePinnedSetting = onMovePinnedSetting,
        onExcludeSetting = onExcludeSetting,
        onAppShortcutClick = onAppShortcutClick,
        onUnavailableShortcutTrigger = onUnavailableShortcutTrigger,
        onPinAppShortcut = onPinAppShortcut,
        onUnpinAppShortcut = onUnpinAppShortcut,
        onMovePinnedAppShortcut = onMovePinnedAppShortcut,
        onDisableAppShortcut = onDisableAppShortcut,
        onDisableAllAppShortcutsForApp = onDisableAllAppShortcutsForApp,
        onAppShortcutAppInfoClick = onAppShortcutAppInfoClick,
        onOpenAppSettings = onOpenAppSettings,
        onOpenCalendarPermissionSettings = onOpenCalendarPermissionSettings,
        onOpenStorageAccessSettings = onOpenStorageAccessSettings,
        getAppNickname = getAppNickname,
        getContactNickname = getContactNickname,
        getFileNickname = getFileNickname,
        getAppShortcutNickname = getAppShortcutNickname,
        getCalendarEventNickname = getCalendarEventNickname,
        getAppTrigger = getAppTrigger,
        getContactTrigger = getContactTrigger,
        getContactActionTrigger = getContactActionTrigger,
        getFileTrigger = getFileTrigger,
        getAppShortcutTrigger = getAppShortcutTrigger,
        getSettingTrigger = getSettingTrigger,
        getNoteTrigger = getNoteTrigger,
        getSettingNickname = getSettingNickname,
        onContactActionHintDismissed = onContactActionHintDismissed,
        onWallpaperLoaded = onWallpaperLoaded,
        onWallpaperUnavailable = onWallpaperUnavailable,
        onSystemWallpaperChanged = onSystemWallpaperChanged,
        onCustomAction = onCustomAction,
        getPrimaryContactCardAction = getPrimaryContactCardAction,
        getSecondaryContactCardAction = getSecondaryContactCardAction,
        isOverlayPresentation = isOverlayPresentation,
        onOverlayScrollableContentChanged = onOverlayScrollableContentChanged,
        onConsumeContactActionRequest = onConsumeContactActionRequest,
    )

    val wrapsContent = isOverlayPresentation && LocalPinnedGlanceOnly.current
    val screenModifier =
        if (wrapsContent) {
            modifier.fillMaxWidth()
        } else {
            modifier.fillMaxSize()
        }

    val imageBackgroundIsDark =
        remember(stateResult.imageBitmap, stateResult.useImageBackground) {
            if (stateResult.useImageBackground && stateResult.imageBitmap != null) {
                ImageAppearanceUtils.fromImageBitmap(stateResult.imageBitmap)?.isDark ?: true
            } else {
                null
            }
        }

    // The voice assistant searches through this screen's state, so the content under it keeps its last state.
    val voiceAssistant = LocalVoiceAssistantController.current
    val isVoiceAssistantOpen = voiceAssistant?.isOpen == true
    val voiceAssistantCover = rememberVoiceAssistantCover(voiceAssistant)
    val shownSearch = rememberHeldWhile(isVoiceAssistantOpen, stateResult)
    val callPhoneNumber: (String) -> Unit = { phoneNumber ->
        // Create a temporary ContactInfo to use the call functionality
        onCallContact(
            ContactInfo(
                contactId = -1L,
                lookupKey = "",
                displayName = directAnswerContactName,
                phoneNumbers = listOf(phoneNumber),
            ),
        )
    }
    val routeHomeWidgetEditGuard = LocalHomeWidgetEditGuard.current
    val homeWidgetEditGuard = remember(routeHomeWidgetEditGuard) { routeHomeWidgetEditGuard ?: HomeWidgetEditGuard() }
    CompositionLocalProvider(
        LocalImageBackgroundIsDark provides imageBackgroundIsDark,
        LocalHomeTextColorOverride provides state.homeTextColorOverride,
        LocalHomeWidgetEditGuard provides homeWidgetEditGuard,
        LocalFolderSearchHost provides folderSearchHost,
        LocalCompactLayoutEnabled provides !state.cardLayoutEnabled,
        com.tk.quicksearch.search.searchScreen.shared.LocalHomeSectionTitlesVisible provides
            (state.cardLayoutEnabled ||
                state.isBooleanSettingEnabled(com.tk.quicksearch.search.appSettings.BooleanSettings.HOME_SECTION_TITLES.setting)),
        com.tk.quicksearch.search.apps.LocalShowFullAppNames provides
            state.isBooleanSettingEnabled(com.tk.quicksearch.search.appSettings.BooleanSettings.FULL_APP_NAMES.setting),
        com.tk.quicksearch.search.searchScreen.shared.LocalResultCardStyle provides state.resultCardStyle,
        com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.LocalGlanceIconPackPackage provides state.selectedIconPackPackage,
        com.tk.quicksearch.search.bookmarks.LocalBookmarksSectionParams provides stateResult.sectionParams.bookmarksParams,
        com.tk.quicksearch.search.noted.LocalNotedSectionParams provides stateResult.sectionParams.notedParams,
        com.tk.quicksearch.search.pm.LocalPMOpener provides com.tk.quicksearch.search.pm.rememberPMOpener(),
    ) {
    Box(modifier = screenModifier.homeWidgetEditTapGuard(homeWidgetEditGuard)) {
        if (!isOverlayPresentation && LocalSharedPageWallpaper.current == null) {
            SearchPageBackdrop(
                state = state,
                imageBitmap = stateResult.imageBitmap,
                useImageBackground = stateResult.useImageBackground,
                useSystemWallpaperBackdrop = stateResult.useSystemWallpaperBackdrop,
                useMonoThemeFallback = stateResult.useMonoThemeFallback,
                systemWallpaperUnderBitmap = stateResult.systemWallpaperUnderBitmap,
            )
        }

        // Main content
        ProvideSearchNumberPad(
            manuallySwitched = shownSearch.manuallySwitchedToNumberKeyboard,
            isCalculatorMode = shownSearch.effectiveStateForCards.calculatorState.isCalculatorMode,
            focusRequester = shownSearch.searchFocusRequester,
            onToggleManualSwitch = {
                shownSearch.setManuallySwitchedToNumberKeyboard(!shownSearch.manuallySwitchedToNumberKeyboard)
            },
        ) {
        SearchScreenContent(
            modifier =
                when {
                    wrapsContent -> Modifier.fillMaxWidth()
                    isOverlayPresentation -> Modifier.fillMaxSize()
                    else -> Modifier.fillMaxSize().welcomeContentReveal()
                }.coveredByVoiceAssistant(voiceAssistantCover, isVoiceAssistantOpen),
            state = shownSearch.effectiveStateForCards,
            renderingState = shownSearch.renderingState,
            contactsParams = shownSearch.sectionParams.contactsParams,
            filesParams = shownSearch.sectionParams.filesParams,
            appShortcutsParams = shownSearch.sectionParams.appShortcutsParams,
            settingsParams = shownSearch.sectionParams.settingsParams,
            calendarParams = shownSearch.sectionParams.calendarParams,
            notesParams = shownSearch.sectionParams.notesParams,
            remindersParams = shownSearch.sectionParams.remindersParams,
            appsParams = shownSearch.sectionParams.appsParams,
            onQueryChanged = onQueryChanged,
            onSelectRetainedQueryHandled = onSelectRetainedQueryHandled,
            onRestoreSearchKeyboardHandled = onRestoreSearchKeyboardHandled,
            onStartupKeyboardVisible = onStartupKeyboardVisible,
            onClearQuery = onClearQuery,
            onVoiceClick = onVoiceClick,
            onSettingsClick = onSettingsClick,
            onAppClick = onAppResultClick,
            onRequestUsagePermission = onRequestUsagePermission,
            onOtherSearchItemAction = onOtherSearchItemAction,
            onSearchTargetClick = onSearchTargetClick,
            onSearchEngineLongPress = onSearchEngineLongPress,
            onQuickAnswerEmailClick = onQuickAnswerEmailClick,
            onOpenPersonalContextDialog = shownSearch.openPersonalContextDialog,
            onWelcomeAnimationCompleted = onWelcomeAnimationCompleted,
            onPhoneNumberClick = callPhoneNumber,
            onWebSuggestionClick = onWebSuggestionClick,
            onRecentQueryClick = onRecentQueryClick,
            onCustomizeSearchEnginesClick = onCustomizeSearchEnginesClick,
            onOpenQuickAnswerConfigure = onOpenQuickAnswerConfigure,
            onSearchWithAiProvider = onSearchWithAiProvider,
            onAiFollowUpSubmit = onAiFollowUpSubmit,
            searchHistoryActions = searchHistoryActions,
            onGeminiModelInfoClick = {
                val cardsState = shownSearch.effectiveStateForCards
                val customToolId = cardsState.detectedCustomToolId
                when {
                    customToolId != null -> onOpenCustomToolSettings(customToolId)
                    cardsState.currencyConverterState.status != com.tk.quicksearch.search.core.CurrencyConverterStatus.Idle ||
                        cardsState.worldClockState.status != com.tk.quicksearch.search.core.WorldClockStatus.Idle ||
                        cardsState.dictionaryState.status != com.tk.quicksearch.search.core.DictionaryStatus.Idle ->
                        onOpenToolsSettings()
                    else -> onOpenQuickAnswerConfigure()
                }
            },
            onCurrencyConversionClick = onCurrencyConversionClick,
            onDictionarySearchClick = onDictionarySearchClick,
            onWeatherSearchClick = onWeatherSearchClick,
            onWorldClockSearchClick = onWorldClockSearchClick,
            onQuickSearchHelpClick = onQuickSearchHelpClick,
            onCustomToolSearchClick = onCustomToolSearchClick,
            onTaskerIntentClick = onTaskerIntentClick,
            onKeyboardSwitchToggle = {
                shownSearch.setManuallySwitchedToNumberKeyboard(!shownSearch.manuallySwitchedToNumberKeyboard)
            },
            expandedSection = shownSearch.expandedSection,
            manuallySwitchedToNumberKeyboard = shownSearch.manuallySwitchedToNumberKeyboard,
            scrollState = shownSearch.scrollState,
            searchFocusRequester = shownSearch.searchFocusRequester,
            onClearDetectedShortcut = onClearDetectedShortcut,
            onSectionSelected = onSectionSelected,
            isOverlayPresentation = isOverlayPresentation,
            showSearchField = !LocalPinnedGlanceOnly.current,
            onOpenPermissionsSettings = onOpenPermissionsSettings,
            onHomePinnedSectionOrderChange = onHomePinnedSectionOrderChange,
            onChangeWallpaperClick = onChangeWallpaperClick,
            onOpenGesturesSettingsClick = onOpenGesturesSettingsClick,
            swipeUpAction = swipeUpAction,
            swipeDownAction = swipeDownAction,
            swipeUpCustomActionJson = swipeUpCustomActionJson,
            swipeDownCustomActionJson = swipeDownCustomActionJson,
            swipeUpAliasTarget = swipeUpAliasTarget,
            swipeDownAliasTarget = swipeDownAliasTarget,
            homeSwipeUpAction = homeSwipeUpAction,
            homeSwipeDownAction = homeSwipeDownAction,
            homeSwipeUpCustomActionJson = homeSwipeUpCustomActionJson,
            homeSwipeDownCustomActionJson = homeSwipeDownCustomActionJson,
            homeDoubleTapAction = homeDoubleTapAction,
            homeDoubleTapCustomActionJson = homeDoubleTapCustomActionJson,
            homeSwipeUpAliasTarget = homeSwipeUpAliasTarget,
            homeSwipeDownAliasTarget = homeSwipeDownAliasTarget,
            homeDoubleTapAliasTarget = homeDoubleTapAliasTarget,
            onGestureAliasTarget = onGestureAliasTarget,
            onCloseQuickSearch = onCloseQuickSearch,
            getAllTriggerWordsById = getAllTriggerWordsById,
            getAllContactActionTriggers = getAllContactActionTriggers,
            onContactActionTrigger = onContactActionTrigger,
        )
        }

        if (voiceAssistant != null) {
            VoiceAssistantLayer(
                controller = voiceAssistant,
                cover = voiceAssistantCover,
                state = stateResult.effectiveStateForCards,
                renderingState = stateResult.renderingState,
                sections = stateResult.sectionParams,
                answerActions =
                    VoiceAnswerActions(
                        onSearchOnGoogle = { onSearchTargetClick(it, SearchTarget.Engine(SearchEngine.GOOGLE)) },
                        onSearchWithAiProvider = onSearchWithAiProvider,
                        onOpenConfigure = onOpenQuickAnswerConfigure,
                        onPhoneNumberClick = callPhoneNumber,
                        onEmailClick = onQuickAnswerEmailClick,
                    ),
                onScreenTimeAction = onOtherSearchItemAction,
            )
        }
    }
    } // CompositionLocalProvider(LocalImageBackgroundIsDark)

    // Dialogs (outside SearchScreenContent, so they need the AMOLED flag themselves)
    val dialogSurfaceColors = rememberSearchSurfaceColors(state)
    CompositionLocalProvider(
        LocalAmoledThemeActive provides dialogSurfaceColors.amoledSurfacesActive,
        LocalAmoledPopupsActive provides dialogSurfaceColors.amoledPopupsActive,
    ) {
        GestureAllAppsDrawer(
            params = stateResult.sectionParams.appsParams,
            onHideApp = onHideAppFromAllApps,
            searchFocusRequester = stateResult.searchFocusRequester,
        )
        FolderSearchResultsPopup(
            host = folderSearchHost,
            state = state,
            params = stateResult.sectionParams.appsParams,
            onAppClick = onAppClick,
        )
        SearchScreenDialogLogic(
            state = state,
            isOverlayPresentation = isOverlayPresentation,
            nicknameDialogState = stateResult.nicknameDialogState,
            triggerDialogState = stateResult.triggerDialogState,
            contactActionPickerDialogState = stateResult.contactActionPickerDialogState,
            onPhoneNumberSelected = onPhoneNumberSelected,
            onDismissPhoneNumberSelection = onDismissPhoneNumberSelection,
            onDirectDialChoiceSelected = onDirectDialChoiceSelected,
            onDismissDirectDialChoice = onDismissDirectDialChoice,
            onContactMethodClick = onContactMethodClick,
            getContactActionTrigger = getContactActionTrigger,
            onContactActionTriggerClick = { contact, action, actionDisplayName ->
                stateResult.setTriggerDialogState(
                    com.tk.quicksearch.search.searchScreen.dialogs.TriggerDialogState.ContactAction(
                        contact = contact,
                        action = action,
                        currentTrigger = getContactActionTrigger(contact.contactId, action),
                        itemName = "${contact.displayName} - $actionDisplayName",
                    ),
                )
            },
            onDismissContactMethods = onDismissContactMethods,
            onReleaseNotesAcknowledged = onReleaseNotesAcknowledged,
            onReleaseNotesOpenPage = onReleaseNotesOpenPage,
            onAccessibilityPermissionDisclaimerDismissed =
                onAccessibilityPermissionDisclaimerDismissed,
            onDismissNicknameDialog = { stateResult.setNicknameDialogState(null) },
            onDismissTriggerDialog = { stateResult.setTriggerDialogState(null) },
            onSaveAppNickname = { app, nickname ->
                onSaveAppNickname(app, nickname)
                stateResult.setNicknameDialogState(null)
            },
            onSaveAppShortcutNickname = { shortcut, nickname ->
                onSaveAppShortcutNickname(shortcut, nickname)
                stateResult.setNicknameDialogState(null)
            },
            onSaveContactNickname = { contact, nickname ->
                onSaveContactNickname(contact, nickname)
                stateResult.setNicknameDialogState(null)
            },
            onSaveFileNickname = { file, nickname ->
                onSaveFileNickname(file, nickname)
                stateResult.setNicknameDialogState(null)
            },
            onSaveCalendarEventNickname = { event, nickname ->
                onSaveCalendarEventNickname(event, nickname)
                stateResult.setNicknameDialogState(null)
            },
            onSaveSettingNickname = { setting, nickname ->
                onSaveSettingNickname(setting, nickname)
                stateResult.setNicknameDialogState(null)
            },
            onSaveAppTrigger = { app, trigger ->
                onSaveAppTrigger(app, trigger)
                stateResult.setTriggerDialogState(null)
            },
            onSaveAppShortcutTrigger = { shortcut, trigger ->
                onSaveAppShortcutTrigger(shortcut, trigger)
                stateResult.setTriggerDialogState(null)
            },
            onSaveContactTrigger = { contact, trigger ->
                onSaveContactTrigger(contact, trigger)
                stateResult.setTriggerDialogState(null)
            },
            onSaveContactActionTrigger = { contact, action, trigger ->
                onSaveContactActionTrigger(contact, action, trigger)
                stateResult.setTriggerDialogState(null)
            },
            onSaveFileTrigger = { file, trigger ->
                onSaveFileTrigger(file, trigger)
                stateResult.setTriggerDialogState(null)
            },
            onSaveSettingTrigger = { setting, trigger ->
                onSaveSettingTrigger(setting, trigger)
                stateResult.setTriggerDialogState(null)
            },
            onSaveNoteTrigger = { note, trigger ->
                onSaveNoteTrigger(note, trigger)
                stateResult.setTriggerDialogState(null)
            },
            getAllTriggerWordsById = getAllTriggerWordsById,
            getAllAliasWordsById = getAllAliasWordsById,
            getLastShownPhoneNumber = getLastShownPhoneNumber,
            setLastShownPhoneNumber = setLastShownPhoneNumber,
            onSetPersonalContext = onSetPersonalContext,
            onSetActiveLlmModel = onSetActiveLlmModel,
            onSetActiveLlmGroundingEnabled = onSetActiveLlmGroundingEnabled,
            onRefreshAvailableLlmModels = onRefreshAvailableLlmModels,
            showPersonalContextDialog = stateResult.showPersonalContextDialog,
            setShowPersonalContextDialog = stateResult.setShowPersonalContextDialog,
            showLlmModelDialog = stateResult.showLlmModelDialog,
            setShowLlmModelDialog = stateResult.setShowLlmModelDialog,
            personalContextInput = stateResult.personalContextInput,
            setPersonalContextInput = stateResult.setPersonalContextInput,
            getPrimaryContactCardAction = getPrimaryContactCardAction,
            getSecondaryContactCardAction = getSecondaryContactCardAction,
            onSavePrimaryContactCardAction = onSavePrimaryContactCardAction,
            onSaveSecondaryContactCardAction = onSaveSecondaryContactCardAction,
            onDismissContactActionPicker = { stateResult.setContactActionPickerDialogState(null) },
            shortcutToEdit = stateResult.shortcutToEdit,
            onDismissShortcutToEdit = { stateResult.setShortcutToEdit(null) },
            onUpdateCustomAppShortcut = onUpdateCustomAppShortcut,
            onDeleteCustomAppShortcut = onDeleteCustomAppShortcut,
            shortcutIconEdit = stateResult.shortcutIconEdit,
            onDismissShortcutIconEdit = { stateResult.setShortcutIconEdit(null) },
            onSetAppShortcutIconOverride = onSetAppShortcutIconOverride,
            getAppShortcutIconOverride = getAppShortcutIconOverride,
        )
    }
}
