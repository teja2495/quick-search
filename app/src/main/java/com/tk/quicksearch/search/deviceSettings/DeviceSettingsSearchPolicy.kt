package com.tk.quicksearch.search.deviceSettings

import com.tk.quicksearch.search.utils.DefaultSearchMatcher
import com.tk.quicksearch.search.utils.FuzzyMatcher
import com.tk.quicksearch.search.utils.NicknameUtils
import com.tk.quicksearch.search.utils.PreparedSearchText
import com.tk.quicksearch.search.utils.SearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchRankingUtils
import com.tk.quicksearch.search.utils.SearchTextCache
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import com.tk.quicksearch.search.utils.SearchTokenCoveragePolicy
import java.util.Locale

/**
 * Pre-normalized search fields for a single [DeviceSetting]. Built once when the device-settings
 * catalog loads so per-keystroke matching and fuzzy scoring avoid repeating string joins,
 * normalization, and tokenization.
 */
class PreparedDeviceSettingData(
    val setting: DeviceSetting,
) {
    val preparedTitle: PreparedSearchText = SearchTextNormalizer.prepareForSearch(setting.title)
    val preparedDescription: PreparedSearchText? =
        setting.description?.takeIf { it.isNotBlank() }?.let(SearchTextNormalizer::prepareForSearch)
    val preparedKeywords: PreparedSearchText? =
        setting.keywords
            .takeIf { it.isNotEmpty() }
            ?.joinToString(" ")
            ?.takeIf { it.isNotBlank() }
            ?.let(SearchTextNormalizer::prepareForSearch)
    val alphabeticalKey: String = setting.title.lowercase(Locale.getDefault())

    internal val baseSupportingNormalized: String by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildString {
            val desc = preparedDescription?.normalized
            if (!desc.isNullOrEmpty()) append(desc)
            val kw = preparedKeywords?.normalized
            if (!kw.isNullOrEmpty()) {
                if (isNotEmpty()) append(' ')
                append(kw)
            }
        }
    }

    internal val fuzzyTitle: FuzzyMatcher.PreparedText by lazy(LazyThreadSafetyMode.PUBLICATION) {
        FuzzyMatcher.prepareText(preparedTitle.normalized)
    }

    internal val baseFuzzySupporting: FuzzyMatcher.PreparedText? by lazy(LazyThreadSafetyMode.PUBLICATION) {
        baseSupportingNormalized.takeIf { it.isNotEmpty() }?.let(FuzzyMatcher::prepareText)
    }
}

object DeviceSettingsSearchPolicy {
    internal const val NO_MATCH_PRIORITY = -1

    data class MatchResult(
        val hasMatch: Boolean,
        val hasNicknameMatch: Boolean,
        val titleOrNicknamePriority: Int,
        val fieldPriority: Int,
    )

    fun evaluateMatch(
        setting: DeviceSetting,
        query: SearchQueryContext,
        matchingNicknameIds: Set<String>,
        nicknameCache: Map<String, String?>,
        matcher: SearchMatcher = DefaultSearchMatcher,
    ): MatchResult {
        val nickname = nicknameCache[setting.id]
        val titleOrNicknamePriority = matcher.match(setting.title, query, nickname)
        val hasNicknameMatch = matchingNicknameIds.contains(setting.id)

        val fieldPriority =
            matcher.matchAny(
                query,
                setting.title,
                setting.description.orEmpty(),
                setting.keywords.joinToString(" "),
            )

        return MatchResult(
            hasMatch =
                matcher.isMatch(titleOrNicknamePriority) ||
                    matcher.isMatch(fieldPriority) ||
                    hasNicknameMatch,
            hasNicknameMatch = hasNicknameMatch,
            titleOrNicknamePriority = titleOrNicknamePriority,
            fieldPriority = fieldPriority,
        )
    }

