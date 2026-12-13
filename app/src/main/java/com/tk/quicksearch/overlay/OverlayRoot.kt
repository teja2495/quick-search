package com.tk.quicksearch.overlay

import com.tk.quicksearch.settings.settingsDetailScreen.RefreshDataDialogHost
import com.tk.quicksearch.R
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.search.searchScreen.LocalPinnedGlanceOnly
import com.tk.quicksearch.search.searchScreen.LocalOverlayCardWidth
import com.tk.quicksearch.search.searchScreen.forOverlayBackground
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.tk.quicksearch.app.navigation.SettingsNavigationMemory
import com.tk.quicksearch.search.core.BackgroundSource
import com.tk.quicksearch.shared.ui.theme.LocalAppIsDarkTheme
import com.tk.quicksearch.shared.ui.theme.LocalOverlaySurfaceTones
import com.tk.quicksearch.shared.ui.theme.rememberOverlaySurfaceTones
import com.tk.quicksearch.search.core.AppTheme
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.shared.ui.components.AppUndoSnackbarHost
import com.tk.quicksearch.shared.ui.components.LocalUndoSnackbarAnchor
import com.tk.quicksearch.shared.ui.components.UndoSnackbarAnchor
import com.tk.quicksearch.search.searchScreen.searchRoute.SearchRoute
import com.tk.quicksearch.search.searchScreen.numberPad.SearchNumberPad
import com.tk.quicksearch.search.searchScreen.numberPad.SearchNumberPadState
import com.tk.quicksearch.settings.toolsSettings.CustomToolNavigationMemory
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.searchEngines.inline.LocalInsetFullBleedHorizontalExtension
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.isLandscape
import com.tk.quicksearch.shared.util.isTablet
import com.tk.quicksearch.shared.util.WallpaperUtils
import kotlinx.coroutines.delay

private const val OVERLAY_WIDTH_PERCENT = 0.95f
private const val OVERLAY_TABLET_PORTRAIT_WIDTH_PERCENT = 0.85f
private const val OVERLAY_TABLET_WIDTH_PERCENT = 0.65f
private const val OVERLAY_MAX_HEIGHT_PERCENT = 0.95f
private const val OVERLAY_SCRIM_ALPHA = 0.5f
private const val OVERLAY_SCRIM_ALPHA_BLURRED = 0.32f
private const val OVERLAY_CONTENT_RESIZE_ANIMATION_MS = AppMotion.DurationExit
private const val OVERLAY_ENTER_ANIMATION_MS = AppMotion.DurationLarge
private const val OVERLAY_EXIT_ANIMATION_MS = AppMotion.DurationStandard
private const val OVERLAY_ENTER_START_DELAY_MS = 32
private const val OVERLAY_ENTER_START_SCALE = 0.9f
// The split overlay spans the screen, so it scales less; its cards still settle into place.
private const val OVERLAY_SPLIT_ENTER_START_SCALE = 0.96f
private val OVERLAY_OPERATOR_ROW_ESTIMATED_HEIGHT = 248.dp // The number pad: four 52dp key rows plus gaps.
private val OVERLAY_TOP_OFFSET = 16.dp
private val OVERLAY_BUBBLE_TOP_GAP = 2.dp
private val OVERLAY_ENTER_START_OFFSET = 32.dp
// Keyboard space reservation: the overlay defers showing the keyboard (to avoid typing
// jank), which means the live IME inset is 0 on the first frame and the surface would
// otherwise paint full-height and then visibly retract when the keyboard slides in. We
// reserve the last measured keyboard height from frame 1 instead, reconciling with the
// live inset so a shorter/absent keyboard never leaves a permanent gap.
private val MIN_RESERVABLE_KEYBOARD_HEIGHT = 120.dp
private val KEYBOARD_RESERVE_TOLERANCE = 24.dp
private const val KEYBOARD_RESERVE_TIMEOUT_MS = 1_200L
private const val KEYBOARD_MEASURE_SETTLE_MS = 250L

