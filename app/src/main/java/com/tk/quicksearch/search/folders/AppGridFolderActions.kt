package com.tk.quicksearch.search.folders

/**
 * Folder changes requested from the Pinned tab. `orderKeys` is the Pinned tab's full grid order as
 * displayed when the change was made.
 */
data class AppGridFolderActions(
    val onCreateFolder: (targetKey: String, draggedKey: String, orderKeys: List<String>) -> Unit,
    val onAddToFolder: (folderId: String, draggedKey: String, orderKeys: List<String>) -> Unit,
    val onRemoveFromFolder: (folderId: String, memberKey: String, orderKeys: List<String>) -> Unit,
    /** Takes a member out of the folder and the Pinned tab. */
    val onUnpinFromFolder: (folderId: String, memberKey: String, orderKeys: List<String>) -> Unit,
    val onReorderFolder: (folderId: String, memberKeys: List<String>) -> Unit,
    val onRenameFolder: (folderId: String, name: String) -> Unit,
    val onSetFolderColor: (folderId: String, color: Int?) -> Unit,
    val onDeleteFolder: (folderId: String, orderKeys: List<String>) -> Unit,
    val onMoveFolderToWidgetsPanel: (folderId: String, orderKeys: List<String>) -> Unit = { _, _ -> },
    /** Pins a copy of an All Apps drawer folder to the Pinned tab. */
    val onPinAllAppsFolder: ((AppFolder) -> Unit)? = null,
    /** Saves the All Apps drawer folders after one found by search is changed. */
    val onSaveAllAppsFolders: ((List<AppFolder>) -> Unit)? = null,
)
