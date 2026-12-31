package com.tk.quicksearch.search.searchScreen

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.tk.quicksearch.shared.ui.theme.AppColors
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Color
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCardStyleOverrides
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.compactBottomDivider
import com.tk.quicksearch.search.searchScreen.shared.compactEdgeToEdge
import com.tk.quicksearch.search.searchScreen.shared.resultCardInnerCorner
import com.tk.quicksearch.search.searchScreen.shared.resultCardOuterCorner
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.AppSettingResultRow
import com.tk.quicksearch.search.appShortcuts.AppShortcutRow
import com.tk.quicksearch.search.apps.AppGridView
import com.tk.quicksearch.search.apps.AppItemDropdownMenu
import com.tk.quicksearch.search.apps.notificationDots.AppNotificationBadge
import com.tk.quicksearch.search.apps.notificationDots.rememberNotificationBadges
import com.tk.quicksearch.search.apps.rememberAppIcon
import com.tk.quicksearch.search.calendar.CalendarEventRow
import com.tk.quicksearch.search.common.AddToHomeHandler
import com.tk.quicksearch.search.contacts.components.ContactResultRow
import com.tk.quicksearch.search.contacts.models.ContactButtonAction
import com.tk.quicksearch.search.core.SectionRenderParams
import com.tk.quicksearch.search.data.appShortcutRepository.isShortcutDisabled
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.deviceSettings.SettingResultRow
import com.tk.quicksearch.search.files.FileResultRow
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.reminders.ReminderRow
import com.tk.quicksearch.search.bookmarks.BookmarkRow
import com.tk.quicksearch.search.bookmarks.LocalBookmarksSectionParams
import com.tk.quicksearch.search.notes.NoteRow
import com.tk.quicksearch.search.other.OtherSearchItemId
import com.tk.quicksearch.search.other.OtherSearchItemAction
import com.tk.quicksearch.search.other.OtherSearchItemActionHandler
import com.tk.quicksearch.search.other.NotificationSummaryResultRow
import com.tk.quicksearch.search.other.OtherSearchItemRegistry
import com.tk.quicksearch.search.other.ScreenTimeResultCard
import com.tk.quicksearch.search.pm.LocalPMOpener
import com.tk.quicksearch.search.pm.PMRow
import com.tk.quicksearch.search.core.ScreenTimeState
import com.tk.quicksearch.search.searchScreen.components.predictedSubmitHighlight
import com.tk.quicksearch.search.searchScreen.components.topPredictedRowContainer
import com.tk.quicksearch.search.searchScreen.components.resultRowVerticalPadding
import com.tk.quicksearch.search.searchScreen.components.rememberQueryHighlightedText
import com.tk.quicksearch.search.searchScreen.shared.LocalCardlessStackSpacing
import com.tk.quicksearch.search.searchScreen.shared.CompactResultRowInset
import com.tk.quicksearch.search.searchScreen.shared.LocalCompactLayoutEnabled
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCard
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCardDefaults
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.LocalHomeTextColorOverride
import com.tk.quicksearch.shared.ui.theme.LocalImageBackgroundIsDark

