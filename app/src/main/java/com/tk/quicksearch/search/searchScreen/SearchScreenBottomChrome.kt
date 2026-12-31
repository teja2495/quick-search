package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.searchScreen.numberPad.SearchNumberPadSlot
import com.tk.quicksearch.search.searchScreen.numberPad.SearchNumberPadState
import com.tk.quicksearch.search.searchScreen.components.LocalQuickActionPillsFloat
import com.tk.quicksearch.search.searchScreen.components.FloatingOpenKeyboardAction
import com.tk.quicksearch.search.searchScreen.components.OpenKeyboardAction
import com.tk.quicksearch.search.searchScreen.components.openKeyboardNavigationBarBand
import androidx.compose.runtime.DisposableEffect
import com.tk.quicksearch.shared.ui.theme.AppMotion
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ColumnScope
import com.tk.quicksearch.searchEngines.engineStrip.SearchEngineSectionConstants
import com.tk.quicksearch.shared.ui.theme.AppColors
import androidx.compose.ui.zIndex
import com.tk.quicksearch.searchEngines.engineStrip.rememberInsetCardStyle
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.searchEngines.extendToScreenEdges
import com.tk.quicksearch.searchEngines.engineStrip.AiFollowUpInputSection
import com.tk.quicksearch.searchEngines.engineStrip.InsetSearchCard
import com.tk.quicksearch.searchEngines.engineStrip.LocalSearchEngineAreaFooter
import com.tk.quicksearch.search.core.SearchEnginesVisibility
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.LocalOverlaySurfaceTones

