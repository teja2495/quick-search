package com.tk.quicksearch.search.searchScreen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.tk.quicksearch.search.appShortcuts.AppShortcutRow
import com.tk.quicksearch.search.calendar.CalendarEventRow
import com.tk.quicksearch.search.core.PINNED_CONTACT_ITEM_KEY_PREFIX
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.deviceSettings.SettingResultRow
import com.tk.quicksearch.search.files.FileResultRow
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.search.reminders.ReminderRow
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.notes.NoteRow
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCard
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCardDefaults
import com.tk.quicksearch.search.searchScreen.shared.LocalSearchCardLayoutEnabled
import com.tk.quicksearch.search.searchScreen.shared.LocalSegmentedRowsStyle
import com.tk.quicksearch.search.searchScreen.shared.SegmentedRowsStyle
import com.tk.quicksearch.search.searchScreen.shared.ResultSegment
import com.tk.quicksearch.search.searchScreen.shared.ResultRowDivider
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.HomeRowExitTransition
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.rememberAnimatedKeyedRows
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens

@Composable
internal fun PinnedNonAppItemsSection(
    pinnedItemOrder: List<String>,
    contacts: List<ContactInfo>,
    files: List<DeviceFile>,
    appShortcuts: List<StaticShortcut>,
    settings: List<DeviceSetting>,
    calendarEvents: List<CalendarEventInfo>,
    notes: List<NoteInfo>,
    reminders: List<ReminderInfo> = emptyList(),
    contactsParams: ContactsSectionParams,
    filesParams: FilesSectionParams,
    appShortcutsParams: AppShortcutsSectionParams,
    settingsParams: SettingsSectionParams,
    calendarParams: CalendarSectionParams,
    notesParams: NotesSectionParams,
    remindersParams: RemindersSectionParams? = null,
    showWallpaperBackground: Boolean,
    modifier: Modifier = Modifier,
) {
    val orderedItems =
        remember(
            pinnedItemOrder,
            contacts,
            files,
            appShortcuts,
            settings,
            calendarEvents,
            notes,
            reminders,
            contactsParams.compactPinnedGrid,
        ) {
            orderedPinnedNonAppItems(
                pinnedItemOrder = pinnedItemOrder,
                contacts = contacts,
                files = files,
                appShortcuts = appShortcuts,
                settings = settings,
                calendarEvents = calendarEvents,
                notes = notes,
                reminders = reminders,
                compactContacts = contactsParams.compactPinnedGrid,
            )
        }

    // Unpinned rows collapse away like dismissed At a Glance rows instead of vanishing.
    val rows = rememberAnimatedKeyedRows(orderedItems, PINNED_ROW_APPEARED_KEY_PREFIX) { it.key }
    if (rows.isEmpty()) return
    // Segment shapes count only the rows that are staying, so a leaving row's neighbors round
    // their outer corners while it collapses.
    val staying = rows.map { it.visibility.targetState }
    val stayingCount = staying.count { it }
    val lastStayingIndex = staying.lastIndexOf(true)

    PinnedItemsContainer(modifier = modifier, showWallpaperBackground = showWallpaperBackground) {
        rows.forEachIndexed { index, row ->
            val item = row.item
            key(row.key) {
                AnimatedVisibility(
                    visibleState = row.visibility,
                    enter = PinnedRowEnterTransition,
                    exit = HomeRowExitTransition,
                ) {
                    Column {
                        ResultSegment(
                            index = index,
                            count = rows.size,
                            cornerIndex = staying.subList(0, index).count { it },
                            cornerCount = stayingCount + (if (staying[index]) 0 else 1),
                        ) {
                            when (item) {
                                is PinnedNonAppItem.AppShortcut -> {
                                    val shortcut = item.shortcut
                                    val shortcutId = shortcutKey(shortcut)
                                    AppShortcutRow(
                                        shortcut = shortcut,
                                        isPinned = appShortcutsParams.pinnedShortcutIds.contains(shortcutId),
                                        hasNickname = !appShortcutsParams.getShortcutNickname(shortcutId).isNullOrBlank(),
                                        hasTrigger = appShortcutsParams.getShortcutTrigger(shortcutId)?.word?.isNotBlank() == true,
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
                                        iconPackPackage = appShortcutsParams.iconPackPackage,
                                        showPinnedItemMenu = true,
                                    )
                                }

                                is PinnedNonAppItem.Contacts -> {
                                    PinnedContactsGrid(
                                        contacts = item.contacts,
                                        contactsParams = contactsParams,
                                    )
                                }

                                is PinnedNonAppItem.Contact -> {
                                    PinnedContactRow(
                                        contact = item.contact,
                                        contactsParams = contactsParams,
                                    )
                                }

                                is PinnedNonAppItem.File -> {
                                    val file = item.file
                                    val fileUri = file.uri.toString()
                                    FileResultRow(
                                        deviceFile = file,
                                        onClick = filesParams.onFileClick,
                                        onOpenFolder = filesParams.onOpenFolder,
                                        isPinned = filesParams.pinnedFileUris.contains(fileUri),
                                        onTogglePin = filesParams.onTogglePin,
                                        onMovePinned = filesParams.onMovePinned,
                                        onExclude = filesParams.onExclude,
                                        onExcludeExtension = filesParams.onExcludeExtension,
                                        onNicknameClick = filesParams.onNicknameClick,
                                        hasNickname = !filesParams.getFileNickname(fileUri).isNullOrBlank(),
                                        onTriggerClick = filesParams.onTriggerClick,
                                        hasTrigger = filesParams.getFileTrigger(fileUri)?.word?.isNotBlank() == true,
                                        showPinnedItemMenu = true,
                                    )
                                }

                                is PinnedNonAppItem.Setting -> {
                                    val setting = item.setting
                                    SettingResultRow(
                                        shortcut = setting,
                                        isPinned = settingsParams.pinnedSettingIds.contains(setting.id),
                                        onClick = settingsParams.onSettingClick,
                                        onTogglePin = settingsParams.onTogglePin,
                                        onMovePinned = settingsParams.onMovePinned,
                                        onExclude = settingsParams.onExclude,
                                        onNicknameClick = settingsParams.onNicknameClick,
                                        hasNickname = !settingsParams.getSettingNickname(setting.id).isNullOrBlank(),
                                        onTriggerClick = settingsParams.onTriggerClick,
                                        hasTrigger = settingsParams.getSettingTrigger(setting.id)?.word?.isNotBlank() == true,
                                        showPinnedItemMenu = true,
                                    )
                                }

                                is PinnedNonAppItem.CalendarEvent -> {
                                    val event = item.event
                                    CalendarEventRow(
                                        event = event,
                                        isPinned = calendarParams.pinnedEventIds.contains(event.eventId),
                                        isExcluded = calendarParams.excludedEventIds.contains(event.eventId),
                                        hasNickname = !calendarParams.getEventNickname(event.eventId).isNullOrBlank(),
                                        onClick = calendarParams.onEventClick,
                                        onTogglePin = calendarParams.onTogglePin,
                                        onMovePinned = calendarParams.onMovePinned,
                                        onExclude = calendarParams.onExclude,
                                        onInclude = calendarParams.onInclude,
                                        onNicknameClick = calendarParams.onNicknameClick,
                                        isPredicted = false,
                                        isHomescreenTodayEvent = false,
                                        onArchive = calendarParams.onArchiveTodayEvent,
                                        showPinnedItemMenu = true,
                                    )
                                }

                                is PinnedNonAppItem.Note -> {
                                    val note = item.note
                                    NoteRow(
                                        note = note,
                                        isPinned = notesParams.pinnedNoteIds.contains(note.noteId),
                                        onClick = notesParams.onNoteClick,
                                        onTogglePin = notesParams.onTogglePin,
                                        onMovePinned = notesParams.onMovePinned,
                                        onDelete = notesParams.onDelete,
                                        onTriggerClick = notesParams.onTriggerClick,
                                        hasTrigger = notesParams.getNoteTrigger(note.noteId)?.word?.isNotBlank() == true,
                                        isPredicted = false,
                                        showPinnedItemMenu = true,
                                    )
                                }

                                is PinnedNonAppItem.Reminder -> {
                                    val reminder = item.reminder
                                    ReminderRow(
                                        reminder = reminder,
                                        isPinned = remindersParams?.pinnedReminderIds?.contains(reminder.reminderId) ?: true,
                                        onClick = remindersParams?.onReminderClick ?: {},
                                        onTogglePin = remindersParams?.onTogglePin ?: {},
                                        onMovePinned = remindersParams?.onMovePinned ?: { _, _ -> },
                                        onMarkDone = remindersParams?.onMarkDone ?: {},
                                        onDelete = remindersParams?.onDelete ?: {},
                                        isPredicted = false,
                                        showPinnedItemMenu = true,
                                    )
                                }
                            }

                        }
                        if (index < rows.lastIndex && (index < lastStayingIndex || !staying[index])) {
                            ResultRowDivider(showWallpaperBackground = showWallpaperBackground)
                        }
                    }
                }
            }
        }
    }
}

