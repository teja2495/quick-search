package com.tk.quicksearch.search.data.preferences

import android.content.Context
import com.tk.quicksearch.search.folders.AppFolder
import org.json.JSONArray
import org.json.JSONObject

/**
 * Preferences for the Pinned tab's and the All Apps drawer's app folders, each stored as one JSON array.
 */
class FolderPreferences(
    context: Context,
) : BasePreferences(context) {
    fun getAppFolders(): List<AppFolder> = getFolders(BasePreferences.KEY_APP_FOLDERS)

    fun setAppFolders(folders: List<AppFolder>) = setFolders(BasePreferences.KEY_APP_FOLDERS, folders)

    fun getAllAppsFolders(): List<AppFolder> = getFolders(BasePreferences.KEY_ALL_APPS_FOLDERS)

    fun setAllAppsFolders(folders: List<AppFolder>) =
        setFolders(BasePreferences.KEY_ALL_APPS_FOLDERS, folders)

    private fun getFolders(key: String): List<AppFolder> {
        val stored = prefs.getString(key, null)
        if (stored.isNullOrBlank()) return emptyList()
        val jsonArray = runCatching { JSONArray(stored) }.getOrNull() ?: return emptyList()
        return buildList {
            for (index in 0 until jsonArray.length()) {
                val folderJson = jsonArray.optJSONObject(index) ?: continue
                val id = folderJson.optString(KEY_ID).takeIf(String::isNotBlank) ?: continue
                val membersJson = folderJson.optJSONArray(KEY_MEMBERS) ?: JSONArray()
                val memberKeys =
                    buildList {
                        for (memberIndex in 0 until membersJson.length()) {
                            membersJson.optString(memberIndex).takeIf(String::isNotBlank)?.let(::add)
                        }
                    }.distinct()
                add(
                    AppFolder(
                        id = id,
                        name = folderJson.optString(KEY_NAME),
                        memberKeys = memberKeys,
                        color = if (folderJson.has(KEY_COLOR)) folderJson.optInt(KEY_COLOR) else null,
                        inWidgetsPanel = folderJson.optBoolean(KEY_IN_WIDGETS_PANEL, false),
                    ),
                )
            }
        }.distinctBy { it.id }
    }

    private fun setFolders(
        key: String,
        folders: List<AppFolder>,
    ) {
        if (folders.isEmpty()) {
            prefs.edit().remove(key).apply()
            return
        }
        val jsonArray = JSONArray()
        folders.forEach { folder ->
            jsonArray.put(
                JSONObject()
                    .put(KEY_ID, folder.id)
                    .put(KEY_NAME, folder.name)
                    .put(KEY_MEMBERS, JSONArray(folder.memberKeys))
                    .apply {
                        folder.color?.let { put(KEY_COLOR, it) }
                        if (folder.inWidgetsPanel) put(KEY_IN_WIDGETS_PANEL, true)
                    },
            )
        }
        prefs.edit().putString(key, jsonArray.toString()).apply()
    }

    private companion object {
        const val KEY_ID = "id"
        const val KEY_NAME = "name"
        const val KEY_MEMBERS = "members"
        const val KEY_COLOR = "color"
        const val KEY_IN_WIDGETS_PANEL = "inWidgetsPanel"
    }
}
