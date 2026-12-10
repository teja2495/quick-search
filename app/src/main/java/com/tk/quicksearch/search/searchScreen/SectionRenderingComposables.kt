package com.tk.quicksearch.search.searchScreen

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tk.quicksearch.search.appSettings.AppSettingsResultsSection
import com.tk.quicksearch.search.appShortcuts.AppShortcutResultsSection
import com.tk.quicksearch.search.apps.AppGridView
import com.tk.quicksearch.search.calendar.CalendarEventsSection
import com.tk.quicksearch.search.contacts.ContactResultsSection
import com.tk.quicksearch.search.contacts.models.ContactButtonAction
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SectionRenderContext
import com.tk.quicksearch.search.core.SectionRenderParams
import com.tk.quicksearch.search.deviceSettings.DeviceSettingsResultsSection
import com.tk.quicksearch.search.files.FileResultsSection
import com.tk.quicksearch.search.notes.NotesResultsSection
import com.tk.quicksearch.search.reminders.RemindersResultsSection
import com.tk.quicksearch.search.bookmarks.BookmarksResultsSection
import com.tk.quicksearch.search.bookmarks.LocalBookmarksSectionParams
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.homeTextColor
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.AtAGlanceCardShell
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.AtAGlanceTitle
import com.tk.quicksearch.app.startup.StartupTrace
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.compactBottomDivider
import com.tk.quicksearch.search.searchScreen.shared.LocalSearchCardLayoutEnabled
import androidx.compose.foundation.layout.Box
import kotlinx.coroutines.delay

// ============================================================================
// Section Rendering Functions
// ============================================================================

/** Renders a single section based on its type and current state. */
@Composable
fun renderSection(
    section: SearchSection,
    params: SectionRenderParams,
    sectionContext: SectionRenderContext,
) {
    when (section) {
        SearchSection.FILES -> renderFilesSection(params, sectionContext)
        SearchSection.CONTACTS -> renderContactsSection(params, sectionContext)
        SearchSection.APPS -> renderAppsSection(params, sectionContext)
        SearchSection.APP_SHORTCUTS -> renderAppShortcutsSection(params, sectionContext)
        SearchSection.SETTINGS -> renderSettingsSection(params, sectionContext)
        SearchSection.CALENDAR -> renderCalendarSection(params, sectionContext)
        SearchSection.REMINDERS -> renderRemindersSection(params, sectionContext)
        SearchSection.BOOKMARKS -> renderBookmarksSection(sectionContext)
        // Noted items appear only in Top matches.
        SearchSection.NOTED -> Unit
        SearchSection.NOTES -> renderNotesSection(params, sectionContext)
        SearchSection.APP_SETTINGS -> renderAppSettingsSection(params, sectionContext)
    }
}

/** Renders the files section if it should be displayed. */
@Composable
private fun renderFilesSection(
    params: SectionRenderParams,
    context: SectionRenderContext,
) {
    if (context.shouldRenderFiles) {
        val filesParams =
            params.filesParams.copy(
                files = context.filesList,
                isExpanded = context.isFilesExpanded,
                showAllResults = context.showAllFilesResults,
                showExpandControls = context.showFilesExpandControls,
                onExpandClick = context.filesExpandClick,
            )
        FileResultsSection(
            hasPermission = filesParams.hasPermission,
            files = filesParams.files,
            isExpanded = filesParams.isExpanded,
            onFileClick = filesParams.onFileClick,
            onOpenFolder = filesParams.onOpenFolder,
            onRequestPermission = filesParams.onRequestPermission,
            pinnedFileUris = filesParams.pinnedFileUris,
            onTogglePin = filesParams.onTogglePin,
            onMovePinned = filesParams.onMovePinned,
            onExclude = filesParams.onExclude,
            onExcludeExtension = filesParams.onExcludeExtension,
            onNicknameClick = filesParams.onNicknameClick,
            onTriggerClick = filesParams.onTriggerClick,
            getFileNickname = filesParams.getFileNickname,
            getFileTrigger = filesParams.getFileTrigger,
            showAllResults = filesParams.showAllResults,
            showExpandControls = filesParams.showExpandControls,
            onExpandClick = filesParams.onExpandClick,
            expandedCardMaxHeight = filesParams.expandedCardMaxHeight,
            permissionDisabledCard = filesParams.permissionDisabledCard,
            showWallpaperBackground = filesParams.showWallpaperBackground,
            predictedTarget = filesParams.predictedTarget,
            fillExpandedHeight = false,
            showPinnedItemMenu = context.showAllFilesResults,
        )
    }
}

