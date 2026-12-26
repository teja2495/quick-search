package com.tk.quicksearch.search.searchScreen.searchRoute

import com.tk.quicksearch.search.nudge.performNudgeAction
import com.tk.quicksearch.search.searchHistory.SearchHistoryActions
import com.tk.quicksearch.search.apps.AllAppsDrawerController
import com.tk.quicksearch.shared.ui.components.LocalOpenPopupTracker
import com.tk.quicksearch.shared.ui.components.rememberSearchSurfacePopupTracker
import com.tk.quicksearch.settings.settingsDetailScreen.SettingsDetailType
import com.tk.quicksearch.search.appSettings.AppSettingsTarget
import com.tk.quicksearch.search.searchScreen.LocalPinnedGlanceOnly
import com.tk.quicksearch.search.searchScreen.forOverlayBackground
import com.tk.quicksearch.search.searchScreen.forPinnedGlanceOnly
import android.Manifest
import android.app.Activity
import com.tk.quicksearch.search.voiceSearch.rememberVoiceInputStarter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import com.tk.quicksearch.search.core.intentHelpers.FileIntents
import com.tk.quicksearch.shared.ui.components.AppUndoSnackbarHost
import com.tk.quicksearch.shared.ui.components.LocalPopupOverlayContent
import com.tk.quicksearch.shared.ui.components.LocalShowUndoSnackbar
import com.tk.quicksearch.shared.ui.components.LocalUndoSnackbarAnchor
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import com.tk.quicksearch.search.searchScreen.rememberSearchSurfaceColors
import com.tk.quicksearch.shared.ui.theme.LocalAmoledThemeActive
import com.tk.quicksearch.shared.ui.theme.LocalAmoledPopupsActive
import com.tk.quicksearch.searchEngines.shared.LocalQuickAnswerMenuActions
import com.tk.quicksearch.searchEngines.shared.QuickAnswerMenuActions
import com.tk.quicksearch.searchEngines.shared.LocalSearchTargetAlternateOpen
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.core.ItemCustomizationRemover
import com.tk.quicksearch.search.core.LocalItemCustomizationRemover
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.searchEngines.SearchEngine
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.search.data.preferences.SwipeGestureAction
import com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction
import com.tk.quicksearch.search.appSettings.LocalOpenAppSettingDestination
import com.tk.quicksearch.search.appSettings.LocalAppSettingInlineControls
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.tools.aiTools.CurrencyConversionIntentParser
import com.tk.quicksearch.tools.aiTools.WorldClockIntentParser
import com.tk.quicksearch.tools.aiTools.DictionaryIntentParser
import com.tk.quicksearch.tools.aiTools.WeatherIntentParser
import com.tk.quicksearch.tools.quickAnswer.QuickAnswerSource
import com.tk.quicksearch.tools.quickAnswer.QuickSearchHelp
import com.tk.quicksearch.search.apps.LocalAllAppsDrawerController
import com.tk.quicksearch.search.apps.appLock.LocalAppLockAuthenticator
import com.tk.quicksearch.search.apps.appLock.LocalAppLockCredentialAuthenticator
import com.tk.quicksearch.search.apps.speedBump.SpeedBump
import com.tk.quicksearch.search.apps.speedBump.SpeedBumpLaunchWatcher
import com.tk.quicksearch.search.apps.swipeGestures.AppSwipeGestures
import com.tk.quicksearch.shared.permissions.PermissionHelper
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.isDefaultHomeApp
import com.tk.quicksearch.settings.notesSettings.NotesNavigationMemory
import com.tk.quicksearch.search.data.preferences.CalendarPreferences
import com.tk.quicksearch.search.searchScreen.SearchScreen as SearchScreenComposable
import com.tk.quicksearch.search.searchScreen.LocalHomeHorizontalSwipeHandler
import kotlinx.coroutines.launch

