package com.tk.quicksearch.searchEngines.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.settings.searchEngineSettings.QuickAnswerSourceExpandRequest

/**
 * What the Quick Answer button's long-press menu offers. Provided by the search screen while there
 * is a query and an AI provider key; null otherwise, so the button keeps its plain long press then.
 * Not static: it flips as the query empties and fills, and only the engine buttons read it.
 */
@Immutable
class QuickAnswerMenuActions(
    /** Opens the multi-model picker; set while the AI provider is the selected source. */
    val onSearchWithMultipleModels: (() -> Unit)?,
    /** Answers the query from Wikipedia; set while the AI provider is the selected source. */
    val onSearchWithWikipedia: ((String) -> Unit)?,
    /** Answers the query from the AI provider; set while Wikipedia is the selected source. */
    val onSearchWithAiProvider: ((String) -> Unit)?,
    val onOpenSettings: () -> Unit,
)

val LocalQuickAnswerMenuActions = compositionLocalOf<QuickAnswerMenuActions?> { null }

/**
 * Opens a search target the opposite way from a tap (app ↔ In-App Browser, or In-App Browser ↔
 * default browser for custom engines) for the given query. Does nothing when that would repeat the tap.
 * Provided by the search screen; null elsewhere (settings previews), where long press keeps its
 * fallback.
 */
val LocalSearchTargetAlternateOpen = compositionLocalOf<((String, SearchTarget) -> Unit)?> { null }

/** A search target button's long press, plus the menu it may open; call [Menu] inside the button. */
class SearchTargetLongPress internal constructor(
    val onLongClick: (() -> Unit)?,
    private val menu: @Composable () -> Unit,
) {
    @Composable
    fun Menu() = menu()
}

/**
 * Long press for a search target button: the Quick Answer button opens its menu
 * ([LocalQuickAnswerMenuActions]), and every other target opens the opposite way from a tap
 * (app ↔ In-App Browser) with [query]. Without either, runs [fallback] (Customize Search Engines).
 */
@Composable
fun rememberSearchTargetLongPress(
    target: SearchTarget?,
    query: () -> String,
    fallback: (() -> Unit)?,
): SearchTargetLongPress {
    var menuExpanded by remember { mutableStateOf(false) }
    val menuActions = LocalQuickAnswerMenuActions.current?.takeIf { target.isQuickAnswer() }
    if (menuActions == null) return SearchTargetLongPress(searchTargetLongPress(target, query, fallback)) {}
    return SearchTargetLongPress(onLongClick = { menuExpanded = true }) {
        QuickAnswerLongPressMenu(
            expanded = menuExpanded,
            onDismiss = { menuExpanded = false },
            actions = menuActions,
            query = query,
        )
    }
}

@Composable
private fun searchTargetLongPress(
    target: SearchTarget?,
    query: () -> String,
    fallback: (() -> Unit)?,
): (() -> Unit)? {
    val alternateOpen = LocalSearchTargetAlternateOpen.current
    // Quick Answer's fallback opens Search Engines settings; open its Source card there too.
    if (target.isQuickAnswer()) {
        return fallback?.let { openSettings ->
            {
                QuickAnswerSourceExpandRequest.request()
                openSettings()
            }
        }
    }
    if (target == null || alternateOpen == null) return fallback
    return { alternateOpen(query(), target) }
}

/** Accessibility label for [rememberSearchTargetLongPress]'s action on [target]. */
@Composable
fun searchTargetLongPressLabel(target: SearchTarget?): String {
    val labelRes =
        when {
            target.isQuickAnswer() ->
                if (LocalQuickAnswerMenuActions.current != null) {
                    R.string.settings_more_options_title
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
