package com.tk.quicksearch.search.appShortcuts

import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.SearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import com.tk.quicksearch.search.utils.SearchTokenCoveragePolicy

/**
 * Keeps each shortcut's combined "name + app" search fields between queries, so typing reuses the
 * same strings (and their cached hashes) instead of rebuilding them for every shortcut. Clear it
 * whenever the shortcut list is reloaded.
 */
class AppShortcutCombinedFieldsCache {
    private class Entry(
        val displayName: String,
        val appLabel: String,
        val nickname: String?,
        val fields: Array<String>,
    )

    private val entries = java.util.concurrent.ConcurrentHashMap<String, Entry>()

    fun get(
        shortcutKey: String,
        displayName: String,
        appLabel: String,
        nickname: String?,
    ): Array<String> {
        entries[shortcutKey]?.let { entry ->
            if (entry.displayName == displayName && entry.appLabel == appLabel && entry.nickname == nickname) {
                return entry.fields
            }
        }
        val fields = AppShortcutSearchPolicy.buildCombinedFields(displayName, appLabel, nickname)
        entries[shortcutKey] = Entry(displayName, appLabel, nickname, fields)
        return fields
    }

    fun clear() = entries.clear()
}

object AppShortcutSearchPolicy {
    fun matchPriority(
        displayName: String,
        appLabel: String,
        nickname: String?,
        query: SearchQueryContext,
        matcher: SearchMatcher = DefaultSearchMatcher,
        combinedFields: Array<String>? = null,
    ): Int {
        var best = matcher.match(displayName, query, nickname)
        if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best

        val appLabelPriority = matcher.match(appLabel, query)
        if (appLabelPriority < best) {
            best = appLabelPriority
            if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
        }

        val combinedPriority =
            matcher.matchAny(
                query,
                *(combinedFields ?: buildCombinedFields(displayName, appLabel, nickname)),
            )
        return minOf(best, combinedPriority)
    }

    internal fun matchPriority(
        prepared: PreparedAppShortcutData,
        nickname: String?,
        query: SearchQueryContext,
        textCache: SearchTextCache? = null,
    ): Int {
        var best =
            if (nickname.isNullOrBlank()) {
                SearchRankingUtils.calculateMatchPriority(prepared.preparedDisplayName, query)
            } else {
                matchPreparedDisplayNameWithNickname(prepared, nickname, query, textCache)
            }
        if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best

        val appLabelPriority = SearchRankingUtils.calculateMatchPriority(prepared.preparedAppLabel, query)
        if (appLabelPriority < best) {
            best = appLabelPriority
            if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
        }

        val nameAppPriority = SearchRankingUtils.calculateMatchPriority(prepared.preparedNameApp, query)
        if (nameAppPriority < best) {
            best = nameAppPriority
            if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
        }

        val appNamePriority = SearchRankingUtils.calculateMatchPriority(prepared.preparedAppName, query)
        if (appNamePriority < best) {
            best = appNamePriority
            if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
        }

        if (!nickname.isNullOrBlank()) {
            val aliases = NicknameUtils.split(nickname)
            val appLabel = prepared.shortcut.appLabel
            for (alias in aliases) {
                val p1 =
                    SearchRankingUtils.calculateMatchPriority(
                        prepareText("$alias $appLabel", textCache),
                        query,
                    )
                if (p1 < best) {
                    best = p1
                    if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
                }
                val p2 =
                    SearchRankingUtils.calculateMatchPriority(
                        prepareText("$appLabel $alias", textCache),
                        query,
                    )
                if (p2 < best) {
                    best = p2
                    if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
                }
            }
        }

        return best
    }

