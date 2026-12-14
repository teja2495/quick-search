package com.tk.quicksearch.search.searchScreen
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.tk.quicksearch.shared.ui.components.LocalOpenPopupTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

// ============================================================================
// Constants
// ============================================================================

private object ScrollBehaviorConstants {
    const val INITIAL_LAYOUT_DELAY_MS = 50L
    const val POLLING_INTERVAL_MS = 20L
    const val MAX_POLLING_ATTEMPTS = 10
    const val STABLE_COUNT_THRESHOLD = 2
}

// ============================================================================
// Helper Functions
// ============================================================================

/**
 * Waits for the scroll state's maxValue to stabilize, indicating content layout is complete.
 * Returns true if content was detected and stabilized, false otherwise.
 */
private suspend fun waitForContentStabilization(
    scrollState: ScrollState,
    initialDelayMs: Long = ScrollBehaviorConstants.INITIAL_LAYOUT_DELAY_MS,
    pollingIntervalMs: Long = ScrollBehaviorConstants.POLLING_INTERVAL_MS,
    maxAttempts: Int = ScrollBehaviorConstants.MAX_POLLING_ATTEMPTS,
    stableCountThreshold: Int = ScrollBehaviorConstants.STABLE_COUNT_THRESHOLD,
): Boolean {
    delay(initialDelayMs)

    var attempts = 0
    var lastMaxValue = 0
    var stableCount = 0

    while (attempts < maxAttempts) {
        delay(pollingIntervalMs)
        val currentMaxValue = scrollState.maxValue

        if (currentMaxValue > 0) {
            if (currentMaxValue == lastMaxValue) {
                stableCount++
                if (stableCount >= stableCountThreshold) {
                    return true
                }
            } else {
                stableCount = 0
                lastMaxValue = currentMaxValue
            }
        }
        attempts++
    }

    return scrollState.maxValue > 0
}

// ============================================================================
// Main Composable
// ============================================================================

/**
 * Handles scroll behavior for one-handed mode.
 *
 * When one-handed mode is active:
 * - Content is bottom-aligned via reverse scrolling in the layout
 * - Scrolls to top when a section is expanded (showing expanded content near search bar)
 *
 * The scroll behavior is triggered when content changes (query, results, permissions, etc.)
 * to ensure proper positioning after layout updates.
 */
@Composable
fun OneHandedModeScrollBehavior(
    scrollState: ScrollState,
    expandedSection: ExpandedSection,
    oneHandedMode: Boolean,
    query: String,
    displayAppsSize: Int,
    contactResultsSize: Int,
    appShortcutResultsSize: Int,
    fileResultsSize: Int,
    pinnedContactsSize: Int,
    pinnedAppShortcutsSize: Int,
    pinnedFilesSize: Int,
    settingResultsSize: Int,
    pinnedSettingsSize: Int,
    hasUsagePermission: Boolean,
    errorMessage: String?,
) {
    LaunchedEffect(
        query,
        displayAppsSize,
        contactResultsSize,
        appShortcutResultsSize,
        fileResultsSize,
        pinnedContactsSize,
        pinnedAppShortcutsSize,
        pinnedFilesSize,
        settingResultsSize,
        pinnedSettingsSize,
        hasUsagePermission,
        errorMessage,
        expandedSection,
        oneHandedMode,
    ) {
        if (!oneHandedMode) return@LaunchedEffect

        // Wait for content to stabilize before scrolling
        waitForContentStabilization(scrollState)

        // Only auto-position when a section is expanded to bring it near the search bar
        if (expandedSection != ExpandedSection.NONE) {
            // Expanded lists scroll from the top in every layout (SearchLayoutSpec.resultsAnchoredToBottom).
            scrollState.scrollTo(0)
        }
    }
}

/**
 * Handles keyboard visibility based on scroll position when overlay mode is off.
 *
 * The keyboard closes when the user scrolls away from where the content starts: down from the top,
 * or up from the bottom when results are anchored there, where scrolling runs in reverse. Both
 * directions raise the scroll value, so this needs no layout flag. Reaching a scroll boundary
 * leaves the keyboard closed.
 */
@Composable
fun ScrollBasedKeyboardBehavior(
    scrollState: ScrollState,
    overlayModeEnabled: Boolean,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val openPopupTracker = LocalOpenPopupTracker.current
    
    if (overlayModeEnabled) return
    
    val threshold = 100
    
    LaunchedEffect(scrollState) {
        var previousScrollValue = scrollState.value
        
        snapshotFlow { scrollState.value }
            .distinctUntilChanged()
            .collect { currentScrollValue ->
                val maxScroll = scrollState.maxValue
                
                if (maxScroll == 0) {
                    previousScrollValue = currentScrollValue
                    return@collect
                }
                
                val scrollDelta = currentScrollValue - previousScrollValue
                val hasScrolled = kotlin.math.abs(scrollDelta) > 0
                
                // Only the user's own scrolls close the keyboard. A popup's text field opening its
                // keyboard resizes this window too, which moves the scroll position; hiding then
                // would close the popup field's keyboard right after it opens.
                if (!hasScrolled || !scrollState.isScrollInProgress ||
                    openPopupTracker?.hasOpenPopup == true
                ) {
                    previousScrollValue = currentScrollValue
                    return@collect
                }
                
                if (scrollDelta > 0 && currentScrollValue > threshold) {
                    keyboardController?.hide()
                }
                
                previousScrollValue = currentScrollValue
            }
    }
}
