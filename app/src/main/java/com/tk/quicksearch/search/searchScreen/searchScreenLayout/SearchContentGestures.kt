package com.tk.quicksearch.search.searchScreen.searchScreenLayout

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import com.tk.quicksearch.search.core.*
import com.tk.quicksearch.search.searchHistory.SearchHistoryTab
import com.tk.quicksearch.searchEngines.*

@Composable
internal fun rememberSearchContentOverscrollConnection(
    bottomOneHandedOverscrollEnabled: Boolean,
    launcherOverscrollUpEnabled: Boolean,
    launcherOverscrollDownEnabled: Boolean,
    onBottomOneHandedOverscrollUp: () -> Unit,
    onLauncherOverscrollUp: () -> Unit,
    onLauncherOverscrollDown: () -> Unit,
    /**
     * Whether the content sits at its visual top (no more room to scroll toward the top edge).
     * Swipe down only runs for drags that start there, so pulling a long Home back to the top
     * doesn't fire it partway through the same drag.
     */
    isAtVisualTop: () -> Boolean = { true },
): NestedScrollConnection {
    val oneHandedUpEnabled by rememberUpdatedState(bottomOneHandedOverscrollEnabled)
    val upEnabled by rememberUpdatedState(launcherOverscrollUpEnabled)
    val downEnabled by rememberUpdatedState(launcherOverscrollDownEnabled)
    val onOneHandedUp by rememberUpdatedState(onBottomOneHandedOverscrollUp)
    val onUp by rememberUpdatedState(onLauncherOverscrollUp)
    val onDown by rememberUpdatedState(onLauncherOverscrollDown)
    val atVisualTop by rememberUpdatedState(isAtVisualTop)
    // One connection for the screen's lifetime, so the per-drag flag survives recomposition
    // (the callbacks are recreated on every one).
    return remember {
        object : NestedScrollConnection {
            // A drag delivers a scroll event every frame; run the action once per drag, not
            // on every frame that moves past the threshold.
            var handledThisDrag = false
            var dragInProgress = false
            var dragStartedAtTop = false

            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput && !dragInProgress) {
                    dragInProgress = true
                    dragStartedAtTop = atVisualTop()
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (handledThisDrag || source != NestedScrollSource.UserInput) return Offset.Zero
                when {
                    available.y < -OVERSCROLL_FOCUS_THRESHOLD_PX -> {
                        if (oneHandedUpEnabled) onOneHandedUp()
                        if (upEnabled) onUp()
                        if (oneHandedUpEnabled || upEnabled) handledThisDrag = true
                    }
                    available.y > OVERSCROLL_FOCUS_THRESHOLD_PX && downEnabled && dragStartedAtTop -> {
                        onDown()
                        handledThisDrag = true
                    }
                }
                return Offset.Zero
            }

            // Called when the finger lifts, ending the drag.
            override suspend fun onPreFling(available: Velocity): Velocity {
                handledThisDrag = false
                dragInProgress = false
                return Velocity.Zero
            }
        }
    }
}

internal fun Modifier.searchHistoryExpandedTabSwipe(
    enabled: Boolean,
    canSwitchTabs: Boolean,
    selectedTab: SearchHistoryTab,
    onTabSelected: (SearchHistoryTab) -> Unit,
): Modifier {
    if (!enabled) return this
    return pointerInput(selectedTab, canSwitchTabs) {
        var totalHorizontalDrag = 0f
        detectHorizontalDragGestures(
            onDragStart = { totalHorizontalDrag = 0f },
            onHorizontalDrag = { change, dragAmount ->
                totalHorizontalDrag += dragAmount
                change.consume()
            },
            onDragEnd = {
                if (canSwitchTabs) {
                    when {
                        totalHorizontalDrag <= -SEARCH_HISTORY_TAB_SWIPE_THRESHOLD_PX &&
                            selectedTab != SearchHistoryTab.RECENTLY_OPENED ->
                            onTabSelected(SearchHistoryTab.RECENTLY_OPENED)

                        totalHorizontalDrag >= SEARCH_HISTORY_TAB_SWIPE_THRESHOLD_PX &&
                            selectedTab != SearchHistoryTab.SEARCHES ->
                            onTabSelected(SearchHistoryTab.SEARCHES)
                    }
                }
                totalHorizontalDrag = 0f
            },
            onDragCancel = { totalHorizontalDrag = 0f },
        )
    }
}

internal const val SEARCH_HISTORY_TAB_SWIPE_THRESHOLD_PX = 64f
internal const val OVERSCROLL_FOCUS_THRESHOLD_PX = 24f
