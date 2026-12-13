package com.tk.quicksearch.search.folders

// Folder list changes shared by the Pinned tab (FolderManager) and the All Apps drawer. Each
// returns the receiver unchanged when the folder or member isn't there.

/** Adds [folder], taking its members out of any other folder. */
internal fun List<AppFolder>.withNewFolder(folder: AppFolder): List<AppFolder> =
    map { it.withoutMembers(folder.memberKeys) } + folder

/** Appends [memberKey] to the end of the folder, taking it out of any other folder. */
internal fun List<AppFolder>.withMemberAdded(
    folderId: String,
    memberKey: String,
): List<AppFolder> {
    if (none { it.id == folderId }) return this
    return map { folder ->
        if (folder.id == folderId) {
            folder.copy(memberKeys = (folder.memberKeys - memberKey) + memberKey)
        } else {
            folder.withoutMembers(listOf(memberKey))
        }
    }
}

/** Takes [memberKey] out of the folder, dropping the folder if fewer than two members remain. */
internal fun List<AppFolder>.withMemberRemoved(
    folderId: String,
    memberKey: String,
): List<AppFolder> =
    mapNotNull { folder ->
        if (folder.id != folderId || memberKey !in folder.memberKeys) {
            folder
        } else {
            folder
                .copy(memberKeys = folder.memberKeys - memberKey)
                .takeIf { it.memberKeys.size >= MIN_APP_FOLDER_MEMBER_COUNT }
        }
    }

/** See [reorderedFolderMembers]. */
internal fun List<AppFolder>.withMembersReordered(
    folderId: String,
    memberKeys: List<String>,
): List<AppFolder> =
    withFolderChanged(folderId) { it.copy(memberKeys = reorderedFolderMembers(it.memberKeys, memberKeys)) }

internal fun List<AppFolder>.withFolderRenamed(
    folderId: String,
    name: String,
): List<AppFolder> = withFolderChanged(folderId) { it.copy(name = name.trim()) }

internal fun List<AppFolder>.withFolderColor(
    folderId: String,
    color: Int?,
): List<AppFolder> = withFolderChanged(folderId) { it.copy(color = color) }

internal fun List<AppFolder>.withoutFolder(folderId: String): List<AppFolder> =
    filterNot { it.id == folderId }

private fun List<AppFolder>.withFolderChanged(
    folderId: String,
    change: (AppFolder) -> AppFolder,
): List<AppFolder> = map { if (it.id == folderId) change(it) else it }

private fun AppFolder.withoutMembers(keys: List<String>): AppFolder =
    if (memberKeys.none { it in keys }) this else copy(memberKeys = memberKeys - keys.toSet())
