package com.tk.quicksearch.search.searchScreen

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.tk.quicksearch.search.core.BackgroundSource
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.searchEngines.engineStrip.InsetSearchBarGeometry
import androidx.compose.material3.MaterialTheme
import com.tk.quicksearch.shared.ui.theme.LocalOverlaySurfaceTones
import com.tk.quicksearch.overlay.LocalOverlayCardBorders
import com.tk.quicksearch.search.searchScreen.numberPad.SearchNumberPadSlot
import com.tk.quicksearch.search.searchScreen.numberPad.SearchNumberPadState
import com.tk.quicksearch.overlay.overlayCard
import com.tk.quicksearch.shared.ui.theme.AppMotion
import androidx.compose.foundation.shape.RoundedCornerShape
import com.tk.quicksearch.search.searchScreen.shared.resultCardOuterCorner
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.LocalOnOverlayCard
import kotlinx.coroutines.delay

/** Width of the overlay's floating cards; unspecified outside the overlay. */
val LocalOverlayCardWidth = compositionLocalOf { Dp.Unspecified }

/** Space between the overlay's floating cards. */
private val OverlayCardGap = DesignTokens.SpacingSmall

// Pinned items and At a Glance come from many independent sources, so an empty Home is read from
// the measured content: with nothing in it, the content area is only its own padding.
private val EMPTY_CONTENT_MAX_HEIGHT = 64.dp
/**
 * Below this the results have nothing in them but their padding (about 18dp), which happens for a
 * moment while typing, between one set of results leaving and the next (or the no-results message,
 * about 64dp) arriving. The shortest real content, a single row, is well above it.
 */
private val NO_CONTENT_MAX_HEIGHT = DesignTokens.SpacingHuge

/** How long the results card holds its size still after it appears before changes animate. */
private const val CARD_SETTLE_MS = 600L

/**
 * The overlay's layout: the search bar and the results float as separate cards, and the engine
 * strip, quick-action pills, and bottom search bar sit above the keyboard across the full width, as
 * they do on the regular search screen.
 *
 * The results card wraps its content up to the space left, and is left out entirely while Home has
 * nothing to show ([contentMayBeEmpty] says the results can't be what's showing), or while the
 * results are momentarily empty between one query's results and the next.
 */