private const val PINNED_ROW_APPEARED_KEY_PREFIX = "pinned-row-"

private val PinnedRowEnterTransition =
    fadeIn(tween(durationMillis = AppMotion.DurationShort, easing = AppMotion.EmphasizedEasing))

/** Unified pinned rows share the same tile surface and insets as regular results. */
@Composable
private fun PinnedItemsContainer(
    showWallpaperBackground: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    if (LocalSearchCardLayoutEnabled.current) {
        val containerColor = SearchResultCardDefaults.containerColor(showWallpaperBackground)
        CompositionLocalProvider(LocalSegmentedRowsStyle provides SegmentedRowsStyle(containerColor)) {
            Column(modifier = modifier.fillMaxWidth()) { content() }
        }
    } else {
        SearchResultCard(modifier = modifier.fillMaxWidth(), showWallpaperBackground = showWallpaperBackground) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(
                    horizontal = DesignTokens.SpacingMedium,
                ),
            ) { content() }
        }
    }
}

private sealed class PinnedNonAppItem(
    val key: String,
) {
    class AppShortcut(val shortcut: StaticShortcut) : PinnedNonAppItem("shortcut:${shortcutKey(shortcut)}")
    /** Every pinned contact, shown together as one grid. */
    class Contacts(val contacts: List<ContactInfo>) : PinnedNonAppItem(PINNED_CONTACTS_GRID_KEY)
    /** One pinned contact as a full row, when Compact Pinned Contacts is off. */
    class Contact(val contact: ContactInfo) : PinnedNonAppItem("contact:${contact.contactId}")
    class File(val file: DeviceFile) : PinnedNonAppItem("file:${file.uri}")
    class Setting(val setting: DeviceSetting) : PinnedNonAppItem("setting:${setting.id}")
    class CalendarEvent(val event: CalendarEventInfo) : PinnedNonAppItem("calendar:${event.eventId}")
    class Note(val note: NoteInfo) : PinnedNonAppItem("note:${note.noteId}")
    class Reminder(val reminder: ReminderInfo) : PinnedNonAppItem("reminder:${reminder.reminderId}")
}

