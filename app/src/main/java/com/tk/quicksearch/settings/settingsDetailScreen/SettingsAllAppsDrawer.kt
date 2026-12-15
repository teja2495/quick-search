package com.tk.quicksearch.settings.settingsDetailScreen

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.search.apps.AppFolderAwareAllAppsDrawer
import com.tk.quicksearch.search.apps.withoutAllAppsHidden
import com.tk.quicksearch.search.apps.appLock.AppLockGate
import com.tk.quicksearch.search.apps.speedBump.SpeedBump
import com.tk.quicksearch.search.apps.speedBump.SpeedBumpLaunchWatcher
import com.tk.quicksearch.search.apps.speedBump.SpeedBumpOverlay
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.core.SearchViewModel
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.searchScreen.dialogs.NicknameDialog
import com.tk.quicksearch.search.searchScreen.dialogs.TriggerDialog

/**
 * The search screen's All Apps drawer, shown over Settings so managing apps doesn't leave the
 * page. Launches go through the same App Lock and Speed Bump checks as the search screen.
 */
@Composable
internal fun SettingsAllAppsDrawer(
    viewModel: SearchViewModel,
    uiState: SearchUiState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var nicknameApp by remember { mutableStateOf<AppInfo?>(null) }
    var triggerApp by remember { mutableStateOf<AppInfo?>(null) }
    var speedBumpApp by remember { mutableStateOf<AppInfo?>(null) }
    val drawerApps =
        remember(uiState.allApps, uiState.allAppsExcludedApps, uiState.includeNonLaunchableAppsInSearch) {
            uiState.allApps.withoutAllAppsHidden(uiState.allAppsExcludedApps, uiState.includeNonLaunchableAppsInSearch)
        }
    val pinnedPackageNames =
        remember(uiState.pinnedApps) { uiState.pinnedApps.map { it.launchCountKey() }.toSet() }
    val runAfterUnlock: (String, String?, () -> Unit) -> Unit = { packageName, appName, action ->
        AppLockGate.runAfterUnlock(context, packageName, appName, action = action)
    }

    AppFolderAwareAllAppsDrawer(
        apps = drawerApps,
        allApps = uiState.allApps,
        appShortcuts = uiState.allAppShortcuts,
        disabledAppShortcutIds = uiState.disabledAppShortcutIds,
        appFolders = uiState.appFolders,
        pinnedAppGridOrder = uiState.pinnedAppGridOrder,
        pinnedPackageNames = pinnedPackageNames,
        onUnpinFromFolder = viewModel::unpinFromAppFolder,
        onPinFolder = viewModel::pinAllAppsFolder,
        onDismiss = onDismiss,
        onAppClick = { app ->
            if (SpeedBump.shouldShow(context, app.packageName)) {
                speedBumpApp = app
            } else {
                runAfterUnlock(app.packageName, app.appName) { viewModel.launchApp(app, context) }
            }
        },
        onAppShortcutClick = { shortcut ->
            runAfterUnlock(shortcut.packageName, shortcut.appLabel) { viewModel.launchAppShortcut(shortcut) }
        },
        onAppInfoClick = { app -> runAfterUnlock(app.packageName, app.appName) { viewModel.openAppInfo(app) } },
        onUninstallClick = { app ->
            runAfterUnlock(app.packageName, app.appName) { viewModel.requestUninstall(app) }
        },
        onHideApp = viewModel::hideAppFromAllApps,
        onDisableAppShortcut = { shortcut -> viewModel.setAppShortcutEnabled(shortcut, false) },
        onPinApp = viewModel::pinApp,
        onUnpinApp = viewModel::unpinApp,
        onNicknameClick = { app -> nicknameApp = app },
        onTriggerClick = { app -> triggerApp = app },
        onOpenInSplitScreen = { app ->
            runAfterUnlock(app.packageName, app.appName) { viewModel.launchAppInSplitScreen(app, context) }
        },
        getAppNickname = viewModel::getAppNickname,
        getAppTrigger = viewModel::getAppTrigger,
        appIconSizeStep = uiState.appIconSizeStep,
        iconPackPackage = uiState.selectedIconPackPackage,
        appIconShape = uiState.appIconShape,
        notificationDotsEnabled = uiState.notificationDotsEnabled,
        notificationCountsEnabled = uiState.notificationCountsEnabled,
        hasUsagePermission = uiState.hasUsagePermission,
    )

    nicknameApp?.let { app ->
        NicknameDialog(
            currentNickname = viewModel.getAppNickname(app.launchCountKey()),
            itemName = app.appName,
            onSave = { nickname ->
                viewModel.setAppNickname(app, nickname)
                nicknameApp = null
            },
            onDismiss = { nicknameApp = null },
        )
    }
    triggerApp?.let { app ->
        TriggerDialog(
            currentTrigger = viewModel.getAppTrigger(app.launchCountKey()),
            itemName = app.appName,
            existingTriggerWords =
                viewModel.getAllTriggerWordsById().filterKeys { it != "app:${app.packageName}" }.values,
            existingAliasWords = viewModel.getAllAliasWordsById().values,
            onSave = { trigger ->
                viewModel.setAppTrigger(app, trigger)
                triggerApp = null
            },
            onDismiss = { triggerApp = null },
        )
    }
    speedBumpApp?.let { app ->
        SpeedBumpOverlay(
            appInfo = app,
            iconPackPackage = uiState.selectedIconPackPackage,
            appIconShape = uiState.appIconShape,
            onOpen = {
                speedBumpApp = null
                runAfterUnlock(app.packageName, app.appName) {
                    SpeedBumpLaunchWatcher.allowLaunchFromQuickSearch(app.packageName)
                    viewModel.launchApp(app, context)
                }
            },
            onCancel = { speedBumpApp = null },
        )
    }
}
