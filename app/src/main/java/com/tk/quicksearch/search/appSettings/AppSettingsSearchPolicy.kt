package com.tk.quicksearch.search.appSettings

import com.tk.quicksearch.search.utils.FuzzyMatcher
import com.tk.quicksearch.search.utils.PreparedSearchText
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.Locale

/**
 * Visibility category classified once when the app-settings catalog loads so per-keystroke search
 * never allocates destination objects or inspects unrelated rules.
 */
enum class AppSettingVisibilityRule {
    ALWAYS_VISIBLE,
    EXCLUDED_ITEMS,
    NICKNAMES,
    TRIGGERS,
    PINNED_NOTIFICATION_ITEMS,
    TOP_RESULT_INDICATOR,
    AUTO_OPEN_VOICE_ONLY,
    AUTO_OPEN_APPS_ONLY,
    AUTO_OPEN_SEARCH_ENGINE,
    PINNED_SECTIONS_ORDER,
    TOP_MATCHES_OPTIONS,
    APP_SUGGESTION_TABS,
    AI_PROVIDER,
    DECISION_MODEL,
    ROUTINES,
    PLACE_FINDER_LOCATION,
    FUZZY_SEARCH,
    APP_RESULT_ROWS,
    ARCHIVED_APPS,
    AMOLED_THEME,
    ASSISTANT_VOICE_MODE,
    OPEN_KEYBOARD_BUTTON,
    KEYBOARD_RECENT_APPS_ONLY,
    HOME_SECTION_TITLES,
    OVERLAY_TRANSPARENCY,
    SPEECH_TO_TEXT_MODEL,
    VOICE_FLOATING_ICON,
}

/**
 * Pre-normalized search fields for a single [AppSettingResult]. Built once when the app-settings
 * catalog loads so per-keystroke matching and fuzzy scoring avoid repeating string joins,
 * normalization, and tokenization.
 */
class PreparedAppSettingData(
    val setting: AppSettingResult,
    val visibilityRule: AppSettingVisibilityRule = AppSettingVisibilityRule.ALWAYS_VISIBLE,
) {
    val preparedTitle: PreparedSearchText = SearchTextNormalizer.prepareForSearch(setting.title)
    val preparedKeywords: PreparedSearchText? =
        setting.keywords
            .takeIf { it.isNotEmpty() }
            ?.joinToString(" ")
            ?.takeIf { it.isNotBlank() }
            ?.let(SearchTextNormalizer::prepareForSearch)
    val alphabeticalKey: String = setting.title.lowercase(Locale.getDefault())

    internal val fuzzyTitle: FuzzyMatcher.PreparedText by lazy(LazyThreadSafetyMode.PUBLICATION) {
        FuzzyMatcher.prepareText(preparedTitle.normalized)
    }

    internal val fuzzySupportingNormalized: String? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val descNormalized =
            setting.description
                ?.takeIf { it.isNotBlank() }
                ?.let(SearchTextNormalizer::normalizeForSearch)
                .orEmpty()
        val kwNormalized = preparedKeywords?.normalized.orEmpty()
        val combined =
            when {
                descNormalized.isEmpty() -> kwNormalized
                kwNormalized.isEmpty() -> descNormalized
                else -> "$descNormalized $kwNormalized"
            }
        combined.takeIf { it.isNotEmpty() }
    }

    internal val fuzzySupporting: FuzzyMatcher.PreparedText? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        fuzzySupportingNormalized?.let(FuzzyMatcher::prepareText)
    }
}

object AppSettingsSearchPolicy {
    internal const val NO_MATCH_PRIORITY = -1

    /**
     * Evaluates a pre-normalized [PreparedAppSettingData] without per-keystroke string joins
     * or title re-matching. Returns [NO_MATCH_PRIORITY] on no match,
     * or the ranking priority (lower is better) otherwise.
     */
    internal fun evaluatePreparedMatchPriority(
        prepared: PreparedAppSettingData,
        query: SearchQueryContext,
    ): Int {
        val titlePriority = SearchRankingUtils.calculateMatchPriority(prepared.preparedTitle, query)
        // Best possible fieldPriority is PRIORITY_STARTS_WITH (1), so fieldPriority + 2 >= 3
        // (PRIORITY_WORD_STARTS_WITH). When title already beats or ties 3, keywords cannot improve
        // the ranking priority, and hasMatch is already true.
        if (titlePriority <= SearchRankingUtils.PRIORITY_WORD_STARTS_WITH) {
            return titlePriority
        }

        val keywordsPriority =
            prepared.preparedKeywords?.let { kw ->
                SearchRankingUtils.calculateMatchPriority(kw, query)
            } ?: SearchRankingUtils.PRIORITY_NO_MATCH

        if (
            SearchRankingUtils.isOtherMatch(titlePriority) &&
                SearchRankingUtils.isOtherMatch(keywordsPriority)
        ) {
            return NO_MATCH_PRIORITY
        }

        return minOf(titlePriority, keywordsPriority + 2)
    }
}
