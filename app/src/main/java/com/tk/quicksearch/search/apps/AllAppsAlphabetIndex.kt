package com.tk.quicksearch.search.apps

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val AlphabetIndexHideDelayMillis = 3000L
private val AlphabetIndexWidth = 18.dp
private val AlphabetIndexLetterHeight = 16.dp
private val AlphabetIndexVerticalPadding = DesignTokens.SpacingXSmall
private val AlphabetIndexBubbleSize = 64.dp
private val AlphabetIndexBubbleGap = DesignTokens.SpacingSmall
private val AlphabetIndexBubbleShape =
        RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomEndPercent = 8, bottomStartPercent = 50)

/**
 * Vertical `#`, A–Z index for the alphabetically sorted All Apps grid. It appears while the grid
 * scrolls and hides [AlphabetIndexHideDelayMillis] after the last scroll or touch. The letter of
 * the first visible app is highlighted and the rest are muted. Tapping or dragging along the
 * index scrolls to the first app with that letter (or the next letter that has apps), and a
 * preview bubble beside the finger shows the letter while the index is touched.
 */
@Composable
internal fun AllAppsAlphabetIndex(
        apps: List<AppInfo>,
        gridState: LazyGridState,
        modifier: Modifier = Modifier,
        /** Shifts the index this far past the container's end edge, into its padding. */
        endOutset: Dp = 0.dp,
        /** Grid items before the first of [apps], such as folders. */
        leadingItemCount: Int = 0,
) {
    val firstIndexByLetter =
            remember(apps) { firstIndexBySeekLetter(apps.map { it.appName }) }
    val currentFirstIndexByLetter = rememberUpdatedState(firstIndexByLetter)
    val currentLeadingItemCount by rememberUpdatedState(leadingItemCount)
    val visibleLetter by remember(apps) {
        derivedStateOf { apps.getOrNull((gridState.firstVisibleItemIndex - currentLeadingItemCount).coerceAtLeast(0))?.let { appSeekLetter(it.appName) } }
    }
    // The tapped letter stays highlighted even when the list can't scroll that far (the last
    // letters near the end), until the user scrolls the grid by hand.
    var selectedLetter by remember { mutableStateOf<Char?>(null) }
    var isTouching by remember { mutableStateOf(false) }
    var touchTick by remember { mutableIntStateOf(0) }
    val isGridDragged by gridState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(isGridDragged) { if (isGridDragged) selectedLetter = null }

    val isActive = isTouching || gridState.isScrollInProgress
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(isActive, touchTick) {
        if (isActive) {
            visible = true
        } else if (visible) {
            delay(AlphabetIndexHideDelayMillis)
            visible = false
        }
    }

    val coroutineScope = rememberCoroutineScope()
    fun seekTo(letter: Char) {
        if (selectedLetter == letter) return
        selectedLetter = letter
        val index = indexForSeekLetter(letter, currentFirstIndexByLetter.value) ?: return
        coroutineScope.launch { gridState.scrollToItem(currentLeadingItemCount + index) }
    }

    val highlightedLetter = selectedLetter ?: visibleLetter
    val indexAlpha by animateFloatAsState(
            targetValue = if (visible) 1f else 0f,
            animationSpec =
                    if (visible) {
                        tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)
                    } else {
                        tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedAccelerateEasing)
                    },
            label = "alphabetIndexAlpha",
    )
    // The touch strip stays in place while the index is hidden, so a vertical swipe along the edge
    // starts scrubbing letters right away. Taps only pick a letter while it's showing.
    Box(modifier = modifier.offset(x = endOutset).width(AlphabetIndexWidth)) {
            Column(
                    modifier =
                            Modifier
                                    .width(AlphabetIndexWidth)
                                    .padding(vertical = AlphabetIndexVerticalPadding)
                                    // Watches the finger on the initial pass so the tap and drag
                                    // detectors below can't cancel it; the bubble shows meanwhile.
                                    .pointerInput(Unit) {
                                        awaitEachGesture {
                                            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                            if (visible) isTouching = true
                                            do {
                                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                            } while (event.changes.any { it.pressed })
                                            isTouching = false
                                            touchTick++
                                        }
                                    }
                                    // Always attached: adding it mid-swipe would restart the drag
                                    // detector below and cancel the swipe.
                                    .pointerInput(Unit) {
                                        fun letterAt(y: Float): Char =
                                                letterAtTrackPosition(y, size.height.toFloat(), AlphabetSeekLetters)
                                        detectTapGestures(
                                                onTap = { offset -> if (visible) seekTo(letterAt(offset.y)) },
                                        )
                                    }
                                    .pointerInput(Unit) {
                                        fun letterAt(y: Float): Char =
                                                letterAtTrackPosition(y, size.height.toFloat(), AlphabetSeekLetters)
                                        detectVerticalDragGestures(
                                                onDragStart = { start ->
                                                    isTouching = true
                                                    seekTo(letterAt(start.y))
                                                },
                                        ) { change, _ ->
                                            change.consume()
                                            seekTo(letterAt(change.position.y))
                                        }
                                    }
                                    // Alpha only; the strip keeps taking swipes while invisible.
                                    .graphicsLayer { alpha = indexAlpha },
                    horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AlphabetSeekLetters.forEach { letter ->
                    AlphabetIndexLetter(
                            letter = letter,
                            highlighted = letter == highlightedLetter,
                            modifier = Modifier.height(AlphabetIndexLetterHeight),
                    )
                }
            }
            val bubbleSlot = AlphabetSeekLetters.indexOf(highlightedLetter ?: 'A').coerceAtLeast(0)
            AlphabetIndexPreviewBubble(
                    letter = highlightedLetter,
                    visible = isTouching && highlightedLetter != null,
                    letterCenterY = AlphabetIndexVerticalPadding + AlphabetIndexLetterHeight * (bubbleSlot + 0.5f),
            )
    }
}

