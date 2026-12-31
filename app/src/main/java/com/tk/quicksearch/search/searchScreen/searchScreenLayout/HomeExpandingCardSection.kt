package com.tk.quicksearch.search.searchScreen.searchScreenLayout

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.offset
import androidx.compose.ui.util.lerp
import com.tk.quicksearch.search.searchScreen.LocalFrostedCardSource
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCard
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCardDefaults
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCardStyleOverrides
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter

/**
 * Card-layout form of [HomeCollapsibleSection], drawn as one container transform: the collapsed
 * card grows into the content's bounds while its title rises out of the top and settles above it.
 * The content fades in inside the growing card once the title has cleared the first row, and
 * everything runs in reverse on collapse. [headerGestures] report presses to [interactionSource] and
 * draw no indication of their own: the press ripple belongs to the collapsed card, so it doesn't
 * trail behind the moving title or flash behind it when it settles.
 */
@Composable
internal fun HomeExpandingCardSection(
    title: String,
    leadingIcon: ImageVector?,
    isExpanded: Boolean,
    showWallpaperBackground: Boolean,
    headerGestures: Modifier,
    interactionSource: InteractionSource,
    content: @Composable () -> Unit,
) {
    // Read only while measuring and drawing, so the animation doesn't recompose the section.
    val progress =
        animateFloatAsState(
            targetValue = if (isExpanded) 1f else 0f,
            animationSpec = AppMotion.containerTransform(),
            label = "homeSectionExpand",
        )
    val showContent by remember { derivedStateOf { progress.value > 0f } }
    val showCollapsedCard by remember { derivedStateOf { progress.value < 1f } }
    // Composing the rows on press keeps that work out of the animation's first frames.
    val isPressed by interactionSource.collectIsPressedAsState()
    val cardInteractions =
        remember(interactionSource) {
            interactionSource.filtered { it !is PressInteraction.Press || progress.value < CardPressMaxProgress }
        }
    val titleInteractions =
        remember(interactionSource) { interactionSource.filtered { it !is PressInteraction } }
    val cardShape = SearchResultCardDefaults.shape
    val cardOpacity =
        if (LocalFrostedCardSource.current?.isActive == true) {
            MaxCardOpacity
        } else {
            SearchResultCardDefaults.containerColor(showWallpaperBackground).alpha.coerceAtMost(MaxCardOpacity)
        }

    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            Box(
                modifier =
                    Modifier
                        .graphicsLayer { alpha = collapsedCardAlpha(contentAlpha(progress.value), cardOpacity) }
                        .clip(cardShape)
                        .indication(cardInteractions, ripple()),
                propagateMinConstraints = true,
            ) {
                if (showCollapsedCard || !isExpanded) {
                    SearchResultCard(
                        modifier = Modifier.fillMaxSize(),
                        showWallpaperBackground = showWallpaperBackground,
                        styleOverrides = SearchResultCardStyleOverrides(showBorder = false),
                    ) {}
                }
            }
            Box {
                if (showContent || isExpanded || isPressed) content()
            }
            // Focus and hover highlight of the settled, expanded title. A tap moves the title at once,
            // so a press ripple here would only flash as the animation starts or ends.
            Box(
                modifier =
                    Modifier
                        .graphicsLayer { alpha = ((progress.value - TitleHighlightStart) / (1f - TitleHighlightStart)).coerceIn(0f, 1f) }
                        .clip(cardShape)
                        .indication(titleInteractions, ripple()),
            )
            HomeSectionHeaderRow(
                title = title,
                leadingIcon = leadingIcon,
                expandProgress = { progress.value },
                isExpanded = isExpanded,
                showWallpaperBackground = showWallpaperBackground,
                modifier =
                    headerGestures
                        .collapsedHeaderInset { 1f - progress.value },
            )
        },
    ) { (cardMeasurable, contentMeasurable, titleHighlightMeasurable, headerMeasurable), constraints ->
        val fraction = progress.value
        val width = constraints.maxWidth

        val expandedHeaderHeight = headerMeasurable.maxIntrinsicHeight(width)
        val collapsedHeight = maxOf(DesignTokens.ListItemMinHeight.roundToPx(), expandedHeaderHeight)
        val header =
            headerMeasurable.measure(
                Constraints.fixed(width, lerp(collapsedHeight, expandedHeaderHeight, fraction)),
            )
        val contentPlaceable =
            contentMeasurable.measure(
                Constraints(minWidth = width, maxWidth = width),
            )

        val expandedTop = expandedHeaderHeight + DesignTokens.SpacingXSmall.roundToPx()
        val cardTop = lerp(0, expandedTop, fraction)
        val cardBottom = lerp(collapsedHeight, expandedTop + contentPlaceable.height, fraction)
        val cardHeight = (cardBottom - cardTop).coerceAtLeast(0)
        val card = cardMeasurable.measure(Constraints.fixed(width, cardHeight))

        val titleHighlight = titleHighlightMeasurable.measure(Constraints.fixed(width, header.height))

        layout(width, maxOf(cardBottom, header.height)) {
            card.place(0, cardTop)
            // Rows composed early by a press stay out of drawing, touch and accessibility.
            if (fraction > 0f) {
                contentPlaceable.placeWithLayer(0, cardTop) {
                    alpha = contentAlpha(fraction)
                    clip = fraction < 1f
                    shape = TopBoundsShape(cardShape, cardHeight.toFloat())
                }
            }
            titleHighlight.place(0, 0)
            header.place(0, 0)
        }
    }
}

/** This source with only the interactions that match [predicate]. */
private fun InteractionSource.filtered(predicate: (Interaction) -> Boolean): InteractionSource {
    val source = this
    return object : InteractionSource {
        override val interactions: Flow<Interaction> = source.interactions.filter { predicate(it) }
    }
}

/** Insets a collapsed header from the card's edges, easing to none as [fraction] reaches 0. */
private fun Modifier.collapsedHeaderInset(fraction: () -> Float): Modifier =
    layout { measurable, constraints ->
        val inset = (DesignTokens.SpacingLarge.toPx() * fraction()).toInt()
        val placeable = measurable.measure(constraints.offset(horizontal = -inset * 2))
        layout(placeable.width + inset * 2, placeable.height) { placeable.placeRelative(inset, 0) }
    }

/** [shape] fitted to the top [height] px of the node, for clipping content to a growing card. */
private data class TopBoundsShape(private val shape: Shape, private val height: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        shape.createOutline(size.copy(height = height), layoutDirection, density)
}

/** The rows stay hidden until the title has moved above where the first one appears. */
private fun contentAlpha(progress: Float): Float =
    ((progress - ContentFadeStart) / (ContentFadeEnd - ContentFadeStart)).coerceIn(0f, 1f)

/**
 * Opacity of the collapsed card behind rows at [contentAlpha] whose own background has [cardOpacity].
 * A plain crossfade of two translucent cards lets the wallpaper through halfway; this keeps their
 * combined opacity constant.
 */
private fun collapsedCardAlpha(
    contentAlpha: Float,
    cardOpacity: Float,
): Float = (1f - contentAlpha) / (1f - cardOpacity * contentAlpha)

private const val ContentFadeStart = 0.4f
private const val ContentFadeEnd = 0.95f

/** Progress from which the expanded title shows its focus and hover highlight. */
private const val TitleHighlightStart = 0.9f

/** Presses that start below this progress land on the collapsed card, which shows their ripple. */
private const val CardPressMaxProgress = 0.5f

/** Below 1 so an opaque card still eases out instead of cutting off on the fade's last frame. */
private const val MaxCardOpacity = 0.95f