@Composable
fun SearchRoute(
    modifier: Modifier = Modifier,
    onSettingsClick: () -> Unit = {},
    onSearchEngineLongPress: () -> Unit = {},
    onCustomizeSearchEnginesClick: () -> Unit = {},
    onOpenQuickAnswerConfigure: () -> Unit = {},
    onOpenToolsSettings: () -> Unit = {},
    onOpenCustomToolSettings: (String) -> Unit = {},
    onOpenReleaseNotesPage: (SettingsDetailType) -> Unit = {},
    onOpenAppSettingDestination: (AppSettingsTarget.Host) -> Unit = {},
    onOpenNotesDetail: (Long?) -> Unit = {},
    onOpenNotificationHistory: () -> Unit = {},
    onOpenWidgetsPanelFromSwipe: (() -> Unit)? = null,
    onOverlayDismissRequest: (() -> Unit)? = null,
    onCloseAppRequest: (() -> Unit)? = null,
    onShowToast: (Int) -> Unit = {},
    viewModel: SearchViewModel = viewModel(),
    onWelcomeAnimationCompleted: (() -> Unit)? = null,
    onWallpaperLoaded: (() -> Unit)? = null,
    isOverlayPresentation: Boolean = false,
    overlaySnackbarHostState: SnackbarHostState? = null,
    onOverlayScrollableContentChanged: ((Boolean) -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    // The app swipe action picker searches through the shared query. While it's open (and until
    // the original query is restored), keep the search screen on a snapshot so its search bar and
    // results don't mirror what's typed in the picker.
    val appSwipePickerRequest by AppSwipeGestures.pickerRequest.collectAsState()
    var searchScreenSnapshot by remember { mutableStateOf<SearchUiState?>(null) }
    if (appSwipePickerRequest != null && searchScreenSnapshot == null) {
        searchScreenSnapshot = uiState
    }
    val snapshot = searchScreenSnapshot
    if (appSwipePickerRequest == null && snapshot != null && uiState.query == snapshot.query) {
        searchScreenSnapshot = null
    }
    val pinnedGlanceOnly = LocalPinnedGlanceOnly.current
    val searchScreenState = (searchScreenSnapshot ?: uiState)
        .let { if (isOverlayPresentation) it.forOverlayBackground() else it }
        .let { if (pinnedGlanceOnly) it.forPinnedGlanceOnly() else it }
    val context = LocalContext.current
    val startVoiceInput = rememberVoiceInputStarter(viewModel::onVoiceQueryChange)

    val nicknameUpdateVersion = uiState.nicknameUpdateVersion
    val getAppNickname: (String) -> String? =
        remember(nicknameUpdateVersion) {
            { appKey -> viewModel.getAppNickname(appKey) }
        }
    val getContactNickname: (Long) -> String? =
        remember(nicknameUpdateVersion) {
            { contactId -> viewModel.getContactNickname(contactId) }
        }
    val getFileNickname: (String) -> String? =
        remember(nicknameUpdateVersion) { { uri -> viewModel.getFileNickname(uri) } }
    val getSettingNickname: (String) -> String? =
        remember(nicknameUpdateVersion) { { id -> viewModel.getSettingNickname(id) } }
    val getAppShortcutNickname: (String) -> String? =
        remember(nicknameUpdateVersion) { { id -> viewModel.getAppShortcutNickname(id) } }
    val getAppTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger? =
        remember(nicknameUpdateVersion) { { packageName -> viewModel.getAppTrigger(packageName) } }
    val getContactTrigger: (Long) -> com.tk.quicksearch.search.data.preferences.ResultTrigger? =
        remember(nicknameUpdateVersion) { { contactId -> viewModel.getContactTrigger(contactId) } }
    val getContactActionTrigger:
        (Long, com.tk.quicksearch.search.contacts.models.ContactCardAction) -> com.tk.quicksearch.search.data.preferences.ResultTrigger? =
        remember(nicknameUpdateVersion) {
            { contactId, action -> viewModel.getContactActionTrigger(contactId, action) }
        }
    val getAllContactActionTriggers:
        () -> Map<com.tk.quicksearch.search.data.preferences.ContactActionTriggerKey, com.tk.quicksearch.search.data.preferences.ResultTrigger> =
        remember(nicknameUpdateVersion) { { viewModel.getAllContactActionTriggers() } }
    val getFileTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger? =
        remember(nicknameUpdateVersion) { { uri -> viewModel.getFileTrigger(uri) } }
    val getSettingTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger? =
        remember(nicknameUpdateVersion) { { id -> viewModel.getSettingTrigger(id) } }
    val getAppShortcutTrigger: (String) -> com.tk.quicksearch.search.data.preferences.ResultTrigger? =
        remember(nicknameUpdateVersion) { { id -> viewModel.getAppShortcutTrigger(id) } }
    val getAllTriggerWordsById: () -> Map<String, String> =
        remember(nicknameUpdateVersion) { { viewModel.getAllTriggerWordsById() } }
    val getAllAliasWordsById: () -> Map<String, String> =
        remember(nicknameUpdateVersion) { { viewModel.getAllAliasWordsById() } }
    val contactActionsVersion = uiState.contactActionsVersion
    val getPrimaryContactCardAction: (Long) -> com.tk.quicksearch.search.contacts.models.ContactCardAction? =
        remember(contactActionsVersion) { { contactId -> viewModel.getPrimaryContactCardAction(contactId) } }
    val getSecondaryContactCardAction: (Long) -> com.tk.quicksearch.search.contacts.models.ContactCardAction? =
        remember(contactActionsVersion) { { contactId -> viewModel.getSecondaryContactCardAction(contactId) } }

    val undoActions = rememberRouteUndoActions(viewModel, uiState, overlaySnackbarHostState, isOverlayPresentation)
    val snackbarHostState = undoActions.snackbarHostState
    val popupUndoSnackbar = undoActions.popupUndoSnackbar
    val onHideAppWithUndo = undoActions.onHideAppWithUndo
    val onExcludeContactWithUndo = undoActions.onExcludeContactWithUndo
    val onExcludeFileWithUndo = undoActions.onExcludeFileWithUndo
    val onExcludeFileExtensionWithUndo = undoActions.onExcludeFileExtensionWithUndo
    val onExcludeSettingWithUndo = undoActions.onExcludeSettingWithUndo
    val onDisableAppShortcut = undoActions.onDisableAppShortcut
    val onDisableAllAppShortcutsForApp = undoActions.onDisableAllAppShortcutsForApp
    val onExcludeCalendarEventWithUndo = undoActions.onExcludeCalendarEventWithUndo
    val reminderActions = undoActions.reminderActions
    val onDeleteNoteWithUndo = undoActions.onDeleteNoteWithUndo

    val showToast: (Int) -> Unit = @Suppress("LocalContextGetResourceValueCall") { stringResId ->
        android.widget.Toast
            .makeText(
                context,
                context.getString(stringResId),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
    }

    // callContact handles the permission check and falls back to the dialer.
    val callContactWithPermission: (ContactInfo) -> Unit = { contact ->
        viewModel.callContact(contact)
    }

    val showContactMethodsBottomSheet: (ContactInfo) -> Unit = { contact ->
        viewModel.trackRecentContactTap(contact)
        viewModel.showContactMethodsBottomSheet(contact)
    }

    val dismissContactMethodsBottomSheet: () -> Unit = {
        viewModel.dismissContactMethodsBottomSheet()
    }
    var showPermissionSettingsDialog by remember { mutableStateOf(false) }
    var showIconPackDialog by remember { mutableStateOf(false) }
    var showDefaultCalendarDialog by remember { mutableStateOf(false) }
    var pendingPermissionSettingsAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingPermissionSettingsType by remember { mutableStateOf<Int?>(null) }
    var pendingDirectDialToggleFromAppSetting by remember { mutableStateOf(false) }
    var previewFile by remember { mutableStateOf<DeviceFile?>(null) }
    // Non-null while a SpeedBump app is waiting out its interstitial before launching.
    var speedBumpApp by remember { mutableStateOf<com.tk.quicksearch.search.models.AppInfo?>(null) }
    val calendarPreferences = remember(context) { CalendarPreferences(context) }
    var defaultCalendarPackage by remember { mutableStateOf(calendarPreferences.getDefaultCalendarPackage()) }

    val callPermissionLauncher =
        if (context is android.app.Activity) {
            rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
            ) { isGranted ->
                if (pendingDirectDialToggleFromAppSetting) {
                    pendingDirectDialToggleFromAppSetting = false
                    if (isGranted) {
                        viewModel.setDirectDialEnabled(true)
                    } else {
                        var shouldShowSettingsDialog = false
                        PermissionHelper.handleDeniedRuntimePermission(
                            context = context,
                            permission = Manifest.permission.CALL_PHONE,
                            wasPreviouslyDenied = true,
                            onOpenSettings = {
                                shouldShowSettingsDialog = true
                                pendingPermissionSettingsType = R.string.settings_call_permission_title
                                pendingPermissionSettingsAction = viewModel::openAppSettings
                                showPermissionSettingsDialog = true
                            },
                        )
                        if (!shouldShowSettingsDialog) {
                            onShowToast(R.string.error_call_permission_required)
                        }
                    }
                    return@rememberLauncherForActivityResult
                }

                if (isGranted) {
                    viewModel.onCallPermissionResult(true)
                } else {
                    var shouldShowSettingsDialog = false
                    PermissionHelper.handleDeniedRuntimePermission(
                        context = context,
                        permission = Manifest.permission.CALL_PHONE,
                        wasPreviouslyDenied = true,
                        onOpenSettings = {
                            shouldShowSettingsDialog = true
                            pendingPermissionSettingsType = R.string.settings_call_permission_title
                            pendingPermissionSettingsAction = viewModel::openAppSettings
                            showPermissionSettingsDialog = true
                        },
                    )
                    viewModel.onCallPermissionResult(
                        isGranted = false,
                        shouldShowPermissionError = !shouldShowSettingsDialog,
                    )
                }
            }
        } else {
            null
        }

    val isAppSettingToggleChecked = rememberAppSettingToggleChecked(viewModel)

    // Created here rather than with the gestures so setting rows can open the drawer too.
    val allAppsDrawer = remember { AllAppsDrawerController() }
    val settingActions = rememberRouteSettingActions(
        viewModel = viewModel,
        uiState = uiState,
        isOverlayPresentation = isOverlayPresentation,
        onShowToast = onShowToast,
        onPendingDirectDialToggleChange = { pendingDirectDialToggleFromAppSetting = it },
        onCallPermissionRequest = { callPermissionLauncher?.launch(Manifest.permission.CALL_PHONE) },
        onShowIconPackDialog = { showIconPackDialog = true },
        onShowDefaultCalendarDialog = { showDefaultCalendarDialog = true },
        onOpenAppSettingDestination = onOpenAppSettingDestination,
        onOpenAllAppsDrawer = allAppsDrawer::open,
        onOpenNotificationHistory = onOpenNotificationHistory,
    )
    val onAppSettingToggle = settingActions.onAppSettingToggle
    val onAppSettingClick = settingActions.onAppSettingClick

    DisposableEffect(lifecycleOwner) {
        val observer =
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        viewModel.handleOnResume()
                        if (uiState.overlayModeEnabled && context.isDefaultHomeApp()) {
                            viewModel.setOverlayModeEnabled(false)
                        }
                    }

                    else -> {}
                }
            }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.pendingDirectCallNumber, uiState.pendingThirdPartyCall) {
        val pendingNumber = uiState.pendingDirectCallNumber
        val pendingThirdPartyCall = uiState.pendingThirdPartyCall

        if (pendingNumber != null || pendingThirdPartyCall != null) {
            if (context is android.app.Activity) {
                callPermissionLauncher?.launch(Manifest.permission.CALL_PHONE)
            } else {
                viewModel.onCallPermissionResult(false)
            }
        }
    }

    // Only the overlay's pinned glance popup wraps its content; the split overlay fills its region.
    val containerModifier =
        if (isOverlayPresentation && pinnedGlanceOnly) {
            modifier.fillMaxWidth()
        } else {
            modifier.fillMaxSize()
        }
    val gestures = rememberRouteGestures(
        viewModel = viewModel,
        uiState = uiState,
        isOverlayPresentation = isOverlayPresentation,
        onSettingsClick = onSettingsClick,
        onOpenWidgetsPanelFromSwipe = onOpenWidgetsPanelFromSwipe,
        onOverlayDismissRequest = onOverlayDismissRequest,
        onCloseAppRequest = onCloseAppRequest,
        allAppsDrawer = allAppsDrawer,
    )
    val requestBiometricAuthentication = gestures.requestBiometricAuthentication
    val requestDeviceCredentialAuthentication = gestures.requestDeviceCredentialAuthentication
    val runAfterAppUnlock = gestures.runAfterAppUnlock
    val swipeActions = gestures.swipeActions
    val customSwipeActions = gestures.customSwipeActions
    val swipeAliasTargets = gestures.swipeAliasTargets
    val homeSwipeUpAction = gestures.homeSwipeUpAction
    val homeSwipeDownAction = gestures.homeSwipeDownAction
    val homeDoubleTapAction = gestures.homeDoubleTapAction
    val homeCustomSwipeActions = gestures.homeCustomSwipeActions
    val homeAliasTargets = gestures.homeAliasTargets
    val closeQuickSearch = gestures.closeQuickSearch
    val handleHomeHorizontalSwipe = gestures.handleHomeHorizontalSwipe
    val swipeNavigationModifier = gestures.swipeNavigationModifier
    val itemCustomizationRemover = remember(viewModel) {
        ItemCustomizationRemover(
            removeAppNickname = { viewModel.setAppNickname(it, null) },
            removeAppTrigger = { viewModel.setAppTrigger(it, null) },
            removeAppShortcutNickname = { viewModel.setAppShortcutNickname(it, null) },
            removeAppShortcutTrigger = { viewModel.setAppShortcutTrigger(it, null) },
            removeContactNickname = { viewModel.setContactNickname(it, null) },
            removeContactTrigger = { viewModel.setContactTrigger(it, null) },
            removeFileNickname = { viewModel.setFileNickname(it, null) },
            removeFileTrigger = { viewModel.setFileTrigger(it, null) },
        )
    }

    val openPopupTracker = rememberSearchSurfacePopupTracker()
    val multiModelPicker = rememberMultiModelPickerState()
    val openSearchTargetAlternate: (String, SearchTarget) -> Unit =
        remember(viewModel) { { query, target -> viewModel.openSearchTargetAlternate(query, target) } }
    val inlineControls = rememberAppSettingInlineControls(viewModel)
    Box(modifier = containerModifier) {
        CompositionLocalProvider(
            LocalHomeHorizontalSwipeHandler provides handleHomeHorizontalSwipe,
            LocalAllAppsDrawerController provides gestures.allAppsDrawer,
            LocalItemCustomizationRemover provides itemCustomizationRemover,
            LocalAppLockAuthenticator provides requestBiometricAuthentication,
            LocalAppLockCredentialAuthenticator provides requestDeviceCredentialAuthentication,
            LocalOpenAppSettingDestination provides onOpenAppSettingDestination,
            LocalAppSettingInlineControls provides inlineControls,
            com.tk.quicksearch.search.core.LocalAutoOpenQueryTracker provides viewModel.autoOpenQueryTracker,
            LocalPopupOverlayContent provides popupUndoSnackbar,
            LocalShowUndoSnackbar provides undoActions.showUndoSnackbarWithIcon,
            LocalUndoSnackbarAnchor provides undoActions.snackbarAnchor,
            LocalOpenPopupTracker provides openPopupTracker,
            // Without an AI provider key there's nothing else to offer, so long press falls back to Search Engines settings.
            LocalQuickAnswerMenuActions provides
                rememberQuickAnswerMenuActions(
                    enabled = uiState.query.isNotBlank() && uiState.hasApiKey,
                    aiProviderSelected = uiState.quickAnswerSource == QuickAnswerSource.AI_PROVIDER,
                    openMultiModelPicker = multiModelPicker.open,
                    requestFromSource = viewModel::requestQuickAnswerFromSource,
                    openSettings = onCustomizeSearchEnginesClick,
                ),
            LocalSearchTargetAlternateOpen provides openSearchTargetAlternate,
            com.tk.quicksearch.tools.speedTest.LocalSpeedTestActions provides remember(viewModel) { com.tk.quicksearch.tools.speedTest.SpeedTestActions(viewModel::executeSpeedTest, viewModel::acceptSpeedTestConsent) },
            com.tk.quicksearch.tools.placeFinder.LocalPlaceFinderActions provides com.tk.quicksearch.tools.placeFinder.rememberPlaceFinderActions(viewModel::executePlaceFinder),
            com.tk.quicksearch.widgetsPanel.LocalHomeWidgetEditGuard provides gestures.homeWidgetEditGuard,
        ) {
            SearchScreenComposable(
                modifier =
                    if (isOverlayPresentation && pinnedGlanceOnly) {
                        Modifier.fillMaxWidth().then(swipeNavigationModifier)
                    } else {
                        Modifier.fillMaxSize().then(swipeNavigationModifier)
                    },
            state = searchScreenState,
            onQueryChanged = viewModel::onQueryChange,
            onSelectRetainedQueryHandled = viewModel::consumeRetainedQuerySelectionRequest,
            onRestoreSearchKeyboardHandled = viewModel::consumeSearchKeyboardRestoreRequest,
            onStartupKeyboardVisible = viewModel::notifyStartupKeyboardVisible,
            onClearQuery = viewModel::clearQuery,
            onVoiceClick = startVoiceInput,
            onRequestUsagePermission = { viewModel.openUsageAccessSettings() },
            onOtherSearchItemAction = undoActions.onOtherSearchItemAction,
            onSettingsClick = onSettingsClick,
            onAppClick = { app: com.tk.quicksearch.search.models.AppInfo ->
                if (SpeedBump.shouldShow(context, app.packageName)) {
                    speedBumpApp = app
                } else {
                    runAfterAppUnlock(app.packageName, app.appName) {
                        viewModel.launchApp(app, context)
                    }
                }
            },
            onOpenInSplitScreen = { app: com.tk.quicksearch.search.models.AppInfo ->
                runAfterAppUnlock(app.packageName, app.appName) {
                    viewModel.launchAppInSplitScreen(app, context)
                }
            },
            onAppInfoClick = { app: com.tk.quicksearch.search.models.AppInfo ->
                runAfterAppUnlock(app.packageName, app.appName) {
                    viewModel.openAppInfo(app)
                }
            },
            onUninstallClick = { app: com.tk.quicksearch.search.models.AppInfo ->
                runAfterAppUnlock(app.packageName, app.appName) {
                    viewModel.requestUninstall(app)
                }
            },
            onHideApp = onHideAppWithUndo,
            onHideAppFromAllApps = undoActions.onHideAppFromAllAppsWithUndo,
            onPinApp = viewModel::pinApp,
            onUnpinApp = viewModel::unpinApp,
            onReorderPinnedApps = viewModel::reorderPinnedApps,
            onReorderPinnedAppGrid = viewModel::reorderPinnedAppGrid,
            appFolderActions =
                remember(viewModel) {
                    com.tk.quicksearch.search.folders.AppGridFolderActions(
                        onCreateFolder = viewModel::createAppFolder,
                        onAddToFolder = viewModel::addToAppFolder,
                        onRemoveFromFolder = viewModel::removeFromAppFolder,
                        onUnpinFromFolder = viewModel::unpinFromAppFolder,
                        onReorderFolder = viewModel::reorderAppFolder,
                        onRenameFolder = viewModel::renameAppFolder,
                        onSetFolderColor = viewModel::setAppFolderColor,
                        onDeleteFolder = viewModel::deleteAppFolder,
                        onMoveFolderToWidgetsPanel = viewModel::moveAppFolderToWidgetsPanel,
                        onPinAllAppsFolder = viewModel::pinAllAppsFolder,
                        onSaveAllAppsFolders = viewModel::saveAllAppsFolders,
                    )
                },
            onSuggestionTabSelected = viewModel::setSelectedAppSuggestionTab,
            onNudgeClick = { nudge ->
                (context as? Activity)?.let { activity ->
                    viewModel.nudgeCoordinator.onActed(nudge)
                    performNudgeAction(nudge, activity, viewModel::onUpdateStateChanged, onOpenAppSettingDestination)
                }
            },
            onNudgeDismiss = { nudge -> viewModel.nudgeCoordinator.onDismissed(nudge) },
            onNudgeShown = { nudge -> viewModel.nudgeCoordinator.onShown(nudge) },
            onContactClick = { contact: com.tk.quicksearch.search.models.ContactInfo ->
                viewModel.openContact(contact)
            },
            onShowContactMethods = showContactMethodsBottomSheet,
            onDismissContactMethods = dismissContactMethodsBottomSheet,
            onCallContact = callContactWithPermission,
            onSmsContact = { contact: com.tk.quicksearch.search.models.ContactInfo ->
                viewModel.smsContact(contact)
            },
            onContactMethodClick = { contact, method ->
                viewModel.handleContactMethod(contact, method)
            },
            onFileClick = { file: com.tk.quicksearch.search.models.DeviceFile ->
                if (uiState.isBooleanSettingEnabled(BooleanSettings.FILE_PREVIEWS.setting) &&
                    (com.tk.quicksearch.search.models.FileTypeUtils.isPdf(file) ||
                        com.tk.quicksearch.search.models.FileTypeUtils.isImage(file))
                ) {
                    viewModel.recordFileOpen(file)
                    previewFile = file
                } else {
                    viewModel.openFile(file)
                }
            },
            onOpenFolder = { file: com.tk.quicksearch.search.models.DeviceFile ->
                viewModel.openContainingFolder(file)
            },
            onPinContact = viewModel::pinContact,
            onUnpinContact = viewModel::unpinContact,
            onMovePinnedContact = viewModel::movePinnedContact,
            onReorderPinnedContacts = viewModel::reorderPinnedContacts,
            onExcludeContact = onExcludeContactWithUndo,
            onCalendarEventClick = viewModel::openCalendarEvent,
            onPinCalendarEvent = viewModel::pinCalendarEvent,
            onUnpinCalendarEvent = viewModel::unpinCalendarEvent,
            onMovePinnedCalendarEvent = viewModel::movePinnedCalendarEvent,
            onExcludeCalendarEvent = onExcludeCalendarEventWithUndo,
            onIncludeCalendarEvent = viewModel::removeExcludedCalendarEvent,
            onArchiveTodayCalendarEvent = viewModel::markTodayCalendarEventDone,
            onUndoArchiveTodayCalendarEvent = viewModel::undoTodayCalendarEventDone,
            onNoteClick = { note ->
                viewModel.trackRecentNoteTap(note)
                NotesNavigationMemory.setPendingNoteId(note.noteId)
                onOpenNotesDetail(note.noteId)
            },
            onPinNote = viewModel::pinNote,
            onUnpinNote = viewModel::unpinNote,
            onMovePinnedNote = viewModel::movePinnedNote,
            onDeleteNote = onDeleteNoteWithUndo,
            reminderActions = reminderActions,
            onBookmarkClick = viewModel::openBookmark,
            onNotedItemClick = viewModel::openNotedItem,
            onPinFile = viewModel::pinFile,
            onUnpinFile = viewModel::unpinFile,
            onMovePinnedFile = viewModel::movePinnedFile,
            onExcludeFile = onExcludeFileWithUndo,
            onExcludeFileExtension = onExcludeFileExtensionWithUndo,
            onAliasFileTypeFilterChange = viewModel::setAliasFileTypeFilter,
            onSettingClick = settingActions.onSettingClick,
            onAppSettingClick = onAppSettingClick,
            onAppSettingToggle = onAppSettingToggle,
            onAppSettingWebSuggestionsCountChange = viewModel::setWebSuggestionsCount,
            isAppSettingToggleChecked = isAppSettingToggleChecked,
            appSettingWebSuggestionsCount = uiState.webSuggestionsCount,
            appSettingAppGridColumns = uiState.appGridColumns,
            onAppSettingAppGridColumnsChange = viewModel::setAppGridColumns,
            appSettingAppResultRowCount = uiState.appResultRowCount,
            onAppSettingAppResultRowCountChange = viewModel::setAppResultRowCount,
            onPinSetting = viewModel::pinSetting,
            onUnpinSetting = viewModel::unpinSetting,
            onMovePinnedSetting = viewModel::movePinnedSetting,
            onExcludeSetting = onExcludeSettingWithUndo,
            onAppShortcutClick = { shortcut: com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut ->
                runAfterAppUnlock(shortcut.packageName, shortcut.appLabel) {
                    viewModel.launchAppShortcut(shortcut)
                }
            },
            onUnavailableShortcutTrigger = viewModel::showUnavailableShortcutTrigger,
            onPinAppShortcut = viewModel::pinAppShortcut,
            onUnpinAppShortcut = viewModel::unpinAppShortcut,
            onMovePinnedAppShortcut = viewModel::movePinnedAppShortcut,
            onDisableAppShortcut = onDisableAppShortcut,
            onDisableAllAppShortcutsForApp = onDisableAllAppShortcutsForApp,
            onAppShortcutAppInfoClick = { shortcut: com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut ->
                runAfterAppUnlock(shortcut.packageName, shortcut.appLabel) {
                    viewModel.openAppInfo(shortcut.packageName)
                }
            },
            onPhoneNumberSelected = viewModel::onPhoneNumberSelected,
            onDismissPhoneNumberSelection = viewModel::dismissPhoneNumberSelection,
            onSearchTargetClick = { query: String, target: SearchTarget ->
                val trimmedQuery = query.trim()
                if (target is SearchTarget.Engine && target.engine == SearchEngine.DIRECT_SEARCH) {
                    when {
                        QuickSearchHelp.questionOrNull(trimmedQuery) != null ->
                            viewModel.askQuickSearch()
                        uiState.currencyConverterEnabled &&
                                !uiState.calculatorState.hasExclusiveResult &&
                                CurrencyConversionIntentParser.parseConfirmed(trimmedQuery) != null ->
                            viewModel.executeCurrencyConversion()
                        uiState.worldClockEnabled &&
                                WorldClockIntentParser.parseConfirmed(trimmedQuery) != null &&
                                viewModel.submitWorldClockQuery() -> Unit
                        uiState.dictionaryEnabled &&
                                DictionaryIntentParser.parseConfirmed(trimmedQuery) != null ->
                            viewModel.executeDictionaryLookup()
                        uiState.weatherEnabled &&
                                WeatherIntentParser.parseConfirmed(trimmedQuery)?.let { weatherQuery ->
                                    uiState.weatherLocationConfigured || weatherQuery.requestedLocation?.isNotBlank() == true
                                } == true ->
                            viewModel.executeWeatherLookup()
                        uiState.isBooleanSettingEnabled(com.tk.quicksearch.tools.speedTest.SpeedTestSetting) && com.tk.quicksearch.tools.speedTest.SpeedTestIntentParser.matches(trimmedQuery) -> viewModel.executeSpeedTest()
                        else -> viewModel.openSearchTarget(query, target)
                    }
                } else {
                    viewModel.openSearchTarget(query, target)
                }
            },
            onSearchEngineLongPress = onSearchEngineLongPress,
            onQuickAnswerEmailClick = { email: String ->
                viewModel.openEmail(email)
            },
            onSetPersonalContext = viewModel::setPersonalContext,
            onSetActiveLlmModel = viewModel::setActiveLlmModel,
            onSetActiveLlmGroundingEnabled = viewModel::setActiveLlmGroundingEnabled,
            onRefreshAvailableLlmModels = viewModel::refreshAvailableLlmModels,
            onOpenAppSettings = {
                pendingPermissionSettingsType = R.string.settings_permissions_title
                pendingPermissionSettingsAction = { viewModel.openAppSettings() }
                showPermissionSettingsDialog = true
            },
            onOpenStorageAccessSettings = {
                pendingPermissionSettingsType = R.string.section_files
                pendingPermissionSettingsAction = { viewModel.openAllFilesAccessSettings() }
                showPermissionSettingsDialog = true
            },
            onOpenCalendarPermissionSettings = {
                pendingPermissionSettingsType = R.string.settings_calendar_permission_title
                pendingPermissionSettingsAction = { viewModel.openCalendarPermissionSettings() }
                showPermissionSettingsDialog = true
            },
            onClearDetectedShortcut = viewModel::clearDetectedShortcut,
            onSectionSelected = viewModel::activateSearchSectionFilter,
            getAppNickname = getAppNickname,
            getContactNickname = getContactNickname,
            getFileNickname = getFileNickname,
            getAppShortcutNickname = getAppShortcutNickname,
            getCalendarEventNickname = viewModel::getCalendarEventNickname,
            getAppTrigger = getAppTrigger,
            getContactTrigger = getContactTrigger,
            getContactActionTrigger = getContactActionTrigger,
            getAllContactActionTriggers = getAllContactActionTriggers,
            getFileTrigger = getFileTrigger,
            getAppShortcutTrigger = getAppShortcutTrigger,
            getSettingTrigger = getSettingTrigger,
            getAllTriggerWordsById = getAllTriggerWordsById,
            getAllAliasWordsById = getAllAliasWordsById,
            onSaveAppNickname = viewModel::setAppNickname,
            onSaveAppShortcutNickname = viewModel::setAppShortcutNickname,
            onSaveContactNickname = viewModel::setContactNickname,
            onSaveFileNickname = viewModel::setFileNickname,
            onSaveCalendarEventNickname = viewModel::setCalendarEventNickname,
            onSaveAppTrigger = viewModel::setAppTrigger,
            onSaveAppShortcutTrigger = viewModel::setAppShortcutTrigger,
            onSaveContactTrigger = viewModel::setContactTrigger,
            onSaveContactActionTrigger = viewModel::setContactActionTrigger,
            onSaveFileTrigger = viewModel::setFileTrigger,
            onSaveSettingTrigger = viewModel::setSettingTrigger,
            getSettingNickname = getSettingNickname,
            onSaveSettingNickname = viewModel::setSettingNickname,
            getNoteTrigger = viewModel::getNoteTrigger,
            onSaveNoteTrigger = viewModel::setNoteTrigger,
            getAppShortcutIconOverride = viewModel::getAppShortcutIconOverride,
            onUpdateCustomAppShortcut = viewModel::updateCustomAppShortcut,
            onDeleteCustomAppShortcut = viewModel::deleteCustomAppShortcut,
            onSetAppShortcutIconOverride = viewModel::setAppShortcutIconOverride,
            getLastShownPhoneNumber = viewModel::getLastShownPhoneNumber,
            setLastShownPhoneNumber = viewModel::setLastShownPhoneNumber,
            onDirectDialChoiceSelected = viewModel::onDirectDialChoiceSelected,
            onDismissDirectDialChoice = viewModel::dismissDirectDialChoice,
            onReleaseNotesAcknowledged = viewModel::acknowledgeReleaseNotes,
            onReleaseNotesOpenPage = { page ->
                viewModel.acknowledgeReleaseNotes()
                onOpenReleaseNotesPage(page)
            },
            onAccessibilityPermissionDisclaimerDismissed =
                viewModel::dismissAccessibilityPermissionDisclaimer,
            onWebSuggestionClick = { suggestion: String ->
                viewModel.onWebSuggestionTap(suggestion)
            },
            onRecentQueryClick = viewModel::onRecentQueryTap,
            onContactActionHintDismissed = viewModel::onContactActionHintDismissed,
            onCustomizeSearchEnginesClick = onCustomizeSearchEnginesClick,
            onOpenQuickAnswerConfigure = onOpenQuickAnswerConfigure,
            onSearchWithAiProvider = { query -> viewModel.requestQuickAnswerFromSource(query, QuickAnswerSource.AI_PROVIDER) },
            onAiFollowUpSubmit = viewModel::submitAiFollowUp,
            searchHistoryActions = SearchHistoryActions(viewModel::deleteRecentItem, viewModel::clearRecentItems, viewModel::setSearchHistorySelectedTab),
            onCurrencyConversionClick = viewModel::executeCurrencyConversion,
            onDictionarySearchClick = viewModel::executeDictionaryLookup,
            onWeatherSearchClick = viewModel::executeWeatherLookup,
            onWorldClockSearchClick = viewModel::submitWorldClockQuery,
            onQuickSearchHelpClick = viewModel::askQuickSearch,
            onCustomToolSearchClick = viewModel::executeCustomToolSearch,
            onTaskerIntentClick = viewModel::executeTaskerIntent,
            onOpenToolsSettings = onOpenToolsSettings,
            onOpenCustomToolSettings = onOpenCustomToolSettings,
            onWelcomeAnimationCompleted = onWelcomeAnimationCompleted,
            onCustomAction = viewModel::onCustomAction,
            onContactActionTrigger = viewModel::onCustomActionTrigger,
            getPrimaryContactCardAction = getPrimaryContactCardAction,
            getSecondaryContactCardAction = getSecondaryContactCardAction,
            onSavePrimaryContactCardAction = viewModel::setPrimaryContactCardAction,
            onSaveSecondaryContactCardAction = viewModel::setSecondaryContactCardAction,
            onWallpaperLoaded = onWallpaperLoaded,
            onWallpaperUnavailable = viewModel::onWallpaperUnavailable,
            onSystemWallpaperChanged = viewModel::resetHomeTextColorForNewWallpaper,
            isOverlayPresentation = isOverlayPresentation,
            onOverlayScrollableContentChanged = onOverlayScrollableContentChanged,
            onOpenPermissionsSettings = {
                onOpenAppSettingDestination(AppSettingsTarget.Page(SettingsDetailType.PERMISSIONS))
            },
            onHomePinnedSectionOrderChange = viewModel::setHomePinnedSectionOrder,
            onChangeWallpaperClick = {
                launchSystemWallpaperPicker(context)
            },
            onOpenGesturesSettingsClick = {
                onOpenAppSettingDestination(AppSettingsTarget.Page(SettingsDetailType.GESTURES))
            },
            swipeUpAction = swipeActions[2],
            swipeDownAction = swipeActions[3],
            swipeUpCustomActionJson = customSwipeActions[2],
            swipeDownCustomActionJson = customSwipeActions[3],
            swipeUpAliasTarget = swipeAliasTargets[2],
            swipeDownAliasTarget = swipeAliasTargets[3],
            homeSwipeUpAction = homeSwipeUpAction,
            homeSwipeDownAction = homeSwipeDownAction,
            homeSwipeUpCustomActionJson = homeCustomSwipeActions[0],
            homeSwipeDownCustomActionJson = homeCustomSwipeActions[1],
            homeDoubleTapAction = homeDoubleTapAction,
            homeDoubleTapCustomActionJson = homeCustomSwipeActions[2],
            homeSwipeUpAliasTarget = homeAliasTargets[0],
            homeSwipeDownAliasTarget = homeAliasTargets[1],
            homeDoubleTapAliasTarget = homeAliasTargets[2],
            onGestureAliasTarget = { action, targetId ->
                when (action) {
                    SwipeGestureAction.SEARCH_ENGINE, HomeSwipeGestureAction.SEARCH_ENGINE -> viewModel.activateGestureSearchTarget(targetId)
                    SwipeGestureAction.TOOL, HomeSwipeGestureAction.TOOL -> viewModel.activateGestureTool(targetId)
                    else -> Unit
                }
            },
            onCloseQuickSearch = closeQuickSearch,
        )
        }

        if (overlaySnackbarHostState == null) {
            AppUndoSnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).imePadding().padding(
                    start = DesignTokens.SpacingLarge, end = DesignTokens.SpacingLarge, bottom = DesignTokens.SpacingHuge,
                ),
                anchor = undoActions.snackbarAnchor,
            )
        }

        // The route's own dialogs count as popups over Home too.
        val routeSurfaceColors = rememberSearchSurfaceColors(uiState)
        CompositionLocalProvider(
            LocalOpenPopupTracker provides openPopupTracker,
            LocalAmoledThemeActive provides routeSurfaceColors.amoledSurfacesActive,
            LocalAmoledPopupsActive provides routeSurfaceColors.amoledPopupsActive,
        ) { SearchRouteOverlays(
            viewModel = viewModel,
            uiState = uiState,
            showPermissionSettingsDialog = showPermissionSettingsDialog,
            pendingPermissionSettingsType = pendingPermissionSettingsType,
            onPermissionConfirm = {
                showPermissionSettingsDialog = false
                pendingPermissionSettingsAction?.invoke()
                pendingPermissionSettingsAction = null
                pendingPermissionSettingsType = null
            },
            onPermissionDismiss = {
                showPermissionSettingsDialog = false
                pendingPermissionSettingsAction = null
                pendingPermissionSettingsType = null
            },
            showIconPackDialog = showIconPackDialog,
            onIconPackDismiss = { showIconPackDialog = false },
            showDefaultCalendarDialog = showDefaultCalendarDialog,
            defaultCalendarPackage = defaultCalendarPackage,
            onCalendarSelected = { packageName ->
                defaultCalendarPackage = packageName
                calendarPreferences.setDefaultCalendarPackage(packageName)
                showDefaultCalendarDialog = false
            },
            onDefaultCalendarDismiss = { showDefaultCalendarDialog = false },
            speedBumpApp = speedBumpApp,
            onSpeedBumpOpen = { app ->
                speedBumpApp = null
                runAfterAppUnlock(app.packageName, app.appName) {
                    SpeedBumpLaunchWatcher.allowLaunchFromQuickSearch(app.packageName)
                    viewModel.launchApp(app, context)
                }
            },
            onSpeedBumpCancel = { speedBumpApp = null },
            previewFile = previewFile,
            onPreviewDismiss = { previewFile = null },
            onPreviewOpen = { file ->
                previewFile = null
                viewModel.openFile(file)
            },
            onPreviewShare = { file ->
                previewFile = null
                com.tk.quicksearch.search.core.intentHelpers.FileIntents.shareFile(context, file)
            },
            appSettingActions = settingActions,
        )
            MultiModelPickerHost(multiModelPicker, viewModel, uiState)
        }
    }
}
