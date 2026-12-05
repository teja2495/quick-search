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
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.searchScreen.performHomeGesture
import com.tk.quicksearch.shared.util.cachedDefaultHomeAppStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The Home double-tap gesture setting, read for the widgets page. */
private data class WidgetPanelDoubleTapSetting(
    val action: HomeSwipeGestureAction,
    val customActionJson: String?,
    val aliasTarget: String?,
)

/**
 * Runs the Home double-tap action from the widgets page, or null when none is set so the page's
 * single taps aren't held back waiting for a second one. Read on each entry to the page, which
 * is disposed while Settings is shown, so a changed setting applies when the page comes back.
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
    val appContext = context.applicationContext
    val setting by produceState<WidgetPanelDoubleTapSetting?>(null, appContext) {
        value =
            withContext(Dispatchers.IO) {
                val preferences = UserAppPreferences(appContext)
                WidgetPanelDoubleTapSetting(
                    action = preferences.actionFor(HomeGesture.DOUBLE_TAP),
                    customActionJson = preferences.customActionFor(HomeGesture.DOUBLE_TAP),
                    aliasTarget = preferences.aliasTargetFor(HomeGesture.DOUBLE_TAP),
                )
            }
    }
    val currentOnCloseQuickSearch by rememberUpdatedState(onCloseQuickSearch)
    val currentOnNavigateToSearch by rememberUpdatedState(onNavigateToSearch)
    val current = setting?.takeIf { it.action != HomeSwipeGestureAction.NONE } ?: return null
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
