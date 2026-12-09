package com.tk.quicksearch.shared.ui.components

import com.tk.quicksearch.shared.ui.theme.AppShapes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.LocalAmoledPopupsActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * @param swipeToDismissEnabled When false, the sheet can't be dragged at all and the drag handle
 *   is hidden; it can still be closed with the back gesture or the `dismiss` passed to [content].
 * @param dismissOnClickOutside Whether tapping the scrim closes the sheet.
 * @param dismissOnBackPress Whether the back gesture closes the sheet. When false, a `BackHandler`
 *   in [content] can still use back for its own navigation.
 * @param onFullyExpanded Called once the open animation has settled.
 * @param onDismissStarted Called as soon as the sheet starts closing (back gesture, `dismiss`,
 *   scrim tap or swipe), before the close animation finishes and [onDismissRequest] is called.
 * @param scrimColor Dims the screen behind the sheet; pass [Color.Transparent] to keep the screen
 *   behind fully visible (as when previewing a change live).
 * @param avoidKeyboard Whether the sheet sits above the keyboard. Pass false for sheets without a
 *   text field: opening one closes the keyboard, and tracking its inset would resize the sheet on
 *   every frame of the keyboard's close animation.
 * @param background Drawn behind the whole sheet, drag handle included, in place of the dialog
 *   color.
 * @param content Receives `dismiss`, which animates the sheet closed and then calls
 *   [onDismissRequest].
 */
@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun AppBottomSheet(
    onDismissRequest: () -> Unit,
    swipeToDismissEnabled: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    dismissOnBackPress: Boolean = true,
    onFullyExpanded: (() -> Unit)? = null,
    onDismissStarted: (() -> Unit)? = null,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    avoidKeyboard: Boolean = true,
    background: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    val sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    val scope = rememberCoroutineScope()
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val currentOnFullyExpanded by rememberUpdatedState(onFullyExpanded)
    val currentOnDismissStarted by rememberUpdatedState(onDismissStarted)
    val dismiss: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { currentOnDismissRequest() }
    }

    LaunchedEffect(Unit) {
        launch {
            snapshotFlow {
                sheetState.currentValue == SheetValue.Expanded && !sheetState.isAnimationRunning
            }.first { it }
            currentOnFullyExpanded?.invoke()
        }
        // The sheet starts out hidden, so wait for it to begin opening before watching for close.
        snapshotFlow { sheetState.targetValue }.first { it != SheetValue.Hidden }
        snapshotFlow { sheetState.targetValue }.first { it == SheetValue.Hidden }
        currentOnDismissStarted?.invoke()
    }

    val sheetInsets =
        if (avoidKeyboard) {
            BottomSheetDefaults.modalWindowInsets
        } else {
            WindowInsets.systemBars
                .union(WindowInsets.displayCutout)
                .only(WindowInsetsSides.Bottom + WindowInsetsSides.Top)
        }

    // On AMOLED the black sheet needs an edge glow to stand apart from the black screen behind it.
    // The sheet's own frame can be taller than the visible drawer, so the glow is drawn by a
    // background behind the content instead.
    val usesDialogBackground = background == null
    val sheetBackground: (@Composable () -> Unit)? =
        background ?: if (LocalAmoledPopupsActive.current) {
            { GlowingSheetBackground() }
        } else {
            null
        }

    ReportOpenPopupEffect()
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        sheetGesturesEnabled = swipeToDismissEnabled,
        scrimColor = scrimColor,
        properties =
            ModalBottomSheetProperties(
                shouldDismissOnBackPress = dismissOnBackPress,
                shouldDismissOnClickOutside = dismissOnClickOutside,
            ),
        shape = AppShapes.drawerSheet,
        containerColor = if (sheetBackground == null) AppColors.DialogBackground else Color.Transparent,
        tonalElevation = 0.dp,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle =
            if (swipeToDismissEnabled && sheetBackground == null) {
                { DragHandle() }
            } else {
                null
            },
        // With a background, the handle and the bottom inset move inside it so it covers them too.
        contentWindowInsets =
            if (sheetBackground == null) {
                { sheetInsets }
            } else {
                { WindowInsets(0) }
            },
        content = {
            if (sheetBackground == null) {
                CompositionLocalProvider(LocalSegmentedTileContainerColor provides AppColors.DrawerTileBackground) {
                    content(dismiss)
                }
            } else {
                Box {
                    Box(modifier = Modifier.matchParentSize()) { sheetBackground() }
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .windowInsetsPadding(sheetInsets),
                    ) {
                        if (swipeToDismissEnabled) {
                            Box(modifier = Modifier.align(Alignment.CenterHorizontally)) { DragHandle() }
                        }
                        if (usesDialogBackground) {
                            CompositionLocalProvider(
                                LocalSegmentedTileContainerColor provides AppColors.DrawerTileBackground,
                            ) { content(dismiss) }
                        } else {
                            content(dismiss)
                        }
                    }
                }
            }
        },
    )
}

/** Dialog-colored sheet fill with the edge glow along its top and sides; the bottom edge is pushed off-screen. */
@Composable
private fun GlowingSheetBackground() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .layout { measurable, constraints ->
                val extra = DesignTokens.SpacingMedium.roundToPx()
                val height = constraints.maxHeight + extra
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, 0) }
            }
            .background(AppColors.DialogBackground, AppShapes.drawerSheet)
            .dialogEdgeGlow(AppShapes.drawerSheet),
    )
}

@Composable
private fun DragHandle() {
    Box(
        modifier = Modifier
            .padding(vertical = DesignTokens.SpacingMedium)
            .size(width = 32.dp, height = 4.dp)
            .clip(AppShapes.full)
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = AppColors.ContentFaintAlpha))
    )
}