private fun orderedPinnedNonAppItems(
    pinnedItemOrder: List<String>,
    contacts: List<ContactInfo>,
    files: List<DeviceFile>,
    appShortcuts: List<StaticShortcut>,
    settings: List<DeviceSetting>,
    calendarEvents: List<CalendarEventInfo>,
    notes: List<NoteInfo>,
    reminders: List<ReminderInfo>,
    compactContacts: Boolean,
): List<PinnedNonAppItem> {
    val defaultItems =
        buildList {
            addAll(appShortcuts.map { PinnedNonAppItem.AppShortcut(it) })
            addAll(files.map { PinnedNonAppItem.File(it) })
            addAll(calendarEvents.map { PinnedNonAppItem.CalendarEvent(it) })
            addAll(settings.map { PinnedNonAppItem.Setting(it) })
            addAll(notes.map { PinnedNonAppItem.Note(it) })
            addAll(reminders.map { PinnedNonAppItem.Reminder(it) })
        }
    if (defaultItems.isEmpty() && contacts.isEmpty()) return emptyList()

    // Contacts follow the saved order. In compact mode they sit together as one grid where the
    // first one falls; otherwise each keeps its own row.
    val contactByKey = contacts.associateBy { "$PINNED_CONTACT_ITEM_KEY_PREFIX${it.contactId}" }
    // Unsaved items keep the default order: app shortcuts, then contacts, then the rest.
    val shortcutCount = appShortcuts.size
    val keys =
        defaultItems.take(shortcutCount).map { it.key } + contactByKey.keys +
            defaultItems.drop(shortcutCount).map { it.key }
    val keySet = keys.toSet()
    val orderedKeys = pinnedItemOrder.filter { it in keySet }.distinct()
    val missingKeys = keys.filterNot { it in orderedKeys }
    val itemByKey = defaultItems.associateBy { it.key }
    val resolvedKeys = orderedKeys + missingKeys
    val orderedContacts = resolvedKeys.mapNotNull(contactByKey::get)
    val firstContactIndex = resolvedKeys.indexOfFirst { it in contactByKey }
    return buildList {
        resolvedKeys.forEachIndexed { index, key ->
            if (compactContacts) {
                if (index == firstContactIndex) add(PinnedNonAppItem.Contacts(orderedContacts))
            } else {
                contactByKey[key]?.let { add(PinnedNonAppItem.Contact(it)) }
            }
            itemByKey[key]?.let(::add)
        }
    }
}

private const val PINNED_CONTACTS_GRID_KEY = "contacts-grid"
