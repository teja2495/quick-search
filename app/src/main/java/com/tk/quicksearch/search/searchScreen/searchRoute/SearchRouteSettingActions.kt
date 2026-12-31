package com.tk.quicksearch.search.searchScreen.searchRoute

import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tk.quicksearch.R
import com.tk.quicksearch.appNotifications.AppNotificationsSettings
import com.tk.quicksearch.appNotifications.openAppNotificationsSettings
import com.tk.quicksearch.overlay.OverlayModeController
import com.tk.quicksearch.search.appSettings.AppSettingResult
import com.tk.quicksearch.search.appSettings.AppSettingsRouteAction
import com.tk.quicksearch.search.appSettings.AppSettingsTarget
import com.tk.quicksearch.search.appSettings.AppSettingsToggleKey
import com.tk.quicksearch.search.apps.appLock.AppLockOutsideQuickSearchToggleState
import com.tk.quicksearch.search.apps.appLock.rememberAppLockOutsideQuickSearchToggleState
import com.tk.quicksearch.search.apps.notificationDots.NotificationDotsPermission
import com.tk.quicksearch.search.apps.notificationDots.rememberNotificationDotsCheckedChange
import com.tk.quicksearch.search.apps.speedBump.SpeedBumpOutsideQuickSearchToggleState
import com.tk.quicksearch.search.apps.speedBump.rememberSpeedBumpOutsideQuickSearchToggleState
import com.tk.quicksearch.search.core.SearchResultsState
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.deviceSettings.DeviceSetting
import com.tk.quicksearch.search.deviceSettings.NOTIFICATION_HISTORY_SETTING_ID
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberAppNotificationsConfig
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.search.voiceSearch.rememberMicIconToggle
import com.tk.quicksearch.searchEngines.AliasHandler
import com.tk.quicksearch.settings.gestureSettings.GestureSettingTarget
import com.tk.quicksearch.search.appSettings.BooleanSetting
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.settings.shared.SettingsCommand
import com.tk.quicksearch.settings.shared.applySettingsCommand
import com.tk.quicksearch.settings.shared.isAppSettingToggleEnabled
import com.tk.quicksearch.settings.toolsSettings.ToolSettingsRegistry
import com.tk.quicksearch.shared.permissions.hasLocationPermission
import com.tk.quicksearch.shared.permissions.rememberLocationPermissionRequest
import com.tk.quicksearch.shared.util.isDefaultHomeApp

/**
 * Whether an app setting toggle row is on. App notifications keeps its state in
 * [AppNotificationsSettings] rather than [SearchUiState], and shows off without notification access,
 * which is checked again each time the screen resumes rather than on every read.
 */
@Composable
internal fun rememberAppSettingToggleChecked(
    viewModel: SearchViewModel,
): (AppSettingResult) -> Boolean {
    val context = LocalContext.current
    val refreshKey = rememberResumeRefreshKey()
    val hasNotificationAccess =
        remember(context, refreshKey) { NotificationDotsPermission.hasNotificationListenerAccess(context) }
    val hasLocationAccess = remember(context, refreshKey) { hasLocationPermission(context) }
    val appNotificationsChecked = rememberAppNotificationsConfig()?.enabled == true && hasNotificationAccess
    val speedBumpOn = rememberSpeedBumpOutsideQuickSearchToggleState().isOn
    val appLockOn = rememberAppLockOutsideQuickSearchToggleState().isOn
    // Keyed on config, feature, and permission sub-states (never resultsState), so typing does not
    // rebuild the 60+ entry toggle map or invalidate downstream section params.
    val configState by viewModel.configState.collectAsStateWithLifecycle()
    val featureState by viewModel.featureState.collectAsStateWithLifecycle()
    val permissionState by viewModel.permissionState.collectAsStateWithLifecycle()
    val toggleStates =
        remember(configState, featureState, permissionState) {
            val settingsState =
                SearchUiState(
                    results = SearchResultsState(),
                    permissions = permissionState,
                    features = featureState,
                    config = configState,
                )
            AppSettingsToggleKey.entries.associateWith { settingsState.isAppSettingToggleEnabled(it) }
        }
    val booleanSettings = configState.booleanSettings
    val hasApiKey = featureState.hasApiKey
    val aliasCodes = featureState.shortcutCodes
    return remember(toggleStates, booleanSettings, hasApiKey, aliasCodes, hasLocationAccess, appNotificationsChecked, speedBumpOn, appLockOn) {
        { setting ->
            when (val toggleKey = setting.toggleKey) {
                null ->
                    setting.booleanSetting?.valueIn(booleanSettings) == true &&
                        (hasApiKey || !setting.requiresLlmApiKey()) &&
                        !AliasHandler.isRequiredAliasMissing(setting.booleanSetting, aliasCodes) &&
                        (setting.booleanSetting !in locationSettings || hasLocationAccess)
                AppSettingsToggleKey.APP_NOTIFICATIONS -> appNotificationsChecked
                AppSettingsToggleKey.SPEED_BUMP_OUTSIDE_QUICK_SEARCH -> speedBumpOn
                AppSettingsToggleKey.APP_LOCK_OUTSIDE_QUICK_SEARCH -> appLockOn
                else -> toggleStates[toggleKey] == true
            }
        }
    }
}

