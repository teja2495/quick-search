package com.tk.quicksearch.search.searchScreen.searchScreenLayout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import com.tk.quicksearch.search.core.SectionRenderContext

/** Not snapshot state; only read while composing. */
private class RetainedHomeSection {
    var lastContext: SectionRenderContext? = null
    var visibility: MutableTransitionState<Boolean>? = null
}

/**
 * Shows a Home section and, when its last item goes (such as unpinning the only pinned contact),
 * keeps drawing it from its last items while it collapses away like a dismissed At a Glance row,
 * instead of vanishing. While [enabled] is off (a query is typed) it never lingers. It only
 * animates leaving; the section's arrival is left to [HomeLoadingAnimatedContent].
 */
@Composable
internal fun HomeSectionExit(
    enabled: Boolean,
    hasItems: Boolean,
    context: SectionRenderContext,
    content: @Composable (SectionRenderContext) -> Unit,
) {
    val holder = remember { RetainedHomeSection() }
    val visibility =
        holder.visibility?.takeIf { enabled }
            ?: MutableTransitionState(hasItems).also { holder.visibility = it }
    if (!enabled) holder.visibility = null
    if (hasItems) holder.lastContext = context
    // Reading the transition state here recomposes once the section has finished collapsing.
    val collapsed = !visibility.targetState && visibility.isIdle
    val shown =
        when {
            hasItems -> context
            enabled && !collapsed -> holder.lastContext
            else -> null
        }
    SideEffect { visibility.targetState = hasItems }
    if (shown == null) return
    AnimatedVisibility(
        visibleState = visibility,
        enter = EnterTransition.None,
        exit = HomeRowExitTransition,
    ) {
        CompositionLocalProvider(LocalAnimateResultRowRemoval provides true) { content(shown) }
    }
}
