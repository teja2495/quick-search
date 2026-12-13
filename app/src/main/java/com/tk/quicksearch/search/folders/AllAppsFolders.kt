package com.tk.quicksearch.search.folders

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.UUID

/**
 * The All Apps drawer's own folders, kept apart from the Pinned tab's: grouping apps here doesn't
 * pin, unpin or move anything on Home. The drawer is sorted, so there is no grid order to keep and
 * [actions] ignore the order keys they are given. [save] persists each change.
 */
@Stable
internal class AllAppsFoldersState(
    private val save: (List<AppFolder>) -> Unit,
) {
    var folders by mutableStateOf(emptyList<AppFolder>())
        private set

    val actions =
        AppGridFolderActions(
            onCreateFolder = { targetKey, draggedKey, _ -> createFolder(targetKey, draggedKey) },
            onAddToFolder = { folderId, draggedKey, _ ->
                gridKeyToMemberKey(draggedKey)?.let { member ->
                    update(folders.withMemberAdded(folderId, member))
                }
            },
            onRemoveFromFolder = { folderId, member, _ -> update(folders.withMemberRemoved(folderId, member)) },
            onUnpinFromFolder = { folderId, member, _ -> update(folders.withMemberRemoved(folderId, member)) },
            onReorderFolder = { folderId, members -> update(folders.withMembersReordered(folderId, members)) },
            onRenameFolder = { folderId, name -> update(folders.withFolderRenamed(folderId, name)) },
            onSetFolderColor = { folderId, color -> update(folders.withFolderColor(folderId, color)) },
            onDeleteFolder = { folderId, _ -> update(folders.withoutFolder(folderId)) },
        )

    /** Shows [stored] folders without saving them back. */
    fun load(stored: List<AppFolder>) {
        folders = stored
    }

    private fun createFolder(
        targetKey: String,
        draggedKey: String,
    ) {
        if (targetKey == draggedKey) return
        val members = listOf(targetKey, draggedKey).mapNotNull(::gridKeyToMemberKey)
        if (members.size < MIN_APP_FOLDER_MEMBER_COUNT) return
        update(folders.withNewFolder(AppFolder(id = UUID.randomUUID().toString(), memberKeys = members)))
    }

    private fun update(updated: List<AppFolder>) {
        if (updated == folders) return
        folders = updated
        save(updated)
    }
}
