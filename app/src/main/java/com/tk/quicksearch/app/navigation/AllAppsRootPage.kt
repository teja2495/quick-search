package com.tk.quicksearch.app.navigation

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import com.tk.quicksearch.search.apps.AllAppsPage
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.searchScreen.shouldCloseSearchSurfaceAfterExternalNavigation
import com.tk.quicksearch.shared.util.cachedDefaultHomeAppStatus
import com.tk.quicksearch.shared.util.hapticGestureThreshold

private const val ALL_APPS_BACK_SWIPE_THRESHOLD_PX = 140f

/**
 * All Apps as the root page beside Search, opened by a left or right swipe set to All Apps. Swiping
 * the other way or going back returns to Search, as does opening an app.
 */
@Composable
internal fun AllAppsRootPage(
    page: RootDestination,
    viewModel: SearchViewModel,
    uiState: SearchUiState,
    returnToOverlay: Boolean,
    onNavigateToSearch: () -> Unit,
) {
    val activity = LocalActivity.current
    val view = LocalView.current
    val pageSwipeController = LocalPageSwipeController.current
    val latestOnNavigateToSearch by rememberUpdatedState(onNavigateToSearch)
    val latestAutoClose by rememberUpdatedState(uiState.autoCloseOverlay)
    // Search handles this event itself, but isn't composed while this page is shown.
    LaunchedEffect(viewModel, activity) {
        viewModel.externalNavigationEvent.collect {
            val shouldClose =
                shouldCloseSearchSurfaceAfterExternalNavigation(
                    autoCloseEnabled = latestAutoClose,
                    isOverlayPresentation = false,
                    isDefaultLauncher = activity?.cachedDefaultHomeAppStatus() == true,
                )
            if (shouldClose) activity?.finish()
        }
    }
    PageBackHandler(onBack = onNavigateToSearch)
    val backDirection = if (page == RootDestination.AllAppsLeft) -1 else 1
    AllAppsPage(
        viewModel = viewModel,
        uiState = uiState,
        modifier =
            Modifier.pointerInput(pageSwipeController, backDirection) {
                detectPageSwipe(
                    controller = pageSwipeController,
                    thresholdPx = ALL_APPS_BACK_SWIPE_THRESHOLD_PX,
                    targetFor = { direction -> RootDestination.Search.takeIf { direction == backDirection } },
                    onSwipe = { direction -> if (direction == backDirection) latestOnNavigateToSearch() },
                    onThresholdCrossed = { hapticGestureThreshold(view, it) },
                )
            },
        onLeaveForLaunch = {
            // The keyboard must not come back over the app that is opening.
            viewModel.setSearchKeyboardRestoreRequest(false)
            // Going back to the overlay here would draw it over that app.
            if (returnToOverlay) activity?.finish() else onNavigateToSearch()
        },
    )
}
