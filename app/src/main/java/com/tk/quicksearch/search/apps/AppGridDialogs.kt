package com.tk.quicksearch.search.apps

import com.tk.quicksearch.R
import androidx.compose.animation.EnterExitState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import com.tk.quicksearch.shared.ui.components.AppFloatingToolbar
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.produceState
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.core.VisibilityThreshold
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import com.tk.quicksearch.shared.ui.components.AppSortControls
import com.tk.quicksearch.shared.ui.components.SortRowIconButtonSize
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.tk.quicksearch.search.apps.swipeGestures.appSwipeGestures
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import com.tk.quicksearch.search.apps.notificationDots.AppNotificationBadge
import com.tk.quicksearch.search.apps.notificationDots.NotificationBadges
import com.tk.quicksearch.search.apps.privateSpace.privateSpaceItems
import com.tk.quicksearch.search.apps.privateSpace.rememberPrivateSpaceController
import com.tk.quicksearch.search.common.AddToHomeHandler
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppButtonSize
import com.tk.quicksearch.shared.ui.components.AppButtonTone
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.getAppGridColumns
import com.tk.quicksearch.shared.util.hapticConfirm

@Composable
internal fun AllAppsDrawer(
        title: String,
        apps: List<AppInfo>,
        onDismiss: () -> Unit,
        onAppClick: (AppInfo) -> Unit,
        onAppShortcutClick: (StaticShortcut) -> Unit,
        onAppInfoClick: (AppInfo) -> Unit,
        onUninstallClick: (AppInfo) -> Unit,
        onHideApp: (AppInfo) -> Unit,
        onDisableAppShortcut: (StaticShortcut) -> Unit = {},
        onPinApp: (AppInfo) -> Unit,
        onUnpinApp: (AppInfo) -> Unit,
        onNicknameClick: (AppInfo) -> Unit,
        onTriggerClick: (AppInfo) -> Unit,
        onOpenInSplitScreen: (AppInfo) -> Unit,
        getAppNickname: (String) -> String?,
        getAppTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger?,
        pinnedPackageNames: Set<String>,
        shortcutsByPackage: Map<String, List<StaticShortcut>>,
        appIconSizeStep: Int,
        iconPackPackage: String?,
        appIconShape: AppIconShape,
        notificationBadges: NotificationBadges = NotificationBadges.None,
        hasUsagePermission: Boolean = false,
) {
    val context = LocalContext.current
    val preferences = remember(context) { UserAppPreferences(context.applicationContext) }
    var selectedSort by remember(preferences) { mutableStateOf<Pair<AppSortOption, Boolean>?>(null) }
    var showPrivateSpaceApps by remember(preferences) { mutableStateOf(true) }
    LaunchedEffect(preferences) {
        selectedSort = withContext(Dispatchers.IO) {
            val uiPreferences = preferences.uiPreferences
            showPrivateSpaceApps = uiPreferences.isAllAppsPrivateSpaceShown()
            uiPreferences.getAllAppsSortOption() to uiPreferences.isAllAppsSortAscending()
        }
    }
    val (selectedSortOption, isSortAscending) = selectedSort ?: return
    val sortOptions = remember(hasUsagePermission) { availableAppSortOptions(hasUsagePermission) }
    val sortOption = selectedSortOption.takeIf { it in sortOptions } ?: AppSortOption.NAME
    val view = LocalView.current
    val addToHomeHandler = remember(context) { AddToHomeHandler(context) }
    val privateSpace = rememberPrivateSpaceController()
    val privateSpaceState by privateSpace.state.collectAsState()
    val privateSpaceApps = if (showPrivateSpaceApps) privateSpaceState.apps else emptyList()
    val uninstallableApps = remember(apps, privateSpaceApps, context.packageName) {
        (apps.asSequence() + privateSpaceApps.asSequence())
            .filter { !it.isSystemApp && it.packageName != context.packageName }
            .associateBy(AppInfo::launchCountKey)
    }
    val batchUninstall = rememberAllAppsBatchUninstall(uninstallableApps)
    var isSelecting by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf(emptySet<String>()) }
    val currentSelection = remember(selectedKeys, uninstallableApps) { selectedKeys.intersect(uninstallableApps.keys) }
    LaunchedEffect(uninstallableApps) { selectedKeys = selectedKeys.intersect(uninstallableApps.keys) }
    val toggleSelection: (AppInfo) -> Unit = { app ->
        val key = app.launchCountKey()
        if (key in uninstallableApps) {
            selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
        }
    }
    // Search mode swaps the sort row for a search field; the list filters in the current order.
    var isSearching by remember { mutableStateOf(false) }
    val searchQuery = rememberTextFieldState()
    val searchFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val exitSearch = {
        focusManager.clearFocus()
        keyboardController?.hide()
        isSearching = false
        searchQuery.clearText()
    }
    val normalizedQuery =
        searchQuery.text.toString().let { query ->
            remember(query) { SearchTextNormalizer.normalizeForSearch(query.trim()) }
        }
    // Normalized names are built once off the main thread; typing then only runs substring checks.
    val normalizedNames by
        produceState(emptyMap<String, String>(), apps) {
            value = withContext(Dispatchers.Default) {
                apps.associate { it.launchCountKey() to SearchTextNormalizer.normalizeForSearch(it.appName) }
            }
        }
    // Package lookups for size, dates and API level load only once such an order is picked.
    var sortMetadata by remember(apps) { mutableStateOf<Map<String, AppSortMetadata>?>(null) }
    // The order a list was sorted with travels with it, so scrolling to the top waits for the new list.
    val order = sortOption to isSortAscending
    var sortedApps by remember {
        // Apps arrive in ascending name order. Wait for the first sort for other orders.
        val initialApps = if (sortOption == AppSortOption.NAME && isSortAscending) apps else emptyList()
        mutableStateOf(initialApps to order)
    }
    val sortedDisplayedApps = sortedApps.first
    val displayedApps =
        remember(sortedDisplayedApps, normalizedQuery, normalizedNames) {
            if (normalizedQuery.isEmpty()) {
                sortedDisplayedApps
            } else {
                sortedDisplayedApps.filter { app ->
                    val key = app.launchCountKey()
                    val name = normalizedNames[key] ?: SearchTextNormalizer.normalizeForSearch(app.appName)
                    name.contains(normalizedQuery) ||
                        getAppNickname(key)?.let { SearchTextNormalizer.normalizeForSearch(it).contains(normalizedQuery) } == true
                }
            }
        }
    val gridState = rememberLazyGridState()
    // Material fade through: the old order fades out, the list swaps and returns to the top while
    // hidden, then the new order fades and settles in.
    val gridReveal = remember { Animatable(1f) }
    LaunchedEffect(apps, sortOption, isSortAscending) {
        val metadata =
                if (sortOption.needsMetadata) {
                    sortMetadata
                            ?: withContext(Dispatchers.IO) {
                                apps.associate { app ->
                                    ensureActive()
                                    app.launchCountKey() to loadAppSortMetadata(context.applicationContext, app)
                                }
                            }.also { sortMetadata = it }
                } else {
                    emptyMap()
                }
        val sorted =
                withContext(Dispatchers.Default) {
                    val sorted =
                            if (sortOption == AppSortOption.NAME) {
                                apps
                            } else {
                                val locale = Locale.getDefault()
                                apps.sortedWith(appSortComparator(sortOption, metadata) { it.appName.lowercase(locale) })
                            }
                    if (isSortAscending) sorted else sorted.asReversed()
                }
        val orderChanged = sortedApps.second != order
        if (orderChanged) {
            gridReveal.animateTo(
                    0f,
                    tween(AppMotion.DurationQuick, easing = AppMotion.EmphasizedAccelerateEasing),
            )
        }
        sortedApps = sorted to order
        // requestScrollToItem applies on the measure that lays out the new order and skips key
        // tracking; scrollToItem would let the grid follow the old top app to its new position.
        if (orderChanged) gridState.requestScrollToItem(0)
        // Always finish visible, even when a cancelled run left the grid faded out.
        gridReveal.animateTo(
                1f,
                tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedDecelerateEasing),
        )
    }
    // Load every icon in the background up front so they are already cached when scrolled to.
    LaunchedEffect(apps, iconPackPackage, appIconShape) {
        prefetchAppIconRequests(
                context = context.applicationContext,
                requests = apps.map { AppIconRequest(it.packageName, it.userHandleId) },
                iconPackPackage = iconPackPackage,
                forceCircularMask = appIconShape == AppIconShape.CIRCLE,
                parallelism = AllAppsDialogIconPrefetchParallelism,
        )
    }
    // Each new query starts the results from the top, as does leaving search.
    var lastScrolledQuery by remember { mutableStateOf(normalizedQuery) }
    LaunchedEffect(normalizedQuery) {
        if (normalizedQuery != lastScrolledQuery) {
            lastScrolledQuery = normalizedQuery
            gridState.requestScrollToItem(0)
        }
    }
    BackHandler(enabled = isSearching) { exitSearch() }
    // Lock the list height on entering search so the sheet doesn't shrink as results narrow.
    var gridHeightPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    if (sortedDisplayedApps.isEmpty() && apps.isNotEmpty()) return
    AppPickerDrawer(
            title = title,
            onDismiss = onDismiss,
            // Opening the drawer closes the Home keyboard; following its inset would grow the
            // sheet and relayout the grid on every frame of that animation.
            avoidKeyboard = false,
            header = {
                // Material fade through between the sort row and the search row. Both are the same
                // height, so the sheet doesn't resize while they swap.
                AnimatedContent(
                    targetState = isSearching,
                    modifier = Modifier.fillMaxWidth(),
                    transitionSpec = {
                        val enterSpec =
                            tween<Float>(
                                AppMotion.DurationStandard,
                                delayMillis = AppMotion.DurationQuick,
                                easing = AppMotion.EmphasizedDecelerateEasing,
                            )
                        (fadeIn(enterSpec) + scaleIn(enterSpec, initialScale = HeaderSwapStartScale))
                            .togetherWith(fadeOut(tween(AppMotion.DurationQuick, easing = AppMotion.EmphasizedAccelerateEasing)))
                            .using(SizeTransform(clip = false))
                    },
                    label = "allAppsHeaderMode",
                ) { searching ->
                    if (searching) {
                        val headerTransition = transition
                        AllAppsSearchRow(
                            queryState = searchQuery,
                            focusRequester = searchFocusRequester,
                            isSettled = {
                                headerTransition.currentState == EnterExitState.Visible && !headerTransition.isRunning
                            },
                            onClose = {
                                hapticConfirm(view)()
                                exitSearch()
                            },
                        )
                    } else {
                        AppSortControls(
                            options = sortOptions,
                            selectedOption = sortOption,
                            optionLabel = { stringResource(it.labelResId) },
                            onOptionSelected = {
                                hapticConfirm(view)()
                                preferences.uiPreferences.setAllAppsSortOption(it)
                                preferences.uiPreferences.setAllAppsSortAscending(it.defaultAscending)
                                selectedSort = it to it.defaultAscending
                            },
                            isAscending = isSortAscending,
                            onAscendingChange = {
                                hapticConfirm(view)()
                                preferences.uiPreferences.setAllAppsSortAscending(it)
                                selectedSort = selectedSort?.copy(second = it)
                            },
                        ) {
                            val searchLabel = stringResource(R.string.common_search)
                            AppIconButton(
                                onClick = {
                                    hapticConfirm(view)()
                                    isSearching = true
                                },
                                tooltip = searchLabel,
                                style = AppIconButtonStyle.Tonal,
                                modifier = Modifier.size(SortRowIconButtonSize),
                            ) {
                                Icon(imageVector = MaterialSymbols.Search, contentDescription = searchLabel)
                            }
                            // With a Private Space the row has a menu, which takes over uninstall.
                            // Cancelling a selection lives beside the floating uninstall button.
                            if (privateSpaceState.isAvailable) {
                                AllAppsHeaderMenu(
                                    uninstallEnabled = !batchUninstall.isBusy && uninstallableApps.isNotEmpty(),
                                    onUninstallClick = {
                                        isSelecting = true
                                        selectedKeys = emptySet()
                                    },
                                    showPrivateSpaceApps = showPrivateSpaceApps,
                                    onShowPrivateSpaceAppsChange = {
                                        hapticConfirm(view)()
                                        showPrivateSpaceApps = it
                                        preferences.uiPreferences.setAllAppsPrivateSpaceShown(it)
                                    },
                                    onOpen = { hapticConfirm(view)() },
                                )
                            } else {
                                val selectionAction = stringResource(R.string.all_apps_select_to_uninstall)
                                AppIconButton(
                                    onClick = {
                                        hapticConfirm(view)()
                                        isSelecting = !isSelecting
                                        selectedKeys = emptySet()
                                    },
                                    tooltip = selectionAction,
                                    enabled = !batchUninstall.isBusy && (isSelecting || uninstallableApps.isNotEmpty()),
                                    style = if (isSelecting) AppIconButtonStyle.Filled else AppIconButtonStyle.Tonal,
                                    modifier = Modifier.size(SortRowIconButtonSize),
                                ) {
                                    Icon(imageVector = MaterialSymbols.DeleteOutline, contentDescription = selectionAction)
                                }
                            }
                        }
                    }
                }
            },
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(
                        if (isSearching) {
                            Modifier
                                .heightIn(min = with(density) { gridHeightPx.toDp() })
                                // The drawer ignores the keyboard, so keep results clear of it.
                                .windowInsetsPadding(
                                    WindowInsets.ime.exclude(WindowInsets.systemBars).only(WindowInsetsSides.Bottom),
                                )
                        } else {
                            Modifier.onSizeChanged { gridHeightPx = it.height }
                        },
                    )
                    .graphicsLayer {
                    val reveal = gridReveal.value
                    alpha = reveal
                    val scale = SortRevealStartScale + (1f - SortRevealStartScale) * reveal
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0.5f, 0f)
                },
        ) {
            LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(getAppGridColumns(phoneColumnOverride = 4)),
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(
                        bottom = if (!isSelecting) 0.dp else SelectionToolbarAreaHeight,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
                    verticalArrangement = Arrangement.spacedBy(AllAppsDialogRowSpacing),
            ) {
                items(
                        items = displayedApps,
                        key = { app -> app.launchCountKey() },
                ) { app ->
                    // Results slide into place as the query narrows them; sorting keeps its fade.
                    Box(
                        modifier =
                            if (isSearching) {
                                Modifier.animateItem(
                                    fadeInSpec = tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedDecelerateEasing),
                                    placementSpec = AppMotion.placement(IntOffset.VisibilityThreshold),
                                    fadeOutSpec = tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing),
                                )
                            } else {
                                Modifier
                            },
                    ) {
                        AllAppsDialogGridItem(
                                app = app,
                                appIconSizeStep = appIconSizeStep,
                                iconPackPackage = iconPackPackage,
                                appIconShape = appIconShape,
                                notificationBadges = notificationBadges,
                                onClick = { if (isSelecting) toggleSelection(app) else onAppClick(app) },
                                selectedForUninstall = if (isSelecting) app.launchCountKey() in currentSelection else null,
                                uninstallSelectionEnabled = app.launchCountKey() in uninstallableApps && !batchUninstall.isBusy,
                                shortcuts = shortcutsByPackage[app.packageName].orEmpty(),
                                appActions =
                                        AppActions(
                                                onClick = { onAppClick(app) },
                                                onShortcutClick = onAppShortcutClick,
                                                onAppInfoClick = { onAppInfoClick(app) },
                                                onUninstallClick = { onUninstallClick(app) },
                                                onHideApp = { onHideApp(app) },
                                                onDisableAppShortcut = onDisableAppShortcut,
                                                onPinApp = { onPinApp(app) },
                                                onUnpinApp = { onUnpinApp(app) },
                                                onNicknameClick = { onNicknameClick(app) },
                                                onTriggerClick = { onTriggerClick(app) },
                                                onAddToHome = { addToHomeHandler.addAppToHome(app) },
                                                onOpenInSplitScreen = { onOpenInSplitScreen(app) },
                                        ),
                                appState =
                                        AppState(
                                                hasNickname =
                                                        !getAppNickname(app.launchCountKey())
                                                                .isNullOrBlank(),
                                                hasTrigger =
                                                        getAppTrigger(app.launchCountKey())
                                                                ?.word
                                                                ?.isNotBlank() == true,
                                                isPinned =
                                                        pinnedPackageNames.contains(
                                                                app.launchCountKey(),
                                                        ),
                                                showUninstall =
                                                        !app.isSystemApp &&
                                                                app.packageName != context.packageName,
                                                showAppLabel = true,
                                                isOverlayPresentation = false,
                                        ),
                        )
                    }
                }
                // Private Space apps get no options menu: pinning, nicknames, and the
                // like would persist them outside the locked profile.
                if (normalizedQuery.isEmpty() && showPrivateSpaceApps) privateSpaceItems(
                        state = privateSpaceState,
                        onLockedChange = privateSpace::setLocked,
                ) { app ->
                    AllAppsDialogGridItem(
                            app = app,
                            appIconSizeStep = appIconSizeStep,
                            iconPackPackage = iconPackPackage,
                            appIconShape = appIconShape,
                            notificationBadges = NotificationBadges.None,
                            onClick = {
                                if (isSelecting) {
                                    toggleSelection(app)
                                } else {
                                    onDismiss()
                                    privateSpace.launch(context, app)
                                }
                            },
                            selectedForUninstall = if (isSelecting) app.launchCountKey() in currentSelection else null,
                            uninstallSelectionEnabled = app.launchCountKey() in uninstallableApps && !batchUninstall.isBusy,
                    )
                }
            }
            // Letters only make sense for the alphabetical order; other orders keep the scrollbar.
            if (sortOption == AppSortOption.NAME && normalizedQuery.isEmpty()) {
                AllAppsAlphabetIndex(
                        apps = displayedApps,
                        gridState = gridState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        endOutset = DesignTokens.ContentHorizontalPadding - DesignTokens.SpacingXSmall,
                )
            } else {
                LazyGridVerticalScrollbar(
                        state = gridState,
                        modifier = Modifier.align(Alignment.CenterEnd),
                        // Sit the thumb in the drawer's end padding, clear of the last column.
                        thumbEndOutset = DesignTokens.ContentHorizontalPadding - DesignTokens.SpacingSmall,
                )
            }
            // Fade the grid into the sheet behind the toolbar so its labels stay readable.
            AnimatedVisibility(
                visible = isSelecting,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)),
                exit = fadeOut(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)),
            ) {
                val sheetColor = AppColors.DialogBackground
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .height(SelectionToolbarAreaHeight + DesignTokens.Spacing40)
                            .background(
                                Brush.verticalGradient(
                                    0f to sheetColor.copy(alpha = 0f),
                                    0.45f to sheetColor.copy(alpha = 0.9f),
                                    1f to sheetColor,
                                ),
                            ),
                )
            }
            // Selection actions: one floating toolbar pill with uninstall (once something is picked) and cancel.
            AnimatedVisibility(
                visible = isSelecting,
                modifier = Modifier.align(Alignment.BottomCenter).padding(DesignTokens.SpacingLarge),
                enter =
                    fadeIn(tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)) +
                        scaleIn(AppMotion.fastSpatial(), initialScale = SelectionActionsStartScale),
                exit =
                    fadeOut(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)) +
                        scaleOut(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing), targetScale = SelectionActionsStartScale),
            ) {
                AppFloatingToolbar {
                    AnimatedVisibility(
                        visible = currentSelection.isNotEmpty(),
                        enter =
                            fadeIn(tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)) +
                                expandHorizontally(AppMotion.defaultSpatial(), expandFrom = Alignment.End),
                        exit =
                            fadeOut(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)) +
                                shrinkHorizontally(tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedAccelerateEasing), shrinkTowards = Alignment.End),
                    ) {
                        // Keep the last count on screen while the button shrinks away.
                        var lastCount by remember { mutableStateOf(currentSelection.size) }
                        if (currentSelection.isNotEmpty()) lastCount = currentSelection.size
                        AppButton(
                            onClick = {
                                val selectedApps = (sortedDisplayedApps + privateSpaceApps)
                                    .filter { it.launchCountKey() in currentSelection }
                                    .distinctBy(AppInfo::launchCountKey)
                                batchUninstall.start(context, selectedApps) {
                                    selectedKeys = emptySet()
                                    isSelecting = false
                                }
                            },
                            enabled = !batchUninstall.isBusy,
                            tone = AppButtonTone.Error,
                            size = AppButtonSize.Medium,
                            icon = MaterialSymbols.DeleteOutline,
                        ) {
                            Text(stringResource(R.string.settings_app_uninstall_selected_format, lastCount))
                        }
                    }
                    AppIconButton(
                        onClick = {
                            hapticConfirm(view)()
                            isSelecting = false
                            selectedKeys = emptySet()
                        },
                        tooltip = stringResource(R.string.dialog_cancel),
                        modifier = Modifier.size(DesignTokens.FloatingActionHeight),
                    ) {
                        Icon(
                            imageVector = MaterialSymbols.Close,
                            contentDescription = stringResource(R.string.dialog_cancel),
                            modifier = Modifier.size(DesignTokens.IconSize),
                        )
                    }
                }
            }
        }
    }
}

