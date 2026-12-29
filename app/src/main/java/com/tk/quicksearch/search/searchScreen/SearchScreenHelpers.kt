package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.nudge.Nudge
import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.searchEngines.AliasValidator.splitAliasCodes
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import com.tk.quicksearch.search.appSettings.AppSettingResult
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.apps.AppSuggestionTabType
import com.tk.quicksearch.search.contacts.models.ContactButtonAction
import com.tk.quicksearch.search.core.*
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.searchEngines.AliasParser
import com.tk.quicksearch.searchEngines.defaultBrowserTarget
import com.tk.quicksearch.searchEngines.getId
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SectionRenderingState
import com.tk.quicksearch.shared.util.isLikelyWebUrl

sealed interface PredictedSubmitTarget {
    data class App(val packageName: String, val userHandleId: Int?) : PredictedSubmitTarget

    data class AppShortcut(val id: String) : PredictedSubmitTarget

    data class Contact(val contactId: Long) : PredictedSubmitTarget

    data class File(val uri: String) : PredictedSubmitTarget

    data class Setting(val id: String) : PredictedSubmitTarget

    data class AppSetting(val id: String) : PredictedSubmitTarget

    data class Calendar(val eventId: Long) : PredictedSubmitTarget

    data class Note(val noteId: Long) : PredictedSubmitTarget

    data class SearchTarget(val targetId: String) : PredictedSubmitTarget
}

internal fun resolvePredictedSubmitTarget(
    query: String,
    firstApp: AppInfo?,
    renderingState: SectionRenderingState,
    enabledTargets: List<SearchTarget>,
    detectedShortcutTarget: SearchTarget?,
    searchTargetsOrder: List<SearchTarget>,
    defaultBrowserPackage: String?,
): PredictedSubmitTarget? {
    val trimmedQuery = query.trim()
    if (firstApp != null) {
        return PredictedSubmitTarget.App(
            packageName = firstApp.packageName,
            userHandleId = firstApp.userHandleId,
        )
    }

    if (trimmedQuery.isNotBlank() && isLikelyWebUrl(trimmedQuery)) {
        val browserTarget = defaultBrowserTarget(searchTargetsOrder, defaultBrowserPackage)
        if (browserTarget != null) {
            return PredictedSubmitTarget.SearchTarget(browserTarget.getId())
        }
    }

    val firstShortcut = renderingState.appShortcutResults.firstOrNull()
    if (firstShortcut != null) {
        return PredictedSubmitTarget.AppShortcut(shortcutKey(firstShortcut))
    }

    val firstContact = renderingState.contactResults.firstOrNull()
    if (firstContact != null) {
        return PredictedSubmitTarget.Contact(firstContact.contactId)
    }

    val firstFile = renderingState.fileResults.firstOrNull()
    if (firstFile != null) {
        return PredictedSubmitTarget.File(firstFile.uri.toString())
    }

    val firstSetting = renderingState.settingResults.firstOrNull()
    if (firstSetting != null) {
        return PredictedSubmitTarget.Setting(firstSetting.id)
    }

    val firstCalendarEvent = renderingState.calendarEvents.firstOrNull()
    if (firstCalendarEvent != null) {
        return PredictedSubmitTarget.Calendar(firstCalendarEvent.eventId)
    }

    val firstNote = renderingState.noteResults.firstOrNull()
    if (firstNote != null) {
        return PredictedSubmitTarget.Note(firstNote.noteId)
    }

    val firstAppSetting = renderingState.appSettingResults.firstOrNull()
    if (firstAppSetting != null) {
        return PredictedSubmitTarget.AppSetting(firstAppSetting.id)
    }

    if (detectedShortcutTarget != null) {
        return PredictedSubmitTarget.SearchTarget(detectedShortcutTarget.getId())
    }

    if (trimmedQuery.isBlank()) return null

    val firstEnabledTarget = enabledTargets.firstOrNull() ?: return null
    return PredictedSubmitTarget.SearchTarget(firstEnabledTarget.getId())
}

