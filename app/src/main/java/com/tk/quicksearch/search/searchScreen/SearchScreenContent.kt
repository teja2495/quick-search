package com.tk.quicksearch.search.searchScreen

import com.tk.quicksearch.search.searchScreen.numberPad.LocalSearchNumberPad
import androidx.compose.foundation.shape.RoundedCornerShape
import com.tk.quicksearch.overlay.overlayCard
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.onboarding.ReportWelcomeBarPlacement
import com.tk.quicksearch.onboarding.welcomeMorphHoldsKeyboard
import com.tk.quicksearch.onboarding.welcomeMorphRunning
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import com.tk.quicksearch.search.searchScreen.components.PersistentSearchBar
import com.tk.quicksearch.shared.ui.components.LocalOpenPopupTracker
import com.tk.quicksearch.shared.ui.components.undoSnackbarAvoidArea
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.AiSearchStatus
import com.tk.quicksearch.search.core.SearchBarStyle
import com.tk.quicksearch.search.core.SearchSection
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.searchHistory.RecentSearchEntry
import com.tk.quicksearch.search.searchHistory.SearchHistoryActions
import com.tk.quicksearch.search.searchScreen.components.cornerRadius
import com.tk.quicksearch.search.searchScreen.components.customBackgroundColor
import com.tk.quicksearch.searchEngines.getId
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.HomeTextContrastTheme
import com.tk.quicksearch.search.searchScreen.shared.LocalSearchCardLayoutEnabled
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SectionRenderingState
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.SearchContentArea
import com.tk.quicksearch.search.searchScreen.components.LocalSearchResultQuery
import com.tk.quicksearch.search.searchScreen.components.LocalOpenKeyboardPillMemory
import com.tk.quicksearch.search.searchScreen.components.LocalSearchReturningFromInAppPage
import com.tk.quicksearch.shared.ui.theme.LocalAmoledThemeActive
import com.tk.quicksearch.shared.ui.theme.LocalSearchColorTheme
import com.tk.quicksearch.shared.util.rememberPhysicalKeyboardConnected
import com.tk.quicksearch.tools.setAlarm.SetAlarmHandler
import com.tk.quicksearch.tools.setAlarm.StartTimerHandler
import com.tk.quicksearch.reminders.ReminderNaturalLanguageParser
import com.tk.quicksearch.shared.util.cachedDefaultHomeAppStatus
import androidx.compose.ui.zIndex
import com.tk.quicksearch.search.data.preferences.SwipeGestureAction
import com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction
import com.tk.quicksearch.search.other.OtherSearchItemRegistry
import com.tk.quicksearch.search.other.OtherSearchItemId
import com.tk.quicksearch.search.other.OtherSearchItemActionHandler
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import com.tk.quicksearch.app.startup.StartupTrace
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val OPEN_KEYBOARD_ACTION_APPEAR_DELAY_MS = 200L
private const val OPEN_KEYBOARD_COLD_START_SUPPRESS_MS = 1000L

internal data class ToolCardConfig(
        val label: String,
        val icon: ImageVector? = null,
        val appIconPackage: String? = null,
        val onClick: () -> Unit,
)