    /**
     * Evaluates a pre-normalized [PreparedDeviceSettingData] directly without per-keystroke
     * string joins, title re-matching, or [MatchResult] allocation. Returns [NO_MATCH_PRIORITY]
     * when the setting does not match, or its ranking priority (lower is better) otherwise.
     */
    internal fun evaluatePreparedMatchPriority(
        prepared: PreparedDeviceSettingData,
        query: SearchQueryContext,
        matchingNicknameIds: Set<String>,
        nickname: String?,
        textCache: SearchTextCache,
    ): Int {
        val titleOrNicknamePriority =
            matchTitleWithNickname(
                preparedTitle = prepared.preparedTitle,
                query = query,
                nickname = nickname,
                textCache = textCache,
            )

        // Best possible fieldPriority is PRIORITY_STARTS_WITH (1), so fieldPriority + 2 >= 3
        // (PRIORITY_WORD_STARTS_WITH). When title/nickname already beats or ties 3, neither
        // description nor keywords can improve the ranking priority, and hasMatch is already true.
        if (titleOrNicknamePriority <= SearchRankingUtils.PRIORITY_WORD_STARTS_WITH) {
            return titleOrNicknamePriority
        }

        var fieldPriority = SearchRankingUtils.PRIORITY_NO_MATCH
        prepared.preparedDescription?.let { desc ->
            val p = SearchRankingUtils.calculateMatchPriority(desc, query)
            if (p < fieldPriority) fieldPriority = p
        }
        if (fieldPriority > SearchRankingUtils.PRIORITY_STARTS_WITH) {
            prepared.preparedKeywords?.let { kw ->
                val p = SearchRankingUtils.calculateMatchPriority(kw, query)
                if (p < fieldPriority) fieldPriority = p
            }
        }

        val hasDirectMatch =
            !SearchRankingUtils.isOtherMatch(titleOrNicknamePriority) ||
                !SearchRankingUtils.isOtherMatch(fieldPriority)
        if (!hasDirectMatch && !matchingNicknameIds.contains(prepared.setting.id)) {
            return NO_MATCH_PRIORITY
        }

        return minOf(titleOrNicknamePriority, fieldPriority + 2)
    }

    private fun matchTitleWithNickname(
        preparedTitle: PreparedSearchText,
        query: SearchQueryContext,
        nickname: String?,
        textCache: SearchTextCache,
    ): Int {
        val effectiveNickname = nickname?.takeIf { it.isNotBlank() }
        if (effectiveNickname == null) {
            return SearchRankingUtils.calculateMatchPriority(preparedTitle, query)
        }
        if (!NicknameUtils.hasMultiple(effectiveNickname)) {
            return SearchRankingUtils.calculateMatchPriorityWithNickname(
                primaryText = preparedTitle,
                nickname = textCache.prepare(effectiveNickname),
                query = query,
            )
        }
        return NicknameUtils
            .split(effectiveNickname)
            .minOfOrNull { alias ->
                SearchRankingUtils.calculateMatchPriorityWithNickname(
                    primaryText = preparedTitle,
                    nickname = textCache.prepare(alias),
                    query = query,
                )
            }
            ?: SearchRankingUtils.calculateMatchPriority(preparedTitle, query)
    }

    fun rankingPriority(matchResult: MatchResult): Int {
        return minOf(
            matchResult.titleOrNicknamePriority,
            matchResult.fieldPriority + 2,
        )
    }

    fun areAllQueryTokensCovered(
        query: SearchQueryContext,
        title: String,
        description: String?,
        keywords: List<String>,
        nickname: String?,
        fuzzyMinScore: Int,
        fuzzyMaxEditDistance: Int,
        textCache: SearchTextCache? = null,
    ): Boolean {
        val supportingText =
            listOfNotNull(description, keywords.joinToString(" "), NicknameUtils.searchText(nickname))
                .joinToString(" ")
        if (textCache != null) {
            return SearchTokenCoveragePolicy.areAllTokensCovered(
                query = query,
                primaryText = textCache.prepare(title),
                supportingText = supportingText.takeIf { it.isNotBlank() }?.let(textCache::prepare),
                fuzzyMinScore = fuzzyMinScore,
                fuzzyMaxEditDistance = fuzzyMaxEditDistance,
            )
        }
        return SearchTokenCoveragePolicy.areAllTokensCovered(
            query = query,
            primaryText = title,
            supportingText = supportingText,
            fuzzyMinScore = fuzzyMinScore,
            fuzzyMaxEditDistance = fuzzyMaxEditDistance,
        )
    }
}