/** Whether the app grid has anything to show: apps, pinned folders or shortcuts, or the All Apps button. */
internal val AppsSectionParams.hasGridContent: Boolean
    get() =
        (hasAppResults && apps.isNotEmpty()) ||
            hasPinnedGridItemsBesidesApps ||
            (showAllAppsButton && allApps.isNotEmpty())

/** The app that occupies the first visible grid position and can be opened with Done. */
internal fun AppsSectionParams.firstSubmittableGridApp(): AppInfo? {
    if (isSearching) return apps.firstOrNull()

    return when (activeHomeSuggestionTab()) {
        // New/updated apps are informational, and pinned apps are opened deliberately; neither is
        // a keyboard submit target, so Done can't open them by accident.
        AppSuggestionTabType.NEW_UPDATED, AppSuggestionTabType.PINNED -> null
        AppSuggestionTabType.RECENTS -> pinnedAndRecentApps.firstOrNull() ?: apps.firstOrNull()
        AppSuggestionTabType.MOST_USED ->
            mostUsedApps.firstOrNull() ?: pinnedAndRecentApps.firstOrNull() ?: apps.firstOrNull()
        null -> null
    }
}

internal fun AppsSectionParams.isNonSubmittableSuggestionsTab(): Boolean =
    !isSearching &&
        activeHomeSuggestionTab().let {
            it == AppSuggestionTabType.NEW_UPDATED || it == AppSuggestionTabType.PINNED
        }

private fun AppsSectionParams.activeHomeSuggestionTab(): AppSuggestionTabType? {
    if (isSearching) return null

    val visibleTabs =
        buildList {
            if (AppSuggestionTabType.NEW_UPDATED in enabledSuggestionTabs) {
                add(AppSuggestionTabType.NEW_UPDATED)
            }
            val hasPinnedGridItems =
                pinnedApps.isNotEmpty() || pinnedGridAppShortcuts.isNotEmpty() || appFolders.any { !it.inWidgetsPanel }
            if (hasPinnedGridItems && AppSuggestionTabType.PINNED in enabledSuggestionTabs) {
                add(AppSuggestionTabType.PINNED)
            }
            if (AppSuggestionTabType.RECENTS in enabledSuggestionTabs) {
                add(AppSuggestionTabType.RECENTS)
            }
            if (AppSuggestionTabType.MOST_USED in enabledSuggestionTabs) {
                add(AppSuggestionTabType.MOST_USED)
            }
        }
    return selectedSuggestionTab.takeIf { it in visibleTabs }
        ?: visibleTabs.firstOrNull { it == AppSuggestionTabType.RECENTS }
        ?: visibleTabs.firstOrNull()
}

internal fun buildSuffixSearchTargetAliases(
    enabledTargets: List<SearchTarget>,
    shortcutCodes: Map<String, String>,
    shortcutEnabled: Map<String, Boolean>,
): Map<String, SearchTarget> {
    if (enabledTargets.isEmpty()) return emptyMap()
    val aliases = HashMap<String, SearchTarget>(enabledTargets.size * 2)
    for (i in enabledTargets.indices) {
        val target = enabledTargets[i]
        val targetId = target.getId()
        if (shortcutEnabled[targetId] != true) continue
        val raw = shortcutCodes[targetId]
        if (raw.isNullOrEmpty()) continue
        val codes = splitAliasCodes(raw)
        for (j in codes.indices) aliases[codes[j]] = target
    }
    return aliases
}

internal fun detectSuffixSearchTargetAlias(
    query: String,
    enabledTargets: List<SearchTarget>,
    shortcutCodes: Map<String, String>,
    shortcutEnabled: Map<String, Boolean>,
    requireTrailingSpace: Boolean,
): Pair<String, SearchTarget>? {
    if (query.isBlank()) return null
    val aliases = buildSuffixSearchTargetAliases(enabledTargets, shortcutCodes, shortcutEnabled)
    return detectSuffixSearchTargetAlias(query, aliases, requireTrailingSpace)
}

