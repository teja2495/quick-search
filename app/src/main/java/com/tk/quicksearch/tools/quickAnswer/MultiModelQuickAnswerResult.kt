package com.tk.quicksearch.tools.quickAnswer

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.QuickAnswerState
import com.tk.quicksearch.search.core.QuickAnswerStatus
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.PhoneEmailLinkifiedText

/**
 * One AI answer card for several models: swiping anywhere on the card moves only the answer inside
 * it, and the footer follows the page to name its model and provider (where the single-model card
 * shows the wordmark). Small dots pinned above the footer show which model is in view.
 */
@Composable
internal fun MultiModelQuickAnswerResult(
    quickAnswerState: QuickAnswerState,
    showWallpaperBackground: Boolean,
    onPhoneNumberClick: (String) -> Unit,
    onEmailClick: (String) -> Unit,
) {
    val pages = quickAnswerState.modelPages
    // A new question starts back on the first model.
    val pagerState = key(quickAnswerState.activeQuery) { rememberPagerState(pageCount = { pages.size }) }
    val currentPage = pages.getOrNull(pagerState.currentPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))
    Box(modifier = Modifier.fillMaxWidth().cardPageSwipe(pagerState)) {
        GeminiResultCard(
            showWallpaperBackground = showWallpaperBackground,
            showAttribution = false,
            usedModelId = currentPage?.modelId,
            llmProviderId = currentPage?.providerId ?: QuickAnswerLlmProviderId.GEMINI,
            copyText = currentPage?.answer?.takeIf { currentPage.status == QuickAnswerStatus.Success },
            showSpeakAndShare = true,
            footerText =
                currentPage?.let { page ->
                    stringResource(
                        R.string.common_dot_separated,
                        page.modelDisplayName,
                        aiProviderDisplayName(page.providerId),
                    )
                },
            aboveFooter = {
                ModelPageIndicator(
                    pagerState = pagerState,
                    pageCount = pages.size,
                    modifier = Modifier.padding(bottom = DesignTokens.SpacingMedium),
                )
            },
        ) {
            // The card-wide swipe drives the pager, so the pager itself takes no drags.
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth().padding(vertical = DesignTokens.SpacingLarge),
                verticalAlignment = Alignment.Top,
                userScrollEnabled = false,
                key = { index -> pages.getOrNull(index)?.let { "${it.providerId.storageValue}:${it.modelId}" } ?: index },
            ) { index ->
                pages.getOrNull(index)?.let { page ->
                    ModelAnswerContent(
                        page = page,
                        onPhoneNumberClick = onPhoneNumberClick,
                        onEmailClick = onEmailClick,
                    )
                }
            }
        }
    }
}

/**
 * Turns a horizontal drag anywhere on the card into a page swipe: the answer follows the finger,
 * then settles on the next or previous page after a fling, or the nearest one after a slow drag.
 */
@Composable
private fun Modifier.cardPageSwipe(pagerState: PagerState): Modifier {
    val scope = rememberCoroutineScope()
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val flingThreshold = with(LocalDensity.current) { PageFlingVelocityThreshold.toPx() }
    val dragState = rememberDraggableState { delta -> pagerState.dispatchRawDelta(-delta) }
    return draggable(
        state = dragState,
        orientation = Orientation.Horizontal,
        enabled = pagerState.pageCount > 1,
        // In RTL the pages run right to left, so a drag to the right moves forward.
        reverseDirection = isRtl,
        onDragStopped = { velocity ->
            val start = pagerState.settledPage
            val target =
                when {
                    velocity < -flingThreshold -> start + 1
                    velocity > flingThreshold -> start - 1
                    else -> pagerState.currentPage
                }.coerceIn(0, pagerState.pageCount - 1)
            scope.launch { pagerState.animateScrollToPage(target) }
        },
    )
}

/** One model's answer, loading state or error; the card around it stays put while pages swipe. */
@Composable
private fun ModelAnswerContent(
    page: AiModelAnswerPage,
    onPhoneNumberClick: (String) -> Unit,
    onEmailClick: (String) -> Unit,
) {
    val answer = page.answer.takeIf { page.status == QuickAnswerStatus.Success }
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = DesignTokens.SpacingLarge)) {
        when (page.status) {
            QuickAnswerStatus.Loading, QuickAnswerStatus.Idle -> InformationCardLoadingAnimation()
            QuickAnswerStatus.Success ->
                PhoneEmailLinkifiedText(
                    text = answer.orEmpty(),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    linkColor = MaterialTheme.colorScheme.primary,
                    onPhoneNumberClick = onPhoneNumberClick,
                    onEmailClick = onEmailClick,
                    onLongClick = { clipboardManager.setText(AnnotatedString(answer.orEmpty())) },
                )
            QuickAnswerStatus.Error ->
                Text(
                    text = page.errorMessage ?: stringResource(R.string.quick_answer_error_generic),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
        }
    }
}

/** Small muted dots under the answer; the current model's dot is darker and slightly wider. */
@Composable
private fun ModelPageIndicator(
    pagerState: PagerState,
    pageCount: Int,
    modifier: Modifier = Modifier,
) {
    if (pageCount <= 1) return
    val currentPage = pagerState.currentPage.coerceIn(0, pageCount - 1)
    val description = stringResource(R.string.widget_stack_page_indicator, currentPage + 1, pageCount)
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(IndicatorDotGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(pageCount) { index ->
            val selected = index == currentPage
            val dotWidth by animateDpAsState(
                targetValue = if (selected) IndicatorActiveWidth else IndicatorDotSize,
                animationSpec = AppMotion.fastSpatial(),
                label = "modelPageDotWidth",
            )
            Box(
                modifier =
                    Modifier
                        .height(IndicatorDotSize)
                        .width(dotWidth)
                        .background(
                            color = dotColor.copy(alpha = if (selected) AppColors.ContentSecondaryAlpha else AppColors.TintStrongAlpha),
                            shape = AppShapes.full,
                        ),
            )
        }
    }
}

private val IndicatorDotSize = 4.dp
private val IndicatorActiveWidth = 10.dp
private val IndicatorDotGap = DesignTokens.SpacingXSmall
private val PageFlingVelocityThreshold = 400.dp
