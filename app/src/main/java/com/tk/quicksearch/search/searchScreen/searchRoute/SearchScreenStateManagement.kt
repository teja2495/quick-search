package com.tk.quicksearch.search.searchScreen.searchRoute

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.tk.quicksearch.search.apps.AppSuggestionTabType
import com.tk.quicksearch.search.contacts.models.ContactCardAction
import com.tk.quicksearch.search.contacts.utils.ContactButtonResolver
import com.tk.quicksearch.search.appSettings.AppSettingResult
import com.tk.quicksearch.search.core.*
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.models.ContactMethod
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.files.FileExtensionQuery
import com.tk.quicksearch.search.searchScreen.LocalSharedPageWallpaper
import com.tk.quicksearch.search.searchScreen.dialogs.NicknameDialogState
import com.tk.quicksearch.search.searchScreen.dialogs.TriggerDialogState
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.searchScreen.buildSectionParams
import com.tk.quicksearch.search.searchScreen.rememberDerivedState
import com.tk.quicksearch.search.searchScreen.DerivedState
import com.tk.quicksearch.search.searchScreen.SectionParams
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SectionRenderingState
import com.tk.quicksearch.search.searchScreen.ExpandedSection
import com.tk.quicksearch.search.searchScreen.OneHandedModeScrollBehavior
import com.tk.quicksearch.search.searchScreen.ScrollBasedKeyboardBehavior
import com.tk.quicksearch.shared.util.cachedDefaultHomeAppStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

private fun SearchSection.toExpandedSectionOrNone(): ExpandedSection =
    when (this) {
        SearchSection.APP_SHORTCUTS -> ExpandedSection.APP_SHORTCUTS
        SearchSection.CONTACTS -> ExpandedSection.CONTACTS
        SearchSection.FILES -> ExpandedSection.FILES
        SearchSection.SETTINGS -> ExpandedSection.SETTINGS
        SearchSection.NOTES -> ExpandedSection.NOTES
        SearchSection.APP_SETTINGS -> ExpandedSection.APP_SETTINGS
        SearchSection.CALENDAR -> ExpandedSection.CALENDAR
        SearchSection.REMINDERS -> ExpandedSection.REMINDERS
        SearchSection.BOOKMARKS -> ExpandedSection.BOOKMARKS
        SearchSection.NOTED, SearchSection.APPS -> ExpandedSection.NONE
    }