internal fun detectSuffixSearchTargetAlias(
    query: String,
    aliases: Map<String, SearchTarget>,
    requireTrailingSpace: Boolean,
): Pair<String, SearchTarget>? {
    if (query.isBlank() || aliases.isEmpty()) return null
    val match =
        AliasParser.detectSuffixAlias(
            query = query,
            aliases = aliases,
            requireTrailingSpace = requireTrailingSpace,
        ) ?: return null
    return match.queryWithoutAlias to match.target
}

data class FilesSectionParams(
    val files: List<DeviceFile>,
    val hasPermission: Boolean,
    val isExpanded: Boolean,
    val pinnedFileUris: Set<String>,
    val onFileClick: (DeviceFile) -> Unit,
    val onOpenFolder: (DeviceFile) -> Unit,
    val onRequestPermission: () -> Unit,
    val onTogglePin: (DeviceFile) -> Unit,
    val onMovePinned: (DeviceFile, Boolean) -> Unit = { _, _ -> },
    val onExclude: (DeviceFile) -> Unit,
    val onExcludeExtension: (DeviceFile) -> Unit,
    val onAliasFileTypeFilterChange: (FileType?) -> Unit = {},
    val onNicknameClick: (DeviceFile) -> Unit,
    val onTriggerClick: (DeviceFile) -> Unit,
    val getFileNickname: (String) -> String?,
    val getFileTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    val showAllResults: Boolean,
    val showExpandControls: Boolean,
    val onExpandClick: () -> Unit,
    val expandedCardMaxHeight: Dp =
        SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
    val permissionDisabledCard:
        (
        @Composable (
            title: String,
            message: String,
            actionLabel: String,
            onActionClick: () -> Unit,
        ) -> Unit
        ),
    val showWallpaperBackground: Boolean,
    val predictedTarget: PredictedSubmitTarget? = null,
)

data class SettingsSectionParams(
    val settings: List<DeviceSetting>,
    val appSettings: List<AppSettingResult>,
    val isExpanded: Boolean,
    val pinnedSettingIds: Set<String>,
    val onSettingClick: (DeviceSetting) -> Unit,
    val onAppSettingClick: (AppSettingResult) -> Unit,
    val onAppSettingToggle: (AppSettingResult, Boolean) -> Unit,
    val onAppSettingWebSuggestionsCountChange: (Int) -> Unit,
    val isAppSettingToggleChecked: (AppSettingResult) -> Boolean,
    val appSettingWebSuggestionsCount: Int,
    val appSettingAppGridColumns: AppColumns,
    val onAppSettingAppGridColumnsChange: (AppColumns) -> Unit,
    val appSettingAppResultRowCount: Int,
    val onAppSettingAppResultRowCountChange: (Int) -> Unit,
    val onTogglePin: (DeviceSetting) -> Unit,
    val onMovePinned: (DeviceSetting, Boolean) -> Unit = { _, _ -> },
    val onExclude: (DeviceSetting) -> Unit,
    val onNicknameClick: (DeviceSetting) -> Unit,
    val onTriggerClick: (DeviceSetting) -> Unit,
    val getSettingNickname: (String) -> String?,
    val getSettingTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    val showAllResults: Boolean,
    val showExpandControls: Boolean,
    val onExpandClick: () -> Unit,
    val onAppSettingExpandClick: () -> Unit,
    val expandedCardMaxHeight: Dp =
        SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
    val showWallpaperBackground: Boolean,
    val predictedTarget: PredictedSubmitTarget? = null,
)

