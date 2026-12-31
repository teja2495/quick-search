package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.search.data.bookmarks.BookmarkUrls
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutDisplayName
import com.tk.quicksearch.search.searchScreen.TopMatchItem

/** Every name the user could say for [item]. */
private fun VoiceAssistantMatches.namesOf(item: TopMatchItem): List<String> =
    when (item) {
        is TopMatchItem.App ->
            listOfNotNull(item.app.appName, params.appsParams?.getAppNickname?.invoke(item.app.launchCountKey()))
        is TopMatchItem.AppGrid -> item.apps.map { it.appName }
        is TopMatchItem.AppShortcut -> listOf(shortcutDisplayName(item.shortcut))
        is TopMatchItem.Contact ->
            listOfNotNull(
                item.contact.displayName,
                params.contactsParams.getContactNickname(item.contact.contactId),
            )
        is TopMatchItem.File -> listOf(item.file.displayName, item.file.displayName.substringBeforeLast('.'))
        is TopMatchItem.Setting -> listOf(item.setting.title)
        is TopMatchItem.AppSetting -> listOf(item.setting.title)
        is TopMatchItem.Calendar -> listOf(item.event.title)
        is TopMatchItem.Reminder -> listOf(item.reminder.title)
        is TopMatchItem.Bookmark -> listOfNotNull(item.bookmark.name, BookmarkUrls.displayHost(item.bookmark.url))
        is TopMatchItem.Noted -> listOf(item.item.title)
        is TopMatchItem.PM -> listOf(item.item.title)
        is TopMatchItem.Note -> listOf(item.note.title)
        // Its search terms already decide when it shows.
        is TopMatchItem.Other -> emptyList()
    }

internal fun VoiceAssistantMatches.isExact(item: TopMatchItem, spoken: String): Boolean =
    namesOf(item).any { VoiceMatching.isExact(spoken, it) }

internal fun VoiceAssistantMatches.isNamed(item: TopMatchItem, spoken: String): Boolean =
    namesOf(item).any { VoiceMatching.isNamed(spoken, it) }

internal fun VoiceAssistantMatches.isStrong(item: TopMatchItem, spoken: String): Boolean =
    item is TopMatchItem.Other || namesOf(item).any { VoiceMatching.isStrong(spoken, it) }

/** What "open [spoken]" means: an app of that name first, then anything else named so. */
internal fun VoiceAssistantMatches.itemToOpen(spoken: String): TopMatchItem? {
    val exact = items.filter { isExact(it, spoken) }
    return exact.firstOrNull { it is TopMatchItem.App } ?: exact.firstOrNull() ?: items.firstOrNull { isNamed(it, spoken) }
}