/** Renders the contacts section if it should be displayed. */
@Composable
private fun renderContactsSection(
    params: SectionRenderParams,
    context: SectionRenderContext,
) {
    if (context.shouldRenderContacts) {
        val contactsParams =
            params.contactsParams.copy(
                contacts = context.contactsList,
                isExpanded = context.isContactsExpanded,
                showAllResults = context.showAllContactsResults,
                showExpandControls = context.showContactsExpandControls,
                onExpandClick = context.contactsExpandClick,
            )
        // Home's pinned contacts, shown as a grid when Compact Pinned Contacts is on.
        if (
            context.showAllContactsResults && contactsParams.compactPinnedGrid &&
            contactsParams.hasPermission && contactsParams.contacts.isNotEmpty()
        ) {
            PinnedContactsGridCard(contactsParams = contactsParams)
            return
        }
        ContactResultsSection(
            hasPermission = contactsParams.hasPermission,
            contacts = contactsParams.contacts,
            isExpanded = contactsParams.isExpanded,
            primaryContactButton = contactsParams.primaryContactButton ?: ContactButtonAction.CALL,
            secondaryContactButton = contactsParams.secondaryContactButton ?: ContactButtonAction.SMS,
            onContactClick = contactsParams.onContactClick,
            onShowContactMethods = contactsParams.onShowContactMethods,
            onCallContact = contactsParams.onCallContact,
            onSmsContact = contactsParams.onSmsContact,
            onContactMethodClick = contactsParams.onContactMethodClick,
            pinnedContactIds = contactsParams.pinnedContactIds,
            onTogglePin = contactsParams.onTogglePin,
            onMovePinned = contactsParams.onMovePinned,
            onExclude = contactsParams.onExclude,
            onNicknameClick = contactsParams.onNicknameClick,
            onTriggerClick = contactsParams.onTriggerClick,
            getContactNickname = contactsParams.getContactNickname,
            getContactTrigger = contactsParams.getContactTrigger,
            getPrimaryContactCardAction = contactsParams.getPrimaryContactCardAction,
            getSecondaryContactCardAction = contactsParams.getSecondaryContactCardAction,
            onPrimaryActionLongPress = contactsParams.onPrimaryActionLongPress,
            onSecondaryActionLongPress = contactsParams.onSecondaryActionLongPress,
            onCustomAction = contactsParams.onCustomAction,
            onOpenAppSettings = contactsParams.onOpenAppSettings,
            showAllResults = contactsParams.showAllResults,
            showExpandControls = contactsParams.showExpandControls,
            onExpandClick = contactsParams.onExpandClick,
            expandedCardMaxHeight = contactsParams.expandedCardMaxHeight,
            showContactActionHint = contactsParams.showContactActionHint,
            onContactActionHintDismissed = contactsParams.onContactActionHintDismissed,
            permissionDisabledCard = contactsParams.permissionDisabledCard,
            showWallpaperBackground = contactsParams.showWallpaperBackground,
            predictedTarget = contactsParams.predictedTarget,
            fillExpandedHeight = false,
            showPinnedItemMenu = context.showAllContactsResults,
        )
    }
}

