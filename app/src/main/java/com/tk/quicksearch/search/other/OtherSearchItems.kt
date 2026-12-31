package com.tk.quicksearch.search.other

import androidx.annotation.StringRes
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.ScreenTimeState
import com.tk.quicksearch.tools.notificationSummary.NotificationSummaryIntentParser

enum class OtherSearchItemId(
    val persistedId: String,
    @StringRes val titleRes: Int,
) {
    SCREEN_TIME("screen_time", R.string.other_screen_time_today_title),

    /** Starts the notification summary. It can't be pinned. */
    NOTIFICATION_SUMMARY("notification_summary", R.string.notification_summary_action),
    ;

    val pinnedItemKey: String
        get() = "$PINNED_ITEM_PREFIX$persistedId"

    private companion object {
        const val PINNED_ITEM_PREFIX = "other:"
    }
}

enum class OtherSearchItemAction {
    TOGGLE_PIN,
    HIDE,
}

typealias OtherSearchItemActionHandler = (OtherSearchItemId, OtherSearchItemAction) -> Unit

data class OtherSearchItemDefinition(
    val id: OtherSearchItemId,
    val searchTerms: Set<String>,
)

object OtherSearchItemRegistry {
    private const val MIN_QUERY_LENGTH = 3
    private val whitespace = Regex("""\s+""")

    val definitions =
        listOf(
            OtherSearchItemDefinition(
                id = OtherSearchItemId.SCREEN_TIME,
                searchTerms = setOf("screen time", "screen usage", "phone usage"),
            ),
            OtherSearchItemDefinition(
                id = OtherSearchItemId.NOTIFICATION_SUMMARY,
                searchTerms = setOf(NotificationSummaryIntentParser.DEFAULT_QUERY, "notification summary"),
            ),
        )

    fun matches(itemId: OtherSearchItemId, query: String): Boolean {
        val normalized = query.trim().lowercase()
        if (normalized.length < MIN_QUERY_LENGTH) return false
        val definition = definitions.first { it.id == itemId }
        return definition.searchTerms.any { term ->
            term.contains(normalized) || normalized.contains(term)
        }
    }

    /** Whole phrases, or their first letters: "notif sum". Words that only share letters don't match. */
    fun matchesNotificationSummary(query: String): Boolean =
        NotificationSummaryIntentParser.matches(query) ||
            query.trim().lowercase().let { typed ->
                typed.length >= MIN_QUERY_LENGTH &&
                    searchTerms(OtherSearchItemId.NOTIFICATION_SUMMARY).any { term -> startsWordsOf(typed, term) }
            }

    /** Whether each typed word starts the word at the same place in [term], from any word of it on. */
    private fun startsWordsOf(typed: String, term: String): Boolean {
        val typedWords = typed.split(whitespace)
        val termWords = term.split(' ')
        return (0..termWords.size - typedWords.size).any { offset ->
            typedWords.withIndex().all { (index, word) -> termWords[offset + index].startsWith(word) }
        }
    }

    fun matchesScreenTime(query: String): Boolean = matches(OtherSearchItemId.SCREEN_TIME, query)

    fun isPinned(
        itemId: OtherSearchItemId,
        pinnedItemOrder: List<String>,
    ): Boolean = itemId.pinnedItemKey in pinnedItemOrder

    fun togglePin(
        itemId: OtherSearchItemId,
        pinnedItemOrder: List<String>,
    ): List<String> =
        if (isPinned(itemId, pinnedItemOrder)) {
            pinnedItemOrder.filterNot { it == itemId.pinnedItemKey }
        } else {
            pinnedItemOrder + itemId.pinnedItemKey
        }

    fun shouldLoad(
        itemId: OtherSearchItemId,
        query: String,
        pinnedItemOrder: List<String>,
    ): Boolean =
        matches(itemId, query) ||
            (query.isBlank() && isPinned(itemId, pinnedItemOrder))

    fun shouldRenderScreenTime(
        query: String,
        pinnedItemOrder: List<String>,
        state: ScreenTimeState,
    ): Boolean {
        if (state !is ScreenTimeState.Available && state !is ScreenTimeState.PermissionRequired) return false
        return if (query.isBlank()) {
            isPinned(OtherSearchItemId.SCREEN_TIME, pinnedItemOrder)
        } else {
            matchesScreenTime(query)
        }
    }

    fun hasVisibleResult(
        query: String,
        pinnedItemOrder: List<String>,
        screenTimeState: ScreenTimeState,
        canSummarizeNotifications: Boolean = false,
    ): Boolean =
        shouldRenderScreenTime(query, pinnedItemOrder, screenTimeState) ||
            (canSummarizeNotifications && matchesNotificationSummary(query))

    fun visibleSearchItemIds(
        query: String,
        pinnedItemOrder: List<String>,
        screenTimeState: ScreenTimeState,
        canSummarizeNotifications: Boolean = false,
    ): List<OtherSearchItemId> =
        buildList {
            if (
                query.isNotBlank() &&
                    shouldRenderScreenTime(query, pinnedItemOrder, screenTimeState)
            ) {
                add(OtherSearchItemId.SCREEN_TIME)
            }
            if (canSummarizeNotifications && matchesNotificationSummary(query)) {
                add(OtherSearchItemId.NOTIFICATION_SUMMARY)
            }
        }

    fun searchTerms(itemId: OtherSearchItemId): Set<String> =
        definitions.first { it.id == itemId }.searchTerms

    fun isExcluded(
        itemId: OtherSearchItemId,
        excludedItemIds: Set<String>,
    ): Boolean = itemId.persistedId in excludedItemIds

    fun excludedItems(excludedItemIds: Set<String>): List<OtherSearchItemId> =
        OtherSearchItemId.entries.filter { isExcluded(it, excludedItemIds) }

    fun isOtherPinnedItemKey(key: String): Boolean =
        OtherSearchItemId.entries.any { it.pinnedItemKey == key }
}