data class AppShortcutsSectionParams(
    val shortcuts: List<StaticShortcut>,
    val isExpanded: Boolean,
    val pinnedShortcutIds: Set<String>,
    val excludedShortcutIds: Set<String>,
    val onShortcutClick: (StaticShortcut) -> Unit,
    val onTogglePin: (StaticShortcut) -> Unit,
    val onMovePinned: (StaticShortcut, Boolean) -> Unit = { _, _ -> },
    val onDisable: (StaticShortcut) -> Unit,
    val onDisableAllForApp: (StaticShortcut) -> Unit,
    val onAppInfoClick: (StaticShortcut) -> Unit,
    val onNicknameClick: (StaticShortcut) -> Unit,
    val onTriggerClick: (StaticShortcut) -> Unit,
    val onEditCustomShortcut: (StaticShortcut) -> Unit,
    val onEditShortcutIcon: (StaticShortcut) -> Unit,
    val getShortcutNickname: (String) -> String?,
    val getShortcutTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    /** Called with a trigger matcher when no loaded item matched; true when it handled the query. */
    val onUnavailableShortcutTrigger: ((com.tk.quicksearch.search.data.preferences.ResultTrigger) -> Boolean) -> Boolean = { false },
    val showAllResults: Boolean,
    val showExpandControls: Boolean,
    val onExpandClick: () -> Unit,
    val expandedCardMaxHeight: Dp =
        SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
    val iconPackPackage: String?,
    val showWallpaperBackground: Boolean,
    val predictedTarget: PredictedSubmitTarget? = null,
)

data class ContactsSectionParams(
    val contacts: List<ContactInfo>,
    val hasPermission: Boolean,
    val isExpanded: Boolean,
    val primaryContactButton: ContactButtonAction?,
    val secondaryContactButton: ContactButtonAction?,
    val pinnedContactIds: Set<Long>,
    val onContactClick: (ContactInfo) -> Unit,
    val onShowContactMethods: (ContactInfo) -> Unit,
    val onCallContact: (ContactInfo) -> Unit,
    val onSmsContact: (ContactInfo) -> Unit,
    val onContactMethodClick: (ContactInfo, com.tk.quicksearch.search.models.ContactMethod) -> Unit,
    val onTogglePin: (ContactInfo) -> Unit,
    val onMovePinned: (ContactInfo, Boolean) -> Unit = { _, _ -> },
    /** Saves the order of the Home pinned contacts grid after a drag. */
    val onReorderPinned: (List<ContactInfo>) -> Unit = {},
    /** Shows Home pinned contacts as a grid of tiles instead of full rows. */
    val compactPinnedGrid: Boolean = true,
    /** Shows names under the tiles of the Home pinned contacts grid. */
    val compactPinnedGridLabels: Boolean = true,
    val onExclude: (ContactInfo) -> Unit,
    val onNicknameClick: (ContactInfo) -> Unit,
    val onTriggerClick: (ContactInfo) -> Unit,
    val getContactNickname: (Long) -> String?,
    val getContactTrigger: (Long) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    val getContactActionTrigger: (Long, com.tk.quicksearch.search.contacts.models.ContactCardAction) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    val getPrimaryContactCardAction: (Long) -> com.tk.quicksearch.search.contacts.models.ContactCardAction?,
    val getSecondaryContactCardAction: (Long) -> com.tk.quicksearch.search.contacts.models.ContactCardAction?,
    val onPrimaryActionLongPress: (ContactInfo) -> Unit,
    val onSecondaryActionLongPress: (ContactInfo) -> Unit,
    val onCustomAction: (ContactInfo, com.tk.quicksearch.search.contacts.models.ContactCardAction) -> Unit,
    val showContactActionHint: Boolean = false,
    val onContactActionHintDismissed: () -> Unit = {},
    val onOpenAppSettings: () -> Unit,
    val showAllResults: Boolean,
    val showExpandControls: Boolean,
    val onExpandClick: () -> Unit,
    val expandedCardMaxHeight: Dp =
        SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
    val permissionDisabledCard:
        (
        @Composable (
            title: String,
            message: String,
            actionLabel: String,
            onActionClick: () -> Unit,
        ) -> Unit
        ),
    val showWallpaperBackground: Boolean,
    val predictedTarget: PredictedSubmitTarget? = null,
)

