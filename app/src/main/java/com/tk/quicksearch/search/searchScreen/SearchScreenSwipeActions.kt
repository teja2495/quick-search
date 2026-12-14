package com.tk.quicksearch.search.searchScreen

import androidx.compose.runtime.SideEffect
import com.tk.quicksearch.overlay.LocalOverlaySwipeHandlers
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.search.apps.LocalAllAppsDrawerController
import com.tk.quicksearch.shared.util.openNotificationShade
import com.tk.quicksearch.shared.util.openQuickSettings
import com.tk.quicksearch.search.data.preferences.SwipeGestureAction
import com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import com.tk.quicksearch.widgets.customButtonsWidget.WidgetActionActivity
import com.tk.quicksearch.shared.util.hapticGestureTriggered
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.launch

private const val BOTTOM_BAR_SWIPE_THRESHOLD_PX = 24f

internal data class SearchScreenSwipeActions(
    val onLauncherSwipeUp: () -> Unit,
    val onLauncherSwipeDown: () -> Unit,
    val bottomBarSwipeModifier: Modifier,
)

@Composable
internal fun rememberSearchScreenSwipeActions(
    swipeUpAction: SwipeGestureAction,
    swipeDownAction: SwipeGestureAction,
    swipeUpAliasTarget: String?,
    swipeDownAliasTarget: String?,
    homeSwipeUpAction: HomeSwipeGestureAction,
    homeSwipeDownAction: HomeSwipeGestureAction,
    homeSwipeUpCustomActionJson: String?,
    homeSwipeDownCustomActionJson: String?,
    homeSwipeUpAliasTarget: String?,
    homeSwipeDownAliasTarget: String?,
    onGestureAliasTarget: (Enum<*>, String) -> Unit,
    onCloseQuickSearch: () -> Unit,
    isImeVisible: Boolean,
    searchFocusRequester: FocusRequester,
    keyboardController: androidx.compose.ui.platform.SoftwareKeyboardController?,
    isGestureBlocked: () -> Boolean = { false },
    // While a query is typed, only the keyboard open/close swipes run; every other action is off.
    hasQuery: Boolean = false,
): SearchScreenSwipeActions {
    val context = LocalContext.current
    val view = LocalView.current
    val allAppsDrawer = LocalAllAppsDrawerController.current
    val onLauncherSwipeUp: () -> Unit = {
        when {
            isGestureBlocked() -> Unit
            swipeUpAction == SwipeGestureAction.OPEN_KEYBOARD && !isImeVisible -> {
                hapticGestureTriggered(view)
                searchFocusRequester.requestFocus()
                keyboardController?.show()
            }
            swipeUpAction == SwipeGestureAction.CLOSE_KEYBOARD_OR_NOTIFICATIONS && isImeVisible -> {
                hapticGestureTriggered(view)
                keyboardController?.hide()
            }
            hasQuery -> Unit
            swipeUpAction == SwipeGestureAction.SEARCH_ENGINE || swipeUpAction == SwipeGestureAction.TOOL ->
                swipeUpAliasTarget?.let {
                    hapticGestureTriggered(view)
                    onGestureAliasTarget(swipeUpAction, it)
                }
            else ->
                homeSwipeUpAction.performHomeGesture(
                    homeSwipeUpCustomActionJson,
                    homeSwipeUpAliasTarget,
                    context,
                    view,
                    { action, target -> onGestureAliasTarget(action, target) },
                    onCloseQuickSearch,
                    allAppsDrawer::open,
                )
        }
    }
    val onLauncherSwipeDown: () -> Unit = {
        when {
            isGestureBlocked() -> Unit
            swipeDownAction == SwipeGestureAction.OPEN_KEYBOARD && !isImeVisible -> {
                hapticGestureTriggered(view)
                searchFocusRequester.requestFocus()
                keyboardController?.show()
            }
            swipeDownAction == SwipeGestureAction.CLOSE_KEYBOARD_OR_NOTIFICATIONS && isImeVisible -> {
                hapticGestureTriggered(view)
                keyboardController?.hide()
            }
            hasQuery -> Unit
            swipeDownAction == SwipeGestureAction.SEARCH_ENGINE || swipeDownAction == SwipeGestureAction.TOOL ->
                swipeDownAliasTarget?.let {
                    hapticGestureTriggered(view)
                    onGestureAliasTarget(swipeDownAction, it)
                }
            else ->
                homeSwipeDownAction.performHomeGesture(
                    homeSwipeDownCustomActionJson,
                    homeSwipeDownAliasTarget,
                    context,
                    view,
                    { action, target -> onGestureAliasTarget(action, target) },
                    onCloseQuickSearch,
                    allAppsDrawer::open,
                )
        }
    }
    // The engine strip and search bar (top or bottom) sit outside the results area, so they need
    // their own vertical drag detector to forward the same swipe gestures. Their inner
    // scrollers are horizontal only, so vertical drags reach this detector unconsumed.
    // Unlike the results area (where swipe up would compete with scrolling), these surfaces
    // don't scroll vertically, so both directions fire regardless of the query.
    val currentOnLauncherSwipeUp by rememberUpdatedState(onLauncherSwipeUp)
    val currentOnLauncherSwipeDown by rememberUpdatedState(onLauncherSwipeDown)
    val bottomBarSwipeModifier =
        Modifier.pointerInput(Unit) {
            // Watch in the Initial pass so children that consume touches (the search
            // TextField's tap/selection handling) can't swallow the swipe first. The gesture
            // is only claimed once it is clearly vertical, so taps, cursor placement, and
            // horizontal scrolling (engine strip, long queries) still reach the children.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var totalX = 0f
                var totalY = 0f
                var claimed = false
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        if (claimed) change.consume()
                        break
                    }
                    if (claimed) {
                        change.consume()
                        continue
                    }
                    val delta = change.positionChange()
                    totalX += delta.x
                    totalY += delta.y
                    if (abs(totalX) > viewConfiguration.touchSlop && abs(totalX) >= abs(totalY)) break
                    if (abs(totalY) > BOTTOM_BAR_SWIPE_THRESHOLD_PX && abs(totalY) > abs(totalX)) {
                        claimed = true
                        change.consume()
                        if (totalY < 0f) {
                            currentOnLauncherSwipeUp()
                        } else {
                            currentOnLauncherSwipeDown()
                        }
                    }
                }
            }
        }

    // In the overlay, swipes on the scrim around the cards run the same up/down actions.
    val overlaySwipeHandlers = LocalOverlaySwipeHandlers.current
    SideEffect {
        overlaySwipeHandlers?.onSwipeUp = onLauncherSwipeUp
        overlaySwipeHandlers?.onSwipeDown = onLauncherSwipeDown
    }

    return SearchScreenSwipeActions(onLauncherSwipeUp, onLauncherSwipeDown, bottomBarSwipeModifier)
}

