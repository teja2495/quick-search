package com.tk.quicksearch.searchEngines.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.searchEngines.SearchEngine

/**
 * Opens the multi-model picker for the current query. Provided by the search screen while there is
 * a query; null otherwise, so the Quick Answer button keeps its plain long press then. Not static: it
 * flips as the query empties and fills, and only the engine buttons read it.
 */
val LocalQuickAnswerMultiModelLauncher = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Opens a search target the opposite way from a tap (app ↔ In-App Browser, or In-App Browser ↔
 * default browser for custom engines) for the given query. Does nothing when that would repeat the tap.
 * Provided by the search screen; null elsewhere (settings previews), where long press keeps its
 * fallback.
 */
val LocalSearchTargetAlternateOpen = compositionLocalOf<((String, SearchTarget) -> Unit)?> { null }

/**
 * Long press for a search target button: the Quick Answer button opens the multi-model picker, and
 * every other target opens the opposite way from a tap (app ↔ In-App Browser) with [query]. Without
 * either, runs [fallback] (Customize Search Engines).
 */
@Composable
fun searchTargetLongPress(
    target: SearchTarget?,
    query: () -> String,
    fallback: (() -> Unit)?,
): (() -> Unit)? {
    val launcher = LocalQuickAnswerMultiModelLauncher.current
    val alternateOpen = LocalSearchTargetAlternateOpen.current
    if (target.isQuickAnswer()) return launcher ?: fallback
    if (target == null || alternateOpen == null) return fallback
    return { alternateOpen(query(), target) }
}

/** Accessibility label for [searchTargetLongPress]'s action on [target]. */
@Composable
fun searchTargetLongPressLabel(target: SearchTarget?): String {
    val labelRes =
        when {
            target.isQuickAnswer() ->
                if (LocalQuickAnswerMultiModelLauncher.current != null) {
                    R.string.quick_answer_multi_model_action
                } else {
                    R.string.customize_search_engines
                }
            target is SearchTarget.Custom && LocalSearchTargetAlternateOpen.current != null ->
                R.string.in_app_browser_open_in_browser
            target != null && LocalSearchTargetAlternateOpen.current != null ->
                R.string.search_engine_open_alternate_action
            else -> R.string.customize_search_engines
        }
    return stringResource(labelRes)
}

private fun SearchTarget?.isQuickAnswer(): Boolean =
    this is SearchTarget.Engine && engine == SearchEngine.DIRECT_SEARCH
