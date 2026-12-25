package com.tk.quicksearch.search.folders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.tk.quicksearch.search.apps.AppFolderPopup
import com.tk.quicksearch.search.apps.AppGridEntry
import com.tk.quicksearch.search.apps.enabledByPackage
import com.tk.quicksearch.search.apps.notificationDots.rememberNotificationBadges
import com.tk.quicksearch.search.apps.orderedPinnedGridEntries
import com.tk.quicksearch.search.core.SearchUiState
import com.tk.quicksearch.search.data.preferences.FolderPreferences
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.search.searchScreen.AppsSectionParams

/**
 * Turns the folder entries in the app results back into folders for the grid, and owns the popup
 * they open. Pinned and All Apps folders are kept apart, as their changes are saved differently.
 */
@Stable
internal class FolderSearchHost {
    /** Folders by grid key. */
    var folders by mutableStateOf<Map<String, ResolvedAppFolder>>(emptyMap())
        internal set

    var openFolderId by mutableStateOf<String?>(null)
        private set

    internal var pinnedActions: AppGridFolderActions? = null
    internal var allAppsActions: AppGridFolderActions? = null
    internal var pinnedIds: Set<String> = emptySet()
    internal var pinnedOrderKeys: () -> List<String> = { emptyList() }

    fun open(folderId: String) {
        openFolderId = folderId
    }

    fun close() {
        openFolderId = null
    }

    /** Only Pinned folders have a place in the Widgets panel. */
    fun canMoveToWidgetsPanel(folder: ResolvedAppFolder): Boolean = folder.id in pinnedIds

    fun moveToWidgetsPanel(folder: ResolvedAppFolder) {
        pinnedActions?.onMoveFolderToWidgetsPanel?.invoke(folder.id, pinnedOrderKeys())
    }

    fun delete(folder: ResolvedAppFolder) {
        if (folder.id in pinnedIds) {
            pinnedActions?.onDeleteFolder?.invoke(folder.id, pinnedOrderKeys())
        } else {
            allAppsActions?.onDeleteFolder?.invoke(folder.id, emptyList())
        }
    }

    /** The grid entries for app results, leaving out folders that are no longer there. */
    fun gridEntries(results: List<AppInfo>): List<AppGridEntry> =
        results.mapNotNull { result ->
            if (result.isFolderResult()) {
                folders[result.packageName]?.let { AppGridEntry.Folder(it) }
            } else {
                AppGridEntry.App(result)
            }
        }
}

internal val LocalFolderSearchHost = staticCompositionLocalOf { FolderSearchHost() }

@Composable
internal fun rememberFolderSearchHost(): FolderSearchHost = remember { FolderSearchHost() }

/** Opens the folder when a folder result is clicked or submitted, and the app otherwise. */
@Composable
internal fun FolderSearchHost.rememberOpenAppOrFolder(onAppClick: (AppInfo) -> Unit): (AppInfo) -> Unit =
    remember(this, onAppClick) {
        { app ->
            val folderId = folderIdFromGridKey(app.packageName)
            if (folderId == null) onAppClick(app) else open(folderId)
        }
    }

