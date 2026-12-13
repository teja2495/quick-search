package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.searchScreen.numberPad.SearchNumberPad
import com.tk.quicksearch.search.searchScreen.numberPad.SearchNumberPadState
import com.tk.quicksearch.search.searchScreen.components.OpenKeyboardAction
import com.tk.quicksearch.search.searchScreen.components.openKeyboardNavigationBarBand
import androidx.compose.runtime.DisposableEffect
import com.tk.quicksearch.shared.ui.theme.AppMotion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.ColumnScope
import com.tk.quicksearch.searchEngines.inline.compactTopDividerColor
import com.tk.quicksearch.searchEngines.inline.SearchEngineSectionConstants
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.Column
import com.tk.quicksearch.shared.ui.theme.AppColors
import androidx.compose.ui.zIndex
import com.tk.quicksearch.searchEngines.inline.rememberInsetCardStyle
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.searchEngines.extendToScreenEdges
import com.tk.quicksearch.searchEngines.inline.AiFollowUpInputSection
import com.tk.quicksearch.searchEngines.inline.LocalSearchEngineAreaFooter
import com.tk.quicksearch.search.core.SearchEnginesVisibility
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.LocalOverlaySurfaceTones
import com.tk.quicksearch.reminders.ReminderNaturalLanguageParser