/** Renders the apps section if it should be displayed. */
@Composable
private fun renderAppsSection(
    params: SectionRenderParams,
    context: SectionRenderContext,
) {
    val appsParams = params.appsParams ?: return

    if (
        context.shouldRenderApps &&
            ((appsParams.hasAppResults && appsParams.apps.isNotEmpty()) || appsParams.showAllAppsButton)
    ) {
        if (!appsParams.isSearching) {
            LaunchedEffect(Unit) { StartupTrace.mark("QS.Home.AppSectionRendered") }
        }
        val shouldShowUpdateCard = appsParams.showUpdateCard
        val renderPromptCardsFirst = shouldShowUpdateCard && appsParams.oneHandedMode

        if (renderPromptCardsFirst) {
            UpdateQuickSearchCard(
                showWallpaperBackground = appsParams.showWallpaperBackground,
                isReadyToInstall = appsParams.isUpdateReadyToInstall,
                onClick = appsParams.onUpdateClick,
                onNotNowClick = appsParams.onUpdateNotNowClick,
            )
        }
        // Flat layout: the grid gets the same edge-to-edge divider below it as every other home item.
        // Card layout: search results get a little extra room above and below so the icons don't
        // crowd the result cards; the Home suggestions keep their spacing.
        Box(
            modifier =
                if (LocalSearchCardLayoutEnabled.current) {
                    if (appsParams.isSearching) Modifier.padding(vertical = DesignTokens.SpacingXSmall) else Modifier
                } else {
                    Modifier.fillMaxWidth().compactBottomDivider(appsParams.showWallpaperBackground)
                },
        ) {
            AppGridView(
                apps = appsParams.apps,
                allApps = appsParams.allApps,
                pinnedAndRecentApps = appsParams.pinnedAndRecentApps,
                pinnedApps = appsParams.pinnedApps,
                newOrUpdatedApps = appsParams.newOrUpdatedApps,
                mostUsedApps = appsParams.mostUsedApps,
                appShortcuts = appsParams.appShortcuts,
                isSearching = appsParams.isSearching,
                hasUsagePermission = appsParams.hasUsagePermission,
                selectedSuggestionTab = appsParams.selectedSuggestionTab,
                enabledSuggestionTabs = appsParams.enabledSuggestionTabs,
                onSuggestionTabSelected = appsParams.onSuggestionTabSelected,
                showAllAppsButton = appsParams.showAllAppsButton,
                onAppClick = appsParams.onAppClick,
                onAppShortcutClick = appsParams.onAppShortcutClick,
                onAppInfoClick = appsParams.onAppInfoClick,
                onUninstallClick = appsParams.onUninstallClick,
                onHideApp = appsParams.onHideApp,
                onDisableAppShortcut = appsParams.onDisableAppShortcut,
                onPinApp = appsParams.onPinApp,
                onUnpinApp = appsParams.onUnpinApp,
                onReorderPinnedApps = appsParams.onReorderPinnedApps,
                onNicknameClick = appsParams.onNicknameClick,
                onTriggerClick = appsParams.onTriggerClick,
                onOpenInSplitScreen = appsParams.onOpenInSplitScreen,
                getAppNickname = appsParams.getAppNickname,
                getAppTrigger = appsParams.getAppTrigger,
                pinnedPackageNames = appsParams.pinnedPackageNames,
                disabledShortcutIds = appsParams.disabledAppShortcutIds,
                rowCount = appsParams.rowCount,
                phoneColumnOverride = appsParams.phoneColumnOverride,
                appIconSizeStep = appsParams.appIconSizeStep,
                iconPackPackage = appsParams.iconPackPackage,
                appIconShape = appsParams.appIconShape,
                themedIconsEnabled = appsParams.themedIconsEnabled,
                showAppLabels = appsParams.showAppLabels,
                oneHandedMode = appsParams.oneHandedMode,
                isOverlayPresentation = appsParams.isOverlayPresentation,
                predictedTarget = appsParams.predictedTarget,
                suppressTopResultIndicator = appsParams.suppressTopResultIndicator,
                showWallpaperBackground = appsParams.showWallpaperBackground,
                notificationDotsEnabled = appsParams.notificationDotsEnabled,
                notificationCountsEnabled = appsParams.notificationCountsEnabled,
                onGridAppeared = appsParams.onGridAppeared,
                suppressSuggestionsEnterAnimation = appsParams.suppressSuggestionsEnterAnimation,
                pinnedGridShortcuts = appsParams.pinnedGridAppShortcuts,
                pinnedAppGridOrder = appsParams.pinnedAppGridOrder,
                onReorderPinnedAppGrid = appsParams.onReorderPinnedAppGrid,
                pinnedGridShortcutActions = appsParams.pinnedGridShortcutActions,
                appFolders = appsParams.appFolders,
                folderActions = appsParams.appFolderActions,
            )
        }
        if (!renderPromptCardsFirst && shouldShowUpdateCard) {
            UpdateQuickSearchCard(
                showWallpaperBackground = appsParams.showWallpaperBackground,
                isReadyToInstall = appsParams.isUpdateReadyToInstall,
                onClick = appsParams.onUpdateClick,
                onNotNowClick = appsParams.onUpdateNotNowClick,
            )
        }
    }
}