    private fun matchPreparedDisplayNameWithNickname(
        prepared: PreparedAppShortcutData,
        nickname: String,
        query: SearchQueryContext,
        textCache: SearchTextCache?,
    ): Int {
        if (!NicknameUtils.hasMultiple(nickname)) {
            return SearchRankingUtils.calculateMatchPriorityWithNickname(
                primaryText = prepared.preparedDisplayName,
                nickname = prepareText(nickname, textCache),
                query = query,
            )
        }
        var best = SearchRankingUtils.PRIORITY_NO_MATCH
        val aliases = NicknameUtils.split(nickname)
        if (aliases.isEmpty()) {
            return SearchRankingUtils.calculateMatchPriority(prepared.preparedDisplayName, query)
        }
        for (alias in aliases) {
            val priority =
                SearchRankingUtils.calculateMatchPriorityWithNickname(
                    primaryText = prepared.preparedDisplayName,
                    nickname = prepareText(alias, textCache),
                    query = query,
                )
            if (priority < best) {
                best = priority
                if (best == SearchRankingUtils.PRIORITY_STARTS_WITH) return best
            }
        }
        return best
    }

    private fun prepareText(
        text: String,
        textCache: SearchTextCache?,
    ) = textCache?.prepare(text) ?: SearchTextNormalizer.prepareForSearch(text)

    internal fun buildCombinedFields(
        displayName: String,
        appLabel: String,
        nickname: String?,
    ): Array<String> =
        arrayOf(
            "$displayName $appLabel",
            "$appLabel $displayName",
            *buildCombinedNicknameFields(nickname, appLabel),
        )

    fun areAllQueryTokensCovered(
        query: SearchQueryContext,
        displayName: String,
        appLabel: String,
        nickname: String?,
        fuzzyMinScore: Int,
        fuzzyMaxEditDistance: Int,
        textCache: SearchTextCache? = null,
    ): Boolean {
        if (query.tokens.size <= 1) return true
        val supportingText = listOfNotNull(appLabel, NicknameUtils.searchText(nickname)).joinToString(" ")
        if (textCache != null) {
            return SearchTokenCoveragePolicy.areAllTokensCovered(
                query = query,
                primaryText = textCache.prepare(displayName),
                supportingText = supportingText.takeIf { it.isNotBlank() }?.let(textCache::prepare),
                fuzzyMinScore = fuzzyMinScore,
                fuzzyMaxEditDistance = fuzzyMaxEditDistance,
            )
        }
        return SearchTokenCoveragePolicy.areAllTokensCovered(
            query = query,
            primaryText = displayName,
            supportingText = supportingText,
            fuzzyMinScore = fuzzyMinScore,
            fuzzyMaxEditDistance = fuzzyMaxEditDistance,
        )
    }

    internal fun areAllQueryTokensCovered(
        query: SearchQueryContext,
        prepared: PreparedAppShortcutData,
        nickname: String?,
        fuzzyMinScore: Int,
        fuzzyMaxEditDistance: Int,
        textCache: SearchTextCache? = null,
    ): Boolean {
        if (query.tokens.size <= 1) return true
        val nicknameSearchText = NicknameUtils.searchText(nickname)
        val preparedSupporting =
            if (nicknameSearchText == null) {
                prepared.preparedAppLabel.takeIf { prepared.shortcut.appLabel.isNotBlank() }
            } else {
                val supportingText = "${prepared.shortcut.appLabel} $nicknameSearchText"
                supportingText.takeIf { it.isNotBlank() }?.let { prepareText(it, textCache) }
            }
        return SearchTokenCoveragePolicy.areAllTokensCovered(
            query = query,
            primaryText = prepared.preparedDisplayName,
            supportingText = preparedSupporting,
            fuzzyMinScore = fuzzyMinScore,
            fuzzyMaxEditDistance = fuzzyMaxEditDistance,
        )
    }

    private fun buildCombinedNicknameFields(
        nickname: String?,
        appLabel: String,
    ): Array<String> {
        val aliases = NicknameUtils.split(nickname)
        if (aliases.isEmpty()) return emptyArray()
        return aliases
            .flatMap { alias -> listOf("$alias $appLabel", "$appLabel $alias") }
            .toTypedArray()
    }
}
