package com.tk.quicksearch.searchEngines.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.searchEngines.SearchEngine

/**
 * Opens the multi-model picker for the current query. Provided by the search screen while there is
 * a query; null otherwise, so the AI search button keeps its plain long press then. Not static: it
 * flips as the query empties and fills, and only the engine buttons read it.
 */
val LocalAiSearchMultiModelLauncher = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Long press for a search target button: the AI search button opens the multi-model picker, and
 * every other target runs [fallback] (Customize Search Engines).
 */
@Composable
fun searchTargetLongPress(
    target: SearchTarget?,
    fallback: (() -> Unit)?,
): (() -> Unit)? {
    val launcher = LocalAiSearchMultiModelLauncher.current
    val isAiSearch = target is SearchTarget.Engine && target.engine == SearchEngine.DIRECT_SEARCH
    return if (isAiSearch && launcher != null) launcher else fallback
}

/** Accessibility label for [searchTargetLongPress]'s action on [target]. */
@Composable
fun searchTargetLongPressLabel(target: SearchTarget?): String {
    val opensPicker =
        LocalAiSearchMultiModelLauncher.current != null &&
            target is SearchTarget.Engine && target.engine == SearchEngine.DIRECT_SEARCH
    return stringResource(
        if (opensPicker) R.string.ai_search_multi_model_action else R.string.customize_search_engines,
    )
}