@Composable
internal fun SearchScreenContent(
        state: SearchUiState,
        renderingState: SectionRenderingState,
        contactsParams: ContactsSectionParams,
        filesParams: FilesSectionParams,
        appShortcutsParams: AppShortcutsSectionParams,
        settingsParams: SettingsSectionParams,
        calendarParams: CalendarSectionParams,
        notesParams: NotesSectionParams,
        remindersParams: RemindersSectionParams? = null,
        appsParams: AppsSectionParams,
        onQueryChanged: (String) -> Unit,
        onSelectRetainedQueryHandled: () -> Unit,
        onRestoreSearchKeyboardHandled: () -> Unit = {},
        onStartupKeyboardVisible: () -> Unit = {},
        onClearQuery: () -> Unit,
        onVoiceClick: () -> Unit,
        onSettingsClick: () -> Unit,
        onAppClick: (com.tk.quicksearch.search.models.AppInfo) -> Unit,
        onRequestUsagePermission: () -> Unit,
        onOtherSearchItemAction: OtherSearchItemActionHandler,
        onSearchTargetClick: (String, SearchTarget) -> Unit,
        onSearchEngineLongPress: () -> Unit,
        onAiSearchEmailClick: (String) -> Unit,
        onPhoneNumberClick: (String) -> Unit,
        onWebSuggestionClick: (String) -> Unit,
        onRecentQueryClick: (RecentSearchEntry.Query) -> Unit,
        onOpenPersonalContextDialog: () -> Unit,
        onCustomizeSearchEnginesClick: () -> Unit = {},
        onOpenAiSearchConfigure: () -> Unit = {},
        onAiFollowUpSubmit: (String) -> Unit = {},
        searchHistoryActions: SearchHistoryActions = SearchHistoryActions(),
        onGeminiModelInfoClick: () -> Unit = {},
        onCurrencyConversionClick: () -> Unit = {},
        onDictionarySearchClick: () -> Unit = {},
        onWeatherSearchClick: () -> Unit = {},
        onWorldClockSearchClick: () -> Boolean = { false },
        onQuickSearchHelpClick: () -> Unit = {},
        onCustomToolSearchClick: () -> Unit = {},
        onTaskerIntentClick: () -> Unit = {},
        onKeyboardSwitchToggle: () -> Unit,
        onOverlayNumberPadChanged: ((com.tk.quicksearch.search.searchScreen.numberPad.SearchNumberPadState?) -> Unit)? = null,
        onOverlayExpandRequest: () -> Unit = {},
        isOverlayExpanded: Boolean = false,
        onWelcomeAnimationCompleted: (() -> Unit)? = null,
        expandedSection: ExpandedSection,
        manuallySwitchedToNumberKeyboard: Boolean,
        scrollState: androidx.compose.foundation.ScrollState,
        searchFocusRequester: FocusRequester,
        onClearDetectedShortcut: () -> Unit,
        onSectionSelected: (com.tk.quicksearch.search.core.SearchSection) -> Unit = {},
        modifier: Modifier = Modifier,
        isOverlayPresentation: Boolean = false,
        showSearchField: Boolean = true,
        onOpenPermissionsSettings: () -> Unit = {},
        onHomePinnedSectionOrderChange: (List<SearchSection>) -> Unit = {},
        onChangeWallpaperClick: () -> Unit = {},
        onOpenGesturesSettingsClick: () -> Unit = {},
        swipeUpAction: SwipeGestureAction = SwipeGestureAction.OPEN_KEYBOARD,
        swipeDownAction: SwipeGestureAction = SwipeGestureAction.CLOSE_KEYBOARD_OR_NOTIFICATIONS,
        swipeUpCustomActionJson: String? = null,
        swipeDownCustomActionJson: String? = null,
        swipeUpAliasTarget: String? = null,
        swipeDownAliasTarget: String? = null,
        homeSwipeUpAction: com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction = com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction.NONE,
        homeSwipeDownAction: com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction = com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction.NOTIFICATION_PANEL,
        homeSwipeUpCustomActionJson: String? = null,
        homeSwipeDownCustomActionJson: String? = null,
        homeDoubleTapAction: com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction = com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction.NONE,
        homeDoubleTapCustomActionJson: String? = null,
        homeSwipeUpAliasTarget: String? = null,
        homeSwipeDownAliasTarget: String? = null,
        homeDoubleTapAliasTarget: String? = null,
        onGestureAliasTarget: (Enum<*>, String) -> Unit = { _, _ -> },
        onCloseQuickSearch: () -> Unit = {},
        getAllTriggerWordsById: () -> Map<String, String> = { emptyMap() },
        getAllContactActionTriggers: () -> Map<com.tk.quicksearch.search.data.preferences.ContactActionTriggerKey, com.tk.quicksearch.search.data.preferences.ResultTrigger> = { emptyMap() },
        onContactActionTrigger: (Long, com.tk.quicksearch.search.contacts.models.ContactCardAction) -> Unit = { _, _ -> },
) {
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val isPhysicalKeyboardConnected = rememberPhysicalKeyboardConnected()
    // Returning from Settings/Widgets rebuilds this screen but skips launch auto-focus, so the
    // startup keyboard gating must not wait for a keyboard that will never open.
    val returningFromInAppPage = LocalSearchReturningFromInAppPage.current
    val openKeyboardOnLaunchOnStartup = remember { state.openKeyboardOnLaunch && !returningFromInAppPage }
    var canShowOpenKeyboardPill by
            remember(isOverlayPresentation) { mutableStateOf(!isOverlayPresentation && !openKeyboardOnLaunchOnStartup) }
    val openKeyboardPillMemory = LocalOpenKeyboardPillMemory.current
    // Already on screen before switching pages: show it again as-is, without the enter animation.
    var delayedOpenKeyboardActionVisible by remember {
        mutableStateOf(returningFromInAppPage && openKeyboardPillMemory.visibleWhenLeft)
    }
    var hasSeenStartupKeyboardVisible by
            remember(isOverlayPresentation) { mutableStateOf(false) }
    var hasClosedStartupKeyboardAfterLaunch by
            remember(isOverlayPresentation) { mutableStateOf(!openKeyboardOnLaunchOnStartup) }
    var isSearchHistoryExpanded by remember { mutableStateOf(false) }
    var isAiFollowUpInputVisible by remember { mutableStateOf(false) }
    var aiFollowUpText by remember { mutableStateOf("") }
    var searchHistoryCollapseRequestKey by remember { mutableStateOf(0) }
    var clearRevealKey by remember { mutableStateOf(0) }
    val openKeyboardActionScope = rememberCoroutineScope()

    LaunchedEffect(isOverlayPresentation) {
        if (!isOverlayPresentation) {
            if (openKeyboardOnLaunchOnStartup) {
                delay(OPEN_KEYBOARD_COLD_START_SUPPRESS_MS)
            }
            canShowOpenKeyboardPill = true
            return@LaunchedEffect
        }

        // Overlay auto-focus opens IME shortly after composition; avoid a startup flicker.
        canShowOpenKeyboardPill = false
        delay(850)
        canShowOpenKeyboardPill = true
    }

    val enabledTargets: List<SearchTarget> =
            remember(state.searchTargetsOrder, state.disabledSearchTargetIds) {
                state.searchTargetsOrder.filter { it.getId() !in state.disabledSearchTargetIds }
            }
    // Derived so the keyboard animation does not recompose this whole screen on every frame.
    val imeInsets = WindowInsets.ime
    val isImeVisible by remember(imeInsets, density) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }
    val isImeTargetVisible by rememberImeTargetVisible()
    val isImeOpening by rememberImeOpening()
    LaunchedEffect(isImeVisible) {
        if (isImeVisible) StartupTrace.mark("QS.Home.KeyboardVisible")
    }
    // Startup holds Home content and heavy phases until the keyboard reaches full height, so that
    // work doesn't compete with the slide for frames.
    val isImeSettled by remember { derivedStateOf { isImeVisible && !isImeOpening } }
    LaunchedEffect(isImeSettled) {
        if (isImeSettled) {
            StartupTrace.mark("QS.Home.KeyboardSettled")
            onStartupKeyboardVisible()
        }
    }
    LaunchedEffect(openKeyboardOnLaunchOnStartup, isImeVisible) {
        if (!openKeyboardOnLaunchOnStartup) {
            hasSeenStartupKeyboardVisible = false
            hasClosedStartupKeyboardAfterLaunch = true
            return@LaunchedEffect
        }

        if (isImeVisible) {
            hasSeenStartupKeyboardVisible = true
        } else if (hasSeenStartupKeyboardVisible) {
            hasClosedStartupKeyboardAfterLaunch = true
        }
    }
    val isCalculatorMode = state.calculatorState.isCalculatorMode
    val isDefaultLauncher = context.cachedDefaultHomeAppStatus()

    LaunchedEffect(state.hasUsagePermission, state.pinnedNonAppItemOrder) {
        if (
            OtherSearchItemRegistry.shouldLoad(
                itemId = com.tk.quicksearch.search.other.OtherSearchItemId.SCREEN_TIME,
                query = state.query,
                pinnedItemOrder = state.pinnedNonAppItemOrder,
            )
        ) {
            onQueryChanged(state.query)
        }
    }
    val isToolMode = state.calculatorState.isToolMode
    val isUnitConverterMode = state.calculatorState.isUnitConverterMode
    val activeToolType = if (isToolMode) state.calculatorState.toolType else null
    val isCurrencyConverterAliasMode = state.isCurrencyConverterAliasMode
    val isWorldClockAliasMode = state.isWorldClockAliasMode
    val isDictionaryAliasMode = state.isDictionaryAliasMode
    val isWeatherAliasMode = state.isWeatherAliasMode
    val activeCustomTool = state.detectedCustomToolId?.let { id -> state.customTools.find { it.id == id } }
    val activeTaskerIntent = state.detectedTaskerIntentId?.let { id -> state.taskerIntentTools.find { it.id == id } }
    val triggerLookup by
            produceState(
                    initialValue = PreparedTriggerLookup.EMPTY,
                    getAllTriggerWordsById,
                    state.nicknameUpdateVersion,
            ) {
                value = withContext(Dispatchers.IO) { PreparedTriggerLookup.from(getAllTriggerWordsById()) }
            }

    val searchHintText = rememberSearchHint(state)
    val trimmedQuery = state.query.trim()
    val cardVisibility = searchCardVisibility(state, activeCustomTool != null)
    val showCurrencyConverter = cardVisibility.showCurrencyConverter
    val showWorldClock = cardVisibility.showWorldClock
    val showDictionary = cardVisibility.showDictionary
    val showWeather = cardVisibility.showWeather
    val showCurrencyConverterSearchCard = cardVisibility.showCurrencyConverterSearchCard
    val showDictionarySearchCard = cardVisibility.showDictionarySearchCard
    val showWorldClockSearchCard = cardVisibility.showWorldClockSearchCard
    val showWeatherSearchCard = cardVisibility.showWeatherSearchCard
    val showCustomToolSearchCard = cardVisibility.showCustomToolSearchCard
    val showAiFollowUpAction = cardVisibility.showAiFollowUpAction
    LaunchedEffect(showAiFollowUpAction) {
        if (!showAiFollowUpAction) {
            isAiFollowUpInputVisible = false
            aiFollowUpText = ""
        }
    }
    val showTaskerIntentCard = activeTaskerIntent != null
    val isToolAliasMode =
            isCurrencyConverterAliasMode ||
                    isWorldClockAliasMode ||
                    isDictionaryAliasMode ||
                    isWeatherAliasMode ||
                    activeCustomTool != null
                    || activeTaskerIntent != null
                    || cardVisibility.isQuickSearchHelpQuery
    val numberPad = LocalSearchNumberPad.current
    val isNumberPadVisible = numberPad?.isVisible == true
    SideEffect { numberPad?.isBlocked = expandedSection != ExpandedSection.NONE || isSearchHistoryExpanded }
    val showBottomSearchBar = showSearchField && state.bottomSearchBarEnabled
    ReportWelcomeBarPlacement(atBottom = showBottomSearchBar)
    val barStyle =
            if (SearchBarStyle.hasFixedShape(state.bottomSearchBarEnabled, state.isSearchEngineCompactMode)) {
                state.searchBarStyle.withFixedShape()
            } else {
                state.searchBarStyle
            }
    val surfaceColors = rememberSearchSurfaceColors(state)
    val searchColorTheme = surfaceColors.searchColorTheme
    val overlayCardColor = com.tk.quicksearch.shared.ui.theme.LocalOverlaySurfaceTones.current?.rowFill ?: surfaceColors.overlayCardColor
    val overlayDividerTint = surfaceColors.overlayDividerTint
    val overlayActionTint = surfaceColors.overlayActionTint
    val showInlineNumberPad = numberPad?.isOnScreen == true && !isOverlayPresentation
    val openKeyboardText = stringResource(R.string.action_open_keyboard)
    val openKeyboardActionAllowed =
            expandedSection == ExpandedSection.NONE &&
                    !showBottomSearchBar &&
                    state.isBooleanSettingEnabled(BooleanSettings.OPEN_KEYBOARD_BUTTON.setting) &&
                    !isPhysicalKeyboardConnected && !isNumberPadVisible &&
                    canShowOpenKeyboardPill &&
                    hasClosedStartupKeyboardAfterLaunch &&
                    !state.restoreSearchKeyboard &&
                    !isSearchHistoryExpanded && !welcomeMorphRunning() &&
                    LocalOpenPopupTracker.current?.hasOpenPopup != true
    // An already visible pill stays while the keyboard opens over it, then goes.
    val shouldShowOpenKeyboardAction = openKeyboardActionAllowed &&
            (if (isImeTargetVisible) isImeOpening && delayedOpenKeyboardActionVisible else !isImeVisible)

    LaunchedEffect(shouldShowOpenKeyboardAction) {
        if (!shouldShowOpenKeyboardAction) {
            delayedOpenKeyboardActionVisible = false
            return@LaunchedEffect
        }
        if (delayedOpenKeyboardActionVisible) return@LaunchedEffect

        delayedOpenKeyboardActionVisible = false
        delay(OPEN_KEYBOARD_ACTION_APPEAR_DELAY_MS)
        delayedOpenKeyboardActionVisible = true
    }
    SideEffect {
        openKeyboardPillMemory.visibleWhenLeft = shouldShowOpenKeyboardAction && delayedOpenKeyboardActionVisible
    }
    val keyboardSwitchText =
            if (isToolMode) {
                null
            } else if (manuallySwitchedToNumberKeyboard) {
                // The number pad's ABC key switches back.
                null
            } else if (state.query.isCalculatorStyleQuery() &&
                            state.detectedShortcutTarget == null &&
                            state.detectedAliasSearchSection == null &&
                            !isCurrencyConverterAliasMode &&
                            !isWorldClockAliasMode &&
                            !isDictionaryAliasMode &&
                            !isWeatherAliasMode &&
                            activeCustomTool == null
            ) {
                stringResource(R.string.keyboard_switch_to_number)
            } else {
                null
            }
    val shouldShowPhoneCallAction =
            (keyboardSwitchText != null || (manuallySwitchedToNumberKeyboard && !isToolMode)) &&
                    state.query.isPhoneNumberQuery()
    val detectedAlarmTime = remember(state.query, isToolAliasMode) {
        if (isToolAliasMode) null else SetAlarmHandler.detectAlarmTime(state.query)
    }
    val detectedTimerSeconds = remember(state.query, isToolAliasMode) {
        if (isToolAliasMode) null else StartTimerHandler.detectTimerSeconds(state.query)
    }
    val detectedReminderSchedule = remember(state.query, isToolAliasMode) {
        if (isToolAliasMode) null
        else ReminderNaturalLanguageParser.parse(state.query)?.takeIf { it.title.isNotBlank() }
    }
    val predictedState = rememberPredictedSearchTargetState(
        state = state,
        renderingState = renderingState,
        appsParams = appsParams,
        enabledTargets = enabledTargets,
        isImeVisible = isImeVisible,
        isPhysicalKeyboardConnected = isPhysicalKeyboardConnected,
        isQuickSearchHelpQuery = cardVisibility.isQuickSearchHelpQuery,
        showCurrencyConverterSearchCard = showCurrencyConverterSearchCard,
        showDictionarySearchCard = showDictionarySearchCard,
        showWeatherSearchCard = showWeatherSearchCard,
        showWorldClockSearchCard = showWorldClockSearchCard,
        showCurrencyConverter = showCurrencyConverter,
        showWorldClock = showWorldClock,
        showDictionary = showDictionary,
        showWeather = showWeather,
    )
    val isNonSubmittableSuggestionsTab = predictedState.isNonSubmittableSuggestionsTab
    val firstSubmittableGridApp = predictedState.firstSubmittableGridApp
    val suffixAliasMatchIgnoringTrailingSpace = predictedState.suffixAliasMatchIgnoringTrailingSpace
    val isOtherSearchResultVisible = predictedState.isOtherSearchResultVisible
    val predictedTargetForIndicator = predictedState.predictedTargetForIndicator
    val hideResultsForTopMatchSubmit = predictedState.hideResultsForTopMatchSubmit
    val topMatchSubmission = rememberTopMatchSubmission(
        state = state,
        renderingState = renderingState,
        filesParams = filesParams,
        contactsParams = contactsParams,
        settingsParams = settingsParams,
        calendarParams = calendarParams,
        notesParams = notesParams,
        remindersParams = remindersParams,
        appShortcutsParams = appShortcutsParams,
        appsParams = appsParams,
        hideResultsForTopMatchSubmit = hideResultsForTopMatchSubmit,
        expandedSection = expandedSection,
        isSearchHistoryExpanded = isSearchHistoryExpanded,
    )
    val topMatchSubmitParams = topMatchSubmission.params
    val topMatchesForSubmit = topMatchSubmission.matches
    val shouldSubmitTopMatch = topMatchSubmission.shouldSubmit
    val selectedTopMatchIndex = topMatchSubmission.selectedIndex
    val moveSelectedTopMatch = topMatchSubmission.moveSelection
    val activeToolCardConfig = toolCardConfig(
        isSearchHistoryExpanded = isSearchHistoryExpanded,
        showAiFollowUpAction = showAiFollowUpAction,
        onShowAiFollowUpInput = { isAiFollowUpInputVisible = true },
        showQuickSearchHelpCard = cardVisibility.showQuickSearchHelpCard,
        onQuickSearchHelpClick = onQuickSearchHelpClick,
        showCurrencyConverterSearchCard = showCurrencyConverterSearchCard,
        onCurrencyConversionClick = onCurrencyConversionClick,
        showDictionarySearchCard = showDictionarySearchCard,
        onDictionarySearchClick = onDictionarySearchClick,
        showWeatherSearchCard = showWeatherSearchCard,
        weatherLocation = cardVisibility.weatherLocation,
        onWeatherSearchClick = onWeatherSearchClick,
        showCustomToolSearchCard = showCustomToolSearchCard,
        customToolName = activeCustomTool?.name,
        onCustomToolSearchClick = onCustomToolSearchClick,
        showTaskerIntentCard = showTaskerIntentCard,
        taskerIntentName = activeTaskerIntent?.name,
        onTaskerIntentClick = onTaskerIntentClick,
    )
    val showOnlyToolActionInCompactSection =
            activeToolCardConfig != null &&
                    (isToolAliasMode || !state.isSearchEngineCompactMode || enabledTargets.isEmpty())

    // Search engine scroll state for auto-scroll during onboarding
    val searchEngineScrollState = rememberLazyListState()

    // Bottom-anchored Home rides on the keyboard as one block, so slide it on a layer.
    val slideWithIme = !isOverlayPresentation && showBottomSearchBar && state.oneHandedMode &&
            state.query.isBlank() && expandedSection == ExpandedSection.NONE && !isSearchHistoryExpanded
    // The overlay's split layout (OverlaySplitLayout) lays out its own cards; this is its pinned glance popup.
    val contentModifier =
            if (isOverlayPresentation) {
                modifier.fillMaxWidth().padding(start = DesignTokens.SpacingXLarge, top = DesignTokens.Spacing28, end = DesignTokens.SpacingXLarge)
            } else {
                modifier.fillMaxSize().safeDrawingPaddingWithImeSlide(enabled = slideWithIme)
                        .padding(start = DesignTokens.SpacingLarge, top = DesignTokens.SpacingSmall, end = DesignTokens.SpacingLarge)
            }

    val searchEnginesModifier =
            if (isOverlayPresentation || showInlineNumberPad || showBottomSearchBar) Modifier else Modifier.imePadding()

    LaunchedEffect(isOverlayPresentation, isNumberPadVisible) {
        if (isOverlayPresentation) onOverlayNumberPadChanged?.invoke(numberPad?.takeIf { isNumberPadVisible })
    }

    val openMatchingTrigger: (String) -> Boolean = { query ->
        openMatchingSearchTrigger(
            query = query,
            state = state,
            renderingState = renderingState,
            appsParams = appsParams,
            appShortcutsParams = appShortcutsParams,
            contactsParams = contactsParams,
            filesParams = filesParams,
            settingsParams = settingsParams,
            notesParams = notesParams,
            getAllContactActionTriggers = getAllContactActionTriggers,
            triggerLookup = triggerLookup,
            onContactActionTrigger = onContactActionTrigger,
            onAppClick = onAppClick,
        )
    }

    AutoOpenMatchingTrigger(state, renderingState, triggerLookup, openMatchingTrigger)

    val searchBarGeometry = rememberSearchBarGeometry(
        state = state,
        showBottomSearchBar = showBottomSearchBar,
        expandedSection = expandedSection,
        isSearchHistoryExpanded = isSearchHistoryExpanded,
        isOverlayPresentation = isOverlayPresentation,
        // The overlay draws its number pad itself, under the bottom chrome.
        isNumberPadVisible = showInlineNumberPad || (isOverlayPresentation && isNumberPadVisible),
    )
    val useInsetEngineStrip = searchBarGeometry.useInsetEngineStrip
    val insetEngineStripOverlap = searchBarGeometry.insetEngineStripOverlap
    val insetEngineStripFullBleedFraction = searchBarGeometry.insetEngineStripFullBleedFraction
    val searchFieldModifier = searchBarGeometry.searchFieldModifier

    // The overlay's search bar floats as its own card; inside the compact engine card it rides in that one.
    val searchFieldContent: @Composable () -> Unit = {
        PersistentSearchBar(
                query = state.query,
                selectRetainedQuery = state.selectRetainedQuery,
                onSelectRetainedQueryHandled = onSelectRetainedQueryHandled,
                onQueryChange = onQueryChanged,
                onClearQuery = { clearRevealKey += 1; onClearQuery() },
                onSettingsClick = onSettingsClick,
                showSettingsIcon = state.settingsIconEnabled,
                onVoiceClick = onVoiceClick,
                dismissKeyboardBeforeSettingsClick = isOverlayPresentation,
                enabledTargets = enabledTargets,
                shortcutCodes = state.shortcutCodes,
                shortcutEnabled = state.shortcutEnabled,
                triggerWords = triggerLookup.words,
                isAliasSuffixEnabled = state.isAliasSuffixEnabled,
                shouldUseNumberKeyboard = numberPad?.isRequested ?: (manuallySwitchedToNumberKeyboard || isCalculatorMode),
                detectedShortcutTarget = state.detectedShortcutTarget,
                detectedAliasSearchSection = state.detectedAliasSearchSection,
                isCurrencyConverterAliasMode = isCurrencyConverterAliasMode,
                isWorldClockAliasMode = isWorldClockAliasMode,
                isDictionaryAliasMode = isDictionaryAliasMode,
                isWeatherAliasMode = isWeatherAliasMode,
                detectedCustomToolId = state.detectedCustomToolId,
                detectedTaskerIntentId = state.detectedTaskerIntentId,
                activeToolType = activeToolType,
                isCalculatorMode = isCalculatorMode,
                placeholderText = searchHintText,
                showWelcomeAnimation = state.showSearchBarWelcomeAnimation,
                showWallpaperBackground = state.showWallpaperBackground,
                autoFocusOnStart = state.openKeyboardOnLaunch && !welcomeMorphHoldsKeyboard(),
                releaseFocusOnLeave = !isOverlayPresentation && state.clearQueryOnLaunch,
                restoreKeyboardOnEnter = !isOverlayPresentation && state.restoreSearchKeyboard,
                onRestoreKeyboardHandled = onRestoreSearchKeyboardHandled,
                startupSurfaceReady = state.isStartupCoreSurfaceReady,
                onClearDetectedShortcut = onClearDetectedShortcut,
                onSectionSelected = onSectionSelected,
                onWelcomeAnimationCompleted = onWelcomeAnimationCompleted,
                focusRequester = searchFocusRequester,
                forceRestingOutline = showBottomSearchBar,
                transparentBackground = useInsetEngineStrip,
                cornerRadius = barStyle.cornerRadius(),
                // Inside the compact engine card the card carries the outline, not the bar. The overlay's bar
                // never has one: its cards are set apart by the blur and dim behind them instead.
                searchBarStyle =
                    if (useInsetEngineStrip || isOverlayPresentation) barStyle.copy(borderWidthDp = 0f) else barStyle,
                modifier = searchFieldModifier.overlayCard(RoundedCornerShape(barStyle.cornerRadius()), enabled = !useInsetEngineStrip, tone = barStyle.customBackgroundColor()),
                onMoveTopResultSelectionUp = { moveSelectedTopMatch(-1) },
                onMoveTopResultSelectionDown = { moveSelectedTopMatch(1) },
                onSearchAction = {
                    submitSearchBarAction(
                        state = state,
                        renderingState = renderingState,
                        isNonSubmittableSuggestionsTab = isNonSubmittableSuggestionsTab,
                        isOtherSearchResultVisible = isOtherSearchResultVisible,
                        enabledTargets = enabledTargets,
                        onSearchTargetClick = onSearchTargetClick,
                        isQuickSearchHelpQuery = cardVisibility.isQuickSearchHelpQuery,
                        onQuickSearchHelpClick = onQuickSearchHelpClick,
                        showCurrencyConverterSearchCard = showCurrencyConverterSearchCard,
                        onCurrencyConversionClick = onCurrencyConversionClick,
                        showDictionarySearchCard = showDictionarySearchCard,
                        onDictionarySearchClick = onDictionarySearchClick,
                        showWeatherSearchCard = showWeatherSearchCard,
                        onWeatherSearchClick = onWeatherSearchClick,
                        showCustomToolSearchCard = showCustomToolSearchCard,
                        onCustomToolSearchClick = onCustomToolSearchClick,
                        showTaskerIntentCard = showTaskerIntentCard,
                        onTaskerIntentClick = onTaskerIntentClick,
                        showWorldClockSearchCard = showWorldClockSearchCard,
                        onWorldClockSearchClick = onWorldClockSearchClick,
                        firstSubmittableGridApp = firstSubmittableGridApp,
                        onAppClick = onAppClick,
                        shouldSubmitTopMatch = shouldSubmitTopMatch,
                        topMatchesForSubmit = topMatchesForSubmit,
                        selectedTopMatchIndex = selectedTopMatchIndex,
                        topMatchSubmitParams = topMatchSubmitParams,
                        openMatchingTrigger = openMatchingTrigger,
                        onQueryChanged = onQueryChanged,
                        appShortcutsParams = appShortcutsParams,
                        contactsParams = contactsParams,
                        filesParams = filesParams,
                        settingsParams = settingsParams,
                        calendarParams = calendarParams,
                        notesParams = notesParams,
                        isCalculatorMode = isCalculatorMode,
                        suffixAliasMatchIgnoringTrailingSpace = suffixAliasMatchIgnoringTrailingSpace,
                        context = context,
                    )
                },
        )
    }

    val homeWidgetEditGuard = com.tk.quicksearch.widgetsPanel.LocalHomeWidgetEditGuard.current
    val areHomeGesturesBlocked = { homeWidgetEditGuard?.blocksHomeGestures == true }
    val (onLauncherSwipeUp, onLauncherSwipeDown, bottomBarSwipeModifier) = rememberSearchScreenSwipeActions(
        swipeUpAction = swipeUpAction,
        swipeDownAction = swipeDownAction,
        swipeUpAliasTarget = swipeUpAliasTarget,
        swipeDownAliasTarget = swipeDownAliasTarget,
        homeSwipeUpAction = homeSwipeUpAction,
        homeSwipeDownAction = homeSwipeDownAction,
        homeSwipeUpCustomActionJson = homeSwipeUpCustomActionJson,
        homeSwipeDownCustomActionJson = homeSwipeDownCustomActionJson,
        homeSwipeUpAliasTarget = homeSwipeUpAliasTarget,
        homeSwipeDownAliasTarget = homeSwipeDownAliasTarget,
        onGestureAliasTarget = onGestureAliasTarget,
        onCloseQuickSearch = onCloseQuickSearch,
        isImeVisible = isImeVisible,
        searchFocusRequester = searchFocusRequester,
        keyboardController = keyboardController,
        isGestureBlocked = areHomeGesturesBlocked,
        hasQuery = state.query.isNotBlank(),
    )

    CompositionLocalProvider(
        LocalSearchColorTheme provides searchColorTheme,
        LocalAmoledThemeActive provides surfaceColors.amoledSurfacesActive,
        com.tk.quicksearch.shared.ui.theme.LocalAmoledPopupsActive provides surfaceColors.amoledPopupsActive,
        LocalSearchResultQuery provides state.query.trim(),
        // The split overlay's results stay inside their own card instead of reaching under the bars.
        LocalInsetCardBackdrop provides searchBarGeometry.insetCardBackdrop.takeUnless { isOverlayPresentation && showSearchField },
        LocalSearchChromeBlurEnabled provides state.searchChromeBlurEnabled,
        LocalOverlayResultCardColor provides overlayCardColor,
        com.tk.quicksearch.tools.calculator.LocalCalculatorResultQueryHandler provides onQueryChanged,
    ) {
    val contentArea: @Composable (Modifier) -> Unit = { areaModifier ->
        HomeTextContrastTheme(enabled = !isOverlayPresentation && !LocalSearchCardLayoutEnabled.current) {
        SearchContentArea(
                modifier = LocalInsetCardBackdrop.current?.let { areaModifier.insetCardBackdropSource(it) } ?: areaModifier,
                state = state,
                renderingState = renderingState,
                contactsParams = contactsParams,
                filesParams = filesParams,
                appShortcutsParams = appShortcutsParams,
                settingsParams = settingsParams,
                calendarParams = calendarParams,
                notesParams = notesParams,
                remindersParams = remindersParams,
                appsParams = appsParams,
                predictedTarget = predictedTargetForIndicator,
                isPhysicalKeyboardConnected = isPhysicalKeyboardConnected,
                onRequestUsagePermission = onRequestUsagePermission,
                onOtherSearchItemAction = onOtherSearchItemAction,
                scrollState = scrollState,
                onPhoneNumberClick = onPhoneNumberClick,
                onEmailClick = onAiSearchEmailClick,
                onOpenPersonalContextDialog = onOpenPersonalContextDialog,
                onWebSuggestionClick = onWebSuggestionClick,
                onRecentQueryClick = onRecentQueryClick,
                onSearchTargetClick = onSearchTargetClick,
                onSearchEngineLongPress = onSearchEngineLongPress,
                onCustomizeSearchEnginesClick = onCustomizeSearchEnginesClick,
                onOpenAiSearchConfigure = onOpenAiSearchConfigure,
                searchHistoryActions = searchHistoryActions,
                onGeminiModelInfoClick = onGeminiModelInfoClick,
                onSearchHistoryExpandedChange = { isSearchHistoryExpanded = it },
                searchHistoryCollapseRequestKey = searchHistoryCollapseRequestKey,
                isSearchHistoryExpanded = isSearchHistoryExpanded,
                clearRevealKey = clearRevealKey,
                onSearchHistoryCollapseRequested = { searchHistoryCollapseRequestKey += 1 },
                onOpenPermissionsSettings = onOpenPermissionsSettings,
                onHomePinnedSectionOrderChange = onHomePinnedSectionOrderChange,
                onChangeWallpaperClick = onChangeWallpaperClick,
                onOpenGesturesSettingsClick = onOpenGesturesSettingsClick,
                onOpenSettingsClick = onSettingsClick,
                showOpenSettingsOption = !state.settingsIconEnabled,
                showCalculator = state.calculatorState.isVisible,
                showCurrencyConverter = showCurrencyConverter,
                showWorldClock = showWorldClock,
                showDictionary = showDictionary,
                showWeather = showWeather,
                showAiSearch = state.AiSearchState.status != AiSearchStatus.Idle,
                aiSearchState = state.AiSearchState,
                isOverlayPresentation = isOverlayPresentation,
                onBottomOneHandedOverscrollUp = {
                    if (!areHomeGesturesBlocked()) {
                        searchFocusRequester.requestFocus()
                        keyboardController?.show()
                    }
                },
                onLauncherOverscrollUp = onLauncherSwipeUp,
                onLauncherOverscrollDown = onLauncherSwipeDown,
                onHomeDoubleTap = {
                    if (!areHomeGesturesBlocked() && state.query.isBlank()) {
                        homeDoubleTapAction.performHomeGesture(
                            homeDoubleTapCustomActionJson,
                            homeDoubleTapAliasTarget,
                            context, view,
                            { action, target -> onGestureAliasTarget(action, target) },
                            onCloseQuickSearch,
                        )
                    }
                },
                selectedTopMatchIndex = selectedTopMatchIndex,
                topMatches = topMatchSubmission.topMatches,
                isBottomChromeAnimating = searchBarGeometry.isInsetEngineStripAnimating,
                isImeSliding = slideWithIme,
        )
        }
    }

    // Pinned above the keyboard, outside the scrollable content. Pinned glance mode has none.
    // Undo snackbars lift above it so they never cover the bottom search bar or engine strip.
    val bottomChrome: @Composable () -> Unit = {
        if (showSearchField) Column(Modifier.fillMaxWidth().undoSnackbarAvoidArea()) { SearchScreenBottomChrome(
            state = state,
            expandedSection = expandedSection,
            keyboardSwitchText = keyboardSwitchText,
            shouldShowPhoneCallAction = shouldShowPhoneCallAction,
            detectedAlarmTime = detectedAlarmTime,
            detectedTimerSeconds = detectedTimerSeconds,
            detectedReminderSchedule = detectedReminderSchedule,
            onKeyboardSwitchToggle = onKeyboardSwitchToggle,
            onQuickActionCompleted = onClearQuery,
            isSearchHistoryExpanded = isSearchHistoryExpanded,
            overlayCardColor = overlayCardColor,
            overlayDividerTint = overlayDividerTint,
            overlayActionTint = overlayActionTint,
            isAiFollowUpInputVisible = isAiFollowUpInputVisible,
            aiFollowUpText = aiFollowUpText,
            onAiFollowUpTextChange = { aiFollowUpText = it },
            onAiFollowUpInputVisibilityChange = { isAiFollowUpInputVisible = it },
            onAiFollowUpSubmit = onAiFollowUpSubmit,
            useInsetEngineStrip = useInsetEngineStrip,
            insetEngineStripOverlap = insetEngineStripOverlap,
            insetEngineStripFullBleedFraction = insetEngineStripFullBleedFraction,
            searchEnginesModifier = searchEnginesModifier,
            bottomBarSwipeModifier = bottomBarSwipeModifier,
            enabledTargets = enabledTargets,
            onSearchTargetClick = onSearchTargetClick,
            onSearchEngineLongPress = onSearchEngineLongPress,
            searchEngineScrollState = searchEngineScrollState,
            onClearDetectedShortcut = onClearDetectedShortcut,
            predictedTargetForIndicator = predictedTargetForIndicator,
            activeToolCardConfig = activeToolCardConfig,
            showOnlyToolActionInCompactSection = showOnlyToolActionInCompactSection,
            numberPad = numberPad?.takeIf { showInlineNumberPad },
            showBottomSearchBar = showBottomSearchBar,
            isOverlayPresentation = isOverlayPresentation,
            showSearchField = showSearchField,
            searchFieldContent = searchFieldContent,
            shouldShowOpenKeyboardAction = shouldShowOpenKeyboardAction,
            // Home settles the moment the keyboard starts closing, so the band must not wait for it.
            showOpenKeyboardNavigationBand = openKeyboardActionAllowed && !isImeTargetVisible,
            delayedOpenKeyboardActionVisible = delayedOpenKeyboardActionVisible,
            // The opening keyboard has already covered it; collapsing it again would jump.
            hideOpenKeyboardActionInstantly = isImeTargetVisible,
            openKeyboardText = openKeyboardText,
            onVoiceClick = onVoiceClick,
            onOpenKeyboardActionClicked = {
                if (delayedOpenKeyboardActionVisible) {
                    searchFocusRequester.requestFocus()
                    openKeyboardActionScope.launch {
                        withFrameNanos { }
                        keyboardController?.show()
                    }
                }
            },
        ) }
    }

    if (isOverlayPresentation && showSearchField) {
        OverlaySplitLayout(
            barAtBottom = showBottomSearchBar,
            bottomChromeHasOwnCard = useInsetEngineStrip,
            compactEnginePill = state.isSearchEngineCompactMode && expandedSection == ExpandedSection.NONE && !isSearchHistoryExpanded,
            contentMayBeEmpty = state.query.isBlank() && expandedSection == ExpandedSection.NONE && !isSearchHistoryExpanded,
            searchBar =
                if (showBottomSearchBar) null else { { Box(Modifier.fillMaxWidth().then(bottomBarSwipeModifier)) { searchFieldContent() } } },
            content = contentArea,
            bottomChrome = bottomChrome,
            modifier = modifier,
        )
    } else Column(modifier = contentModifier, verticalArrangement = Arrangement.Top) {
        // Above the results, which extend up behind it and would otherwise take its taps.
        if (showSearchField && !showBottomSearchBar) Box(Modifier.fillMaxWidth().zIndex(1f).then(bottomBarSwipeModifier)) { searchFieldContent() }
        if (!showSearchField) PinnedGlanceFocusTarget(searchFocusRequester)
        if (showSearchField && !showBottomSearchBar && !state.oneHandedMode) {
            Spacer(modifier = Modifier.padding(top = DesignTokens.SpacingXSmall))
        }
        // The overlay's pinned glance popup wraps its content; everywhere else the results fill the rest.
        val base = if (isOverlayPresentation) Modifier.fillMaxWidth() else Modifier.weight(1f)
        contentArea(if (showSearchField && showBottomSearchBar) base.padding(top = DesignTokens.SpacingXSmall) else base)
        bottomChrome()
    }
    }
}