@Composable
fun OverlayRoot(
        viewModel: SearchViewModel,
        animationToken: Long = 0L,
        pinnedGlanceOnly: Boolean = false,
        pinnedGlanceAnchorX: Int? = null,
        behindBlurActive: Boolean = false,
        onCloseRequested: () -> Unit,
        modifier: Modifier = Modifier,
        reservedKeyboardHeightProvider: (Boolean) -> Dp = { 0.dp },
        onKeyboardHeightMeasured: (Boolean, Dp) -> Unit = { _, _ -> },
) {
        // Keep initial frame visible to avoid cold-start transparent flash.
        var isVisible by remember(animationToken) { mutableStateOf(true) }
        var canPlayEnterAnimation by remember(animationToken) { mutableStateOf(false) }

        // Handle closing with animation
        val closeLabel = stringResource(R.string.common_close)
    val handleClose = { isVisible = false }

        // Call onCloseRequested immediately when isVisible becomes false
        val exitAnimationDuration = OVERLAY_EXIT_ANIMATION_MS
        LaunchedEffect(isVisible) {
                if (!isVisible) {
                        delay(exitAnimationDuration.toLong())
                        onCloseRequested()
                }
        }
        LaunchedEffect(animationToken) {
                canPlayEnterAnimation = false
                // Delay enter animation slightly so it plays after the window is visible.
                delay(OVERLAY_ENTER_START_DELAY_MS.toLong())
                canPlayEnterAnimation = true
        }

        BackHandler(enabled = isVisible) { handleClose() }

        val context = LocalContext.current
        val overlaySnackbarHostState = remember { SnackbarHostState() }
        val overlaySnackbarAnchor = remember { UndoSnackbarAnchor() }
        var overlayNumberPad by remember { mutableStateOf<SearchNumberPadState?>(null) }
        var lastOverlayNumberPad by remember { mutableStateOf<SearchNumberPadState?>(null) }
        var overlayOperatorRowHeightPx by remember { mutableStateOf(0) }
        var wallpaperChangeVersion by remember { mutableIntStateOf(0) }

        DisposableEffect(context) {
                val appContext = context.applicationContext
                @Suppress("DEPRECATION")
                val wallpaperChangedAction = Intent.ACTION_WALLPAPER_CHANGED
                val receiver =
                        object : BroadcastReceiver() {
                                override fun onReceive(
                                        context: Context?,
                                        intent: Intent?,
                                ) {
                                        if (intent?.action != wallpaperChangedAction) return
                                        WallpaperUtils.invalidateWallpaperCache()
                                        wallpaperChangeVersion++
                                }
                        }
                val filter = IntentFilter(wallpaperChangedAction)
                ContextCompat.registerReceiver(
                        appContext,
                        receiver,
                        filter,
                        ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                onDispose {
                        appContext.unregisterReceiver(receiver)
                }
        }

        val overlaySwipeHandlers = remember { OverlaySwipeHandlers() }

        BoxWithConstraints(
                        modifier =
                                modifier
                                        .fillMaxSize()
                                        // Tapping the scrim outside the card dismisses the overlay (the
                                        // dismiss animation is the feedback, so there is no ripple); a
                                        // vertical swipe runs the swipe up/down action instead.
                                        .overlayScrimGestures(
                                                handlers = overlaySwipeHandlers,
                                                onClickLabel = closeLabel,
                                        ) { handleClose() },
                ) {
                        val uiState = viewModel.uiState.collectAsState().value.forOverlayBackground()
                        val density = LocalDensity.current
                        val layoutDirection = LocalLayoutDirection.current
                        val systemBarsPadding = WindowInsets.systemBars.asPaddingValues()
                        val imeBottomPadding =
                                WindowInsets.ime.asPaddingValues().calculateBottomPadding()

                        // Reserve keyboard space from the first frame so the overlay does not
                        // paint full-height and then retract when the deferred keyboard appears.
                        val landscape = isLandscape()
                        val reservedKeyboardHeight =
                                remember(landscape, animationToken) {
                                        reservedKeyboardHeightProvider(landscape)
                                }
                        var maxLiveImeHeight by
                                remember(animationToken) { mutableStateOf(0.dp) }
                        var keyboardReservationFinished by
                                remember(animationToken) { mutableStateOf(false) }
                        LaunchedEffect(imeBottomPadding) {
                                if (imeBottomPadding > maxLiveImeHeight) {
                                        maxLiveImeHeight = imeBottomPadding
                                }
                        }
                        // Safety net: if the keyboard never shows (e.g. a hardware keyboard),
                        // drop the reservation so the surface expands to full height.
                        LaunchedEffect(animationToken) {
                                delay(KEYBOARD_RESERVE_TIMEOUT_MS)
                                keyboardReservationFinished = true
                        }
                        // Persist the settled keyboard height per orientation for the next launch.
                        LaunchedEffect(maxLiveImeHeight, landscape) {
                                if (maxLiveImeHeight >= MIN_RESERVABLE_KEYBOARD_HEIGHT) {
                                        delay(KEYBOARD_MEASURE_SETTLE_MS)
                                        onKeyboardHeightMeasured(landscape, maxLiveImeHeight)
                                        // Do not release the reservation while the IME inset is
                                        // still animating. An early handoff can briefly grow the
                                        // overlay before the next inset frame shrinks it again,
                                        // which is especially visible with bottom-aligned
                                        // one-handed content.
                                        if (reservedKeyboardHeight > 0.dp &&
                                                imeBottomPadding >=
                                                        reservedKeyboardHeight -
                                                                KEYBOARD_RESERVE_TOLERANCE
                                        ) {
                                                keyboardReservationFinished = true
                                        }
                                }
                        }
                        val shouldReserveKeyboardSpace =
                                uiState.openKeyboardOnLaunch &&
                                        !pinnedGlanceOnly &&
                                        !keyboardReservationFinished &&
                                        reservedKeyboardHeight > 0.dp
                        val effectiveImeBottom =
                                if (shouldReserveKeyboardSpace) {
                                        maxOf(imeBottomPadding, reservedKeyboardHeight)
                                } else {
                                        imeBottomPadding
                                }
                        val shouldShowOverlayOperatorRow = overlayNumberPad != null
                        val targetOperatorRowReservedHeight =
                                if (shouldShowOverlayOperatorRow) {
                                        if (overlayOperatorRowHeightPx > 0) {
                                                with(density) { overlayOperatorRowHeightPx.toDp() }
                                        } else {
                                                OVERLAY_OPERATOR_ROW_ESTIMATED_HEIGHT
                                        }
                                } else {
                                        0.dp
                                }
                        val topSafePadding = systemBarsPadding.calculateTopPadding()
                        val leftSafePadding = systemBarsPadding.calculateLeftPadding(layoutDirection)
                        val rightSafePadding =
                                systemBarsPadding.calculateRightPadding(layoutDirection)
                        val bottomSafePadding =
                                maxOf(
                                        systemBarsPadding.calculateBottomPadding(),
                                        effectiveImeBottom,
                                )
                        val overlayTopPadding = topSafePadding + OVERLAY_TOP_OFFSET
                        val availableHeight =
                                (maxHeight -
                                                overlayTopPadding -
                                                bottomSafePadding -
                                                targetOperatorRowReservedHeight)
                                        .coerceAtLeast(
                                        0.dp
                                )
                        val availableWidth =
                                (maxWidth - leftSafePadding - rightSafePadding).coerceAtLeast(0.dp)
                        val maxOverlayHeight =
                                (availableHeight * OVERLAY_MAX_HEIGHT_PERCENT).coerceAtLeast(0.dp)
                        val overlayWidthPercent =
                                if (isTablet()) {
                                        if (isLandscape()) {
                                                OVERLAY_TABLET_WIDTH_PERCENT
                                        } else {
                                                OVERLAY_TABLET_PORTRAIT_WIDTH_PERCENT
                                        }
                                } else {
                                        OVERLAY_WIDTH_PERCENT
                                }
                        val targetOverlayWidth =
                                (availableWidth * overlayWidthPercent).coerceAtLeast(0.dp)
                        val overlayWidth = targetOverlayWidth

                        val overlayEntryProgress by animateFloatAsState(
                                targetValue = if (canPlayEnterAnimation && isVisible) 1f else 0f,
                                animationSpec =
                                        tween(
                                                durationMillis =
                                                        if (isVisible) {
                                                                OVERLAY_ENTER_ANIMATION_MS
                                                        } else {
                                                                OVERLAY_EXIT_ANIMATION_MS
                                                        },
                                                easing = AppMotion.EmphasizedEasing,
                                        ),
                                label = "overlayEntryProgress",
                        )

                        // The full overlay dims the app behind it (lighter when that app is also blurred)
                        // so the floating cards don't compete with it. It fades with the overlay.
                        if (!pinnedGlanceOnly) {
                                val scrimAlpha = if (behindBlurActive) OVERLAY_SCRIM_ALPHA_BLURRED else OVERLAY_SCRIM_ALPHA
                                Box(
                                        modifier =
                                                Modifier.fillMaxSize()
                                                        .graphicsLayer { alpha = overlayEntryProgress }
                                                        .background(Color.Black.copy(alpha = scrimAlpha)),
                                )
                        }

                        // Pinned & At a Glance mode wraps its content and hangs just below the status
                        // bar as a bubble pointing at the notch the user tapped.
                        var glanceContentHeightPx by remember { mutableIntStateOf(-1) }
                        val cardLeft = leftSafePadding + (availableWidth - overlayWidth) / 2
                        val bubbleArrowCenterX =
                                pinnedGlanceAnchorX?.let { anchor ->
                                        anchor - with(density) { cardLeft.toPx() }
                                }
                        // The cards sit on the overlay's own surface tones, not the Home gradient: a colourful
                        // gradient behind result rows leaves too little contrast between card and row.
                        val overlaySurfaceTones = rememberOverlaySurfaceTones(uiState, LocalAppIsDarkTheme.current)
                        val overlayBackground: @Composable (Modifier) -> Unit = { backgroundModifier ->
                                Box(modifier = backgroundModifier.background(overlaySurfaceTones.cardFill))
                        }
                        val overlaySearchRoute: @Composable (Modifier) -> Unit = { routeModifier ->
                              CompositionLocalProvider(LocalOverlaySwipeHandlers provides overlaySwipeHandlers) {
                                SearchRoute(
                                        modifier = routeModifier,
                                        viewModel = viewModel,
                                        isOverlayPresentation = true,
                                        overlaySnackbarHostState = overlaySnackbarHostState,
                                        onOverlayNumberPadChanged = { pad ->
                        overlayNumberPad = pad
                        if (pad != null) lastOverlayNumberPad = pad
                                        },
                                        onWelcomeAnimationCompleted = {
                            viewModel.onSearchBarWelcomeAnimationCompleted()
                                        },
                                        onOverlayDismissRequest = { handleClose() },
                                        onSettingsClick = {
                            OverlayModeController.openMainActivity(
                                    context,
                                    openSettings = true,
                                    settingsDetailType =
                                            SettingsNavigationMemory
                                                    .getLastOpenedSettingsDetail(),
                                    overlayReturnQuery = viewModel.uiState.value.query,
                            )
                            handleClose()
                                        },
                                        onOpenNotesDetail = {
                            val destination =
                                    if (it != null) {
                                            SettingsDetailType
                                                    .NOTE_EDITOR
                                    } else {
                                            SettingsDetailType.NOTES
                                    }
                            OverlayModeController.openMainActivity(
                                    context,
                                    openSettings = true,
                                    settingsDetailType = destination,
                            )
                            handleClose()
                                        },
                                        onOpenNotificationHistory = {
                            OverlayModeController.openMainActivity(
                                    context,
                                    openSettings = true,
                                    settingsDetailType =
                                            SettingsDetailType
                                                    .NOTIFICATION_HISTORY,
                            )
                            handleClose()
                                        },                                                onOpenWidgetsPanelFromSwipe = {
                            OverlayModeController.openMainActivity(
                                    context,
                                    openWidgetsPanel = true,
                                    overlayReturnQuery = viewModel.uiState.value.query,
                            )
                            handleClose()
                                        },
                                        onSearchEngineLongPress = {
                            OverlayModeController.openMainActivity(
                                    context,
                                    openSettings = true,
                                    settingsDetailType =
                                            SettingsDetailType
                                                    .SEARCH_ENGINES,
                            )
                            handleClose()
                                        },
                                        onCustomizeSearchEnginesClick = {
                            OverlayModeController.openMainActivity(
                                    context,
                                    openSettings = true,
                                    settingsDetailType =
                                            SettingsDetailType
                                                    .SEARCH_ENGINES,
                            )
                            handleClose()
                                        },
                                        onOpenAiSearchConfigure = {
                            OverlayModeController.openMainActivity(
                                    context,
                                    openSettings = true,
                                    settingsDetailType =
                                            SettingsDetailType
                                                    .GEMINI_API_CONFIG,
                            )
                            handleClose()
                                        },
                                        onOpenToolsSettings = {
                            OverlayModeController.openMainActivity(
                                    context,
                                    openSettings = true,
                                    settingsDetailType = SettingsDetailType.TOOLS,
                            )
                            handleClose()
                                        },
                                        onOpenCustomToolSettings = { toolId ->
                            CustomToolNavigationMemory.setPendingToolId(toolId)
                            OverlayModeController.openMainActivity(
                                    context,
                                    openSettings = true,
                                    settingsDetailType = SettingsDetailType.CUSTOM_TOOL_EDITOR,
                            )
                            handleClose()
                                        },
                                        onOpenReleaseNotesPage = { page ->
                            OverlayModeController.openMainActivity(
                                    context,
                                    openSettings = true,
                                    settingsDetailType = page,
                            )
                            handleClose()
                                        },
                                        onOpenAppSettingDestination = { destination ->
                            handleOverlayAppSettingDestination(
                                    context = context,
                                    destination = destination,
                                    viewModel = viewModel,
                                    autoCloseOverlay = uiState.autoCloseOverlay,
                                    onCloseRequested = handleClose,
                            )
                                        },
                                )
                              }
                        }
                        if (pinnedGlanceOnly) {
                                val cardShape = remember(bubbleArrowCenterX) { OverlayBubbleShape(bubbleArrowCenterX) }
                                Box(
                                        modifier =
                                                Modifier.align(Alignment.TopCenter)
                                                        .padding(
                                                                start = leftSafePadding,
                                                                end = rightSafePadding,
                                                                top = topSafePadding + OVERLAY_BUBBLE_TOP_GAP,
                                                                bottom = bottomSafePadding,
                                                        )
                                                        .fillMaxSize(),
                                        contentAlignment = Alignment.TopCenter,
                                ) {
                                        Box(
                                                modifier =
                                                        Modifier.width(overlayWidth)
                                                                .heightIn(
                                                                        min = PinnedGlanceMinHeight.coerceAtMost(maxOverlayHeight),
                                                                        max = maxOverlayHeight,
                                                                )
                                                                .animateContentSize(
                                                                        tween(
                                                                                durationMillis = OVERLAY_CONTENT_RESIZE_ANIMATION_MS,
                                                                                easing = AppMotion.EmphasizedDecelerateEasing,
                                                                        ),
                                                                )
                                                                .graphicsLayer {
                                                                        alpha = overlayEntryProgress
                                                                        val scale = OVERLAY_ENTER_START_SCALE + (1f - OVERLAY_ENTER_START_SCALE) * overlayEntryProgress
                                                                        scaleX = scale
                                                                        scaleY = scale
                                                                        // Grow out of the arrow tip.
                                                                        transformOrigin =
                                                                                TransformOrigin(
                                                                                        bubbleArrowCenterX
                                                                                                ?.let { it / size.width }
                                                                                                ?.coerceIn(0f, 1f)
                                                                                                ?: 0.5f,
                                                                                        0f,
                                                                                )
                                                                }
                                                                .overlayCardFinish(cardShape, uiState.resultCardStyle.overlayBorder())
                                                                .clip(cardShape)
                                                                // Swallows taps on the card's empty space so they don't
                                                                // reach the dismiss-on-scrim handler; it has no action,
                                                                // so it shows no ripple.
                                                                .clickable(
                                                                        interactionSource = remember { MutableInteractionSource() },
                                                                        indication = null,
                                                                ) {},
                                        ) {
                                                overlayBackground(Modifier.matchParentSize())
                                                PinnedGlanceEmptyMessage(glanceContentHeightPx)

                                                // The popup's content padding is wider than the search screen's, so the
                                                // full-bleed engine card has to reach further to meet its edges.
                                                CompositionLocalProvider(
                                                        LocalInsetFullBleedHorizontalExtension provides DesignTokens.SpacingXLarge,
                                                        LocalPinnedGlanceOnly provides true,
                                                        LocalOverlaySurfaceTones provides overlaySurfaceTones,
                                                        LocalUndoSnackbarAnchor provides overlaySnackbarAnchor,
                                                ) {
                                                        overlaySearchRoute(
                                                                Modifier.fillMaxWidth()
                                                                        .padding(top = OverlayBubbleArrowHeight)
                                                                        .onSizeChanged { glanceContentHeightPx = it.height },
                                                        )
                                                }
                                        }
                                }
                        } else {
                                val splitBottomPadding = bottomSafePadding + targetOperatorRowReservedHeight
                                Box(
                                        modifier =
                                                Modifier.fillMaxSize().padding(
                                                        start = leftSafePadding,
                                                        end = rightSafePadding,
                                                        top = overlayTopPadding,
                                                        bottom = splitBottomPadding,
                                                ).graphicsLayer {
                                                        alpha = overlayEntryProgress
                                                        val scale = OVERLAY_SPLIT_ENTER_START_SCALE + (1f - OVERLAY_SPLIT_ENTER_START_SCALE) * overlayEntryProgress
                                                        scaleX = scale
                                                        scaleY = scale
                                                        transformOrigin = TransformOrigin(0.5f, 0f)
                                                        translationY = OVERLAY_ENTER_START_OFFSET.toPx() * (1f - overlayEntryProgress)
                                                },
                                ) {
                                        CompositionLocalProvider(
                                                LocalUndoSnackbarAnchor provides overlaySnackbarAnchor,
                                                LocalOverlayCards provides true,
                                                LocalOverlayCardBorders provides
                                                        OverlayCardBorders(
                                                                chrome = uiState.searchBarStyle.overlayBorder(),
                                                                results = uiState.resultCardStyle.overlayBorder(),
                                                        ),
                                                LocalOverlayCardWidth provides overlayWidth,
                                                LocalOverlaySurfaceTones provides overlaySurfaceTones,
                                        ) {
                                                overlaySearchRoute(Modifier.fillMaxSize())
                                        }
                                }
                        }

                        AnimatedVisibility(
                                visible = shouldShowOverlayOperatorRow,
                                modifier = Modifier.align(Alignment.BottomCenter),
                                enter = fadeIn(animationSpec = tween(durationMillis = OVERLAY_CONTENT_RESIZE_ANIMATION_MS, easing = AppMotion.EmphasizedDecelerateEasing)),
                                exit = fadeOut(animationSpec = tween(durationMillis = OVERLAY_CONTENT_RESIZE_ANIMATION_MS, easing = AppMotion.EmphasizedAccelerateEasing)),
                        ) {
                                lastOverlayNumberPad?.let { pad ->
                                        SearchNumberPad(
                                                state = pad,
                                                modifier =
                                                        Modifier.navigationBarsPadding()
                                                                .fillMaxWidth()
                                                                .onSizeChanged { size ->
                                                                        overlayOperatorRowHeightPx = size.height
                                                                },
                                                isOverlayPresentation = true,
                                                extendBehindNavigationBar = true,
                                                containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainer,
                                        )
                                }
                        }

                        RefreshDataDialogHost(viewModel)

                        AppUndoSnackbarHost(
                                hostState = overlaySnackbarHostState,
                                anchor = overlaySnackbarAnchor,
                                modifier =
                                        Modifier.align(Alignment.BottomCenter)
                                                .padding(
                                                        start = DesignTokens.SpacingLarge,
                                                        end = DesignTokens.SpacingLarge,
                                                        bottom = DesignTokens.SpacingHuge,
                                ),
                        )
                }
}
