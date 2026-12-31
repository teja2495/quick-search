package com.tk.quicksearch.search.searchScreen

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tk.quicksearch.search.appSettings.AppSettingResult
import com.tk.quicksearch.search.appShortcuts.PreparedAppShortcutData
import com.tk.quicksearch.search.appShortcuts.AppShortcutSearchPolicy
import com.tk.quicksearch.search.apps.PreparedAppSearchData
import com.tk.quicksearch.search.apps.AppSearchPolicy
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SectionRenderContext
import com.tk.quicksearch.search.core.SectionRenderParams
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.shortcutKey
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.search.models.BookmarkInfo
import com.tk.quicksearch.search.data.bookmarks.BookmarkUrls
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.models.NoteInfo
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.other.OtherSearchItemId
import com.tk.quicksearch.search.other.OtherSearchItemRegistry
import com.tk.quicksearch.tools.notificationSummary.NotificationSummaryIntentParser
import com.tk.quicksearch.search.pm.PMItem
import com.tk.quicksearch.search.pm.PMService
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SectionRenderingState
import com.tk.quicksearch.search.utils.CachedSearchMatcher
import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.SearchMatcher
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache

internal const val APP_ROW_MIN_HEIGHT = 52
internal const val APP_ICON_SIZE = 32

internal sealed interface TopMatchItem {
    val priority: Int
    val sectionOrder: Int
    val secondaryScore: Long
    val index: Int

