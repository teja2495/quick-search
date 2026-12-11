package com.tk.quicksearch.search.apps

enum class AppSuggestionTabType {
    NEW_UPDATED,
    PINNED,
    RECENTS,
    MOST_USED,
    ;

    companion object {
        val DefaultEnabledTabs: Set<AppSuggestionTabType> =
            setOf(NEW_UPDATED, PINNED, RECENTS, MOST_USED)

        /** Tabs the user can uncheck in settings; Pinned is always on. */
        val CheckableTabs: Set<AppSuggestionTabType> = setOf(RECENTS, MOST_USED, NEW_UPDATED)

        fun parseEnabledTabs(rawValues: Set<*>?): Set<AppSuggestionTabType> {
            if (rawValues == null) return DefaultEnabledTabs
            val tabs =
                rawValues
                .mapNotNull { value -> (value as? String)?.let { runCatching { valueOf(it) }.getOrNull() } }
                .toSet()
            // The Pinned tab cannot be disabled.
            return tabs.ifEmpty { DefaultEnabledTabs } + PINNED
        }
    }
}