@Composable
private fun AlphabetIndexLetter(
        letter: Char,
        highlighted: Boolean,
        modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val textColor by animateColorAsState(
            targetValue =
                    if (highlighted) {
                        colors.primary
                    } else {
                        colors.onSurface.copy(alpha = AppColors.ContentMutedAlpha)
                    },
            animationSpec = tween(AppMotion.DurationQuick),
            label = "alphabetIndexLetterColor",
    )
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
                text = letter.toString(),
                color = textColor,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (highlighted) FontWeight.Bold else null,
        )
    }
}

/**
 * Large preview of the current letter, shown beside the index while it's touched so the finger
 * doesn't hide the letter. It points at [letterCenterY] on the index and takes no layout space.
 */
@Composable
private fun AlphabetIndexPreviewBubble(
        letter: Char?,
        visible: Boolean,
        letterCenterY: Dp,
) {
    val animatedCenterY by animateDpAsState(
            targetValue = letterCenterY,
            animationSpec = AppMotion.fastSpatial(),
            label = "alphabetIndexBubbleY",
    )
    // Keeps the last letter on screen while the bubble fades out.
    var shownLetter by remember { mutableStateOf(letter) }
    if (letter != null) shownLetter = letter
    AnimatedVisibility(
            visible = visible,
            modifier =
                    Modifier.layout { measurable, _ ->
                        val placeable = measurable.measure(Constraints())
                        layout(0, 0) {
                            placeable.place(
                                    x = -placeable.width - AlphabetIndexBubbleGap.roundToPx(),
                                    y = animatedCenterY.roundToPx() - placeable.height / 2,
                            )
                        }
                    },
            enter =
                    fadeIn(tween(AppMotion.DurationQuick)) +
                            scaleIn(AppMotion.fastSpatial(), initialScale = 0.6f, transformOrigin = TransformOrigin(1f, 0.5f)),
            exit =
                    fadeOut(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)) +
                            scaleOut(tween(AppMotion.DurationExit), targetScale = 0.6f, transformOrigin = TransformOrigin(1f, 0.5f)),
    ) {
        Box(
                modifier =
                        Modifier
                                .size(AlphabetIndexBubbleSize)
                                // A teardrop whose point (the square corner) faces the index.
                                .graphicsLayer { rotationZ = -45f }
                                .shadow(DesignTokens.ElevationLevel3, AlphabetIndexBubbleShape)
                                .clip(AlphabetIndexBubbleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
        ) {
            Text(
                    text = shownLetter?.toString().orEmpty(),
                    modifier = Modifier.graphicsLayer { rotationZ = 45f },
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    style = MaterialTheme.typography.displaySmall,
            )
        }
    }
}

internal val AlphabetSeekLetters: List<Char> = buildList {
    add('#')
    addAll('A'..'Z')
}

internal fun appSeekLetter(appName: String): Char {
    val first = appName.trim().firstOrNull() ?: return '#'
    val mapped = first.toString().uppercase(Locale.ROOT).firstOrNull() ?: return '#'
    return if (mapped in 'A'..'Z') mapped else '#'
}

internal fun firstIndexBySeekLetter(appNames: List<String>): Map<Char, Int> {
    val map = linkedMapOf<Char, Int>()
    appNames.forEachIndexed { index, name ->
        val letter = appSeekLetter(name)
        if (letter !in map) {
            map[letter] = index
        }
    }
    return map
}

internal fun indexForSeekLetter(
        letter: Char,
        firstIndexByLetter: Map<Char, Int>,
): Int? {
    firstIndexByLetter[letter]?.let { return it }
    val start = AlphabetSeekLetters.indexOf(letter)
    if (start < 0) return firstIndexByLetter.values.minOrNull()
    for (i in start until AlphabetSeekLetters.size) {
        firstIndexByLetter[AlphabetSeekLetters[i]]?.let { return it }
    }
    for (i in start downTo 0) {
        firstIndexByLetter[AlphabetSeekLetters[i]]?.let { return it }
    }
    return null
}

internal fun letterAtTrackPosition(
        y: Float,
        trackHeightPx: Float,
        letters: List<Char>,
): Char {
    if (letters.isEmpty() || trackHeightPx <= 0f) return 'A'
    val index = ((y / trackHeightPx) * letters.size).toInt().coerceIn(0, letters.lastIndex)
    return letters[index]
}