@Composable
internal fun OverlaySplitLayout(
    barAtBottom: Boolean,
    contentMayBeEmpty: Boolean,
    /** The bottom search bar's compact engine card is its own card; nothing goes behind the rest. */
    bottomChromeHasOwnCard: Boolean,
    /** The compact engine strip leads the bottom chrome as a pill, so the chrome takes the cards' width. */
    compactEnginePill: Boolean,
    /**
     * The tool action, quick-action pills, and Open Keyboard are cards of their own, so the chrome takes the cards'
     * width with nothing behind it.
     */
    actionsFloat: Boolean,
    searchBar: (@Composable () -> Unit)?,
    content: @Composable (Modifier) -> Unit,
    bottomChrome: @Composable () -> Unit,
    /** Docks under the bottom chrome at the full width, where the keyboard goes. */
    numberPad: SearchNumberPadState?,
    modifier: Modifier = Modifier,
) {
    val cardWidth = LocalOverlayCardWidth.current
    val cardWidthModifier = if (cardWidth != Dp.Unspecified) Modifier.width(cardWidth) else Modifier.fillMaxWidth()
    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(bottom = OverlayCardGap),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement =
                Arrangement.spacedBy(OverlayCardGap, if (barAtBottom) Alignment.Bottom else Alignment.Top),
        ) {
            // Above the results card so the bar keeps its taps where the two meet.
            if (searchBar != null) Box(cardWidthModifier.zIndex(1f)) { searchBar() }

            val resultsCardCorner = resultCardOuterCorner()
            val resultsCardShape = remember(resultsCardCorner) { RoundedCornerShape(resultsCardCorner) }
            var contentHeightPx by remember { mutableIntStateOf(-1) }
            val emptyMaxPx = with(LocalDensity.current) { EMPTY_CONTENT_MAX_HEIGHT.roundToPx() }
            val noContentMaxPx = with(LocalDensity.current) { NO_CONTENT_MAX_HEIGHT.roundToPx() }
            // An empty card would show as a bare sliver of padding and outline, so it steps aside.
            val showContentCard =
                contentHeightPx !in 0 until (if (contentMayBeEmpty) emptyMaxPx else noContentMaxPx)
            // Home's items land a moment after the overlay opens. The card takes its size straight
            // away then, instead of growing into it in view; changes animate once it has settled, or
            // as soon as the user starts typing (or clears the query), whichever comes first.
            var settled by remember { mutableStateOf(false) }
            LaunchedEffect(showContentCard) {
                settled = false
                if (showContentCard) {
                    delay(CARD_SETTLE_MS)
                    settled = true
                }
            }
            val openedWithEmptyQuery = remember { contentMayBeEmpty }
            val sizeChangesAnimate = settled || contentMayBeEmpty != openedWithEmptyQuery
            val cardAlpha by animateFloatAsState(
                targetValue = if (showContentCard) 1f else 0f,
                animationSpec = tween(durationMillis = AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing),
                label = "overlayContentCardAlpha",
            )
            Box(
                modifier =
                    cardWidthModifier
                        .weight(1f, fill = false)
                        // Kept composed and measured while hidden, so it can tell when Home fills up.
                        .graphicsLayer { alpha = cardAlpha }
                        // Before the size animation, so the card's fill follows it frame by frame.
                        .overlayCard(
                            resultsCardShape,
                            enabled = showContentCard || cardAlpha > 0f,
                            border = LocalOverlayCardBorders.current.results,
                        )
                        .then(
                            if (sizeChangesAnimate) {
                                Modifier.animateContentSize(
                                    tween(durationMillis = AppMotion.DurationStandard, easing = AppMotion.EmphasizedDecelerateEasing),
                                )
                            } else {
                                Modifier
                            },
                        )
                        // Clipped to the card, so scrolled rows never show in the gap above it.
                        .graphicsLayer {
                            shape = resultsCardShape
                            clip = true
                        }
                        // Equal inset on every side (content brings 12dp of its own at the bottom),
                        // so an inner card's corners sit concentric with the results card's.
                        .padding(
                            top = DesignTokens.SpacingXLarge,
                            bottom = DesignTokens.SpacingSmall,
                            start = DesignTokens.SpacingXLarge,
                            end = DesignTokens.SpacingXLarge,
                        ),
            ) {
                content(Modifier.fillMaxWidth().onSizeChanged { contentHeightPx = it.height })
            }
        }
        if (barAtBottom || compactEnginePill) {
            // The bottom search bar floats as its own card, the same width as the results card,
            // like the top bar does, and the compact engine strip floats as a pill of that width
            // (SearchEngineSection); the pills around them sit on the dimmed backdrop.
            // With compact engines or a tool action, the bar shares one card with them instead. That
            // card reaches a little past its slot on each side; inset the slot to match. Both cases
            // keep one slot in composition, so a tool action appearing never resets the bar's field.
            val cardReach =
                if (bottomChromeHasOwnCard) InsetSearchBarGeometry.ContainerHorizontalExtension else 0.dp
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(cardWidthModifier.padding(horizontal = cardReach)) { bottomChrome() }
            }
        } else {
            // One slot with and without the strip, so an action appearing never resets the chrome.
            val hasStrip = !bottomChromeHasOwnCard && !actionsFloat
            Box(
                modifier = Modifier.fillMaxWidth().overlayCard(RectangleShape, enabled = hasStrip),
                contentAlignment = Alignment.Center,
            ) {
                // Same inset as the regular search screen, so full-bleed strips reach the edges.
                CompositionLocalProvider(LocalOnOverlayCard provides hasStrip) {
                    Column(
                        if (actionsFloat) {
                            cardWidthModifier
                        } else {
                            Modifier.fillMaxWidth().padding(horizontal = DesignTokens.SpacingLarge)
                        },
                    ) { bottomChrome() }
                }
            }
        }
        // The cards' tone, so the bar's card and the pad read as one surface.
        SearchNumberPadSlot(
            numberPad = numberPad,
            containerColor =
                LocalOverlaySurfaceTones.current?.card ?: MaterialTheme.colorScheme.surfaceContainer,
        )
    }
}

/**
 * The state the overlay draws with. The overlay always uses the theme (its cards take the theme's
 * surface tones, OverlaySurfaceTones): the wallpaper and custom image backgrounds are for Home
 * only, and the Background card in Appearance is disabled in overlay mode. Overlay Transparency
 * replaces the search bar's and result cards' own transparency.
 */
internal fun SearchUiState.forOverlayBackground(): SearchUiState =
    // The Home text colour is picked for the wallpaper; over the overlay's cards it could be unreadable.
    copy(
        backgroundSource = BackgroundSource.THEME,
        showWallpaperBackground = false,
        homeTextColorOverride = null,
        searchBarStyle = searchBarStyle.copy(backgroundTransparency = 0f),
        resultCardStyle = resultCardStyle.copy(transparency = 0f),
    )
