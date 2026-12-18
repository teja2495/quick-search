package com.tk.quicksearch.widgetsPanel

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.data.preferences.HomeGesture
import com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction
import com.tk.quicksearch.search.searchScreen.homeDoubleTapAction
import com.tk.quicksearch.search.searchScreen.homeDoubleTapNeedsAccessibility
import com.tk.quicksearch.search.searchScreen.performHomeGesture
import com.tk.quicksearch.search.searchScreen.rememberDoubleTapAccessibilityPrompt
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.shared.util.cachedDefaultHomeAppStatus
import com.tk.quicksearch.shared.util.isDefaultHomeApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The Home double-tap gesture setting, read for the widgets page. */
private data class WidgetPanelDoubleTapSetting(
    val action: HomeSwipeGestureAction,
    val customActionJson: String?,
    val aliasTarget: String?,
    val needsAccessibility: Boolean,
)

/**
 * Runs the Home double-tap action from the widgets page, or null when none is set so the page's
 * single taps aren't held back waiting for a second one. An unset double tap that only lacks the
 * accessibility permission asks for it instead. Read on each entry to the page and on resume, so a
 * changed setting or permission applies when the page comes back.
 * Search engine and tool targets open on the search page.
 */
@Composable
internal fun rememberWidgetPanelDoubleTap(
    viewModel: SearchViewModel,
    onCloseQuickSearch: () -> Unit,
    onNavigateToSearch: () -> Unit,
): (() -> Unit)? {
    val context = LocalContext.current
    val view = LocalView.current
    val promptAccessibility = rememberDoubleTapAccessibilityPrompt()
    val resumeRefreshKey = rememberResumeRefreshKey()
    val setting by produceState<WidgetPanelDoubleTapSetting?>(null, viewModel, resumeRefreshKey) {
        value =
            withContext(Dispatchers.IO) {
                val preferences = viewModel.userPreferences
                val isDefaultLauncher = context.isDefaultHomeApp()
                WidgetPanelDoubleTapSetting(
                    action = preferences.homeDoubleTapAction(context, isDefaultLauncher),
                    customActionJson = preferences.customActionFor(HomeGesture.DOUBLE_TAP),
                    aliasTarget = preferences.aliasTargetFor(HomeGesture.DOUBLE_TAP),
                    needsAccessibility = preferences.homeDoubleTapNeedsAccessibility(context, isDefaultLauncher),
                )
            }
    }
    val currentOnCloseQuickSearch by rememberUpdatedState(onCloseQuickSearch)
    val currentOnNavigateToSearch by rememberUpdatedState(onNavigateToSearch)
    val current = setting?.takeIf { it.needsAccessibility || it.action != HomeSwipeGestureAction.NONE } ?: return null
    if (current.needsAccessibility) return remember(promptAccessibility) { { promptAccessibility() } }
    return remember(current, viewModel, context, view) {
        {
            current.action.performHomeGesture(
                current.customActionJson,
                current.aliasTarget,
                context,
                view,
                onAliasTarget = { action, targetId ->
                    if (action == HomeSwipeGestureAction.TOOL) {
                        viewModel.activateGestureTool(targetId)
                    } else {
                        viewModel.activateGestureSearchTarget(targetId)
                    }
                    currentOnNavigateToSearch()
                },
                // As the default launcher, close never leaves Quick Search (same as on Home).
                onCloseQuickSearch = {
                    if (!context.cachedDefaultHomeAppStatus()) currentOnCloseQuickSearch()
                },
            )
        }
    }
}