internal fun HomeSwipeGestureAction.performHomeGesture(
    actionJson: String?,
    aliasTarget: String?,
    context: android.content.Context,
    view: android.view.View,
    onAliasTarget: (HomeSwipeGestureAction, String) -> Unit,
    onCloseQuickSearch: () -> Unit,
    onOpenAllApps: () -> Unit = {},
) {
    val runsHere =
        when (this) {
            HomeSwipeGestureAction.SEARCH_ENGINE,
            HomeSwipeGestureAction.TOOL -> aliasTarget != null
            HomeSwipeGestureAction.CUSTOM -> actionJson != null
            HomeSwipeGestureAction.OPEN_QUICK_SEARCH,
            HomeSwipeGestureAction.PINNED_GLANCE,
            HomeSwipeGestureAction.WIDGETS_PANEL,
            HomeSwipeGestureAction.PLAY_PAUSE_MEDIA,
            HomeSwipeGestureAction.NONE,
            -> false
            else -> true
        }
    if (runsHere) hapticGestureTriggered(view)
    when (this) {
        HomeSwipeGestureAction.CLOSE_QUICK_SEARCH -> onCloseQuickSearch()
        HomeSwipeGestureAction.LOCK_SCREEN -> LockScreenAccessibilityService.lockScreen(context)
        HomeSwipeGestureAction.NOTIFICATION_PANEL -> context.openNotificationShade()
        HomeSwipeGestureAction.QUICK_SETTINGS -> context.openQuickSettings()
        HomeSwipeGestureAction.ALL_APPS -> onOpenAllApps()
        HomeSwipeGestureAction.CUSTOM -> {
            CustomWidgetButtonAction.fromJson(actionJson)?.let { action ->
                WidgetActionActivity.launch(context, action)
            }
        }
        HomeSwipeGestureAction.SEARCH_ENGINE,
        HomeSwipeGestureAction.TOOL -> aliasTarget?.let { onAliasTarget(this, it) }
        // Notch-only actions; the notch overlay runs these itself.
        HomeSwipeGestureAction.OPEN_QUICK_SEARCH,
        HomeSwipeGestureAction.PINNED_GLANCE,
        HomeSwipeGestureAction.WIDGETS_PANEL,
        HomeSwipeGestureAction.PLAY_PAUSE_MEDIA,
        HomeSwipeGestureAction.NONE,
        -> Unit
    }
}
