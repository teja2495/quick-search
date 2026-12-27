package com.tk.quicksearch.search.apps

import android.content.res.Configuration
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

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
    searchFocusRequester: FocusRequester,
) {
    val controller = LocalAllAppsDrawerController.current
    val isOpen = controller.isOpen && params != null
    // Whether the search screen's keyboard was open when the drawer opened, so closing the drawer
    // brings it back. Opening an app from the drawer clears it.
    var restoreKeyboard by remember { mutableStateOf(false) }
    RestoreHostKeyboardEffect(
        isDrawerOpen = isOpen,
        shouldRestore = { restoreKeyboard },
        onRestored = { restoreKeyboard = false },
        searchFocusRequester = searchFocusRequester,
    )
    if (!isOpen) return
    if (!rememberHostKeyboardClosed(onKeyboardWasOpen = { restoreKeyboard = true })) return
    AppFolderAwareAllAppsDrawer(
        apps = params.allAppsDrawerApps,
        allApps = params.allApps,
        appShortcuts = params.appShortcuts,
        disabledAppShortcutIds = params.disabledAppShortcutIds,
        appFolders = params.appFolders,
        pinnedAppGridOrder = params.pinnedAppGridOrder,
        pinnedPackageNames = params.pinnedPackageNames,
        onUnpinFromFolder = params.appFolderActions?.onUnpinFromFolder,
        onPinFolder = params.appFolderActions?.onPinAllAppsFolder,
        onDismiss = controller::dismiss,
        onAppClick = { app ->
            restoreKeyboard = false
            controller.dismiss()
            params.onAppClick(app)
        },
        onAppShortcutClick = { shortcut ->
            restoreKeyboard = false
            params.onAppShortcutClick(shortcut)
        },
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
 * Once the drawer has closed and the search screen has its window focus back, refocuses the search
 * field and shows the keyboard, if [shouldRestore] says it was open before the drawer opened.
 */
@Composable
private fun RestoreHostKeyboardEffect(
    isDrawerOpen: Boolean,
    shouldRestore: () -> Boolean,
    onRestored: () -> Unit,
    searchFocusRequester: FocusRequester,
) {
    val windowInfo = LocalWindowInfo.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val currentShouldRestore by rememberUpdatedState(shouldRestore)
    val currentOnRestored by rememberUpdatedState(onRestored)
    LaunchedEffect(isDrawerOpen) {
        if (isDrawerOpen || !currentShouldRestore()) return@LaunchedEffect
        currentOnRestored()
        // The keyboard can only be shown once the drawer's window has handed focus back.
        withTimeoutOrNull(RestoreKeyboardFocusTimeoutMillis) {
            snapshotFlow { windowInfo.isWindowFocused }.first { it }
        }
        if (runCatching { searchFocusRequester.requestFocus() }.isSuccess) {
            keyboardController?.show()
        }
    }
}

/** Longest the search screen waits to get its window focus back before restoring the keyboard. */
private const val RestoreKeyboardFocusTimeoutMillis = 1_000L

/**
 * Closes the search screen's keyboard and returns true once it is gone, so the drawer's window only
 * opens after that. A dialog window that takes focus while the search screen's keyboard is still
 * closing takes over the keyboard and cancels the search screen's close animation; the search screen
 * then keeps the keyboard's space until the system catches up, about a second after the drawer
 * closes. Focus is dropped too, so the platform doesn't re-raise the keyboard on its own;
 * [onKeyboardWasOpen] lets the caller bring it back deliberately. With a hardware keyboard the
 * field keeps focus so typing still works.
 */
@Composable
private fun rememberHostKeyboardClosed(onKeyboardWasOpen: () -> Unit): Boolean {
    val hostView = LocalView.current
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val hasHardwareKeyboard =
        LocalConfiguration.current.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    var closed by remember {
        mutableStateOf(
            hasHardwareKeyboard ||
                ViewCompat.getRootWindowInsets(hostView)?.isVisible(WindowInsetsCompat.Type.ime()) != true,
        )
    }
    val wasKeyboardOpen = remember { !closed }
    DisposableEffect(Unit) {
        if (!hasHardwareKeyboard) {
            if (wasKeyboardOpen) onKeyboardWasOpen()
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
        onDispose {}
    }
    if (!closed) {
        LaunchedEffect(Unit) {
            withTimeoutOrNull(HostKeyboardCloseTimeoutMillis) {
                snapshotFlow { ime.getBottom(density) == 0 }.first { it }
            }
            closed = true
        }
    }
    return closed
}

/** Longest the drawer waits for the search screen's keyboard to close before opening anyway. */
private const val HostKeyboardCloseTimeoutMillis = 600L

/**
 * The All Apps list, in a drawer or [asPage], with app folders accounted for: apps inside a folder count as pinned, and
 * hiding or unpinning one takes it out of its folder. Shared by the search screen and [AllAppsPage].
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
    onPinFolder: ((AppFolder) -> Unit)?,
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
    asPage: Boolean = false,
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
        pinnedFolders = appFolders,
        onPinFolder = onPinFolder,
        shortcutsByPackage = shortcutsByPackage,
        appIconSizeStep = appIconSizeStep,
        iconPackPackage = iconPackPackage,
        appIconShape = appIconShape,
        notificationBadges = notificationBadges,
        hasUsagePermission = hasUsagePermission,
        asPage = asPage,
    )
}