@Composable
internal fun SearchScreenBottomChrome(
    state: SearchUiState,
    layout: SearchLayoutSpec,
    bottomArea: BottomAreaSpec,
    /** Already settled ([rememberSettledQuickActions]). */
    quickActions: QuickActionInputs,
    onKeyboardSwitchToggle: () -> Unit,
    onQuickActionCompleted: () -> Unit,
    overlayTints: OverlayResultTints,
    isAiFollowUpInputVisible: Boolean,
    aiFollowUpText: String,
    onAiFollowUpTextChange: (String) -> Unit,
    onAiFollowUpInputVisibilityChange: (Boolean) -> Unit,
    onAiFollowUpSubmit: (String) -> Unit,
    geometry: SearchBarGeometry,
    searchEnginesModifier: Modifier,
    bottomBarSwipeModifier: Modifier,
    enabledTargets: List<SearchTarget>,
    onSearchTargetClick: (String, SearchTarget) -> Unit,
    onSearchEngineLongPress: () -> Unit,
    searchEngineScrollState: androidx.compose.foundation.lazy.LazyListState,
    onClearDetectedShortcut: () -> Unit,
    predictedTargetForIndicator: PredictedSubmitTarget?,
    activeToolCardConfig: ToolCardConfig?,
    showOnlyToolActionInCompactSection: Boolean,
    numberPad: SearchNumberPadState?,
    searchFieldContent: @Composable () -> Unit,
    shouldShowOpenKeyboardAction: Boolean,
    showOpenKeyboardNavigationBand: Boolean,
    delayedOpenKeyboardActionVisible: Boolean,
    hideOpenKeyboardActionInstantly: Boolean,
    openKeyboardText: String,
    onVoiceClick: () -> Unit,
    onOpenKeyboardActionClicked: () -> Unit,
) {
    val useInsetEngineStrip = bottomArea.barSharesCard
    val insetEngineStripOverlap = geometry.insetEngineStripOverlap
    val insetEngineStripFullBleedFraction = geometry.insetEngineStripFullBleedFraction
    val isSearchHistoryExpanded = layout.isSearchHistoryExpanded
    val keyboardSwitchText = quickActions.keyboardSwitchText
    val shouldShowPhoneCallAction = quickActions.shouldShowPhoneCallAction
    val detectedAlarmTime = quickActions.detectedAlarmTime
    val detectedTimerSeconds = quickActions.detectedTimerSeconds
    val detectedReminderSchedule = quickActions.detectedReminderSchedule
    val pillsOnlyCard = bottomArea.cardHoldsOnlyPills
    // With compact engines the bar sits at the top of a card that the engine row (or the AI follow-up
    // input) paints from below, so that content moves under the bar. The bar keeps the same slot in
    // composition either way, so toggling the card never resets its text field.
    val engineArea: @Composable () -> Unit = {
        if (layout.nothingExpanded) {
            ProvideOverlayResultTints(overlayTints) {
                if (isAiFollowUpInputVisible) {
                    AiFollowUpInputSection(
                            value = aiFollowUpText,
                            onValueChange = onAiFollowUpTextChange,
                            onSend = {
                                val followUp = aiFollowUpText.trim()
                                if (followUp.isNotEmpty()) {
                                    onAiFollowUpInputVisibilityChange(false)
                                    onAiFollowUpTextChange("")
                                    onAiFollowUpSubmit(followUp)
                                }
                            },
                            showWallpaperBackground = state.showWallpaperBackground,
                            useInsetContainer = useInsetEngineStrip,
                            insetOverlap = insetEngineStripOverlap,
                            insetFullBleedFraction = insetEngineStripFullBleedFraction,
                            insetCardStyle =
                                    rememberInsetCardStyle(
                                            state.searchBarStyle,
                                            state.showWallpaperBackground,
                                    ),
                            modifier = searchEnginesModifier,
                    )
                } else if (pillsOnlyCard) {
                    InsetSearchCard(
                            style = rememberInsetCardStyle(state.searchBarStyle, state.showWallpaperBackground),
                            overlap = insetEngineStripOverlap,
                            fullBleedFraction = insetEngineStripFullBleedFraction,
                            modifier = searchEnginesModifier.then(bottomBarSwipeModifier),
                            // The pills come in as the card's footer.
                            content = {},
                    )
                } else {
                    AnimatedSearchEngineStrip(
                        state = state,
                        bottomBarSwipeModifier = bottomBarSwipeModifier,
                        enabledTargets = enabledTargets,
                        onSearchTargetClick = onSearchTargetClick,
                        onSearchEngineLongPress = onSearchEngineLongPress,
                        searchEngineScrollState = searchEngineScrollState,
                        onClearDetectedShortcut = onClearDetectedShortcut,
                        predictedTargetForIndicator = predictedTargetForIndicator,
                        activeToolCardConfig = activeToolCardConfig,
                        showOnlyToolActionInCompactSection = showOnlyToolActionInCompactSection,
                        toolActionFloats = bottomArea.actionsFloat,
                        geometry = geometry,
                        searchEnginesModifier = searchEnginesModifier,
                    )
                }
            }
        }
    }

    val quickActionPills: @Composable (androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp, androidx.compose.ui.unit.Dp) -> Unit = {
        topPadding,
        bottomPadding,
        topOverlap,
    ->
        CompositionLocalProvider(LocalQuickActionPillsFloat provides bottomArea.actionsFloat) {
            SearchQuickActionPills(
                query = state.query,
                keyboardSwitchText = keyboardSwitchText,
                shouldShowPhoneCallAction = shouldShowPhoneCallAction,
                detectedAlarmTime = detectedAlarmTime,
                detectedTimerSeconds = detectedTimerSeconds,
                detectedReminderSchedule = detectedReminderSchedule,
                onKeyboardSwitchToggle = onKeyboardSwitchToggle,
                onQuickActionCompleted = onQuickActionCompleted,
                topPadding = topPadding,
                bottomPadding = bottomPadding,
                topOverlap = topOverlap,
                exitWithLayoutMove = numberPad != null,
                // That card is composed together with its pills, so they have to animate in on their own.
                animateFirstAppearance = pillsOnlyCard,
            )
        }
    }

    val hasQuickActions = quickActions.hasAny
    // With the bottom search bar the pills go below it; otherwise below the engine area.
    val pillsBelowBottomSearchBar = layout.barAtBottom
    // When the engine area (compact card or full-bleed strip) sits directly above the keyboard, it
    // hosts the pills at its bottom so they share its surface; otherwise they get their own band.
    val engineAreaHostsPills = bottomArea.engineAreaHostsPills
    // The pills' bottom padding mirrors the space above them.
    val pillsBottomPadding: (androidx.compose.ui.unit.Dp) -> androidx.compose.ui.unit.Dp = { it }
    // Hosted pills sit right under the engine row, whose own bottom padding is the gap above them.
    // The pills use a tighter gap on both sides, so they pull up into part of that padding; the
    // engine row keeps its full padding whenever no pills are showing.
    val hostedQuickActionPills: (@Composable ColumnScope.() -> Unit)? =
            if (engineAreaHostsPills) {
                {
                    quickActionPills(
                            // Nothing above the pills to provide the gap when they have the card alone.
                            if (pillsOnlyCard) DesignTokens.SpacingSmall else 0.dp,
                            // Floating pills are spaced by their own 48dp touch height.
                            if (bottomArea.actionsFloat) 0.dp else pillsBottomPadding(DesignTokens.SpacingSmall),
                            when {
                                pillsOnlyCard -> 0.dp
                                bottomArea.actionsFloat -> DesignTokens.SpacingSmall
                                else -> SearchEngineSectionConstants.VERTICAL_PADDING - DesignTokens.SpacingSmall
                            },
                    )
                }
            } else {
                null
            }
    val standaloneQuickActionPills: @Composable () -> Unit = {
        if (!engineAreaHostsPills) {
            // The band stays composed while empty, so its pills can animate in; only its hairline goes.
            BottomChromeBand(
                    showWallpaperBackground = state.showWallpaperBackground,
                    showTopDivider = hasQuickActions,
                    contentFloats = bottomArea.actionsFloat,
            ) {
                    quickActionPills(
                            if (bottomArea.actionsFloat) 0.dp else DesignTokens.SpacingMedium,
                            if (bottomArea.actionsFloat) 0.dp else pillsBottomPadding(DesignTokens.SpacingMedium),
                            0.dp,
                    )
            }
        }
    }

    // Surfaces pinned here float over the results, which scroll beneath them and show through blurred.
    // Over the number pad they fade to solid instead, so the card and the pad read as one surface.
    val chromeSolidFraction =
            animateFloatAsState(
                    // Back to letters, fade out with the rising keyboard, not after it has settled.
                    targetValue = if (numberPad != null && !numberPad.isAwaitingKeyboard) 1f else 0f,
                    animationSpec = tween(durationMillis = AppMotion.DurationStandard, easing = AppMotion.EmphasizedEasing),
                    label = "numberPadChromeSolid",
            )
    CompositionLocalProvider(
            LocalInsetCardBackdropTargetsEnabled provides true,
            LocalInsetCardSolidFraction provides chromeSolidFraction,
    ) {
        if (!layout.isSectionExpanded) {
            if (!useInsetEngineStrip) {
                CompositionLocalProvider(
                        LocalSearchEngineAreaFooter provides
                                hostedQuickActionPills.takeIf { !pillsBelowBottomSearchBar },
                ) {
                    engineArea()
                }
            }
            if (!useInsetEngineStrip && !pillsBelowBottomSearchBar) standaloneQuickActionPills()
        }

        if (layout.barAtBottom) {
            // The compact engine card carries the bar's background, so the bar itself stays
            // transparent over it instead of sitting on a full-bleed band.
            // Drawn above the card that reaches up behind it from the engine area below.
            Box(modifier = Modifier.fillMaxWidth().zIndex(1f).then(bottomBarSwipeModifier)) {
                searchFieldContent()
            }
            if (!useInsetEngineStrip && !layout.isSectionExpanded) {
                standaloneQuickActionPills()
            }
            if (useInsetEngineStrip) {
                CompositionLocalProvider(LocalSearchEngineAreaFooter provides hostedQuickActionPills) {
                    engineArea()
                }
                standaloneQuickActionPills()
                // Collapses as the card goes full bleed so the card meets the keyboard.
                // Sized in layout so the full-bleed animation does not recompose this chrome.
                Spacer(
                        modifier =
                                Modifier.layout { measurable, constraints ->
                                    val gapFraction = insetEngineStripFullBleedFraction()
                                    val height =
                                            constraints.constrainHeight(
                                                    (DesignTokens.SpacingSmall * (1f - gapFraction)).roundToPx(),
                                            )
                                    val placeable =
                                            measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                                    layout(placeable.width, height) { placeable.place(0, 0) }
                                },
                )
            }
        }

        // Composed from the pill's enter until its exit animation ends.
        var openKeyboardActionComposed by remember { mutableStateOf(false) }
        // In the overlay the buttons float as cards on the dimmed backdrop, like the tool actions.
        // When something else needs the full-width bottom card, they sit inside it, one step up in
        // the row tone, so they separate from it.
        val openKeyboardOnBackdrop = bottomArea.openKeyboardOnBackdrop
        val openKeyboardOverlayButtonColor =
                if (layout.isOverlay) LocalOverlaySurfaceTones.current?.rowFill else null
        Box(
                modifier =
                        Modifier.fillMaxWidth()
                                .then(if (openKeyboardOnBackdrop) Modifier else Modifier.extendToScreenEdges())
                                .then(
                                        if (layout.isOverlay) {
                                            Modifier
                                        } else {
                                            // From the moment the keyboard starts closing, ahead of
                                            // the pill, so the wallpaper never shows behind the
                                            // gesture bar in between.
                                            Modifier.openKeyboardNavigationBarBand(
                                                    visible = showOpenKeyboardNavigationBand || openKeyboardActionComposed,
                                                    showWallpaperBackground = state.showWallpaperBackground,
                                            )
                                        },
                                ),
        ) {
            androidx.compose.animation.AnimatedVisibility(
                    visible = shouldShowOpenKeyboardAction && delayedOpenKeyboardActionVisible,
                    modifier = Modifier.fillMaxWidth(),
                    // Growing the pill pushes all of Home up, so spread that move evenly: emphasized
                    // decelerate does most of it in the first few frames and reads as a jump.
                    // No fade on the strip itself: a half-transparent surface lets the wallpaper
                    // flash through while it grows. Its buttons fade in below instead.
                    enter =
                                    expandVertically(
                                            expandFrom = Alignment.Bottom,
                                            // A floating card is never cut off by the space opening for it.
                                            clip = !openKeyboardOnBackdrop,
                                            animationSpec = tween(durationMillis = AppMotion.DurationLarge, easing = AppMotion.EmphasizedEasing),
                                    ),
                    exit =
                            if (hideOpenKeyboardActionInstantly) {
                                ExitTransition.None
                            } else {
                                shrinkVertically(
                                        shrinkTowards = Alignment.Top,
                                        clip = !openKeyboardOnBackdrop,
                                        animationSpec = tween(durationMillis = AppMotion.DurationShort, easing = AppMotion.EmphasizedAccelerateEasing),
                                )
                            },
            ) {
                DisposableEffect(Unit) {
                    openKeyboardActionComposed = true
                    onDispose { openKeyboardActionComposed = false }
                }
                val buttonsAlpha by
                        transition.animateFloat(
                                transitionSpec = { tween(durationMillis = AppMotion.DurationMedium, easing = AppMotion.EmphasizedEasing) },
                                label = "openKeyboardButtonsAlpha",
                        ) { if (it == EnterExitState.PreEnter) 0f else 1f }
                // Keep the Open Keyboard surface in the same vertical-swipe path as the fixed search
                // field and engine strip. This routes configured keyboard gestures first, then the
                // regular Home swipe actions.
                val actionModifier = Modifier.fillMaxWidth().collapseUnderRisingKeyboard().then(bottomBarSwipeModifier)
                // The search bar's own mic already covers voice search.
                val showMic = !state.searchBarStyle.showMicIcon
                if (openKeyboardOnBackdrop) {
                    // Waits for the results card to start making room, then fades and grows into place.
                    val reveal =
                            transition.animateFloat(
                                    transitionSpec = {
                                        if (targetState == EnterExitState.PostExit) {
                                            tween(durationMillis = AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)
                                        } else {
                                            tween(
                                                    durationMillis = AppMotion.DurationMedium,
                                                    delayMillis = AppMotion.DurationQuick,
                                                    easing = AppMotion.EmphasizedDecelerateEasing,
                                            )
                                        }
                                    },
                                    label = "floatingOpenKeyboardReveal",
                            ) { if (it == EnterExitState.Visible) 1f else 0f }
                    FloatingOpenKeyboardAction(
                            text = openKeyboardText,
                            onClick = onOpenKeyboardActionClicked,
                            onVoiceClick = onVoiceClick,
                            showMic = showMic,
                            reveal = { reveal.value },
                            modifier = actionModifier,
                    )
                } else OpenKeyboardAction(
                        text = openKeyboardText,
                        onVoiceClick = onVoiceClick,
                        showMic = showMic,
                        showWallpaperBackground = state.showWallpaperBackground,
                        contentAlpha = { buttonsAlpha },
                        overlayButtonColor = openKeyboardOverlayButtonColor,
                        // Only the engine strip / AI follow-up input bring their own bottom spacing.
                        padTop =
                                isSearchHistoryExpanded ||
                                        (!isAiFollowUpInputVisible &&
                                                state.searchEnginesState is
                                                        com.tk.quicksearch.search.core.SearchEnginesVisibility.Hidden),
                        modifier = actionModifier,
                        onClick = {
                            onOpenKeyboardActionClicked()
                        },
                )
            }
        }

        // The overlay docks its pad under this whole area instead, at the screen's width (OverlaySplitLayout).
        if (!layout.isOverlay) {
            val bottomSurfaceColor =
                    if (useInsetEngineStrip) {
                        rememberInsetCardStyle(state.searchBarStyle, state.showWallpaperBackground).containerColor
                    } else {
                        AppColors.getSearchEngineSectionBackground(state.showWallpaperBackground)
                    }
            // Only below a surface that meets the keyboard; a search bar on its own floats above it.
            if (!layout.isSectionExpanded && (engineAreaHostsPills || hasQuickActions)) {
                HeldKeyboardBand(
                        color = bottomSurfaceColor,
                        transparency = if (useInsetEngineStrip) state.searchBarStyle.backgroundTransparency else 0f,
                )
            }
            Box(modifier = Modifier.fillMaxWidth().extendToScreenEdges()) {
                SearchNumberPadSlot(
                        numberPad = numberPad.takeUnless { layout.isSectionExpanded },
                        containerColor = bottomSurfaceColor,
                )
            }
        }
    }
}
