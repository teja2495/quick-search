package com.tk.quicksearch.search.apps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.search.apps.notificationDots.NotificationBadges
import com.tk.quicksearch.search.data.appShortcutRepository.StaticShortcut
import com.tk.quicksearch.search.data.preferences.ResultTrigger
import com.tk.quicksearch.search.folders.AppFolderMember
import com.tk.quicksearch.search.folders.AppGridFolderActions
import com.tk.quicksearch.search.folders.FolderContentsPopup
import com.tk.quicksearch.search.folders.ResolvedAppFolder
import com.tk.quicksearch.search.folders.appFolderMemberKey
import com.tk.quicksearch.search.models.AppInfo

/**
 * The opened folder of the Pinned tab or the All Apps drawer, shown while [openFolderId] is one of
 * [folders]. Members can be reordered by dragging, or taken out by dropping them on the popup's
 * remove zone; the popup stays open unless that dissolves the folder. [orderKeys] is the order of
 * the grid the folder is in, passed along to [actions].
 */
@Composable
internal fun AppFolderPopup(
        openFolderId: String?,
        folders: List<ResolvedAppFolder>,
        actions: AppGridFolderActions,
        orderKeys: () -> List<String>,
        onClose: () -> Unit,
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
        pinnedPackageNames: Set<String>,
        shortcutsByPackage: Map<String, List<StaticShortcut>>,
        shortcutActions: AppGridShortcutActions?,
        appColumns: AppColumns,
        appIconSizeStep: Int,
        iconPackPackage: String?,
        appIconShape: AppIconShape,
        themedIconsEnabled: Boolean,
        notificationBadges: NotificationBadges,
) {
    val openFolder = openFolderId?.let { id -> folders.firstOrNull { it.id == id } }
    LaunchedEffect(openFolder == null) {
        // Closed for good once the folder is gone, e.g. after its last item is removed.
        if (openFolder == null) onClose()
    }
    if (openFolder == null) return
    FolderContentsPopup(
            folder = openFolder,
            actions = actions,
            onDismiss = onClose,
    ) { removeZone, dismiss ->
        val memberEntries =
                remember(openFolder.members) {
                    openFolder.members.map { member ->
                        when (member) {
                            is AppFolderMember.App -> AppGridEntry.App(member.app)
                            is AppFolderMember.Shortcut -> AppGridEntry.Shortcut(member.shortcut)
                        }
                    }
                }
        AppGrid(
                entries = memberEntries,
                shortcutActions =
                        shortcutActions?.copy(
                                onTogglePin = { shortcut ->
                                    actions.onUnpinFromFolder(
                                            openFolder.id,
                                            appFolderMemberKey(shortcut),
                                            orderKeys(),
                                    )
                                },
                        ),
                isSearching = false,
                onAppClick = { app ->
                    dismiss()
                    onAppClick(app)
                },
                onAppShortcutClick = { shortcut ->
                    dismiss()
                    onAppShortcutClick(shortcut)
                },
                onAppInfoClick = onAppInfoClick,
                onUninstallClick = onUninstallClick,
                onHideApp = onHideApp,
                onDisableAppShortcut = onDisableAppShortcut,
                onPinApp = onPinApp,
                onUnpinApp = onUnpinApp,
                onReorderPinnedEntries = { entries ->
                    actions.onReorderFolder(openFolder.id, entries.mapNotNull { it.folderMemberKey() })
                },
                onNicknameClick = onNicknameClick,
                onTriggerClick = onTriggerClick,
                onOpenInSplitScreen = onOpenInSplitScreen,
                getAppNickname = getAppNickname,
                getAppTrigger = getAppTrigger,
                pinnedPackageNames = pinnedPackageNames,
                shortcutsByPackage = shortcutsByPackage,
                appColumns = appColumns,
                appIconSizeStep = appIconSizeStep,
                iconPackPackage = iconPackPackage,
                showAppLabels = true,
                oneHandedMode = false,
                isOverlayPresentation = false,
                predictedTarget = null,
                suppressTopResultIndicator = true,
                appIconShape = appIconShape,
                themedIconsEnabled = themedIconsEnabled,
                notificationBadges = notificationBadges,
                reorderPinnedApps = true,
                dropTarget =
                        AppGridDropTarget(
                                contains = removeZone::contains,
                                onActiveChange = { removeZone.isActive = it },
                                onHoverChange = { removeZone.isHovered = it },
                                onDrop = { entry ->
                                    entry.folderMemberKey()?.let { memberKey ->
                                        actions.onRemoveFromFolder(openFolder.id, memberKey, orderKeys())
                                    }
                                },
                        ),
        )
    }
}