/** Renders the app shortcuts section if it should be displayed. */
@Composable
private fun renderAppShortcutsSection(
    params: SectionRenderParams,
    context: SectionRenderContext,
) {
    val appShortcutsParams = params.appShortcutsParams ?: return
    if (context.shouldRenderAppShortcuts) {
        LaunchedEffect(Unit) { StartupTrace.mark("QS.Home.ShortcutsRendered") }
        AppShortcutResultsSection(
            shortcuts = context.appShortcutsList,
            isExpanded = context.isAppShortcutsExpanded,
            pinnedShortcutIds = appShortcutsParams.pinnedShortcutIds,
            excludedShortcutIds = appShortcutsParams.excludedShortcutIds,
            onShortcutClick = appShortcutsParams.onShortcutClick,
            onTogglePin = appShortcutsParams.onTogglePin,
            onMovePinned = appShortcutsParams.onMovePinned,
            onDisable = appShortcutsParams.onDisable,
            onDisableAllForApp = appShortcutsParams.onDisableAllForApp,
            onAppInfoClick = appShortcutsParams.onAppInfoClick,
            onNicknameClick = appShortcutsParams.onNicknameClick,
            onTriggerClick = appShortcutsParams.onTriggerClick,
            onEditCustomShortcut = appShortcutsParams.onEditCustomShortcut,
            onEditShortcutIcon = appShortcutsParams.onEditShortcutIcon,
            getShortcutNickname = appShortcutsParams.getShortcutNickname,
            getShortcutTrigger = appShortcutsParams.getShortcutTrigger,
            showAllResults = context.showAllAppShortcutsResults,
            showExpandControls = context.showAppShortcutsExpandControls,
            onExpandClick = context.appShortcutsExpandClick,
            expandedCardMaxHeight = appShortcutsParams.expandedCardMaxHeight,
            iconPackPackage = appShortcutsParams.iconPackPackage,
            showWallpaperBackground = appShortcutsParams.showWallpaperBackground,
            predictedTarget = appShortcutsParams.predictedTarget,
            fillExpandedHeight = false,
            showPinnedItemMenu = context.showAllAppShortcutsResults,
        )
    }
}

/** Renders the device settings section if it should be displayed. */
@Composable
private fun renderSettingsSection(
    params: SectionRenderParams,
    context: SectionRenderContext,
) {
    val settingsParams = params.settingsParams ?: return
    val shouldShowSettings =
        context.shouldRenderSettings &&
            !context.isAppSettingsExpanded

    if (shouldShowSettings && context.settingsList.isNotEmpty()) {
        DeviceSettingsResultsSection(
            settings = context.settingsList,
            isExpanded = context.isDeviceSettingsExpanded,
            pinnedSettingIds = settingsParams.pinnedSettingIds,
            onSettingClick = settingsParams.onSettingClick,
            onTogglePin = settingsParams.onTogglePin,
            onMovePinned = settingsParams.onMovePinned,
            onExclude = settingsParams.onExclude,
            onNicknameClick = settingsParams.onNicknameClick,
            onTriggerClick = settingsParams.onTriggerClick,
            getSettingNickname = settingsParams.getSettingNickname,
            getSettingTrigger = settingsParams.getSettingTrigger,
            showAllResults = context.showAllSettingsResults,
            showExpandControls = context.showDeviceSettingsExpandControls,
            onExpandClick = context.deviceSettingsExpandClick,
            expandedCardMaxHeight = settingsParams.expandedCardMaxHeight,
            showWallpaperBackground = settingsParams.showWallpaperBackground,
            predictedTarget = settingsParams.predictedTarget,
            fillExpandedHeight = false,
            showPinnedItemMenu = context.showAllSettingsResults,
        )
    }
}

