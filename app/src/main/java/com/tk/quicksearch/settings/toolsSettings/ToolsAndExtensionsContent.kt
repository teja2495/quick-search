package com.tk.quicksearch.settings.toolsSettings

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.app.navigation.detectHorizontalDominantDrag
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import com.tk.quicksearch.settings.shared.settingsRoute.SettingsScreenCallbacks
import com.tk.quicksearch.settings.shared.settingsRoute.SettingsScreenState
import com.tk.quicksearch.shared.ui.components.AppTopAppBar
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.launch

private val TabFlingVelocity = 400.dp

/** Keeps the header tabs together on tablets. */
private val TabsMaxWidth = 400.dp

private enum class ToolsPageTab(@param:StringRes val titleRes: Int) {
    TOOLS(R.string.settings_tools_title),
    EXTENSIONS(R.string.settings_extensions_title),
}

/** The Tools & Extensions page: tabs in the header, then the selected tab's content. */
@Composable
internal fun ColumnScope.ToolsAndExtensionsContent(
    state: SettingsScreenState,
    callbacks: SettingsScreenCallbacks,
    context: Context,
    onNavigateToDetail: (SettingsDetailType) -> Unit,
    toolsScrollState: ScrollState,
) {
    val initialTab =
        remember {
            if (ToolsNavigationMemory.consumeExtensionsTabRequest()) ToolsPageTab.EXTENSIONS else ToolsPageTab.TOOLS
        }
    val pagerState = rememberPagerState(initialPage = initialTab.ordinal) { ToolsPageTab.entries.size }
    val scope = rememberCoroutineScope()

    AppTopAppBar(
        title = stringResource(R.string.settings_tools_extensions_title),
        onBack = callbacks.onBack,
        modifier = Modifier.padding(bottom = DesignTokens.SpacingLarge),
        titleContent = {
            ToolsPageTabs(
                selectedTab = ToolsPageTab.entries[pagerState.targetPage],
                onTabSelected = { tab -> scope.launch { pagerState.animateScrollToPage(tab.ordinal) } },
            )
        },
    )
    // tabSwipe drives the pager, so the pager itself takes no drags.
    HorizontalPager(
        state = pagerState,
        modifier = Modifier.weight(1f).fillMaxWidth().tabSwipe(pagerState),
        userScrollEnabled = false,
        key = { ToolsPageTab.entries[it] },
    ) { page ->
        Column(modifier = Modifier.fillMaxSize()) {
            when (ToolsPageTab.entries[page]) {
                ToolsPageTab.TOOLS ->
                    ToolsDetailContent(state, callbacks, context, onNavigateToDetail, toolsScrollState)
                ToolsPageTab.EXTENSIONS -> ExtensionsDetailContent(state, callbacks)
            }
        }
    }
}

/**
 * Swipes between tabs, with the page following the finger. A swipe with no tab in its direction is
 * left alone, so swiping right on the first tab still goes back (see `settingsSwipeBack`). A plain
 * pager would consume that swipe.
 */
@Composable
private fun Modifier.tabSwipe(pagerState: PagerState): Modifier {
    val scope = rememberCoroutineScope()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return pointerInput(pagerState, isRtl) {
        val flingVelocityPx = TabFlingVelocity.toPx()
        val velocityTracker = VelocityTracker()
        var startPage = 0
        // Positive moves toward the next tab. In RTL the tabs run right to left.
        fun forward(amount: Float) = if (isRtl) amount else -amount

        fun settle(page: Int) {
            scope.launch { pagerState.animateScrollToPage(page.coerceIn(0, pagerState.pageCount - 1)) }
        }
        detectHorizontalDominantDrag(
            canStart = { amount ->
                if (forward(amount) > 0f) pagerState.canScrollForward else pagerState.canScrollBackward
            },
            onDragStart = {
                velocityTracker.resetTracking()
                startPage = pagerState.settledPage
            },
            onHorizontalDrag = { change, amount ->
                velocityTracker.addPointerInputChange(change)
                pagerState.dispatchRawDelta(forward(amount))
            },
            onDragEnd = {
                val velocity = forward(velocityTracker.calculateVelocity().x)
                settle(
                    when {
                        velocity >= flingVelocityPx -> startPage + 1
                        velocity <= -flingVelocityPx -> startPage - 1
                        else -> pagerState.currentPage
                    },
                )
            },
            onDragCancel = { settle(pagerState.currentPage) },
        )
    }
}

/** Material 3 primary tabs, transparent like the page header they sit in. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolsPageTabs(
    selectedTab: ToolsPageTab,
    onTabSelected: (ToolsPageTab) -> Unit,
) {
    PrimaryTabRow(
        selectedTabIndex = selectedTab.ordinal,
        modifier = Modifier.widthIn(max = TabsMaxWidth).padding(end = DesignTokens.SpacingLarge),
        containerColor = Color.Transparent,
        contentColor = AppColors.Accent,
        divider = {},
    ) {
        ToolsPageTab.entries.forEach { tab ->
            Tab(
                selected = tab == selectedTab,
                onClick = { onTabSelected(tab) },
                selectedContentColor = AppColors.Accent,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                text = {
                    Text(
                        text = stringResource(tab.titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
        }
    }
}