@Composable
internal fun TopMatchesSection(
    matches: List<TopMatchItem>,
    params: SectionRenderParams,
    showWallpaperBackground: Boolean,
    showTopResultIndicator: Boolean,
    showHeader: Boolean = true,
    selectedMatchIndex: Int? = null,
    reverseOrder: Boolean = false,
    showLeadingDivider: Boolean = false,
    screenTimeState: ScreenTimeState,
    pinnedNonAppItemOrder: List<String>,
    iconPackPackage: String?,
    onOtherSearchItemAction: OtherSearchItemActionHandler,
    modifier: Modifier = Modifier,
) {
    val cardLayoutEnabled = !LocalCompactLayoutEnabled.current
    val highlightedMatch = selectedMatchIndex?.let(matches::getOrNull) ?: matches.firstOrNull()
    val displayedMatches = if (reverseOrder) matches.asReversed() else matches
    // With cards on, consecutive result rows form one segmented group: tiles 2dp apart with large
    // outer and small inner corners. The app grid is one of those tiles; the Screen Time card stays
    // a separate card.
    val segmented = cardLayoutEnabled
    val segmentPositions = remember(displayedMatches) { topMatchSegmentPositions(displayedMatches) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = if (segmented) Arrangement.Top else Arrangement.spacedBy(DesignTokens.SpacingXSmall),
    ) {
        // Bottom-aligned results can stack Top Matches under the app grid, which ends without a
        // divider. Flat cards above already end in one, so only the grid needs this.
        if (!cardLayoutEnabled && showLeadingDivider) {
            TopMatchesBoundaryDivider(showWallpaperBackground)
        }
        CompositionLocalProvider(LocalCardlessStackSpacing provides DesignTokens.SpacingXSmall) {
            if (showHeader) {
                val headerModifier =
                    if (cardLayoutEnabled) Modifier else Modifier.compactBottomDivider(showWallpaperBackground)
                // The title's own divider sits closer to it (half of this stack's spacing) than the one
                // above (half of the results stack's, or a full gap to the leading divider). Shift the
                // flat header's padding by the difference so the title is centered between the two.
                val centeringShift =
                    if (cardLayoutEnabled) {
                        0.dp
                    } else {
                        val gapAbove = if (showLeadingDivider) DesignTokens.SpacingXSmall else DesignTokens.SpacingMedium / 2
                        (gapAbove - DesignTokens.SpacingXSmall / 2) / 2
                    }
                TopMatchesHeader(modifier = headerModifier, centeringShift = centeringShift)
            }

            displayedMatches.forEachIndexed { index, item ->
                key(item.stableKey()) {
                    val isTopPredicted = showTopResultIndicator && item == highlightedMatch
                    val segment = segmentPositions[index]
                    val topGap =
                        when {
                            !segmented -> 0.dp
                            index == 0 -> if (showHeader) DesignTokens.SpacingXSmall else 0.dp
                            segment != null && segment.first > 0 -> DesignTokens.SegmentedListGap
                            else -> DesignTokens.SpacingXSmall
                        }
                    if (topGap > 0.dp) Spacer(modifier = Modifier.height(topGap))
                    if (item is TopMatchItem.AppGrid && segmented) {
                        // The predicted app is marked inside the grid, so the tile has no highlight.
                        SearchResultCard(
                            modifier = Modifier.fillMaxWidth(),
                            showWallpaperBackground = showWallpaperBackground,
                            styleOverrides = segmentStyle(segment),
                        ) {
                            Box(
                                modifier =
                                    Modifier.padding(DesignTokens.SpacingSmall),
                            ) {
                                // The labels sit on the card, not on the wallpaper.
                                CompositionLocalProvider(
                                    LocalImageBackgroundIsDark provides null,
                                    LocalHomeTextColorOverride provides null,
                                ) {
                                    TopMatchAppGrid(
                                        apps = item.apps,
                                        params = params.appsParams,
                                        isPredicted = isTopPredicted,
                                        showWallpaperBackground = false,
                                    )
                                }
                            }
                        }
                    } else if (item is TopMatchItem.AppGrid) {
                        // Flat rows end in a divider; keep the icons as far off it as the regular app
                        // grid sits below the section above it (half the results stack spacing).
                        val gridTopPadding =
                            if (item != displayedMatches.first()) {
                                (DesignTokens.SpacingMedium - DesignTokens.SpacingXSmall) / 2
                            } else {
                                0.dp
                            }
                        // Flat cards end in their own divider, the app grid doesn't. Close it off before
                        // the next match or, when not bottom-aligned, before the regular results, with
                        // the same gap below the icons as above them.
                        val gridDivider =
                            if (item != displayedMatches.last() || !reverseOrder) {
                                Modifier.compactBottomDivider(showWallpaperBackground)
                                    .padding(bottom = (DesignTokens.SpacingMedium - DesignTokens.SpacingXSmall) / 2)
                            } else {
                                Modifier
                            }
                        Box(modifier = Modifier.fillMaxWidth().then(gridDivider).padding(top = gridTopPadding)) {
                            TopMatchAppGrid(
                                apps = item.apps,
                                params = params.appsParams,
                                isPredicted = isTopPredicted,
                                showWallpaperBackground = showWallpaperBackground,
                            )
                        }
                    } else if (item.isScreenTime()) {
                        ScreenTimeResultCard(
                            state = screenTimeState,
                            isPinned =
                                OtherSearchItemRegistry.isPinned(
                                    OtherSearchItemId.SCREEN_TIME,
                                    pinnedNonAppItemOrder,
                                ),
                            showWallpaperBackground = showWallpaperBackground,
                            iconPackPackage = iconPackPackage,
                            onTogglePin = { onOtherSearchItemAction(OtherSearchItemId.SCREEN_TIME, OtherSearchItemAction.TOGGLE_PIN) },
                            onHide = { onOtherSearchItemAction(OtherSearchItemId.SCREEN_TIME, OtherSearchItemAction.HIDE) },
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .predictedSubmitHighlight(
                                        isPredicted = isTopPredicted,
                                        shape = SearchResultCardDefaults.shape,
                                        opaqueCardTopResultBorder = true,
                                    ),
                        )
                    } else {
                        val styleOverrides = if (segmented) segmentStyle(segment) else SearchResultCardStyleOverrides()
                        SearchResultCard(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .predictedSubmitHighlight(
                                        isPredicted = isTopPredicted,
                                        shape = styleOverrides.shape ?: SearchResultCardDefaults.shape,
                                        opaqueCardTopResultBorder = true,
                                    ),
                            showWallpaperBackground = showWallpaperBackground,
                            styleOverrides = styleOverrides,
                        ) {
                            Column(
                                modifier =
                                    Modifier.padding(
                                        horizontal = DesignTokens.SpacingLarge,
                                        vertical =
                                            if (cardLayoutEnabled) DesignTokens.SpacingXSmall else CompactResultRowInset,
                                    ),
                            ) {
                                TopMatchRow(
                                    item = item,
                                    params = params,
                                    isPredicted = false,
                                    onHideNotificationSummary = {
                                        onOtherSearchItemAction(
                                            OtherSearchItemId.NOTIFICATION_SUMMARY,
                                            OtherSearchItemAction.HIDE,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val NoSegmentBorder = BorderStroke(0.dp, Color.Transparent)

/** Tile at [segment] (index, count). Tiles are set apart by their gap, so they drop the wallpaper outline. */
@Composable
internal fun segmentStyle(segment: Pair<Int, Int>?): SearchResultCardStyleOverrides =
    SearchResultCardStyleOverrides(
        shape =
            segment?.let { (index, count) ->
                AppShapes.segment(index, count, resultCardInnerCorner(), resultCardOuterCorner())
            } ?: SearchResultCardDefaults.shape,
        border = NoSegmentBorder,
    )

/** Screen Time is a card of its own; every other match is a row. */
private fun TopMatchItem.isScreenTime(): Boolean =
    this is TopMatchItem.Other && itemId == OtherSearchItemId.SCREEN_TIME

/**
 * Position of each match within its run of consecutive result rows as (index, count), or null for
 * other cards, which aren't part of a segmented group.
 */
private fun topMatchSegmentPositions(matches: List<TopMatchItem>): List<Pair<Int, Int>?> {
    fun isRow(item: TopMatchItem) = !item.isScreenTime()
    val positions = MutableList<Pair<Int, Int>?>(matches.size) { null }
    var start = 0
    while (start < matches.size) {
        if (!isRow(matches[start])) {
            start++
            continue
        }
        var end = start
        while (end + 1 < matches.size && isRow(matches[end + 1])) end++
        val count = end - start + 1
        for (i in start..end) positions[i] = (i - start) to count
        start = end + 1
    }
    return positions
}

/** Full-width divider between Top Matches and the regular results (card layout off). */
@Composable
private fun TopMatchesBoundaryDivider(showWallpaperBackground: Boolean) {
    HorizontalDivider(
        modifier = Modifier.compactEdgeToEdge(),
        color = SearchResultCardDefaults.dividerColor(showWallpaperBackground),
    )
}

@Composable
private fun TopMatchesHeader(modifier: Modifier, centeringShift: Dp) {
    Row(
        modifier =
            modifier.padding(
                start = DesignTokens.SpacingMedium,
                top = DesignTokens.SpacingXSmall - centeringShift,
                end = DesignTokens.SpacingLarge,
                bottom = DesignTokens.SpacingXSmall + centeringShift,
            ),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = MaterialSymbols.AutoAwesome,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = AppColors.ContentNearOpaqueAlpha),
            modifier = Modifier.size(DesignTokens.ButtonIconSizeExtraSmall),
        )
        Text(
            text = stringResource(R.string.top_matches_title),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
    }
}

internal fun openTopMatch(
    item: TopMatchItem,
    params: SectionRenderParams,
): Boolean? {
    when (item) {
        is TopMatchItem.App -> params.appsParams?.onAppClick?.invoke(item.app) ?: return null
        is TopMatchItem.AppGrid -> {
            val app = item.apps.firstOrNull() ?: return null
            val onAppClick = params.appsParams?.onAppClick ?: return null
            onAppClick(app)
        }
        is TopMatchItem.AppShortcut ->
            params.appShortcutsParams?.onShortcutClick?.invoke(item.shortcut) ?: return null
        is TopMatchItem.Contact -> {
            if (item.contact.hasContactMethods) {
                params.contactsParams.onShowContactMethods(item.contact)
            } else {
                params.contactsParams.onContactClick(item.contact)
            }
        }
        is TopMatchItem.File -> params.filesParams.onFileClick(item.file)
        is TopMatchItem.Setting -> params.settingsParams?.onSettingClick?.invoke(item.setting) ?: return null
        is TopMatchItem.AppSetting -> {
            val settingsParams = params.settingsParams ?: return null
            if (item.setting.isToggleAction) {
                val currentValue = settingsParams.isAppSettingToggleChecked(item.setting)
                settingsParams.onAppSettingToggle(item.setting, !currentValue)
                return true
            } else {
                settingsParams.onAppSettingClick(item.setting)
            }
        }
        is TopMatchItem.Calendar ->
            params.calendarParams?.onEventClick?.invoke(item.event) ?: return null
        is TopMatchItem.Reminder ->
            params.remindersParams?.onReminderClick?.invoke(item.reminder) ?: return null
        is TopMatchItem.Note -> params.notesParams?.onNoteClick?.invoke(item.note) ?: return null
        is TopMatchItem.Bookmark ->
            params.bookmarksParams?.onBookmarkClick?.invoke(item.bookmark) ?: return null
        is TopMatchItem.Noted -> params.notedParams?.onItemClick?.invoke(item.item) ?: return null
        is TopMatchItem.PM -> params.onPMItemClick?.invoke(item.item) ?: return null
        is TopMatchItem.Other -> {
            if (item.itemId == OtherSearchItemId.NOTIFICATION_SUMMARY) params.onNotificationSummaryClick?.invoke()
            return true
        }
    }
    return false
}

@Composable
internal fun TopMatchRow(
    item: TopMatchItem,
    params: SectionRenderParams,
    isPredicted: Boolean,
    onHideNotificationSummary: () -> Unit = {},
) {
    when (item) {
        is TopMatchItem.App -> TopMatchAppRow(
            app = item.app,
            params = params.appsParams,
            isPredicted = isPredicted,
        )

        is TopMatchItem.AppGrid -> Unit

        is TopMatchItem.AppShortcut -> params.appShortcutsParams?.let { appShortcutsParams ->
            val id = shortcutKey(item.shortcut)
            AppShortcutRow(
                shortcut = item.shortcut,
                isPinned = appShortcutsParams.pinnedShortcutIds.contains(id),
                hasNickname = !appShortcutsParams.getShortcutNickname(id).isNullOrBlank(),
                hasTrigger = appShortcutsParams.getShortcutTrigger(id)?.word?.isNotBlank() == true,
                onShortcutClick = appShortcutsParams.onShortcutClick,
                onTogglePin = appShortcutsParams.onTogglePin,
                onDisable = appShortcutsParams.onDisable,
                onDisableAllForApp = appShortcutsParams.onDisableAllForApp,
                onAppInfoClick = appShortcutsParams.onAppInfoClick,
                onNicknameClick = appShortcutsParams.onNicknameClick,
                onTriggerClick = appShortcutsParams.onTriggerClick,
                onEditCustomShortcut = appShortcutsParams.onEditCustomShortcut,
                onEditShortcutIcon = appShortcutsParams.onEditShortcutIcon,
                iconPackPackage = appShortcutsParams.iconPackPackage,
                isPredicted = isPredicted,
            )
        }

        is TopMatchItem.Contact -> ContactResultRow(
            contactInfo = item.contact,
            primaryContactButton = params.contactsParams.primaryContactButton ?: ContactButtonAction.CALL,
            secondaryContactButton = params.contactsParams.secondaryContactButton ?: ContactButtonAction.SMS,
            primaryAction = params.contactsParams.getPrimaryContactCardAction(item.contact.contactId),
            secondaryAction = params.contactsParams.getSecondaryContactCardAction(item.contact.contactId),
            onContactClick = params.contactsParams.onContactClick,
            onShowContactMethods = params.contactsParams.onShowContactMethods,
            onCallContact = params.contactsParams.onCallContact,
            onSmsContact = params.contactsParams.onSmsContact,
            onContactMethodClick = { method -> params.contactsParams.onContactMethodClick(item.contact, method) },
            isPinned = params.contactsParams.pinnedContactIds.contains(item.contact.contactId),
            onTogglePin = params.contactsParams.onTogglePin,
            onExclude = params.contactsParams.onExclude,
            onNicknameClick = params.contactsParams.onNicknameClick,
            hasNickname = !params.contactsParams.getContactNickname(item.contact.contactId).isNullOrBlank(),
            onTriggerClick = params.contactsParams.onTriggerClick,
            hasTrigger = params.contactsParams.getContactTrigger(item.contact.contactId)?.word?.isNotBlank() == true,
            onPrimaryActionLongPress = params.contactsParams.onPrimaryActionLongPress,
            onSecondaryActionLongPress = params.contactsParams.onSecondaryActionLongPress,
            onCustomAction = params.contactsParams.onCustomAction,
            isPredicted = isPredicted,
        )

        is TopMatchItem.File -> FileResultRow(
            deviceFile = item.file,
            onClick = params.filesParams.onFileClick,
            onOpenFolder = params.filesParams.onOpenFolder,
            isPinned = params.filesParams.pinnedFileUris.contains(item.file.uri.toString()),
            onTogglePin = params.filesParams.onTogglePin,
            onExclude = params.filesParams.onExclude,
            onExcludeExtension = params.filesParams.onExcludeExtension,
            onNicknameClick = params.filesParams.onNicknameClick,
            hasNickname = !params.filesParams.getFileNickname(item.file.uri.toString()).isNullOrBlank(),
            onTriggerClick = params.filesParams.onTriggerClick,
            hasTrigger = params.filesParams.getFileTrigger(item.file.uri.toString())?.word?.isNotBlank() == true,
            isPredicted = isPredicted,
        )

        is TopMatchItem.Setting -> params.settingsParams?.let { settingsParams ->
            SettingResultRow(
                shortcut = item.setting,
                isPinned = settingsParams.pinnedSettingIds.contains(item.setting.id),
                onClick = settingsParams.onSettingClick,
                onTogglePin = settingsParams.onTogglePin,
                onExclude = settingsParams.onExclude,
                onNicknameClick = settingsParams.onNicknameClick,
                hasNickname = !settingsParams.getSettingNickname(item.setting.id).isNullOrBlank(),
                onTriggerClick = settingsParams.onTriggerClick,
                hasTrigger = settingsParams.getSettingTrigger(item.setting.id)?.word?.isNotBlank() == true,
                isPredicted = isPredicted,
            )
        }

        is TopMatchItem.AppSetting -> params.settingsParams?.let { settingsParams ->
            AppSettingResultRow(
                setting = item.setting,
                checked = settingsParams.isAppSettingToggleChecked(item.setting),
                onToggle = settingsParams.onAppSettingToggle,
                onWebSuggestionsCountChange = settingsParams.onAppSettingWebSuggestionsCountChange,
                onClick = settingsParams.onAppSettingClick,
                webSuggestionsCount = settingsParams.appSettingWebSuggestionsCount,
                appSettingAppGridColumns = settingsParams.appSettingAppGridColumns,
                onAppSettingAppGridColumnsChange = settingsParams.onAppSettingAppGridColumnsChange,
                appSettingAppResultRowCount = settingsParams.appSettingAppResultRowCount,
                onAppSettingAppResultRowCountChange = settingsParams.onAppSettingAppResultRowCountChange,
                isPredicted = isPredicted,
            )
        }

        is TopMatchItem.Calendar -> params.calendarParams?.let { calendarParams ->
            CalendarEventRow(
                event = item.event,
                isPinned = calendarParams.pinnedEventIds.contains(item.event.eventId),
                isExcluded = calendarParams.excludedEventIds.contains(item.event.eventId),
                hasNickname = !calendarParams.getEventNickname(item.event.eventId).isNullOrBlank(),
                onClick = calendarParams.onEventClick,
                onTogglePin = calendarParams.onTogglePin,
                onExclude = calendarParams.onExclude,
                onInclude = calendarParams.onInclude,
                onNicknameClick = calendarParams.onNicknameClick,
                isPredicted = isPredicted,
                onArchive = calendarParams.onArchiveTodayEvent,
            )
        }

        is TopMatchItem.Reminder -> params.remindersParams?.let { remindersParams ->
            ReminderRow(
                reminder = item.reminder,
                isPinned = remindersParams.pinnedReminderIds.contains(item.reminder.reminderId),
                onClick = remindersParams.onReminderClick,
                onTogglePin = remindersParams.onTogglePin,
                onMarkDone = remindersParams.onMarkDone,
                onDelete = remindersParams.onDelete,
                isPredicted = isPredicted,
            )
        }

        is TopMatchItem.Bookmark -> LocalBookmarksSectionParams.current?.let { bookmarksParams ->
            BookmarkRow(
                bookmark = item.bookmark,
                onClick = bookmarksParams.onBookmarkClick,
                isPredicted = isPredicted,
            )
        }

        is TopMatchItem.Noted -> com.tk.quicksearch.search.noted.LocalNotedSectionParams.current?.let { notedParams ->
            com.tk.quicksearch.search.noted.NotedRow(
                item = item.item,
                onClick = notedParams.onItemClick,
                iconPackPackage = notedParams.iconPackPackage,
                isPredicted = isPredicted,
                isPinned =
                    params.remindersParams?.pinnedReminderIds.orEmpty()
                        .contains(com.tk.quicksearch.search.noted.NotedGlanceTasks.reminderIdFor(item.item.id)),
                onTogglePin =
                    params.remindersParams?.let { remindersParams ->
                        com.tk.quicksearch.search.noted.NotedGlanceTasks.asPinnedReminder(item.item)?.let { reminder ->
                            { remindersParams.onTogglePin(reminder) }
                        }
                    },
            )
        }

        is TopMatchItem.PM -> LocalPMOpener.current?.let { open ->
            PMRow(item = item.item, onClick = { open(item.item) })
        }

        is TopMatchItem.Note -> params.notesParams?.let { notesParams ->
            NoteRow(
                note = item.note,
                isPinned = notesParams.pinnedNoteIds.contains(item.note.noteId),
                onClick = notesParams.onNoteClick,
                onTogglePin = notesParams.onTogglePin,
                onDelete = notesParams.onDelete,
                onTriggerClick = notesParams.onTriggerClick,
                hasTrigger = notesParams.getNoteTrigger(item.note.noteId)?.word?.isNotBlank() == true,
                isPredicted = isPredicted,
            )
        }

        is TopMatchItem.Other ->
            if (item.itemId == OtherSearchItemId.NOTIFICATION_SUMMARY) {
                NotificationSummaryResultRow(onHide = onHideNotificationSummary, isPredicted = isPredicted)
            }
    }
}

@Composable
private fun TopMatchAppGrid(
    apps: List<AppInfo>,
    params: AppsSectionParams?,
    isPredicted: Boolean,
    showWallpaperBackground: Boolean,
) {
    if (params == null || apps.isEmpty()) return
    AppGridView(
        apps = apps,
        allApps = apps,
        pinnedAndRecentApps = emptyList(),
        pinnedApps = emptyList(),
        newOrUpdatedApps = emptyList(),
        mostUsedApps = emptyList(),
        appShortcuts = params.appShortcuts,
        isSearching = true,
        selectedSuggestionTab = params.selectedSuggestionTab,
        enabledSuggestionTabs = params.enabledSuggestionTabs,
        onSuggestionTabSelected = params.onSuggestionTabSelected,
        showAllAppsButton = false,
        onAppClick = params.onAppClick,
        onAppShortcutClick = params.onAppShortcutClick,
        onAppInfoClick = params.onAppInfoClick,
        onUninstallClick = params.onUninstallClick,
        onHideApp = params.onHideApp,
        onDisableAppShortcut = params.onDisableAppShortcut,
        onPinApp = params.onPinApp,
        onUnpinApp = params.onUnpinApp,
        onReorderPinnedApps = params.onReorderPinnedApps,
        onNicknameClick = params.onNicknameClick,
        onTriggerClick = params.onTriggerClick,
        onOpenInSplitScreen = params.onOpenInSplitScreen,
        getAppNickname = params.getAppNickname,
        getAppTrigger = params.getAppTrigger,
        pinnedPackageNames = params.pinnedPackageNames,
        disabledShortcutIds = params.disabledAppShortcutIds,
        rowCount = params.rowCount,
        appColumns = params.appColumns,
        appIconSizeStep = params.appIconSizeStep,
        iconPackPackage = params.iconPackPackage,
        appIconShape = params.appIconShape,
        themedIconsEnabled = params.themedIconsEnabled,
        showAppLabels = params.showAppLabels,
        oneHandedMode = params.oneHandedMode,
        isOverlayPresentation = params.isOverlayPresentation,
        predictedTarget = if (isPredicted) params.predictedTarget else null,
        suppressTopResultIndicator = !isPredicted,
        showWallpaperBackground = showWallpaperBackground,
        notificationDotsEnabled = params.notificationDotsEnabled,
        notificationCountsEnabled = params.notificationCountsEnabled,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopMatchAppRow(
    app: AppInfo,
    params: AppsSectionParams?,
    isPredicted: Boolean,
) {
    if (params == null) return
    val notificationBadges = rememberNotificationBadges(params.notificationDotsEnabled, params.notificationCountsEnabled)
    val view = LocalView.current
    val context = LocalContext.current
    val addToHomeHandler = remember(context) { AddToHomeHandler(context) }
    var showOptions by remember { mutableStateOf(false) }
    val shortcuts =
        remember(params.appShortcuts, params.disabledAppShortcutIds, app.packageName) {
            params.appShortcuts.filter { shortcut ->
                shortcut.packageName == app.packageName &&
                    !isShortcutDisabled(shortcut, params.disabledAppShortcutIds)
            }
        }
    val iconResult =
        rememberAppIcon(
            packageName = app.packageName,
            iconPackPackage = params.iconPackPackage,
            userHandleId = app.userHandleId,
            forceCircularMask = params.appIconShape == com.tk.quicksearch.search.apps.AppIconShape.CIRCLE,
        )

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = APP_ROW_MIN_HEIGHT.dp)
                    .topPredictedRowContainer(isTopPredicted = isPredicted)
                    .combinedClickable(
                        role = Role.Button,
                        onClick = {
                            if (!showOptions) {
                                hapticConfirm(view)()
                                params.onAppClick(app)
                            }
                        },
                        onLongClickLabel = stringResource(R.string.desc_show_options),
                        onLongClick = if (app.isArchived) null else ({ showOptions = true }),
                    )
                    .padding(vertical = resultRowVerticalPadding(DesignTokens.SpacingMedium)),
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.padding(start = DesignTokens.SpacingXSmall).size(APP_ICON_SIZE.dp),
                contentAlignment = Alignment.Center,
            ) {
                iconResult.bitmap?.let { icon ->
                    androidx.compose.foundation.Image(
                        bitmap = icon,
                        contentDescription = null,
                        modifier = Modifier.size(APP_ICON_SIZE.dp),
                    )
                } ?: Icon(
                    imageVector = MaterialSymbols.Apps,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(DesignTokens.IconSize),
                )
                AppNotificationBadge(count = notificationBadges.countFor(app), showCount = notificationBadges.showCount)
            }

            Text(
                text = rememberQueryHighlightedText(app.appName),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        AppItemDropdownMenu(
            expanded = showOptions,
            onDismiss = { showOptions = false },
            isPinned = params.pinnedPackageNames.contains(app.launchCountKey()),
            showUninstall =
                !app.isSystemApp &&
                    app.packageName != context.packageName,
            hasNickname = !params.getAppNickname(app.launchCountKey()).isNullOrBlank(),
            hasTrigger = params.getAppTrigger(app.launchCountKey())?.word?.isNotBlank() == true,
            shortcuts = shortcuts,
            appInfo = app,
            iconPackPackage = params.iconPackPackage,
            appIconShape = params.appIconShape,
            onShortcutClick = params.onAppShortcutClick,
            onAppInfoClick = { params.onAppInfoClick(app) },
            onHideApp = { params.onHideApp(app) },
            onDisableShortcut = params.onDisableAppShortcut,
            onPinApp = { params.onPinApp(app) },
            onUnpinApp = { params.onUnpinApp(app) },
            onUninstallClick = { params.onUninstallClick(app) },
            onNicknameClick = { params.onNicknameClick(app) },
            onTriggerClick = { params.onTriggerClick(app) },
            onAddToHome = { addToHomeHandler.addAppToHome(app) },
            onOpenInSplitScreen = { params.onOpenInSplitScreen(app) },
            showSwipeGestures = false,
        )
    }
}
