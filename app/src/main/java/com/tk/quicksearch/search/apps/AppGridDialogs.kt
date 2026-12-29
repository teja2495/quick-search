package com.tk.quicksearch.search.apps

import com.tk.quicksearch.search.data.preferences.AppColumns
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import com.tk.quicksearch.shared.ui.components.AppSortControls
import com.tk.quicksearch.shared.ui.components.SortRowIconButtonSize
import com.tk.quicksearch.shared.ui.components.sortRowIconButtonColors
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import com.tk.quicksearch.search.apps.notificationDots.NotificationBadges
import com.tk.quicksearch.search.apps.privateSpace.privateSpaceItems
import com.tk.quicksearch.search.apps.privateSpace.rememberPrivateSpaceController
import com.tk.quicksearch.search.common.AddToHomeHandler
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppButtonSize
import com.tk.quicksearch.shared.ui.components.AppButtonTone
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.getAppGridColumns
import com.tk.quicksearch.shared.util.hapticConfirm
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.AbsoluteAlignment
import com.tk.quicksearch.search.folders.AllAppsFoldersState
import com.tk.quicksearch.search.folders.AppFolder
import com.tk.quicksearch.search.folders.AppFolderMember
import com.tk.quicksearch.search.folders.FolderGridItem
import com.tk.quicksearch.search.folders.FolderPreviewSlotCount
import com.tk.quicksearch.search.folders.ResolvedAppFolder
import com.tk.quicksearch.search.folders.appFolderMemberKey
import com.tk.quicksearch.search.folders.folderIdFromGridKey
import com.tk.quicksearch.search.folders.resolveAppFolders
import kotlinx.coroutines.launch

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
        pinnedFolders: List<AppFolder> = emptyList(),
        onPinFolder: ((AppFolder) -> Unit)? = null,
        shortcutsByPackage: Map<String, List<StaticShortcut>>,
        appIconSizeStep: Int,
        iconPackPackage: String?,
        appIconShape: AppIconShape,
        notificationBadges: NotificationBadges = NotificationBadges.None,
        hasUsagePermission: Boolean = false,
        asPage: Boolean = false,
) {
    val context = LocalContext.current
    val preferences = remember(context) { UserAppPreferences(context.applicationContext) }
    // Not saved: the drawer always opens sorted by name.
    var selectedSort by remember { mutableStateOf(AppSortOption.NAME to AppSortOption.NAME.defaultAscending) }
    var isLoaded by remember(preferences) { mutableStateOf(false) }
    var showPrivateSpaceApps by remember(preferences) { mutableStateOf(true) }
    var drawerColumns by remember(preferences) { mutableStateOf(AppColumns.Default) }
    val folderState = remember(preferences) { AllAppsFoldersState(save = preferences::setAllAppsFolders) }
    LaunchedEffect(preferences) {
        withContext(Dispatchers.IO) {
            folderState.load(preferences.getAllAppsFolders())
            showPrivateSpaceApps = preferences.uiPreferences.isAllAppsPrivateSpaceShown()
            drawerColumns = preferences.uiPreferences.getAllAppsColumns()
        }
        isLoaded = true
    }
    if (!isLoaded) return
    val (selectedSortOption, isSortAscending) = selectedSort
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
    val categoryNames = AppCategory.entries.associateWith { stringResource(it.nameRes) }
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
    // Folders come first in either direction of the name and category sorts. Other sorts,
    // searching, and picking apps to uninstall list every app on its own. Reads the order of the
    // list on screen, so folders come and go together with it while the grid is faded out.
    val shownSortOption = sortedApps.second.first
    val folders = remember(folderState.folders, apps) { resolveAppFolders(folderState.folders, apps, emptyList(), emptySet()) }
    val shownFolders = if (shownSortOption.showsFolders && normalizedQuery.isEmpty() && !isSelecting) folders else emptyList()
    val gridApps =
        remember(displayedApps, shownFolders) {
            val memberKeys = shownFolders.flatMapTo(HashSet()) { folder -> folder.members.map { it.memberKey } }
            if (memberKeys.isEmpty()) displayedApps else displayedApps.filterNot { appFolderMemberKey(it) in memberKeys }
        }
    // The apps under each category heading; null in other orders, which have no headings.
    val appsByCategory =
        remember(gridApps, shownSortOption) {
            if (shownSortOption == AppSortOption.CATEGORY) gridApps.groupBy(AppCategory::of).toList() else null
        }
    val gridColumns = getAppGridColumns(appColumns = drawerColumns)
    val categorySections =
        rememberAppCategorySections(appsByCategory, gridColumns, appIconSizeStep, forceExpanded = normalizedQuery.isNotEmpty())
    var openFolderId by remember { mutableStateOf<String?>(null) }
    val gridState = rememberLazyGridState()
    val coroutineScope = rememberCoroutineScope()
    val dragTargetKeys =
        remember(gridApps, shownFolders) {
            gridApps.mapTo(HashSet()) { it.launchCountKey() }.apply { shownFolders.forEach { add(it.folder.gridKey) } }
        }
    val folderDrag =
        rememberAllAppsFolderDragState(gridState, dragTargetKeys) { dragged, targetKey ->
            val draggedKey = dragged.launchCountKey()
            val folderId = folderIdFromGridKey(targetKey)
            if (folderId != null) {
                folderState.actions.onAddToFolder(folderId, draggedKey, emptyList())
            } else {
                // The new folder joins the others at the top; scroll there to show it.
                val newFolderIndex = shownFolders.size
                folderState.actions.onCreateFolder(targetKey, draggedKey, emptyList())
                coroutineScope.launch {
                    withFrameNanos {}
                    gridState.animateScrollToItem(newFolderIndex)
                }
            }
        }
    val mergeTargetKey = folderDrag.merge.armedTargetKey
    val onOpenFolder: (String) -> Unit = { openFolderId = it }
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
                    sortApps(apps, sortOption, isSortAscending, metadata, categoryNames)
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
    AllAppsContainer(
            asPage = asPage,
            title = title,
            onDismiss = onDismiss,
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
                                selectedSort = it to it.defaultAscending
                            },
                            isAscending = isSortAscending,
                            onAscendingChange = {
                                hapticConfirm(view)()
                                selectedSort = selectedSort.copy(second = it)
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
                                colors = sortRowIconButtonColors(),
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
                                    colors = if (isSelecting) null else sortRowIconButtonColors(),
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
                    .then(if (asPage) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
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
            val appTile: @Composable LazyGridItemScope.(AppInfo) -> Unit = { app ->
                // Category sections put the motion on their own items, around this tile.
                Box(modifier = searchItemMotion(isSearching && categorySections == null)) {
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
                            drag =
                                    AllAppsTileDrag(
                                            onStart = { folderDrag.start(app) },
                                            onDrag = folderDrag::dragBy,
                                            onEnd = folderDrag::end,
                                    ).takeIf { shownSortOption.showsFolders && !isSearching },
                            isDragged = folderDrag.app?.launchCountKey() == app.launchCountKey(),
                            isMergeTarget = app.launchCountKey() == mergeTargetKey,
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
            LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(gridColumns),
                    modifier =
                        (if (asPage) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
                            .fadeOutBottom(asPage && isSelecting, SelectionToolbarAreaHeight + DesignTokens.Spacing40),
                    contentPadding = PaddingValues(
                        bottom = if (!isSelecting) 0.dp else SelectionToolbarAreaHeight,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
                    verticalArrangement = Arrangement.spacedBy(AllAppsDialogRowSpacing),
            ) {
                items(
                        items = shownFolders,
                        key = { folder -> folder.folder.gridKey },
                ) { folder ->
                    val isMergeTarget = folder.folder.gridKey == mergeTargetKey
                    FolderGridItem(
                            // Lines the tile up with the app tiles, which pad their tap area.
                            modifier = Modifier.padding(top = DesignTokens.SpacingXSmall),
                            folder = folder,
                            onClick = { onOpenFolder(folder.id) },
                            onDelete = { folderState.actions.onDeleteFolder(folder.id, emptyList()) },
                            onPin =
                                    onPinFolder
                                            ?.takeUnless { pinnedFolders.containsMembersOf(folder) }
                                            ?.let { pin -> { pin(folder.folder) } },
                            iconPackPackage = iconPackPackage,
                            showLabel = true,
                            isOverlayPresentation = false,
                            appIconSizeStep = appIconSizeStep,
                            appIconShape = appIconShape,
                            showWallpaperBackground = false,
                            isMergeTarget = isMergeTarget,
                            mergePreviewMember = folderDrag.app?.let { AppFolderMember.App(it) }.takeIf { isMergeTarget },
                    )
                }
                if (categorySections == null) {
                    items(items = gridApps, key = { app -> app.launchCountKey() }) { app -> appTile(app) }
                } else {
                    appCategorySections(
                        sections = categorySections,
                        // Not before there is a query: headings still collapse then, on their own motion.
                        itemMotion = { searchItemMotion(normalizedQuery.isNotEmpty()) },
                        appTile = appTile,
                    )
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
            AllAppsDraggedTile(
                    state = folderDrag,
                    isMergeTargetFull =
                            (shownFolders.firstOrNull { it.folder.gridKey == mergeTargetKey }?.members?.size ?: 0) >=
                                    FolderPreviewSlotCount,
                    appIconSizeStep = appIconSizeStep,
                    iconPackPackage = iconPackPackage,
                    appIconShape = appIconShape,
                    modifier = Modifier.align(AbsoluteAlignment.TopLeft),
            )
            // Letters only make sense for the alphabetical order; other orders keep the scrollbar.
            if (sortOption == AppSortOption.NAME && normalizedQuery.isEmpty()) {
                AllAppsAlphabetIndex(
                        apps = gridApps,
                        gridState = gridState,
                        leadingItemCount = shownFolders.size,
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
                visible = isSelecting && !asPage,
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
    AppFolderPopup(
            openFolderId = openFolderId,
            folders = folders,
            actions = folderState.actions,
            orderKeys = { emptyList() },
            onClose = { openFolderId = null },
            onAppClick = onAppClick,
            onAppShortcutClick = onAppShortcutClick,
            onAppInfoClick = onAppInfoClick,
            onUninstallClick = onUninstallClick,
            onHideApp = onHideApp,
            onDisableAppShortcut = onDisableAppShortcut,
            onPinApp = onPinApp,
            onUnpinApp = onUnpinApp,
            onNicknameClick = onNicknameClick,
            onTriggerClick = onTriggerClick,
            onOpenInSplitScreen = onOpenInSplitScreen,
            getAppNickname = getAppNickname,
            getAppTrigger = getAppTrigger,
            pinnedPackageNames = pinnedPackageNames,
            shortcutsByPackage = shortcutsByPackage,
            shortcutActions = null,
            appColumns = drawerColumns,
            appIconSizeStep = appIconSizeStep,
            iconPackPackage = iconPackPackage,
            appIconShape = appIconShape,
            // The drawer always shows full-color icons.
            themedIconsEnabled = false,
            notificationBadges = notificationBadges,
    )
}

/** Results slide into place as the query narrows them; sorting keeps its fade. */
@Composable
private fun LazyGridItemScope.searchItemMotion(isSearching: Boolean): Modifier =
    if (isSearching) {
        Modifier.animateItem(
            fadeInSpec = tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedDecelerateEasing),
            placementSpec = AppMotion.placement(IntOffset.VisibilityThreshold),
            fadeOutSpec = tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing),
        )
    } else {
        Modifier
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

/** Whether a Pinned-tab folder already holds exactly the drawer [folder]'s available members. */
private fun List<AppFolder>.containsMembersOf(folder: ResolvedAppFolder): Boolean {
    val memberKeys = folder.members.mapTo(HashSet()) { it.memberKey }
    return any { it.memberKeys.toSet() == memberKeys }
}