data class AppsSectionParams(
    val apps: List<AppInfo>,
    val allApps: List<AppInfo>,
    /**
     * Apps for the All Apps drawer: those hidden from suggestions or results stay listed, apps
     * hidden from the drawer itself don't, and non-launchable ones appear when enabled.
     */
    val allAppsDrawerApps: List<AppInfo>,
    val pinnedAndRecentApps: List<AppInfo>,
    /** Recents for the keyboard-open grid, available even with app suggestions off. */
    val keyboardRecentApps: List<AppInfo> = emptyList(),
    val pinnedApps: List<AppInfo>,
    val newOrUpdatedApps: List<AppInfo>,
    val mostUsedApps: List<AppInfo>,
    val appShortcuts: List<StaticShortcut>,
    val isSearching: Boolean,
    /** Only decides whether the All Apps drawer offers the Usage sort. */
    val hasUsagePermission: Boolean,
    val selectedSuggestionTab: AppSuggestionTabType,
    val enabledSuggestionTabs: Set<AppSuggestionTabType>,
    val onSuggestionTabSelected: (AppSuggestionTabType) -> Unit,
    val hasAppResults: Boolean,
    val hasPinnedGridItemsBesidesApps: Boolean = false,
    val showAllAppsButton: Boolean,
    val pinnedPackageNames: Set<String>,
    val disabledAppShortcutIds: Set<String>,
    val onAppClick: (AppInfo) -> Unit,
    val onAppShortcutClick: (StaticShortcut) -> Unit,
    val onAppInfoClick: (AppInfo) -> Unit,
    val onUninstallClick: (AppInfo) -> Unit,
    val onHideApp: (AppInfo) -> Unit,
    val onDisableAppShortcut: (StaticShortcut) -> Unit = {},
    val onPinApp: (AppInfo) -> Unit,
    val onUnpinApp: (AppInfo) -> Unit,
    val onReorderPinnedApps: (List<AppInfo>) -> Unit,
    val onNicknameClick: (AppInfo) -> Unit,
    val onTriggerClick: (AppInfo) -> Unit,
    val onOpenInSplitScreen: (AppInfo) -> Unit,
    val getAppNickname: (String) -> String?,
    val getAppTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    val rowCount: Int,
    val appColumns: AppColumns,
    val appIconSizeStep: Int = com.tk.quicksearch.search.data.preferences.UiPreferences.DEFAULT_APP_ICON_SIZE_STEP,
    val iconPackPackage: String?,
    val appIconShape: AppIconShape,
    val themedIconsEnabled: Boolean = true,
    val showAppLabels: Boolean,
    val oneHandedMode: Boolean,
    val isInitializing: Boolean,
    val startupPhase: StartupPhase,
    val isOverlayPresentation: Boolean,
    val predictedTarget: PredictedSubmitTarget? = null,
    val suppressTopResultIndicator: Boolean = false,
    val showWallpaperBackground: Boolean = false,
    val notificationDotsEnabled: Boolean = false,
    val notificationCountsEnabled: Boolean = false,
    val nudge: Nudge? = null,
    val onNudgeClick: (Nudge) -> Unit = {},
    val onNudgeDismiss: (Nudge) -> Unit = {},
    val onNudgeShown: (Nudge) -> Unit = {},
    val onGridAppeared: (() -> Unit)? = null,
    val suppressSuggestionsEnterAnimation: Boolean = false,
    val pinnedGridAppShortcuts: List<StaticShortcut> = emptyList(),
    val pinnedAppGridOrder: List<String> = emptyList(),
    val onReorderPinnedAppGrid: (List<String>, List<AppInfo>, List<StaticShortcut>) -> Unit =
        { _, _, _ -> },
    val pinnedGridShortcutActions: com.tk.quicksearch.search.apps.AppGridShortcutActions? = null,
    val appFolders: List<com.tk.quicksearch.search.folders.AppFolder> = emptyList(),
    val appFolderActions: com.tk.quicksearch.search.folders.AppGridFolderActions? = null,
)

