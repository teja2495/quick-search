package com.tk.quicksearch.search.apps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.notificationDots.rememberNotificationBadges
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.appShortcutRepository.isShortcutDisabled
import com.tk.quicksearch.search.data.preferences.ResultTrigger
import com.tk.quicksearch.search.folders.AppFolder
import com.tk.quicksearch.search.folders.appFolderMemberKey
import com.tk.quicksearch.search.folders.resolveAppFolders
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.searchScreen.AppsSectionParams
import java.util.Locale

/** Opens the All Apps drawer from gestures, independently of the apps section's own button. */
@Stable
internal class AllAppsDrawerController {
    var isOpen by mutableStateOf(false)
        private set

    fun open() {
        isOpen = true
    }

    fun dismiss() {
        isOpen = false
    }
}

internal val LocalAllAppsDrawerController = staticCompositionLocalOf { AllAppsDrawerController() }

internal fun List<AppInfo>.sortedForAllApps(): List<AppInfo> =
    sortedWith(
        compareBy<AppInfo> { it.appName.lowercase(Locale.getDefault()) }
            .thenBy { it.packageName.lowercase(Locale.getDefault()) }
            .thenBy { it.userHandleId ?: Int.MIN_VALUE },
    )

/** The drawer's apps: drops those hidden from All Apps, and non-launchable ones unless [includeNonLaunchable]. */
internal fun List<AppInfo>.withoutAllAppsHidden(
    allAppsHiddenApps: List<AppInfo>,
    includeNonLaunchable: Boolean,
): List<AppInfo> {
    val hiddenKeys = allAppsHiddenApps.mapTo(HashSet()) { it.launchCountKey() }
    return filter { app ->
        (includeNonLaunchable || app.hasLaunchIntent) && app.launchCountKey() !in hiddenKeys
    }
}

internal fun List<StaticShortcut>.enabledByPackage(
    disabledShortcutIds: Set<String>,
): Map<String, List<StaticShortcut>> =
    asSequence()
        .filterNot { shortcut -> isShortcutDisabled(shortcut, disabledShortcutIds) }
        .groupBy { it.packageName }

/**
 * Shows the All Apps drawer while [LocalAllAppsDrawerController] is open. [onHideApp] hides an app
 * from the drawer only, separately from suggestions and results.
 */
@Composable
internal fun GestureAllAppsDrawer(
    params: AppsSectionParams?,
    onHideApp: (AppInfo) -> Unit,
) {
    val controller = LocalAllAppsDrawerController.current
    if (!controller.isOpen || params == null) return
    AppFolderAwareAllAppsDrawer(
        apps = params.allAppsDrawerApps,
        allApps = params.allApps,
        appShortcuts = params.appShortcuts,
        disabledAppShortcutIds = params.disabledAppShortcutIds,
        appFolders = params.appFolders,
        pinnedAppGridOrder = params.pinnedAppGridOrder,
        pinnedPackageNames = params.pinnedPackageNames,
        onUnpinFromFolder = params.appFolderActions?.onUnpinFromFolder,
        onDismiss = controller::dismiss,
        onAppClick = { app ->
            controller.dismiss()
            params.onAppClick(app)
        },
        onAppShortcutClick = params.onAppShortcutClick,
        onAppInfoClick = params.onAppInfoClick,
        onUninstallClick = params.onUninstallClick,
        onHideApp = onHideApp,
        onDisableAppShortcut = params.onDisableAppShortcut,
        onPinApp = params.onPinApp,
        onUnpinApp = params.onUnpinApp,
        onNicknameClick = params.onNicknameClick,
        onTriggerClick = params.onTriggerClick,
        onOpenInSplitScreen = params.onOpenInSplitScreen,
        getAppNickname = params.getAppNickname,
        getAppTrigger = params.getAppTrigger,
        appIconSizeStep = params.appIconSizeStep,
        iconPackPackage = params.iconPackPackage,
        appIconShape = params.appIconShape,
        notificationDotsEnabled = params.notificationDotsEnabled,
        notificationCountsEnabled = params.notificationCountsEnabled,
        hasUsagePermission = params.hasUsagePermission,
    )
}

/**
 * The All Apps drawer with app folders accounted for: apps inside a folder count as pinned, and
 * hiding or unpinning one takes it out of its folder. Shared by the search screen and Settings.
 */