@Composable
internal fun SearchScreenStateManagement(
    state: SearchUiState,
    onAppClick: (AppInfo) -> Unit,
    onOpenInSplitScreen: (AppInfo) -> Unit,
    onAppInfoClick: (AppInfo) -> Unit,
    onUninstallClick: (AppInfo) -> Unit,
    onHideApp: (AppInfo) -> Unit,
    onPinApp: (AppInfo) -> Unit,
    onUnpinApp: (AppInfo) -> Unit,
    onReorderPinnedApps: (List<AppInfo>) -> Unit,
    onReorderPinnedAppGrid: (List<String>, List<AppInfo>, List<StaticShortcut>) -> Unit = { _, _, _ -> },
    appFolderActions: com.tk.quicksearch.search.folders.AppGridFolderActions? = null,
    onSuggestionTabSelected: (AppSuggestionTabType) -> Unit,
    onUpdateClick: () -> Unit,
    onUpdateNotNowClick: () -> Unit,
    onContactClick: (ContactInfo) -> Unit,
    onShowContactMethods: (ContactInfo) -> Unit,
    onCallContact: (ContactInfo) -> Unit,
    onSmsContact: (ContactInfo) -> Unit,
    onContactMethodClick: (ContactInfo, ContactMethod) -> Unit,
    onFileClick: (DeviceFile) -> Unit,
    onOpenFolder: (DeviceFile) -> Unit,
    onPinContact: (ContactInfo) -> Unit,
    onUnpinContact: (ContactInfo) -> Unit,
    onMovePinnedContact: (ContactInfo, Boolean) -> Unit,
    onReorderPinnedContacts: (List<ContactInfo>) -> Unit,
    onExcludeContact: (ContactInfo) -> Unit,
    onCalendarEventClick: (CalendarEventInfo) -> Unit,
    onPinCalendarEvent: (CalendarEventInfo) -> Unit,
    onUnpinCalendarEvent: (CalendarEventInfo) -> Unit,
    onMovePinnedCalendarEvent: (CalendarEventInfo, Boolean) -> Unit,
    onExcludeCalendarEvent: (CalendarEventInfo) -> Unit,
    onIncludeCalendarEvent: (CalendarEventInfo) -> Unit,
    onArchiveTodayCalendarEvent: (CalendarEventInfo) -> Unit,
    onUndoArchiveTodayCalendarEvent: (CalendarEventInfo) -> Unit,
    onNoteClick: (NoteInfo) -> Unit,
    onPinNote: (NoteInfo) -> Unit,
    onUnpinNote: (NoteInfo) -> Unit,
    onMovePinnedNote: (NoteInfo, Boolean) -> Unit,
    onDeleteNote: (NoteInfo) -> Unit,
    reminderActions: com.tk.quicksearch.search.searchScreen.ReminderSectionActions = com.tk.quicksearch.search.searchScreen.ReminderSectionActions(),
    onBookmarkClick: (com.tk.quicksearch.search.models.BookmarkInfo) -> Unit = {},
    onNotedItemClick: (com.tk.quicksearch.search.models.NotedItem) -> Unit = {},
    onPinFile: (DeviceFile) -> Unit,
    onUnpinFile: (DeviceFile) -> Unit,
    onMovePinnedFile: (DeviceFile, Boolean) -> Unit,
    onExcludeFile: (DeviceFile) -> Unit,
    onExcludeFileExtension: (DeviceFile) -> Unit,
    onAliasFileTypeFilterChange: (FileType?) -> Unit = {},
    onSettingClick: (DeviceSetting) -> Unit,
    onAppSettingClick: (AppSettingResult) -> Unit,
    onAppSettingToggle: (AppSettingResult, Boolean) -> Unit,
    onAppSettingWebSuggestionsCountChange: (Int) -> Unit,
    isAppSettingToggleChecked: (AppSettingResult) -> Boolean,
    appSettingWebSuggestionsCount: Int,
    appSettingPhoneAppGridColumns: Int,
    onAppSettingPhoneAppGridColumnsChange: (Int) -> Unit,
    appSettingAppResultRowCount: Int,
    onAppSettingAppResultRowCountChange: (Int) -> Unit,
    onPinSetting: (DeviceSetting) -> Unit,
    onUnpinSetting: (DeviceSetting) -> Unit,
    onMovePinnedSetting: (DeviceSetting, Boolean) -> Unit,
    onExcludeSetting: (DeviceSetting) -> Unit,
    onAppShortcutClick: (StaticShortcut) -> Unit,
    onUnavailableShortcutTrigger: ((com.tk.quicksearch.search.data.preferences.ResultTrigger) -> Boolean) -> Boolean,
    onPinAppShortcut: (StaticShortcut) -> Unit,
    onUnpinAppShortcut: (StaticShortcut) -> Unit,
    onMovePinnedAppShortcut: (StaticShortcut, Boolean) -> Unit,
    onDisableAppShortcut: (StaticShortcut) -> Unit,
    onDisableAllAppShortcutsForApp: (StaticShortcut) -> Unit,
    onAppShortcutAppInfoClick: (StaticShortcut) -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenCalendarPermissionSettings: () -> Unit,
    onOpenStorageAccessSettings: () -> Unit,
    getAppNickname: (String) -> String?,
    getContactNickname: (Long) -> String?,
    getFileNickname: (String) -> String?,
    getAppShortcutNickname: (String) -> String?,
    getCalendarEventNickname: (Long) -> String?,
    getAppTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getContactTrigger: (Long) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getContactActionTrigger: (Long, ContactCardAction) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getFileTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getAppShortcutTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getSettingTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getNoteTrigger: (Long) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    getSettingNickname: (String) -> String?,
    onContactActionHintDismissed: () -> Unit,
    onWallpaperLoaded: (() -> Unit)?,
    onWallpaperUnavailable: (() -> Unit)?,
    onSystemWallpaperChanged: (() -> Unit)?,
    onCustomAction: (ContactInfo, ContactCardAction) -> Unit,
    getPrimaryContactCardAction: (Long) -> ContactCardAction?,
    getSecondaryContactCardAction: (Long) -> ContactCardAction?,
    isOverlayPresentation: Boolean,
    onOverlayScrollableContentChanged: ((Boolean) -> Unit)?,
    onConsumeContactActionRequest: () -> Unit,
): SearchScreenStateResult {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val isDefaultLauncher = context.cachedDefaultHomeAppStatus()

    val derivedState = rememberDerivedState(state)

    // Read at click time so the contact long-press lambdas stay stable across state updates.
    val latestState by rememberUpdatedState(state)

    fun getDefaultContactAction(
        contact: ContactInfo,
        isPrimary: Boolean,
    ): ContactCardAction? {
        val currentAction =
            if (isPrimary) {
                getPrimaryContactCardAction(contact.contactId)
            } else {
                getSecondaryContactCardAction(contact.contactId)
            }
        if (currentAction != null) return currentAction

        return ContactButtonResolver.defaultCardAction(
            contactInfo = contact,
            action = if (isPrimary) latestState.primaryContactButton else latestState.secondaryContactButton,
            isPrimary = isPrimary,
        )
    }

    // Section expansion state
    var expandedSection by remember { mutableStateOf(ExpandedSection.NONE) }
    // Collapsing a section only brings the keyboard back if it was open when the section expanded.
    // Derived so the keyboard animation does not recompose the search screen on every frame.
    val imeInsets = WindowInsets.ime
    val imeDensity = LocalDensity.current
    val isImeVisible by remember(imeInsets, imeDensity) {
        derivedStateOf { imeInsets.getBottom(imeDensity) > 0 }
    }
    val currentIsImeVisible by rememberUpdatedState(isImeVisible)
    var keyboardOpenBeforeExpand by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val searchFocusRequester = remember { FocusRequester() }
    val showAiSearch = state.AiSearchState.status != AiSearchStatus.Idle
    val alignResultsToBottom =
        state.oneHandedMode && expandedSection == ExpandedSection.NONE && !showAiSearch

    // Nickname dialog state
    var nicknameDialogState by remember { mutableStateOf<NicknameDialogState?>(null) }
    var triggerDialogState by remember { mutableStateOf<TriggerDialogState?>(null) }

    var shortcutToEdit by remember { mutableStateOf<StaticShortcut?>(null) }
    var shortcutIconEdit by remember { mutableStateOf<StaticShortcut?>(null) }

    // Contact Action Picker state
    var contactActionPickerDialogState by remember {
        mutableStateOf<ContactActionPickerDialogState?>(null)
    }
    val contactActionRequest = state.contactActionPickerRequest
    LaunchedEffect(contactActionRequest) {
        contactActionRequest?.let { request ->
            contactActionPickerDialogState =
                ContactActionPickerDialogState(
                    contact = request.contactInfo,
                    isPrimary = request.isPrimary,
                    currentAction = request.currentAction,
                )
            onConsumeContactActionRequest()
        }
    }

    // Keyboard switching state
    var manuallySwitchedToNumberKeyboard by remember { mutableStateOf(false) }

    var showPersonalContextDialog by remember { mutableStateOf(false) }
    var showLlmModelDialog by remember { mutableStateOf(false) }
    var personalContextInput by remember {
        mutableStateOf(
            TextFieldValue(
                text = state.personalContext,
                selection = TextRange(state.personalContext.length),
            ),
        )
    }
    val personalContextFocusRequester = remember { FocusRequester() }

    LaunchedEffect(showPersonalContextDialog) {
        if (showPersonalContextDialog) {
            delay(100)
            personalContextInput =
                personalContextInput.copy(
                    selection = TextRange(personalContextInput.text.length),
                )
            personalContextFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    // Extension queries (".mkv") return only files, so their results open expanded too.
    val isFileExtensionQuery = remember(state.query) { FileExtensionQuery.parse(state.query) != null }
    val expandFileExtensionResults =
        isFileExtensionQuery && !state.topMatchesEnabled && state.fileResults.isNotEmpty()

    // Keep alias-triggered searches expanded by default.
    LaunchedEffect(state.query, state.detectedAliasSearchSection, expandFileExtensionResults) {
        val aliasSection = state.detectedAliasSearchSection
        expandedSection =
            when {
                aliasSection != null -> aliasSection.toExpandedSectionOrNone()
                expandFileExtensionResults -> ExpandedSection.FILES
                else -> ExpandedSection.NONE
            }
    }

    LaunchedEffect(isOverlayPresentation, onOverlayScrollableContentChanged, scrollState) {
        if (!isOverlayPresentation) return@LaunchedEffect

        onOverlayScrollableContentChanged?.invoke(scrollState.maxValue > 0)
        snapshotFlow { scrollState.maxValue > 0 }
            .distinctUntilChanged()
            .collect { isScrollable ->
                onOverlayScrollableContentChanged?.invoke(isScrollable)
            }
    }

    val openPersonalContextDialog = {
        personalContextInput =
            TextFieldValue(
                text = state.personalContext,
                selection = TextRange(state.personalContext.length),
            )
        showPersonalContextDialog = true
    }

    // Handle back button when section is expanded
    BackHandler(
        enabled =
            expandedSection != ExpandedSection.NONE && state.detectedAliasSearchSection == null,
    ) {
        expandedSection = ExpandedSection.NONE
        if (keyboardOpenBeforeExpand) {
            searchFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    // Handle scroll behavior for one-handed mode
    com.tk.quicksearch.search.searchScreen.OneHandedModeScrollBehavior(
        scrollState = scrollState,
        expandedSection = expandedSection,
        oneHandedMode = state.oneHandedMode,
        query = state.query,
        displayAppsSize = derivedState.displayApps.size,
        contactResultsSize = state.contactResults.size,
        appShortcutResultsSize = state.appShortcutResults.size,
        fileResultsSize = state.fileResults.size,
        pinnedContactsSize = state.pinnedContacts.size,
        pinnedAppShortcutsSize =
            if (state.pinnedAppShortcutsInAppGrid) 0 else state.pinnedAppShortcuts.size,
        pinnedFilesSize = state.pinnedFiles.size,
        settingResultsSize = state.settingResults.size + state.appSettingResults.size,
        pinnedSettingsSize = state.pinnedSettings.size,
        hasUsagePermission = state.hasUsagePermission,
        errorMessage = state.errorMessage,
        reverseScrolling = alignResultsToBottom,
    )

    // Handle keyboard visibility based on scroll position when overlay mode is off
    com.tk.quicksearch.search.searchScreen.ScrollBasedKeyboardBehavior(
        scrollState = scrollState,
        overlayModeEnabled = state.overlayModeEnabled,
        oneHandedMode = state.oneHandedMode,
        reverseScrolling = alignResultsToBottom,
    )

    val wallpaperState =
        LocalSharedPageWallpaper.current ?: SearchScreenWallpaperLogic(
            state = state,
            onWallpaperLoaded = onWallpaperLoaded,
            onWallpaperUnavailable = onWallpaperUnavailable,
            onSystemWallpaperChanged = onSystemWallpaperChanged,
            isOverlayPresentation = isOverlayPresentation,
        )

    val effectiveStateForCards =
        state.copy(
            showWallpaperBackground = wallpaperState.usesWallpaperBackground,
            backgroundSource =
                if (wallpaperState.usesMonoThemeFallback) {
                    BackgroundSource.THEME
                } else {
                    state.backgroundSource
                },
            appTheme =
                if (wallpaperState.usesMonoThemeFallback) {
                    AppTheme.MONOCHROME
                } else {
                    state.appTheme
                },
        )

    val onEditCustomAppShortcutStable = remember { { shortcut: StaticShortcut -> shortcutToEdit = shortcut } }
    val onEditAppShortcutIconStable = remember { { shortcut: StaticShortcut -> shortcutIconEdit = shortcut } }
    val currentGetDefaultContactAction by rememberUpdatedState(::getDefaultContactAction)
    val onPrimaryActionLongPressStable =
        remember {
            { contact: ContactInfo ->
                contactActionPickerDialogState =
                    ContactActionPickerDialogState(
                        contact,
                        true,
                        currentGetDefaultContactAction(contact, true),
                    )
            }
        }
    val onSecondaryActionLongPressStable =
        remember {
            { contact: ContactInfo ->
                contactActionPickerDialogState =
                    ContactActionPickerDialogState(
                        contact,
                        false,
                        currentGetDefaultContactAction(contact, false),
                    )
            }
        }
    val onUpdateNicknameDialogStateStable = remember { { newState: NicknameDialogState? -> nicknameDialogState = newState } }
    val onUpdateTriggerDialogStateStable = remember { { newState: TriggerDialogState? -> triggerDialogState = newState } }
    val currentKeyboardController by rememberUpdatedState(keyboardController)
    val currentFocusManager by rememberUpdatedState(focusManager)
    val onUpdateExpandedSectionStable: (ExpandedSection) -> Unit =
        remember(searchFocusRequester) {
            { newSection: ExpandedSection ->
                if (expandedSection == ExpandedSection.NONE && newSection != ExpandedSection.NONE) {
                    keyboardOpenBeforeExpand = currentIsImeVisible
                }
                expandedSection = newSection
                if (newSection == ExpandedSection.NONE) {
                    if (keyboardOpenBeforeExpand) {
                        searchFocusRequester.requestFocus()
                        currentKeyboardController?.show()
                    }
                } else {
                    currentFocusManager.clearFocus(force = true)
                    currentKeyboardController?.hide()
                }
            }
        }

    val sectionParams =
        buildSectionParams(
            state = effectiveStateForCards,
            derivedState = derivedState,
            isOverlayPresentation = isOverlayPresentation,
            onFileClick = onFileClick,
            onOpenFolder = onOpenFolder,
            onPinFile = onPinFile,
            onUnpinFile = onUnpinFile,
            onMovePinnedFile = onMovePinnedFile,
            onExcludeFile = onExcludeFile,
            onExcludeFileExtension = onExcludeFileExtension,
            onAliasFileTypeFilterChange = onAliasFileTypeFilterChange,
            onOpenStorageAccessSettings = onOpenStorageAccessSettings,
            onSettingClick = onSettingClick,
            onAppSettingClick = onAppSettingClick,
            onAppSettingToggle = onAppSettingToggle,
            onAppSettingWebSuggestionsCountChange = onAppSettingWebSuggestionsCountChange,
            isAppSettingToggleChecked = isAppSettingToggleChecked,
            appSettingWebSuggestionsCount = appSettingWebSuggestionsCount,
            appSettingPhoneAppGridColumns = appSettingPhoneAppGridColumns,
            onAppSettingPhoneAppGridColumnsChange = onAppSettingPhoneAppGridColumnsChange,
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
            onEditCustomAppShortcut = onEditCustomAppShortcutStable,
            onEditAppShortcutIcon = onEditAppShortcutIconStable,
            onContactClick = onContactClick,
            onShowContactMethods = onShowContactMethods,
            onCallContact = onCallContact,
            onSmsContact = onSmsContact,
            onContactMethodClick = onContactMethodClick,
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
            onOpenAppSettings = onOpenAppSettings,
            onOpenCalendarPermissionSettings = onOpenCalendarPermissionSettings,
            onAppClick = onAppClick,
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
            onUpdateClick = onUpdateClick,
            onUpdateNotNowClick = onUpdateNotNowClick,
            getFileNickname = getFileNickname,
            getContactNickname = getContactNickname,
            getSettingNickname = getSettingNickname,
            getAppNickname = getAppNickname,
            getAppShortcutNickname = getAppShortcutNickname,
            getCalendarEventNickname = getCalendarEventNickname,
            onPrimaryActionLongPress = onPrimaryActionLongPressStable,
            onSecondaryActionLongPress = onSecondaryActionLongPressStable,
            onCustomAction = onCustomAction,
            getPrimaryContactCardAction = getPrimaryContactCardAction,
            getSecondaryContactCardAction = getSecondaryContactCardAction,
            onContactActionHintDismissed = onContactActionHintDismissed,
            onUpdateNicknameDialogState = onUpdateNicknameDialogStateStable,
            onUpdateTriggerDialogState = onUpdateTriggerDialogStateStable,
            getAppTrigger = getAppTrigger,
            getContactTrigger = getContactTrigger,
            getContactActionTrigger = getContactActionTrigger,
            getFileTrigger = getFileTrigger,
            getAppShortcutTrigger = getAppShortcutTrigger,
            getSettingTrigger = getSettingTrigger,
            getNoteTrigger = getNoteTrigger,
            onUpdateExpandedSection = onUpdateExpandedSectionStable,
            expandedSection = expandedSection,
        )

    val renderingState =
        SectionRenderingState(
            isSearching = derivedState.isSearching,
            expandedSection = expandedSection,
            hasAppResults = derivedState.hasAppResults,
            hasAppShortcutResults = derivedState.hasAppShortcutResults,
            hasContactResults = derivedState.hasContactResults,
            hasFileResults = derivedState.hasFileResults,
            hasSettingResults = derivedState.hasSettingResults,
            hasAppSettingResults = derivedState.hasAppSettingResults,
            hasCalendarResults = derivedState.hasCalendarResults,
            hasNoteResults = derivedState.hasNoteResults,
            hasPinnedAppShortcuts = derivedState.hasPinnedAppShortcuts,
            hasPinnedContacts = derivedState.hasPinnedContacts,
            hasPinnedFiles = derivedState.hasPinnedFiles,
            hasPinnedSettings = derivedState.hasPinnedSettings,
            hasPinnedCalendarEvents = derivedState.hasPinnedCalendarEvents,
            hasPinnedNotes = derivedState.hasPinnedNotes,
            shouldShowApps = derivedState.shouldShowApps,
            shouldShowAppShortcuts = derivedState.shouldShowAppShortcuts,
            shouldShowContacts = derivedState.shouldShowContacts,
            shouldShowFiles = derivedState.shouldShowFiles,
            shouldShowSettings = derivedState.shouldShowSettings,
            shouldShowCalendar = derivedState.shouldShowCalendar,
            shouldShowNotes = derivedState.shouldShowNotes,
            hasMultipleExpandableSections = derivedState.hasMultipleExpandableSections,
            displayApps = derivedState.displayApps,
            appShortcutResults = state.appShortcutResults,
            contactResults = state.contactResults,
            fileResults = state.fileResults,
            settingResults = state.settingResults,
            appSettingResults = state.appSettingResults,
            calendarEvents = state.calendarEvents,
            noteResults = state.noteResults,
            pinnedAppShortcuts =
                if (state.pinnedAppShortcutsInAppGrid) emptyList() else state.pinnedAppShortcuts,
            pinnedContacts = state.pinnedContacts,
            pinnedFiles = state.pinnedFiles,
            pinnedSettings = state.pinnedSettings,
            pinnedCalendarEvents = state.pinnedCalendarEvents,
            pinnedNotes = state.pinnedNotes,
            orderedSections = derivedState.orderedSections,
            shortcutDetected =
                state.detectedShortcutTarget != null ||
                    state.detectedAliasSearchSection != null ||
                    state.isCurrencyConverterAliasMode ||
                    state.isWorldClockAliasMode ||
                    state.isDictionaryAliasMode ||
                    state.isWeatherAliasMode,
            hasReminderResults = derivedState.hasReminderResults,
            hasPinnedReminders = derivedState.hasPinnedReminders,
            shouldShowReminders = derivedState.shouldShowReminders,
            reminderResults = state.reminderResults,
            pinnedReminders = state.pinnedReminders,
            hasBookmarkResults = derivedState.hasBookmarkResults,
            shouldShowBookmarks = derivedState.shouldShowBookmarks,
            bookmarkResults = state.bookmarkResults,
            hasNotedResults = derivedState.hasNotedResults,
            notedResults = state.notedResults,
        )

    return SearchScreenStateResult(
        derivedState = derivedState,
        expandedSection = expandedSection,
        scrollState = scrollState,
        searchFocusRequester = searchFocusRequester,
        showAiSearch = showAiSearch,
        alignResultsToBottom = alignResultsToBottom,
        shortcutToEdit = shortcutToEdit,
        shortcutIconEdit = shortcutIconEdit,
        setShortcutToEdit = { shortcutToEdit = it },
        setShortcutIconEdit = { shortcutIconEdit = it },
        nicknameDialogState = nicknameDialogState,
        triggerDialogState = triggerDialogState,
        contactActionPickerDialogState = contactActionPickerDialogState,
        manuallySwitchedToNumberKeyboard = manuallySwitchedToNumberKeyboard,
        showPersonalContextDialog = showPersonalContextDialog,
        showLlmModelDialog = showLlmModelDialog,
        personalContextInput = personalContextInput,
        openPersonalContextDialog = openPersonalContextDialog,
        imageBitmap = wallpaperState.imageBitmap,
        useImageBackground = wallpaperState.usesWallpaperBackground,
        useSystemWallpaperBackdrop = wallpaperState.usesSystemWallpaperBackdrop,
        useMonoThemeFallback = wallpaperState.usesMonoThemeFallback,
        systemWallpaperUnderBitmap = wallpaperState.systemWallpaperUnderBitmap,
        effectiveStateForCards = effectiveStateForCards,
        sectionParams = sectionParams,
        renderingState = renderingState,
        setExpandedSection = { expandedSection = it },
        setNicknameDialogState = { nicknameDialogState = it },
        setTriggerDialogState = { triggerDialogState = it },
        setContactActionPickerDialogState = { contactActionPickerDialogState = it },
        setManuallySwitchedToNumberKeyboard = { manuallySwitchedToNumberKeyboard = it },
        setShowPersonalContextDialog = { showPersonalContextDialog = it },
        setShowLlmModelDialog = { showLlmModelDialog = it },
        setPersonalContextInput = { personalContextInput = it },
    )
}

internal data class SearchScreenStateResult(
    val derivedState: DerivedState,
    val expandedSection: ExpandedSection,
    val scrollState: androidx.compose.foundation.ScrollState,
    val searchFocusRequester: FocusRequester,
    val showAiSearch: Boolean,
    val alignResultsToBottom: Boolean,
    val shortcutToEdit: StaticShortcut?,
    val shortcutIconEdit: StaticShortcut?,
    val setShortcutToEdit: (StaticShortcut?) -> Unit,
    val setShortcutIconEdit: (StaticShortcut?) -> Unit,
    val nicknameDialogState: NicknameDialogState?,
    val triggerDialogState: TriggerDialogState?,
    val contactActionPickerDialogState: ContactActionPickerDialogState?,
    val manuallySwitchedToNumberKeyboard: Boolean,
    val showPersonalContextDialog: Boolean,
    val showLlmModelDialog: Boolean,
    val personalContextInput: TextFieldValue,
    val openPersonalContextDialog: () -> Unit,
    val imageBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    val useImageBackground: Boolean,
    val useSystemWallpaperBackdrop: Boolean,
    val useMonoThemeFallback: Boolean,
    val systemWallpaperUnderBitmap: Boolean,
    val effectiveStateForCards: SearchUiState,
    val sectionParams: SectionParams,
    val renderingState: SectionRenderingState,
    val setExpandedSection: (ExpandedSection) -> Unit,
    val setNicknameDialogState: (NicknameDialogState?) -> Unit,
    val setTriggerDialogState: (TriggerDialogState?) -> Unit,
    val setContactActionPickerDialogState: (ContactActionPickerDialogState?) -> Unit,
    val setManuallySwitchedToNumberKeyboard: (Boolean) -> Unit,
    val setShowPersonalContextDialog: (Boolean) -> Unit,
    val setShowLlmModelDialog: (Boolean) -> Unit,
    val setPersonalContextInput: (TextFieldValue) -> Unit,
)