internal data class RouteSettingActions(
    val onSettingClick: (DeviceSetting) -> Unit,
    val onAppSettingToggle: (AppSettingResult, Boolean) -> Unit,
    val onAppSettingClick: (AppSettingResult) -> Unit,
    val activeDialog: MutableState<AppSettingRouteDialog?>,
    val activeGestureDialog: MutableState<GestureSettingTarget?>,
    /** The tool or extension being turned on, which needs an alias first. */
    val pendingAliasSetting: MutableState<BooleanSetting?>,
    val onOpenAppSettingDestination: (AppSettingsTarget.Host) -> Unit,
    val speedBumpToggle: SpeedBumpOutsideQuickSearchToggleState,
    val appLockToggle: AppLockOutsideQuickSearchToggleState,
)

@Composable
internal fun rememberRouteSettingActions(
    viewModel: SearchViewModel,
    uiState: SearchUiState,
    isOverlayPresentation: Boolean,
    onShowToast: (Int) -> Unit,
    onPendingDirectDialToggleChange: (Boolean) -> Unit,
    onCallPermissionRequest: () -> Unit,
    onShowIconPackDialog: () -> Unit,
    onShowDefaultCalendarDialog: () -> Unit,
    onOpenAppSettingDestination: (AppSettingsTarget.Host) -> Unit,
    onOpenAllAppsDrawer: () -> Unit,
    onOpenNotificationHistory: () -> Unit,
): RouteSettingActions {
    val context = LocalContext.current
    val activeDialog = remember { mutableStateOf<AppSettingRouteDialog?>(null) }
    val pendingAliasSetting = remember { mutableStateOf<BooleanSetting?>(null) }
    val activeGestureDialog = remember { mutableStateOf<GestureSettingTarget?>(null) }
    val onNotificationDotsCheckedChange =
        rememberNotificationDotsCheckedChange { enabled ->
            viewModel.applySettingsCommand(
                SettingsCommand.Toggle(
                    key = AppSettingsToggleKey.NOTIFICATION_DOTS,
                    enabled = enabled,
                ),
            )
        }

    val speedBumpToggle = rememberSpeedBumpOutsideQuickSearchToggleState()
    val appLockToggle = rememberAppLockOutsideQuickSearchToggleState()

    val onAppNotificationsCheckedChange =
        rememberNotificationDotsCheckedChange { enabled -> AppNotificationsSettings.setEnabled(context, enabled) }

    val onMicIconToggle =
        rememberMicIconToggle { enabled ->
            viewModel.applySettingsCommand(SettingsCommand.Toggle(AppSettingsToggleKey.MIC_ICON, enabled))
        }

    var pendingLocationSetting by remember { mutableStateOf<BooleanSetting?>(null) }
    val locationPermissionRequest =
        rememberLocationPermissionRequest { granted, _ ->
            pendingLocationSetting?.takeIf { granted }?.let {
                viewModel.applySettingsCommand(SettingsCommand.SetBoolean(it, true))
            }
            pendingLocationSetting = null
        }

    val latestLocationPermissionRequest by rememberUpdatedState(locationPermissionRequest)
    val latestHasApiKey by rememberUpdatedState(uiState.hasApiKey)
    val latestHasCallPermission by rememberUpdatedState(uiState.hasCallPermission)
    val latestOnNotificationDotsCheckedChange by rememberUpdatedState(onNotificationDotsCheckedChange)
    val latestOnAppNotificationsCheckedChange by rememberUpdatedState(onAppNotificationsCheckedChange)
    val latestOnMicIconToggle by rememberUpdatedState(onMicIconToggle)
    val latestSpeedBumpToggle by rememberUpdatedState(speedBumpToggle)
    val latestAppLockToggle by rememberUpdatedState(appLockToggle)
    val latestOnShowToast by rememberUpdatedState(onShowToast)
    val latestOnPendingDirectDialToggleChange by rememberUpdatedState(onPendingDirectDialToggleChange)
    val latestOnCallPermissionRequest by rememberUpdatedState(onCallPermissionRequest)
    val latestOnShowIconPackDialog by rememberUpdatedState(onShowIconPackDialog)
    val latestOnShowDefaultCalendarDialog by rememberUpdatedState(onShowDefaultCalendarDialog)
    val latestOnOpenAppSettingDestination by rememberUpdatedState(onOpenAppSettingDestination)
    val latestOnOpenAllAppsDrawer by rememberUpdatedState(onOpenAllAppsDrawer)
    val latestOnOpenNotificationHistory by rememberUpdatedState(onOpenNotificationHistory)

    val onSettingClick: (DeviceSetting) -> Unit =
        remember(viewModel) {
            { setting ->
                // Notification History is a Quick Search screen, so it navigates in-app instead of
                // starting an Activity the way every other device setting does.
                if (setting.id == NOTIFICATION_HISTORY_SETTING_ID) {
                    latestOnOpenNotificationHistory()
                } else {
                    viewModel.openSetting(setting)
                }
            }
        }

    val onAppSettingToggle: (AppSettingResult, Boolean) -> Unit =
        remember(viewModel, context, isOverlayPresentation) {
            onAppSettingToggle@{ setting, enabled ->
                viewModel.trackRecentAppSettingTap(setting.id)
                if (setting.requiresLlmApiKey() && !latestHasApiKey) {
                    activeDialog.value = AppSettingRouteDialog.API_KEY_REQUIRED
                    return@onAppSettingToggle
                }
                if (enabled && AliasHandler.requiredAliasIdFor(setting.booleanSetting) != null) {
                    pendingAliasSetting.value = setting.booleanSetting
                    return@onAppSettingToggle
                }
                if (setting.booleanSetting in locationSettings && enabled && !hasLocationPermission(context)) {
                    pendingLocationSetting = setting.booleanSetting
                    latestLocationPermissionRequest.launch()
                    return@onAppSettingToggle
                }
                setting.booleanSetting?.let {
                    viewModel.applySettingsCommand(SettingsCommand.SetBoolean(it, enabled))
                    return@onAppSettingToggle
                }
                when (val toggleKey = setting.toggleKey) {
                    AppSettingsToggleKey.NOTIFICATION_DOTS -> latestOnNotificationDotsCheckedChange(enabled)
                    AppSettingsToggleKey.APP_NOTIFICATIONS -> latestOnAppNotificationsCheckedChange(enabled)
                    AppSettingsToggleKey.SPEED_BUMP_OUTSIDE_QUICK_SEARCH -> latestSpeedBumpToggle.setEnabled(enabled)
                    AppSettingsToggleKey.APP_LOCK_OUTSIDE_QUICK_SEARCH -> latestAppLockToggle.setEnabled(enabled)
                    AppSettingsToggleKey.MIC_ICON -> latestOnMicIconToggle(enabled)
                    AppSettingsToggleKey.OVERLAY_MODE -> {
                        val isDefaultHomeApp = context.isDefaultHomeApp()
                        val shouldEnableOverlay = enabled && !isDefaultHomeApp
                        if (shouldEnableOverlay) {
                            viewModel.setOverlayModeEnabled(true) {
                                OverlayModeController.startOverlay(
                                    context = context,
                                    initialQuery = viewModel.resultsState.value.query.takeIf { it.isNotBlank() },
                                )
                                (context as? Activity)?.finish()
                            }
                        } else if (!enabled) {
                            viewModel.setOverlayModeEnabled(false) {
                                if (isOverlayPresentation) {
                                    OverlayModeController.openMainActivity(context, returnToOverlay = false)
                                }
                            }
                        }
                    }
                    AppSettingsToggleKey.DIRECT_DIAL -> {
                        if (enabled) {
                            if (latestHasCallPermission) {
                                viewModel.setDirectDialEnabled(true)
                            } else if (context is Activity) {
                                latestOnPendingDirectDialToggleChange(true)
                                latestOnCallPermissionRequest()
                            } else {
                                latestOnShowToast(R.string.error_call_permission_required)
                            }
                        } else {
                            latestOnPendingDirectDialToggleChange(false)
                            viewModel.setDirectDialEnabled(false)
                        }
                    }
                    null -> Unit
                    else -> viewModel.applySettingsCommand(SettingsCommand.Toggle(toggleKey, enabled))
                }
            }
        }

    val onAppSettingClick: (AppSettingResult) -> Unit =
        remember(viewModel, context) {
            { setting ->
                viewModel.trackRecentAppSettingTap(setting.id)
                when (val destination = setting.destination) {
                    is AppSettingsTarget.Host -> latestOnOpenAppSettingDestination(destination)
                    is AppSettingsTarget.Gesture -> activeGestureDialog.value = destination.gesture
                    is AppSettingsRouteAction -> when (destination) {
                        AppSettingsRouteAction.ICON_PACKS -> {
                            viewModel.refreshIconPacks()
                            latestOnShowIconPackDialog()
                        }
                        AppSettingsRouteAction.TOP_MATCHES_PRIORITY ->
                            activeDialog.value = AppSettingRouteDialog.TOP_MATCHES_PRIORITY
                        AppSettingsRouteAction.LAUNCHER_ICON ->
                            activeDialog.value = AppSettingRouteDialog.LAUNCHER_ICON
                        AppSettingsRouteAction.PINNED_SECTIONS_ORDER ->
                            activeDialog.value = AppSettingRouteDialog.PINNED_SECTIONS_ORDER
                        AppSettingsRouteAction.PINNED_NOTIFICATION_ITEMS ->
                            activeDialog.value = AppSettingRouteDialog.PINNED_NOTIFICATION_ITEMS
                        AppSettingsRouteAction.AI_MODEL ->
                            activeDialog.value = AppSettingRouteDialog.AI_MODEL
                        AppSettingsRouteAction.DECISION_MODEL ->
                            activeDialog.value = AppSettingRouteDialog.DECISION_MODEL
                        AppSettingsRouteAction.EXPORT_SETTINGS ->
                            activeDialog.value = AppSettingRouteDialog.EXPORT_SETTINGS
                        AppSettingsRouteAction.IMPORT_SETTINGS ->
                            activeDialog.value = AppSettingRouteDialog.IMPORT_SETTINGS
                        AppSettingsRouteAction.APP_LANGUAGE ->
                            activeDialog.value = AppSettingRouteDialog.APP_LANGUAGE
                        AppSettingsRouteAction.APP_NOTIFICATIONS -> {
                            if (NotificationDotsPermission.hasNotificationListenerAccess(context)) {
                                openAppNotificationsSettings(context)
                            } else {
                                latestOnAppNotificationsCheckedChange(true)
                            }
                        }
                        AppSettingsRouteAction.OPEN_EVENTS_IN -> latestOnShowDefaultCalendarDialog()
                        AppSettingsRouteAction.ALL_APPS_DRAWER -> latestOnOpenAllAppsDrawer()
                    }
                    null -> Unit
                }
            }
        }

    return remember(
        onSettingClick,
        onAppSettingToggle,
        onAppSettingClick,
        onOpenAppSettingDestination,
        speedBumpToggle,
        appLockToggle,
    ) {
        RouteSettingActions(
            onSettingClick,
            onAppSettingToggle,
            onAppSettingClick,
            activeDialog,
            activeGestureDialog,
            pendingAliasSetting,
            onOpenAppSettingDestination,
            speedBumpToggle,
            appLockToggle,
        )
    }
}

/** These turn on only with the location permission, and show as off without it. */
private val locationSettings =
    setOf(
        BooleanSettings.AI_CURRENT_LOCATION.setting,
        BooleanSettings.PLACE_FINDER_CURRENT_LOCATION.setting,
    )

/** True for the switch of a tool that only works with an AI provider key. */
private fun AppSettingResult.requiresLlmApiKey(): Boolean =
    ToolSettingsRegistry.definitions.any { tool ->
        tool.requiresLlmApiKey &&
            if (toggleKey != null) tool.toggleKey == toggleKey else booleanSetting != null && tool.booleanSetting == booleanSetting
    }