@Composable
internal fun SearchScreenBottomChrome(
    state: SearchUiState,
    expandedSection: ExpandedSection,
    keyboardSwitchText: String?,
    shouldShowPhoneCallAction: Boolean,
    detectedAlarmTime: java.time.LocalTime?,
    detectedTimerSeconds: Int?,
    detectedReminderSchedule: ReminderNaturalLanguageParser.Schedule?,
    onKeyboardSwitchToggle: () -> Unit,
    onQuickActionCompleted: () -> Unit,
    isSearchHistoryExpanded: Boolean,
    overlayCardColor: androidx.compose.ui.graphics.Color?,
    overlayDividerTint: androidx.compose.ui.graphics.Color?,
    overlayActionTint: androidx.compose.ui.graphics.Color?,
    isAiFollowUpInputVisible: Boolean,
    aiFollowUpText: String,
    onAiFollowUpTextChange: (String) -> Unit,
    onAiFollowUpInputVisibilityChange: (Boolean) -> Unit,
    onAiFollowUpSubmit: (String) -> Unit,
    useInsetEngineStrip: Boolean,
    insetEngineStripOverlap: androidx.compose.ui.unit.Dp,
    insetEngineStripFullBleedFraction: () -> Float,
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
    showBottomSearchBar: Boolean,
    isOverlayPresentation: Boolean,
    showSearchField: Boolean,
    searchFieldContent: @Composable () -> Unit,
    shouldShowOpenKeyboardAction: Boolean,
    showOpenKeyboardNavigationBand: Boolean,
    delayedOpenKeyboardActionVisible: Boolean,
    hideOpenKeyboardActionInstantly: Boolean,
    openKeyboardText: String,
    onVoiceClick: () -> Unit,
    onOpenKeyboardActionClicked: () -> Unit,
) {
    val settledQuickActions =
            rememberSettledQuickActions(
                    query = state.query,
                    raw =
                            QuickActionInputs(
                                    keyboardSwitchText,
                                    shouldShowPhoneCallAction,
                                    detectedAlarmTime,
                                    detectedTimerSeconds,
                                    detectedReminderSchedule,
                            ),
                    // Back from the number pad the pills return with the keyboard, in one move,
                    // instead of popping in after it has settled.
                    showImmediately = numberPad?.isAwaitingKeyboard == true,
            )
    val keyboardSwitchText = settledQuickActions.keyboardSwitchText
    val shouldShowPhoneCallAction = settledQuickActions.shouldShowPhoneCallAction
    val detectedAlarmTime = settledQuickActions.detectedAlarmTime
    val detectedTimerSeconds = settledQuickActions.detectedTimerSeconds
    val detectedReminderSchedule = settledQuickActions.detectedReminderSchedule
    // With compact engines the bar sits at the top of a card that the engine row (or the AI follow-up
    // input) paints from below, so that content moves under the bar. The bar keeps the same slot in
    // composition either way, so toggling the card never resets its text field.
    val engineArea: @Composable () -> Unit = {
        if (expandedSection == ExpandedSection.NONE && !isSearchHistoryExpanded) {
            CompositionLocalProvider(
                    LocalOverlayResultCardColor provides overlayCardColor,
                    LocalOverlayDividerColor provides overlayDividerTint,
                    LocalOverlayActionColor provides overlayActionTint,
            ) {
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
                        useInsetEngineStrip = useInsetEngineStrip,
                        insetEngineStripOverlap = insetEngineStripOverlap,
                        insetEngineStripFullBleedFraction = insetEngineStripFullBleedFraction,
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
        )
    }

    val hasQuickActions =
            keyboardSwitchText != null ||
                    shouldShowPhoneCallAction ||
                    detectedAlarmTime != null ||
                    detectedTimerSeconds != null ||
                    detectedReminderSchedule != null
    // With the bottom search bar the pills go below it; otherwise below the engine area.
    val pillsBelowBottomSearchBar = showSearchField && showBottomSearchBar
    // When the engine area (compact card or full-bleed strip) sits directly above the keyboard, it
    // hosts the pills at its bottom so they share its surface; otherwise they get their own band.
    val engineAreaHostsPills =
            (useInsetEngineStrip || !pillsBelowBottomSearchBar) &&
                    !isSearchHistoryExpanded &&
                    (isAiFollowUpInputVisible ||
                            state.searchEnginesState is SearchEnginesVisibility.Compact ||
                            state.searchEnginesState is SearchEnginesVisibility.Full ||
                            (state.searchEnginesState is SearchEnginesVisibility.Hidden &&
                                    activeToolCardConfig != null))
    // The pills' bottom padding mirrors the space above them.
    val pillsBottomPadding: (androidx.compose.ui.unit.Dp) -> androidx.compose.ui.unit.Dp = { it }
    // Hosted pills sit right under the engine row, whose own bottom padding is the gap above them.
    // The pills use a tighter gap on both sides, so they pull up into part of that padding; the
    // engine row keeps its full padding whenever no pills are showing.
    val hostedQuickActionPills: (@Composable ColumnScope.() -> Unit)? =
            if (engineAreaHostsPills) {
                {
                    quickActionPills(
                            0.dp,
                            pillsBottomPadding(DesignTokens.SpacingSmall),
                            SearchEngineSectionConstants.VERTICAL_PADDING - DesignTokens.SpacingSmall,
                    )
                }
            } else {
                null
            }
    val standaloneQuickActionPills: @Composable () -> Unit = {
        if (!engineAreaHostsPills) {
            Surface(
                    modifier =
                            Modifier.fillMaxWidth()
                                    .extendToScreenEdges()
                                    .insetCardBackdrop(true, RectangleShape),
                    color =
                            insetCardBackground(
                                    true,
                                    AppColors.getSearchEngineSectionBackground(state.showWallpaperBackground),
                            ),
                    shape = RectangleShape,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Same hairline the compact engine strip draws along its top edge.
                    if (hasQuickActions) {
                        HorizontalDivider(
                                color = compactTopDividerColor(state.showWallpaperBackground),
                                thickness = DesignTokens.BorderWidth,
                        )
                    }
                    quickActionPills(
                            DesignTokens.SpacingMedium,
                            pillsBottomPadding(DesignTokens.SpacingMedium),
                            0.dp,
                    )
                }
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
        if (expandedSection == ExpandedSection.NONE) {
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

        if (showSearchField && showBottomSearchBar) {
            // The compact engine card carries the bar's background, so the bar itself stays
            // transparent over it instead of sitting on a full-bleed band.
            // Drawn above the card that reaches up behind it from the engine area below.
            Box(modifier = Modifier.fillMaxWidth().zIndex(1f).then(bottomBarSwipeModifier)) {
                searchFieldContent()
            }
            if (!useInsetEngineStrip && expandedSection == ExpandedSection.NONE) {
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
        // In the overlay the buttons float in its surface tones: over the dimmed backdrop beside the
        // compact engine pill (the cards' width, in the cards' tone), or inside the full-width
        // bottom card (one step up, in the row tone, so they separate from it).
        val overlayTones = LocalOverlaySurfaceTones.current
        val openKeyboardOnBackdrop = isOverlayPresentation && state.isSearchEngineCompactMode
        val openKeyboardOverlayButtonColor =
                when {
                    !isOverlayPresentation || overlayTones == null -> null
                    openKeyboardOnBackdrop -> overlayTones.cardFill
                    else -> overlayTones.rowFill
                }
        Box(
                modifier =
                        Modifier.fillMaxWidth()
                                .then(if (openKeyboardOnBackdrop) Modifier else Modifier.extendToScreenEdges())
                                .then(
                                        if (isOverlayPresentation) {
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
                                            animationSpec = tween(durationMillis = AppMotion.DurationLarge, easing = AppMotion.EmphasizedEasing),
                                    ),
                    exit =
                            if (hideOpenKeyboardActionInstantly) {
                                ExitTransition.None
                            } else {
                                shrinkVertically(
                                        shrinkTowards = Alignment.Top,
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
                OpenKeyboardAction(
                        text = openKeyboardText,
                        onVoiceClick = onVoiceClick,
                        // The search bar's own mic already covers voice search.
                        showMic = !state.searchBarStyle.showMicIcon,
                        showWallpaperBackground = state.showWallpaperBackground,
                        contentAlpha = { buttonsAlpha },
                        overlayButtonColor = openKeyboardOverlayButtonColor,
                        horizontalPadding =
                                if (openKeyboardOnBackdrop) 0.dp else DesignTokens.ContentHorizontalPadding,
                        // Only the engine strip / AI follow-up input bring their own bottom spacing.
                        padTop =
                                isSearchHistoryExpanded ||
                                        (!isAiFollowUpInputVisible &&
                                                state.searchEnginesState is
                                                        com.tk.quicksearch.search.core.SearchEnginesVisibility.Hidden),
                        // Keep the Open Keyboard surface in the same vertical-swipe path as
                        // the fixed search field and engine strip. This routes configured
                        // keyboard gestures first, then the regular Home swipe actions.
                        modifier = Modifier.fillMaxWidth().collapseUnderRisingKeyboard().then(bottomBarSwipeModifier),
                        onClick = {
                            onOpenKeyboardActionClicked()
                        },
                )
            }
        }

        // The in-app number pad, where the system keyboard would be. The last pad stays composed
        // through the exit animation.
        var lastNumberPad by remember { mutableStateOf(numberPad) }
        if (numberPad != null) lastNumberPad = numberPad
        // Coming from the keyboard, the pad is already in place underneath it and is uncovered as the
        // keyboard slides away, so it must not also grow in, or the search bar jumps.
        val isKeyboardOnScreen by rememberKeyboardOnScreen()
        Box(modifier = Modifier.fillMaxWidth().extendToScreenEdges()) {
            AnimatedVisibility(
                    visible = numberPad != null && expandedSection == ExpandedSection.NONE,
                    modifier = Modifier.fillMaxWidth(),
                    enter =
                            if (isKeyboardOnScreen) {
                                EnterTransition.None
                            } else {
                                fadeIn(animationSpec = tween(durationMillis = AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)) +
                                    expandVertically(
                                            expandFrom = Alignment.Top,
                                            animationSpec = tween(durationMillis = AppMotion.DurationStandard, easing = AppMotion.EmphasizedDecelerateEasing),
                                    )
                            },
                    exit =
                            fadeOut(animationSpec = tween(durationMillis = AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)) +
                                    shrinkVertically(
                                            shrinkTowards = Alignment.Top,
                                            animationSpec = tween(durationMillis = AppMotion.DurationShort, easing = AppMotion.EmphasizedAccelerateEasing),
                                    ),
            ) {
                lastNumberPad?.let { pad ->
                    SearchNumberPad(
                            state = pad,
                            // Takes the keyboard's place: as it rises the pad gives up its height
                            // and the search bar rides on whichever of the two is taller.
                            modifier = Modifier.collapseUnderRisingKeyboard(),
                            containerColor =
                                    if (useInsetEngineStrip) {
                                        rememberInsetCardStyle(state.searchBarStyle, state.showWallpaperBackground)
                                                .containerColor
                                    } else {
                                        AppColors.getSearchEngineSectionBackground(state.showWallpaperBackground)
                                    },
                            extendBehindNavigationBar = !isOverlayPresentation,
                    )
                }
            }
        }
    }
}