/** Keeps [host]'s folders current while searching, and shows the one opened from the results. */
@Composable
internal fun FolderSearchResultsPopup(
    host: FolderSearchHost,
    state: SearchUiState,
    params: AppsSectionParams?,
    onAppClick: (AppInfo) -> Unit,
) {
    val actions = params?.appFolderActions
    if (params == null || actions == null) return
    val isSearching = params.isSearching
    val storedAllAppsFolders by FolderPreferences.allAppsFolders.collectAsState()
    val pinnedFolders =
        remember(isSearching, state.appFolders, state.allApps, state.allAppShortcuts, state.disabledAppShortcutIds) {
            if (!isSearching) {
                emptyList()
            } else {
                resolveAppFolders(
                    state.appFolders.homeFolders(),
                    state.allApps,
                    state.allAppShortcuts,
                    state.disabledAppShortcutIds,
                )
            }
        }
    val allAppsFolders =
        remember(isSearching, storedAllAppsFolders, params.allAppsDrawerApps) {
            if (!isSearching) {
                emptyList()
            } else {
                resolveAppFolders(storedAllAppsFolders, params.allAppsDrawerApps, emptyList(), emptySet())
            }
        }
    val saveAllAppsFolders by rememberUpdatedState(actions.onSaveAllAppsFolders)
    val allAppsState = remember { AllAppsFoldersState(save = { saveAllAppsFolders?.invoke(it) }) }
    val pinnedOrderKeys: () -> List<String> = {
        orderedPinnedGridEntries(
            pinnedApps = state.pinnedApps,
            pinnedShortcuts = if (state.pinnedAppShortcutsInAppGrid) state.pinnedAppShortcuts else emptyList(),
            folders =
                resolveAppFolders(
                    state.appFolders.homeFolders(),
                    state.allApps,
                    state.allAppShortcuts,
                    state.disabledAppShortcutIds,
                ),
            gridOrder = state.pinnedAppGridOrder,
        ).map { it.key }
    }
    LaunchedEffect(storedAllAppsFolders) { allAppsState.load(storedAllAppsFolders) }
    LaunchedEffect(isSearching) { if (!isSearching) host.close() }
    val foldersByKey =
        remember(pinnedFolders, allAppsFolders) {
            (pinnedFolders + allAppsFolders).associateBy { it.folder.gridKey }
        }
    SideEffect {
        if (host.folders != foldersByKey) host.folders = foldersByKey
        host.pinnedIds = pinnedFolders.mapTo(HashSet()) { it.id }
        host.pinnedActions = actions
        host.allAppsActions = allAppsState.actions
        host.pinnedOrderKeys = pinnedOrderKeys
    }

    val openFolderId = host.openFolderId ?: return
    val isPinnedFolder = pinnedFolders.any { it.id == openFolderId }
    val pinnedFolderIdByMember =
        remember(pinnedFolders) {
            pinnedFolders.flatMap { folder -> folder.members.map { it.memberKey to folder.id } }.toMap()
        }
    // Apps inside a Pinned folder have no tile of their own but still count as pinned.
    val pinnedPackageNames =
        remember(params.pinnedPackageNames, pinnedFolders) {
            params.pinnedPackageNames +
                pinnedFolders.flatMap { folder ->
                    folder.members.mapNotNull { (it as? AppFolderMember.App)?.app?.launchCountKey() }
                }
        }
    AppFolderPopup(
        openFolderId = openFolderId,
        folders = if (isPinnedFolder) pinnedFolders else allAppsFolders,
        actions = if (isPinnedFolder) actions else allAppsState.actions,
        orderKeys = pinnedOrderKeys,
        onClose = host::close,
        onAppClick = onAppClick,
        onAppShortcutClick = params.onAppShortcutClick,
        onAppInfoClick = params.onAppInfoClick,
        onUninstallClick = params.onUninstallClick,
        onHideApp = params.onHideApp,
        onDisableAppShortcut = params.onDisableAppShortcut,
        onPinApp = params.onPinApp,
        onUnpinApp = { app ->
            val memberKey = appFolderMemberKey(app)
            val pinnedFolderId = pinnedFolderIdByMember[memberKey]
            if (pinnedFolderId != null) {
                actions.onUnpinFromFolder(pinnedFolderId, memberKey, pinnedOrderKeys())
            } else {
                params.onUnpinApp(app)
            }
        },
        onNicknameClick = params.onNicknameClick,
        onTriggerClick = params.onTriggerClick,
        onOpenInSplitScreen = params.onOpenInSplitScreen,
        getAppNickname = params.getAppNickname,
        getAppTrigger = params.getAppTrigger,
        pinnedPackageNames = pinnedPackageNames,
        shortcutsByPackage =
            remember(params.appShortcuts, params.disabledAppShortcutIds) {
                params.appShortcuts.enabledByPackage(params.disabledAppShortcutIds)
            },
        shortcutActions = params.pinnedGridShortcutActions.takeIf { isPinnedFolder },
        phoneColumnOverride = params.phoneColumnOverride,
        appIconSizeStep = params.appIconSizeStep,
        iconPackPackage = params.iconPackPackage,
        appIconShape = params.appIconShape,
        themedIconsEnabled = params.themedIconsEnabled,
        notificationBadges =
            rememberNotificationBadges(params.notificationDotsEnabled, params.notificationCountsEnabled),
    )
}