    data class App(
        val app: AppInfo,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class AppGrid(
        val apps: List<AppInfo>,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class AppShortcut(
        val shortcut: StaticShortcut,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class Contact(
        val contact: ContactInfo,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class File(
        val file: DeviceFile,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class Setting(
        val setting: DeviceSetting,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class AppSetting(
        val setting: AppSettingResult,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class Calendar(
        val event: CalendarEventInfo,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class Reminder(
        val reminder: ReminderInfo,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class Bookmark(
        val bookmark: BookmarkInfo,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class Noted(
        val item: com.tk.quicksearch.search.models.NotedItem,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class PM(
        val item: PMItem,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class Note(
        val note: NoteInfo,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem

    data class Other(
        val itemId: OtherSearchItemId,
        override val priority: Int,
        override val sectionOrder: Int,
        override val secondaryScore: Long,
        override val index: Int,
    ) : TopMatchItem
}

/**
 * Exactly what [buildTopMatches] reads. Keying the build on this, rather than on the whole render
 * context and params, keeps unrelated changes (predicted target, startup phase, pinned lists,
 * expand callbacks) from re-ranking every candidate.
 */
internal data class TopMatchInputs(
    val displayApps: List<AppInfo>,
    val appShortcuts: List<StaticShortcut>,
    val contacts: List<ContactInfo>,
    val files: List<DeviceFile>,
    val settings: List<DeviceSetting>,
    val appSettings: List<AppSettingResult>,
    val calendarEvents: List<CalendarEventInfo>,
    val reminders: List<ReminderInfo>,
    val bookmarks: List<BookmarkInfo>,
    val noted: List<com.tk.quicksearch.search.models.NotedItem>,
    val pm: List<PMItem>,
    val notes: List<NoteInfo>,
    val recencyIndex: com.tk.quicksearch.search.utils.RecentResultRankingUtils.RecencyIndex,
    val getAppNickname: ((String) -> String?)?,
    val getShortcutNickname: ((String) -> String?)?,
    val getContactNickname: (Long) -> String?,
    val getFileNickname: (String) -> String?,
    val getSettingNickname: ((String) -> String?)?,
    val getEventNickname: ((Long) -> String?)?,
)

internal fun topMatchInputs(
    query: String,
    renderingState: SectionRenderingState,
    context: SectionRenderContext,
    params: SectionRenderParams,
): TopMatchInputs =
    TopMatchInputs(
        displayApps = renderingState.displayApps,
        appShortcuts = context.appShortcutsList,
        contacts = context.contactsList,
        files = context.filesList,
        settings = context.settingsList,
        appSettings = context.appSettingsList,
        calendarEvents = context.calendarEventsList,
        reminders = context.remindersList,
        bookmarks = context.bookmarksList,
        noted = context.notedList,
        pm = PMService.search(query),
        notes = context.notesList,
        recencyIndex = context.recentResultRecencyIndex,
        getAppNickname = params.appsParams?.getAppNickname,
        getShortcutNickname = params.appShortcutsParams?.getShortcutNickname,
        getContactNickname = params.contactsParams.getContactNickname,
        getFileNickname = params.filesParams.getFileNickname,
        getSettingNickname = params.settingsParams?.getSettingNickname,
        getEventNickname = params.calendarParams?.getEventNickname,
    )

@Composable
internal fun rememberTopMatches(
    query: String,
    renderingState: SectionRenderingState,
    context: SectionRenderContext,
    params: SectionRenderParams,
    limit: Int,
    topMatchesSectionOrder: List<SearchSection>,
    disabledTopMatchesSections: Set<SearchSection>,
    secondaryRankingSignal: SecondaryRankingSignal,
    otherSearchItemIds: List<OtherSearchItemId> = emptyList(),
    filterStaleCandidates: Boolean = false,
    enabled: Boolean = true,
): List<TopMatchItem> {
    val textCache = remember { SearchTextCache() }
    val matcher = remember(textCache) { CachedSearchMatcher(textCache) }
    if (query.isBlank() || limit <= 0) {
        remember(query, limit) {
            textCache.clear()
            Unit
        }
        return emptyList()
    }
    if (!enabled) {
        return emptyList()
    }
    val inputs = topMatchInputs(query, renderingState, context, params)
    return remember(
        query,
        inputs,
        limit,
        topMatchesSectionOrder,
        disabledTopMatchesSections,
        secondaryRankingSignal,
        otherSearchItemIds,
        filterStaleCandidates,
    ) {
        buildTopMatches(
            query = query,
            inputs = inputs,
            limit = limit,
            topMatchesSectionOrder = topMatchesSectionOrder,
            disabledTopMatchesSections = disabledTopMatchesSections,
            secondaryRankingSignal = secondaryRankingSignal,
            otherSearchItemIds = otherSearchItemIds,
            filterStaleCandidates = filterStaleCandidates,
            matcher = matcher,
            textCache = textCache,
        )
    }
}

internal fun buildTopMatches(
    query: String,
    inputs: TopMatchInputs,
    limit: Int,
    topMatchesSectionOrder: List<SearchSection>,
    disabledTopMatchesSections: Set<SearchSection>,
    secondaryRankingSignal: SecondaryRankingSignal,
    otherSearchItemIds: List<OtherSearchItemId>,
    filterStaleCandidates: Boolean,
    matcher: SearchMatcher = DefaultSearchMatcher,
    textCache: SearchTextCache? = null,
): List<TopMatchItem> {
    if (limit <= 0) return emptyList()
    val sectionOrderByOrdinal = IntArray(SearchSection.entries.size) { Int.MAX_VALUE }
    topMatchesSectionOrder.forEachIndexed { index, section ->
        sectionOrderByOrdinal[section.ordinal] = index
    }
    fun order(section: SearchSection): Int = sectionOrderByOrdinal[section.ordinal]
    fun isTopMatchesSectionEnabled(section: SearchSection): Boolean =
        section !in disabledTopMatchesSections && sectionOrderByOrdinal[section.ordinal] != Int.MAX_VALUE
    val queryContext = SearchQueryContext.fromRawQuery(query)
    val recencyIndex = inputs.recencyIndex

    val matches = ArrayList<TopMatchItem>(32)
    otherSearchItemIds.forEachIndexed { index, itemId ->
        matches +=
            TopMatchItem.Other(
                itemId = itemId,
                priority = otherSearchItemMatchPriority(itemId, queryContext, matcher),
                sectionOrder =
                    // Asking for the summary outranks its own app setting, which has the same name.
                    if (itemId.isRequestedBy(query)) Int.MIN_VALUE else Int.MAX_VALUE,
                secondaryScore = 0L,
                index = index,
            )
    }
    if (isTopMatchesSectionEnabled(SearchSection.APPS)) {
        inputs.displayApps.firstOrNull()?.let { topApp ->
            matches +=
                TopMatchItem.AppGrid(
                    apps = inputs.displayApps,
                    priority =
                        appTopMatchPriority(
                            app = topApp,
                            nickname = inputs.getAppNickname?.invoke(topApp.launchCountKey()),
                            query = queryContext,
                            textCache = textCache,
                        ),
                    sectionOrder = order(SearchSection.APPS),
                    secondaryScore =
                        topMatchSecondaryScore(
                            secondaryRankingSignal,
                            recencyScore = topApp.lastUsedTime,
                            openCount = topApp.launchCount.toLong(),
                        ),
                    index = 0,
                )
        }
    }
    if (isTopMatchesSectionEnabled(SearchSection.APP_SHORTCUTS)) {
        val shortcutOrder = order(SearchSection.APP_SHORTCUTS)
        inputs.appShortcuts.forEachIndexed { index, shortcut ->
            val id = shortcutKey(shortcut)
            matches += TopMatchItem.AppShortcut(
                shortcut = shortcut,
                priority = appShortcutTopMatchPriority(
                    shortcut = shortcut,
                    nickname = inputs.getShortcutNickname?.invoke(id),
                    query = queryContext,
                    textCache = textCache,
                ),
                sectionOrder = shortcutOrder,
                secondaryScore = secondaryScore(
                    secondaryRankingSignal,
                    recencyIndex.appShortcutScores[id],
                    recencyIndex.appShortcutOpenCounts[id],
                ),
                index = index,
            )
        }
    }
    if (isTopMatchesSectionEnabled(SearchSection.CONTACTS)) {
        val contactOrder = order(SearchSection.CONTACTS)
        inputs.contacts.forEachIndexed { index, contact ->
            matches += TopMatchItem.Contact(
                contact = contact,
                priority = matcher.match(
                    primaryText = contact.displayName,
                    query = queryContext,
                    nickname = inputs.getContactNickname(contact.contactId),
                ),
                sectionOrder = contactOrder,
                secondaryScore = secondaryScore(
                    secondaryRankingSignal,
                    recencyIndex.contactScores[contact.contactId],
                    recencyIndex.contactOpenCounts[contact.contactId],
                ),
                index = index,
            )
        }
    }
    if (isTopMatchesSectionEnabled(SearchSection.FILES)) {
        val fileOrder = order(SearchSection.FILES)
        inputs.files.forEachIndexed { index, file ->
            val uri = file.uri.toString()
            matches += TopMatchItem.File(
                file = file,
                priority = matcher.match(
                    primaryText = file.displayName,
                    query = queryContext,
                    nickname = inputs.getFileNickname(uri),
                ),
                sectionOrder = fileOrder,
                secondaryScore = secondaryScore(
                    secondaryRankingSignal,
                    recencyIndex.fileScores[uri],
                    recencyIndex.fileOpenCounts[uri],
                ),
                index = index,
            )
        }
    }
    if (isTopMatchesSectionEnabled(SearchSection.SETTINGS)) {
        val settingOrder = order(SearchSection.SETTINGS)
        inputs.settings.forEachIndexed { index, setting ->
            matches += TopMatchItem.Setting(
                setting = setting,
                priority = matcher.match(
                    primaryText = setting.title,
                    query = queryContext,
                    nickname = inputs.getSettingNickname?.invoke(setting.id),
                ),
                sectionOrder = settingOrder,
                secondaryScore = secondaryScore(
                    secondaryRankingSignal,
                    recencyIndex.settingScores[setting.id],
                    recencyIndex.settingOpenCounts[setting.id],
                ),
                index = index,
            )
        }
    }
    if (isTopMatchesSectionEnabled(SearchSection.APP_SETTINGS)) {
        val appSettingOrder = order(SearchSection.APP_SETTINGS)
        inputs.appSettings.forEachIndexed { index, setting ->
            matches += TopMatchItem.AppSetting(
                setting = setting,
                priority = matcher.match(primaryText = setting.title, query = queryContext),
                sectionOrder = appSettingOrder,
                secondaryScore = secondaryScore(
                    secondaryRankingSignal,
                    recencyIndex.appSettingScores[setting.id],
                    recencyIndex.appSettingOpenCounts[setting.id],
                ),
                index = index,
            )
        }
    }
    if (isTopMatchesSectionEnabled(SearchSection.CALENDAR)) {
        val calendarOrder = order(SearchSection.CALENDAR)
        inputs.calendarEvents.forEachIndexed { index, event ->
            matches += TopMatchItem.Calendar(
                event = event,
                priority = matcher.match(
                    primaryText = event.title,
                    query = queryContext,
                    nickname = inputs.getEventNickname?.invoke(event.eventId),
                ),
                sectionOrder = calendarOrder,
                secondaryScore = topMatchSecondaryScore(
                    secondaryRankingSignal,
                    recencyScore = recencyIndex.calendarLastOpenedTimes[event.eventId] ?: 0L,
                    openCount = (recencyIndex.calendarOpenCounts[event.eventId] ?: 0).toLong(),
                ),
                index = index,
            )
        }
    }
    if (isTopMatchesSectionEnabled(SearchSection.REMINDERS)) {
        val reminderOrder = order(SearchSection.REMINDERS)
        // Repository results are already ordered by (priority, dueMillis) with secondaryScore = 0L,
        // so when candidates are fresh for the current query, items past `limit` can never place.
        val reminderCount =
            if (filterStaleCandidates) inputs.reminders.size else minOf(inputs.reminders.size, limit)
        for (index in 0 until reminderCount) {
            val reminder = inputs.reminders[index]
            matches += TopMatchItem.Reminder(
                reminder = reminder,
                priority = matcher.match(primaryText = reminder.title, query = queryContext),
                sectionOrder = reminderOrder,
                // No open history; `index` keeps the repository's soonest-first order.
                secondaryScore = 0L,
                index = index,
            )
        }
    }
    if (isTopMatchesSectionEnabled(SearchSection.BOOKMARKS)) {
        val bookmarkOrder = order(SearchSection.BOOKMARKS)
        inputs.bookmarks.forEachIndexed { index, bookmark ->
            matches += TopMatchItem.Bookmark(
                bookmark = bookmark,
                // The site's domain counts like a nickname, one step below a name match.
                priority = matcher.match(
                    primaryText = bookmark.name,
                    query = queryContext,
                    nickname = BookmarkUrls.displayHost(bookmark.url),
                ),
                sectionOrder = bookmarkOrder,
                secondaryScore = 0L,
                index = index,
            )
        }
    }
    if (isTopMatchesSectionEnabled(SearchSection.NOTED)) {
        val notedOrder = order(SearchSection.NOTED)
        inputs.noted.forEachIndexed { index, item ->
            matches += TopMatchItem.Noted(
                item = item,
                priority = matcher.match(primaryText = item.title, query = queryContext),
                sectionOrder = notedOrder,
                // No open history; `index` keeps Noted's most-recently-updated-first order.
                secondaryScore = 0L,
                index = index,
            )
        }
    }
    // PM isn't a search section, so it has no place in the section order and loses ties.
    inputs.pm.forEachIndexed { index, item ->
        matches += TopMatchItem.PM(
            item = item,
            priority = matcher.match(primaryText = item.title, query = queryContext, nickname = item.host),
            sectionOrder = Int.MAX_VALUE,
            secondaryScore = 0L,
            index = index,
        )
    }
    if (isTopMatchesSectionEnabled(SearchSection.NOTES)) {
        val noteOrder = order(SearchSection.NOTES)
        inputs.notes.forEachIndexed { index, note ->
            matches += TopMatchItem.Note(
                note = note,
                priority = matcher.match(primaryText = note.title, query = queryContext),
                sectionOrder = noteOrder,
                secondaryScore = secondaryScore(
                    secondaryRankingSignal,
                    recencyIndex.noteScores[note.noteId],
                    recencyIndex.noteOpenCounts[note.noteId],
                ),
                index = index,
            )
        }
    }

    val candidates = filterTopMatchesForActiveQuery(matches, filterStaleCandidates)
    return includeIntegrationMatches(
        ranked = rankTopMatches(matches = candidates, limit = limit),
        candidates = candidates,
        limit = limit,
    )
}

/**
 * Gives the best Noted and the best PM title match a place in [ranked] when the limit cut them.
 * Neither has an open history, so they lose every tie to results that do. They take the last places,
 * never the first one, and only from other kinds of results.
 */
internal fun includeIntegrationMatches(
    ranked: List<TopMatchItem>,
    candidates: List<TopMatchItem>,
    limit: Int,
): List<TopMatchItem> {
    if (ranked.size < limit) return ranked
    fun isIntegration(item: TopMatchItem) = item is TopMatchItem.Noted || item is TopMatchItem.PM
    val missing =
        listOfNotNull(
            candidates.filterIsInstance<TopMatchItem.Noted>().takeIf { ranked.none { it is TopMatchItem.Noted } },
            candidates.filterIsInstance<TopMatchItem.PM>().takeIf { ranked.none { it is TopMatchItem.PM } },
        ).mapNotNull { items ->
            items.filterNot { SearchRankingUtils.isOtherMatch(it.priority) }.minWithOrNull(TOP_MATCH_COMPARATOR)
        }.sortedWith(TOP_MATCH_COMPARATOR)
    if (missing.isEmpty()) return ranked
    val result = ranked.toMutableList()
    for (item in missing) {
        val replaced = result.indexOfLast { !isIntegration(it) }
        if (replaced < 1) break
        result.removeAt(replaced)
        result += item
    }
    return result.sortedWith(TOP_MATCH_COMPARATOR)
}

internal fun appTopMatchPriority(
    app: AppInfo,
    nickname: String?,
    query: SearchQueryContext,
    textCache: SearchTextCache? = null,
): Int =
    AppSearchPolicy.matchPriority(
        prepared = PreparedAppSearchData.from(app, textCache),
        nickname = nickname,
        query = query,
        textCache = textCache,
    )

internal fun appShortcutTopMatchPriority(
    shortcut: StaticShortcut,
    nickname: String?,
    query: SearchQueryContext,
    textCache: SearchTextCache? = null,
): Int =
    AppShortcutSearchPolicy.matchPriority(
        prepared = PreparedAppShortcutData.from(shortcut, textCache),
        nickname = nickname,
        query = query,
        textCache = textCache,
    )

internal fun filterTopMatchesForActiveQuery(
    matches: List<TopMatchItem>,
    filterStaleCandidates: Boolean,
): List<TopMatchItem> =
    if (filterStaleCandidates) {
        matches.filterNot { SearchRankingUtils.isOtherMatch(it.priority) }
    } else {
        matches
    }

internal fun otherSearchItemMatchPriority(
    itemId: OtherSearchItemId,
    query: String,
): Int =
    otherSearchItemMatchPriority(
        itemId = itemId,
        queryContext = SearchQueryContext.fromRawQuery(query),
        matcher = DefaultSearchMatcher,
    )

private fun otherSearchItemMatchPriority(
    itemId: OtherSearchItemId,
    queryContext: SearchQueryContext,
    matcher: SearchMatcher,
): Int {
    // Every phrase asking for the summary counts as an exact match, however it's worded.
    val query =
        if (itemId.isRequestedBy(queryContext.normalizedQuery)) {
            SearchQueryContext.fromRawQuery(NotificationSummaryIntentParser.DEFAULT_QUERY)
        } else {
            queryContext
        }
    return OtherSearchItemRegistry.searchTerms(itemId).minOf { matcher.match(primaryText = it, query = query) }
}

private fun OtherSearchItemId.isRequestedBy(query: String): Boolean =
    this == OtherSearchItemId.NOTIFICATION_SUMMARY && NotificationSummaryIntentParser.matches(query)

internal fun rankTopMatches(
    matches: List<TopMatchItem>,
    limit: Int,
): List<TopMatchItem> {
    if (limit <= 0 || matches.isEmpty()) return emptyList()
    if (matches.size == 1) return matches
    if (limit >= matches.size) {
        return matches.sortedWith(TOP_MATCH_COMPARATOR)
    }
    // Maintain only the top `limit` entries in sorted order so large candidate sets avoid a full sort.
    val top = ArrayList<TopMatchItem>(limit)
    for (candidate in matches) {
        if (top.size == limit && compareTopMatchItems(candidate, top[limit - 1]) >= 0) {
            continue
        }
        var insertIndex = top.size
        while (insertIndex > 0 && compareTopMatchItems(candidate, top[insertIndex - 1]) < 0) {
            insertIndex--
        }
        if (top.size == limit) {
            top.removeAt(limit - 1)
        }
        top.add(insertIndex, candidate)
    }
    return top
}

private val TOP_MATCH_COMPARATOR = Comparator<TopMatchItem> { a, b -> compareTopMatchItems(a, b) }

private fun compareTopMatchItems(
    a: TopMatchItem,
    b: TopMatchItem,
): Int {
    if (a.priority != b.priority) return a.priority.compareTo(b.priority)
    if (a.secondaryScore != b.secondaryScore) return b.secondaryScore.compareTo(a.secondaryScore)
    if (a.sectionOrder != b.sectionOrder) return a.sectionOrder.compareTo(b.sectionOrder)
    return a.index.compareTo(b.index)
}

internal fun topMatchSecondaryScore(
    signal: SecondaryRankingSignal,
    recencyScore: Long,
    openCount: Long,
): Long =
    when (signal) {
        SecondaryRankingSignal.RECENCY -> recencyScore
        SecondaryRankingSignal.MOST_OPENED -> openCount
        SecondaryRankingSignal.NONE -> 0L
    }

internal fun shouldDeferTopMatchesForLocalSearch(
    query: String,
    isAppSearchInProgress: Boolean,
    isSecondarySearchInProgress: Boolean,
): Boolean =
    query.isNotBlank() &&
        (isAppSearchInProgress || isSecondarySearchInProgress)

internal fun shouldDeferTopMatchesForLocalSearch(
    query: String,
    isAppSearchInProgress: Boolean,
    isSecondarySearchInProgress: Boolean,
    secondarySearchSectionsInProgress: Set<SearchSection>,
    topMatchesSectionOrder: List<SearchSection>,
    disabledTopMatchesSections: Set<SearchSection>,
): Boolean {
    if (query.isBlank()) return false
    val appsEnabledInTopMatches =
        SearchSection.APPS in topMatchesSectionOrder &&
            SearchSection.APPS !in disabledTopMatchesSections
    if (appsEnabledInTopMatches && isAppSearchInProgress) return true
    if (!isSecondarySearchInProgress) return false
    // Before pending sections are populated, wait conservatively so Top Matches doesn't settle early.
    if (secondarySearchSectionsInProgress.isEmpty()) return true
    return secondarySearchSectionsInProgress.any { section ->
        section in topMatchesSectionOrder && section !in disabledTopMatchesSections
    }
}

private fun secondaryScore(
    signal: SecondaryRankingSignal,
    recencyScore: Int?,
    openCount: Int?,
): Long =
    topMatchSecondaryScore(
        signal,
        recencyScore = recencyScore?.toLong() ?: 0L,
        openCount = openCount?.toLong() ?: 0L,
    )