/** Grid scale at the start of the sort fade-through; it grows to full size as it fades in. */
private const val SortRevealStartScale = 0.96f

/** Space the selection toolbar takes at the bottom of the grid: the 64dp pill and its margins. */
private val SelectionToolbarAreaHeight =
    DesignTokens.FloatingActionHeight + DesignTokens.SpacingXSmall * 2 + DesignTokens.SpacingLarge * 2

/** Scale the selection actions grow from and shrink to as selection starts and ends. */
private const val SelectionActionsStartScale = 0.8f

/** Scale the incoming header row grows from as the sort and search rows swap. */
private const val HeaderSwapStartScale = 0.92f

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun AllAppsDialogGridItem(
        app: AppInfo,
        appIconSizeStep: Int,
        iconPackPackage: String?,
        appIconShape: AppIconShape,
        notificationBadges: NotificationBadges,
        onClick: () -> Unit,
        shortcuts: List<StaticShortcut> = emptyList(),
        // Null for apps without an options menu or swipe gestures (Private Space).
        appActions: AppActions? = null,
        appState: AppState? = null,
        selectedForUninstall: Boolean? = null,
        uninstallSelectionEnabled: Boolean = false,
) {
    val view = LocalView.current
    val context = LocalContext.current
    var showOptions by remember { mutableStateOf(false) }
    val sizeScale = remember(appIconSizeStep) { UiPreferences.appIconSizeScale(appIconSizeStep) }
    val iconSize = remember(sizeScale) { RegularAppIconSize * sizeScale }
    val iconSurfaceSize = remember(sizeScale) { AllAppsDialogIconSurfaceSize * sizeScale }
    val isSelecting = selectedForUninstall != null
    val isSelected = selectedForUninstall == true
    val colors = MaterialTheme.colorScheme
    val tileColor by animateColorAsState(
        targetValue = if (isSelected) colors.secondaryContainer else colors.secondaryContainer.copy(alpha = 0f),
        animationSpec = AppMotion.fastSpatial(),
        label = "uninstallTileColor",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (isSelected) SelectedAppIconScale else 1f,
        animationSpec = AppMotion.fastSpatial(),
        label = "uninstallIconScale",
    )
    val handleClick = {
        hapticConfirm(view)()
        onClick()
    }
    val interactionModifier =
        if (selectedForUninstall != null) {
            Modifier
                .heightIn(min = DesignTokens.MinTouchTarget)
                .clip(AppShapes.large)
                .background(tileColor)
                // Apps that can't be uninstalled (system apps) fade out of the selection.
                .alpha(if (uninstallSelectionEnabled) 1f else AppColors.DisabledContentAlpha)
                .toggleable(
                    value = selectedForUninstall,
                    enabled = uninstallSelectionEnabled,
                    role = Role.Checkbox,
                    onValueChange = { handleClick() },
                )
        } else {
            Modifier.combinedClickable(
                role = Role.Button,
                onClick = handleClick,
                onLongClickLabel = stringResource(R.string.desc_show_options),
                onLongClick =
                    if (app.isArchived || appActions == null || appState == null) null
                    else ({ showOptions = true }),
            )
        }
    val iconResult =
            rememberAppIcon(
                    packageName = app.packageName,
                    iconPackPackage = iconPackPackage,
                    userHandleId = app.userHandleId,
                    forceCircularMask = appIconShape == AppIconShape.CIRCLE,
            )
    Box(
            modifier =
                    Modifier
                            .fillMaxWidth()
                            .wrapContentHeight(),
            contentAlignment = Alignment.TopCenter,
    ) {
        Column(
                modifier =
                        Modifier
                                .fillMaxWidth()
                                .then(interactionModifier)
                                .padding(
                                        horizontal = DesignTokens.SpacingXSmall,
                                        vertical = DesignTokens.SpacingXSmall,
                                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
        ) {
            Box(
                    modifier =
                            Modifier.size(iconSurfaceSize).then(
                                    if (appActions != null && !isSelecting) Modifier.appSwipeGestures(app) else Modifier,
                            ),
                    contentAlignment = Alignment.Center,
            ) {
                iconResult.bitmap?.let { icon ->
                    Image(
                            bitmap = icon,
                            contentDescription = null,
                            modifier = Modifier.size(iconSize).scale(iconScale),
                    )
                } ?: Icon(
                        imageVector = MaterialSymbols.Android,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(iconSize).scale(iconScale),
                )
                if (!isSelecting) {
                    AppNotificationBadge(count = notificationBadges.countFor(app), showCount = notificationBadges.showCount)
                } else if (uninstallSelectionEnabled) {
                    UninstallSelectionBadge(selected = isSelected, tileColor = tileColor)
                }
            }
            Text(
                    text = app.appName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) colors.onSecondaryContainer else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
            )
        }

        if (isSelecting || appActions == null || appState == null) return@Box
        AppItemDropdownMenu(
                expanded = showOptions,
                onDismiss = { showOptions = false },
                isPinned = appState.isPinned,
                showUninstall = appState.showUninstall,
                hasNickname = appState.hasNickname,
                hasTrigger = appState.hasTrigger,
                shortcuts = shortcuts,
                appInfo = app,
                iconPackPackage = iconPackPackage,
                appIconShape = appIconShape,
                onShortcutClick = appActions.onShortcutClick,
                onAppInfoClick = appActions.onAppInfoClick,
                onHideApp = appActions.onHideApp,
                onDisableShortcut = appActions.onDisableAppShortcut,
                onPinApp = appActions.onPinApp,
                onUnpinApp = appActions.onUnpinApp,
                onUninstallClick = appActions.onUninstallClick,
                onNicknameClick = appActions.onNicknameClick,
                onTriggerClick = appActions.onTriggerClick,
                onAddToHome = appActions.onAddToHome,
                onOpenInSplitScreen = appActions.onOpenInSplitScreen,
        )
    }
}
