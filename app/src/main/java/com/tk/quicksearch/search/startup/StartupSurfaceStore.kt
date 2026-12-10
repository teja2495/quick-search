package com.tk.quicksearch.search.startup

import android.content.Context

class StartupSurfaceStore(
    context: Context,
) {
    private val prefs =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Volatile
    private var lastSavedJson: String? = null

    @Volatile
    private var lastSavedTimestamp: Long? = null

    fun loadSnapshot(): StartupSurfaceSnapshot? {
        val json = prefs.getString(KEY_SNAPSHOT_JSON, null)
        val snapshot = StartupSurfaceSnapshotJson.fromJson(json)
        lastSavedJson = json
        lastSavedTimestamp = snapshot?.createdAtMillis
        return snapshot
    }

    @Synchronized
    fun saveSnapshot(snapshot: StartupSurfaceSnapshot) {
        val previousJson = lastSavedJson ?: prefs.getString(KEY_SNAPSHOT_JSON, null)
        val previousTimestamp =
            lastSavedTimestamp ?: StartupSurfaceSnapshotJson.fromJson(previousJson)?.createdAtMillis
        val comparable = snapshot.copy(createdAtMillis = previousTimestamp ?: snapshot.createdAtMillis)
        val comparableJson = StartupSurfaceSnapshotJson.toJson(comparable)
        if (comparableJson == previousJson) {
            lastSavedJson = previousJson
            lastSavedTimestamp = previousTimestamp
            return
        }
        val finalJson =
            if (comparable.createdAtMillis == snapshot.createdAtMillis) {
                comparableJson
            } else {
                StartupSurfaceSnapshotJson.toJson(snapshot)
            }
        lastSavedJson = finalJson
        lastSavedTimestamp = snapshot.createdAtMillis
        prefs.edit().putString(KEY_SNAPSHOT_JSON, finalJson).apply()
    }

    @Synchronized
    fun clear() {
        lastSavedJson = null
        lastSavedTimestamp = null
        prefs.edit().remove(KEY_SNAPSHOT_JSON).apply()
    }

    companion object {
        private const val PREFS_NAME = "startup_surface_store"
        private const val KEY_SNAPSHOT_JSON = "startup_surface_snapshot_json"
    }
}