/** Renders the app settings section if it should be displayed. */
@Composable
private fun renderAppSettingsSection(
    params: SectionRenderParams,
    context: SectionRenderContext,
) {
    val settingsParams = params.settingsParams ?: return
    val shouldShowAppSettings =
        context.shouldRenderAppSettings &&
            !context.isDeviceSettingsExpanded

    if (shouldShowAppSettings && context.appSettingsList.isNotEmpty()) {
        AppSettingsResultsSection(
            appSettings = context.appSettingsList,
            isExpanded = context.isAppSettingsExpanded,
            onAppSettingClick = settingsParams.onAppSettingClick,
            onAppSettingToggle = settingsParams.onAppSettingToggle,
            onWebSuggestionsCountChange =
                settingsParams.onAppSettingWebSuggestionsCountChange,
            isAppSettingToggleChecked = settingsParams.isAppSettingToggleChecked,
            webSuggestionsCount = settingsParams.appSettingWebSuggestionsCount,
            appSettingPhoneAppGridColumns = settingsParams.appSettingPhoneAppGridColumns,
            onAppSettingPhoneAppGridColumnsChange = settingsParams.onAppSettingPhoneAppGridColumnsChange,
            appSettingAppResultRowCount = settingsParams.appSettingAppResultRowCount,
            onAppSettingAppResultRowCountChange = settingsParams.onAppSettingAppResultRowCountChange,
            showAllResults = context.showAllSettingsResults,
            showExpandControls = context.showAppSettingsExpandControls,
            onExpandClick = context.appSettingsExpandClick,
            expandedCardMaxHeight = settingsParams.expandedCardMaxHeight,
            showWallpaperBackground = settingsParams.showWallpaperBackground,
            predictedTarget = settingsParams.predictedTarget,
            fillExpandedHeight = false,
        )
    }
}

@Composable
private fun renderCalendarSection(
    params: SectionRenderParams,
    context: SectionRenderContext,
) {
    val calendarParams = params.calendarParams ?: return
    val hasTodayCalendarEvents = context.todayCalendarEventsList.isNotEmpty()
    val lifecycleOwner = LocalLifecycleOwner.current
    // Only Home's today card filters ended events by current time; search results don't need the ticker.
    val nowMillis by produceState(initialValue = System.currentTimeMillis(), hasTodayCalendarEvents) {
        if (!hasTodayCalendarEvents) return@produceState
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(30_000)
            }
        }
    }
    val visibleTodayCalendarEvents =
        if (hasTodayCalendarEvents) {
            context.todayCalendarEventsList.filter { event -> event.allDay || event.endMillis >= nowMillis }
        } else {
            emptyList()
        }
    val atAGlanceContent = context.atAGlanceContent
    if (context.isHomeScreenCalendarMode && visibleTodayCalendarEvents.isEmpty() && atAGlanceContent != null) {
        // Today's events have all ended, so the remaining At a Glance rows get a card of their own.
        if (!context.hideHomeSectionTitleRows) {
            AtAGlanceTitle(calendarParams.showWallpaperBackground)
        }
        AtAGlanceCardShell(showWallpaperBackground = calendarParams.showWallpaperBackground, segmented = true) {
            atAGlanceContent(false, false)
        }
    }
    if (context.shouldRenderCalendar || visibleTodayCalendarEvents.isNotEmpty()) {
        if (context.isHomeScreenCalendarMode || visibleTodayCalendarEvents.isNotEmpty()) {
            LaunchedEffect(Unit) { StartupTrace.mark("QS.Home.CalendarRendered") }
        }
        if (context.isHomeScreenCalendarMode && visibleTodayCalendarEvents.isNotEmpty()) {
            if (!calendarParams.isExpanded && !context.hideHomeSectionTitleRows) {
                AtAGlanceTitle(calendarParams.showWallpaperBackground)
            }
            CalendarEventsSection(
                events = visibleTodayCalendarEvents,
                hasPermission = calendarParams.hasPermission,
                isExpanded = calendarParams.isExpanded,
                pinnedEventIds = emptySet(),
                excludedEventIds = calendarParams.excludedEventIds,
                onEventClick = calendarParams.onEventClick,
                onRequestPermission = calendarParams.onRequestPermission,
                onTogglePin = calendarParams.onTogglePin,
                onMovePinned = calendarParams.onMovePinned,
                onExclude = calendarParams.onExclude,
                onInclude = calendarParams.onInclude,
                onNicknameClick = calendarParams.onNicknameClick,
                onArchiveTodayEvent = calendarParams.onArchiveTodayEvent,
                onUndoArchiveTodayEvent = calendarParams.onUndoArchiveTodayEvent,
                getEventNickname = calendarParams.getEventNickname,
                showAllResults = false,
                showExpandControls = true,
                onExpandClick = context.calendarExpandClick,
                expandedCardMaxHeight = calendarParams.expandedCardMaxHeight,
                permissionDisabledCard = calendarParams.permissionDisabledCard,
                showWallpaperBackground = calendarParams.showWallpaperBackground,
                predictedTarget = calendarParams.predictedTarget,
                fillExpandedHeight = false,
                isHomeScreenMode = true,
                showPinnedItemMenu = false,
                collapsedEvents = visibleTodayCalendarEvents,
                allowInternalScroll = true,
                glanceContent = context.atAGlanceContent,
                glanceContentFirst = context.atAGlanceContentFirst,
            )
        }
        if (context.calendarEventsList.isEmpty() && context.isHomeScreenCalendarMode) return
        CalendarEventsSection(
            events = context.calendarEventsList,
            hasPermission = calendarParams.hasPermission,
            isExpanded = context.isCalendarExpanded,
            pinnedEventIds = calendarParams.pinnedEventIds,
            excludedEventIds = calendarParams.excludedEventIds,
            onEventClick = calendarParams.onEventClick,
            onRequestPermission = calendarParams.onRequestPermission,
            onTogglePin = calendarParams.onTogglePin,
            onMovePinned = calendarParams.onMovePinned,
            onExclude = calendarParams.onExclude,
            onInclude = calendarParams.onInclude,
            onNicknameClick = calendarParams.onNicknameClick,
            onArchiveTodayEvent = calendarParams.onArchiveTodayEvent,
            onUndoArchiveTodayEvent = calendarParams.onUndoArchiveTodayEvent,
            getEventNickname = calendarParams.getEventNickname,
            showAllResults = context.showAllCalendarResults,
            showExpandControls = context.showCalendarExpandControls,
            onExpandClick = context.calendarExpandClick,
            expandedCardMaxHeight = calendarParams.expandedCardMaxHeight,
            permissionDisabledCard = calendarParams.permissionDisabledCard,
            showWallpaperBackground = calendarParams.showWallpaperBackground,
            predictedTarget = calendarParams.predictedTarget,
            fillExpandedHeight = false,
            isHomeScreenMode = false,
            showPinnedItemMenu = context.showAllCalendarResults,
        )
    }
}