@Composable
internal fun AppFolderAwareAllAppsDrawer(
    apps: List<AppInfo>,
    allApps: List<AppInfo>,
    appShortcuts: List<StaticShortcut>,
    disabledAppShortcutIds: Set<String>,
    appFolders: List<AppFolder>,
    pinnedAppGridOrder: List<String>,
    pinnedPackageNames: Set<String>,
    onUnpinFromFolder: ((folderId: String, memberKey: String, orderKeys: List<String>) -> Unit)?,
    onDismiss: () -> Unit,
    onAppClick: (AppInfo) -> Unit,
    onAppShortcutClick: (StaticShortcut) -> Unit,
    onAppInfoClick: (AppInfo) -> Unit,
    onUninstallClick: (AppInfo) -> Unit,
    onHideApp: (AppInfo) -> Unit,
    onDisableAppShortcut: (StaticShortcut) -> Unit,
    onPinApp: (AppInfo) -> Unit,
    onUnpinApp: (AppInfo) -> Unit,
    onNicknameClick: (AppInfo) -> Unit,
    onTriggerClick: (AppInfo) -> Unit,
    onOpenInSplitScreen: (AppInfo) -> Unit,
    getAppNickname: (String) -> String?,
    getAppTrigger: (String) -> ResultTrigger?,
    appIconSizeStep: Int,
    iconPackPackage: String?,
    appIconShape: AppIconShape,
    notificationDotsEnabled: Boolean,
    notificationCountsEnabled: Boolean,
    hasUsagePermission: Boolean,
) {
    if (apps.isEmpty()) return
    val notificationBadges = rememberNotificationBadges(notificationDotsEnabled, notificationCountsEnabled)
    val sortedApps = remember(apps) { apps.sortedForAllApps() }
    val shortcutsByPackage =
        remember(appShortcuts, disabledAppShortcutIds) {
            appShortcuts.enabledByPackage(disabledAppShortcutIds)
        }
    val folderIdByMemberKey =
        remember(appFolders, allApps, appShortcuts, disabledAppShortcutIds) {
            resolveAppFolders(appFolders, allApps, appShortcuts, disabledAppShortcutIds)
                .flatMap { folder -> folder.members.map { it.memberKey to folder.id } }
                .toMap()
        }
    // Apps inside a folder are unpinned from the grid but still count as pinned.
    val drawerPinnedPackageNames =
        remember(pinnedPackageNames, folderIdByMemberKey, allApps) {
            val appsByMemberKey = allApps.associateBy { appFolderMemberKey(it) }
            pinnedPackageNames +
                folderIdByMemberKey.keys.mapNotNull { appsByMemberKey[it]?.launchCountKey() }
        }
    val unpinFromFolder: (AppInfo) -> Boolean = { app ->
        val memberKey = appFolderMemberKey(app)
        val folderId = folderIdByMemberKey[memberKey]
        if (folderId != null && onUnpinFromFolder != null) {
            onUnpinFromFolder(folderId, memberKey, pinnedAppGridOrder)
            true
        } else {
            false
        }
    }
    AllAppsDrawer(
        title = stringResource(R.string.settings_app_shortcuts_filter_all_apps),
        apps = sortedApps,
        onDismiss = onDismiss,
        onAppClick = onAppClick,
        onAppShortcutClick = onAppShortcutClick,
        onAppInfoClick = onAppInfoClick,
        onUninstallClick = onUninstallClick,
        onHideApp = { app ->
            unpinFromFolder(app)
            onHideApp(app)
        },
        onDisableAppShortcut = onDisableAppShortcut,
        onPinApp = onPinApp,
        onUnpinApp = { app -> if (!unpinFromFolder(app)) onUnpinApp(app) },
        onNicknameClick = onNicknameClick,
        onTriggerClick = onTriggerClick,
        onOpenInSplitScreen = onOpenInSplitScreen,
        getAppNickname = getAppNickname,
        getAppTrigger = getAppTrigger,
        pinnedPackageNames = drawerPinnedPackageNames,
        shortcutsByPackage = shortcutsByPackage,
        appIconSizeStep = appIconSizeStep,
        iconPackPackage = iconPackPackage,
        appIconShape = appIconShape,
        notificationBadges = notificationBadges,
        hasUsagePermission = hasUsagePermission,
    )
}
