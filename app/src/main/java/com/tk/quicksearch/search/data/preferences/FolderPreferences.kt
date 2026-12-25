package com.tk.quicksearch.search.data.preferences

import android.content.Context
import com.tk.quicksearch.search.folders.AppFolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    /** Reuses the last parsed value while the stored text is unchanged, as search reads this per query. */
    private fun getFolders(key: String): List<AppFolder> =
        synchronized(parsedFolders) {
            val stored = prefs.getString(key, null)
            val cached = parsedFolders[key]
            if (cached != null && cached.first == stored) return cached.second
            parseFolders(stored).also { remember(key, stored, it) }
        }

    private fun parseFolders(stored: String?): List<AppFolder> {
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
    ) = synchronized(parsedFolders) {
        val stored = if (folders.isEmpty()) null else encodeFolders(folders)
        if (stored == null) {
            prefs.edit().remove(key).apply()
        } else {
            prefs.edit().putString(key, stored).apply()
        }
        remember(key, stored, folders)
    }

    private fun encodeFolders(folders: List<AppFolder>): String {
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
        return jsonArray.toString()
    }

    private fun remember(
        key: String,
        stored: String?,
        folders: List<AppFolder>,
    ) {
        parsedFolders[key] = stored to folders
        if (key == BasePreferences.KEY_ALL_APPS_FOLDERS) _allAppsFolders.value = folders
    }

    companion object {
        /** Stored text and parsed folders by preference key; also the lock for reads and writes. */
        private val parsedFolders = HashMap<String, Pair<String?, List<AppFolder>>>()

        private val _allAppsFolders = MutableStateFlow<List<AppFolder>>(emptyList())

        /**
         * The All Apps drawer's folders as last read or saved by any instance. Search reads them
         * before it can return one, so every folder in its results is already here.
         */
        val allAppsFolders: StateFlow<List<AppFolder>> = _allAppsFolders.asStateFlow()

        private const val KEY_ID = "id"
        private const val KEY_NAME = "name"
        private const val KEY_MEMBERS = "members"
        private const val KEY_COLOR = "color"
        private const val KEY_IN_WIDGETS_PANEL = "inWidgetsPanel"
    }
}