@Composable
private fun renderRemindersSection(
    params: SectionRenderParams,
    context: SectionRenderContext,
) {
    val remindersParams = params.remindersParams ?: return
    if (context.shouldRenderReminders) {
        RemindersResultsSection(
            reminders = context.remindersList,
            isExpanded = context.isRemindersExpanded,
            pinnedReminderIds = remindersParams.pinnedReminderIds,
            onReminderClick = remindersParams.onReminderClick,
            onTogglePin = remindersParams.onTogglePin,
            onMovePinned = remindersParams.onMovePinned,
            onMarkDone = remindersParams.onMarkDone,
            onDelete = remindersParams.onDelete,
            showAllResults = context.showAllRemindersResults,
            showExpandControls = context.showRemindersExpandControls,
            onExpandClick = context.remindersExpandClick,
            showWallpaperBackground = remindersParams.showWallpaperBackground,
            expandedCardMaxHeight = remindersParams.expandedCardMaxHeight,
            showPinnedItemMenu = context.showAllRemindersResults,
        )
    }
}

@Composable
private fun renderBookmarksSection(context: SectionRenderContext) {
    val bookmarksParams = LocalBookmarksSectionParams.current ?: return
    if (context.shouldRenderBookmarks) {
        BookmarksResultsSection(
            bookmarks = context.bookmarksList,
            isExpanded = context.isBookmarksExpanded,
            showExpandControls = context.showBookmarksExpandControls,
            params = bookmarksParams,
        )
    }
}

@Composable
private fun renderNotesSection(
    params: SectionRenderParams,
    context: SectionRenderContext,
) {
    val notesParams = params.notesParams ?: return
    if (context.shouldRenderNotes) {
        NotesResultsSection(
            notes = context.notesList,
            pinnedNoteIds = notesParams.pinnedNoteIds,
            onNoteClick = notesParams.onNoteClick,
            onTogglePin = notesParams.onTogglePin,
            onMovePinned = notesParams.onMovePinned,
            onDelete = notesParams.onDelete,
            onTriggerClick = notesParams.onTriggerClick,
            getNoteTrigger = notesParams.getNoteTrigger,
            isExpanded = context.isNotesExpanded,
            showAllResults = context.showAllNotesResults,
            showExpandControls = context.showNotesExpandControls,
            onExpandClick = context.notesExpandClick,
            expandedCardMaxHeight = notesParams.expandedCardMaxHeight,
            showWallpaperBackground = notesParams.showWallpaperBackground,
            predictedTarget = notesParams.predictedTarget,
            fillExpandedHeight = false,
            showPinnedItemMenu = context.showAllNotesResults,
        )
    }
}