data class CalendarSectionParams(
    val events: List<CalendarEventInfo>,
    val hasPermission: Boolean,
    val isExpanded: Boolean,
    val pinnedEventIds: Set<Long>,
    val excludedEventIds: Set<Long>,
    val onEventClick: (CalendarEventInfo) -> Unit,
    val onRequestPermission: () -> Unit,
    val onTogglePin: (CalendarEventInfo) -> Unit,
    val onMovePinned: (CalendarEventInfo, Boolean) -> Unit = { _, _ -> },
    val onExclude: (CalendarEventInfo) -> Unit,
    val onInclude: (CalendarEventInfo) -> Unit,
    val onNicknameClick: (CalendarEventInfo) -> Unit,
    val onArchiveTodayEvent: (CalendarEventInfo) -> Unit,
    val onUndoArchiveTodayEvent: (CalendarEventInfo) -> Unit,
    val getEventNickname: (Long) -> String?,
    val showAllResults: Boolean,
    val showExpandControls: Boolean,
    val onExpandClick: () -> Unit,
    val expandedCardMaxHeight: Dp = SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
    val permissionDisabledCard:
        (
        @Composable (
            title: String,
            message: String,
            actionLabel: String,
            onActionClick: () -> Unit,
        ) -> Unit
        ),
    val showWallpaperBackground: Boolean,
    val predictedTarget: PredictedSubmitTarget? = null,
)

data class NotesSectionParams(
    val pinnedNoteIds: Set<Long>,
    val onNoteClick: (NoteInfo) -> Unit,
    val onTogglePin: (NoteInfo) -> Unit,
    val onMovePinned: (NoteInfo, Boolean) -> Unit = { _, _ -> },
    val onDelete: (NoteInfo) -> Unit,
    val onTriggerClick: (NoteInfo) -> Unit,
    val getNoteTrigger: (Long) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
    val showExpandControls: Boolean,
    val onExpandClick: () -> Unit,
    val showWallpaperBackground: Boolean,
    val predictedTarget: PredictedSubmitTarget? = null,
    val expandedCardMaxHeight: Dp = SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
)

/** Reminder callbacks supplied by the route; defaults keep other callers compiling. */
data class ReminderSectionActions(
    val onPin: (ReminderInfo) -> Unit = {},
    val onUnpin: (ReminderInfo) -> Unit = {},
    val onMovePinned: (ReminderInfo, Boolean) -> Unit = { _, _ -> },
    val onMarkDone: (ReminderInfo) -> Unit = {},
    val onDelete: (ReminderInfo) -> Unit = {},
)

data class RemindersSectionParams(
    val pinnedReminderIds: Set<Long>,
    val onReminderClick: (ReminderInfo) -> Unit,
    val onTogglePin: (ReminderInfo) -> Unit,
    val onMovePinned: (ReminderInfo, Boolean) -> Unit = { _, _ -> },
    val onMarkDone: (ReminderInfo) -> Unit,
    val onDelete: (ReminderInfo) -> Unit = {},
    val showExpandControls: Boolean,
    val onExpandClick: () -> Unit,
    val showWallpaperBackground: Boolean,
    val predictedTarget: PredictedSubmitTarget? = null,
    val expandedCardMaxHeight: Dp = SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
)

/**
 * True when every character could belong to a calculator expression: digits, whitespace, or one of
 * the operators the number keyboard offers. Deliberately stricter than "contains no letters" so
 * punctuation that only shows up in non-arithmetic queries (a time's colon, a URL's slash-slash)
 * does not offer the number keyboard. The query must contain a digit, so symbols alone such as a
 * lone comma do not offer it either.
 */
internal fun String.isCalculatorStyleQuery(): Boolean =
        any { it.isDigit() } && all { it.isDigit() || it.isWhitespace() || it in CALCULATOR_QUERY_CHARS }

internal const val CALCULATOR_QUERY_CHARS = "+-*/×÷()[].,%^"

internal fun String.isPhoneNumberQuery(): Boolean {
    val digits = if (startsWith('+')) drop(1) else this
    return digits.length >= 3 && digits.all(Char::isDigit)
}
