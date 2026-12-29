package com.tk.quicksearch.locationItems

import android.content.Context
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/** Saved locations and their items. They stay on this device: [PREFS_NAME] is left out of every backup. */
internal class LocationItemsRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun all(): List<SavedLocation> = synchronized(lock) { decodeSavedLocations(prefs.getString(KEY_LOCATIONS, null)) }

    /** Stores a new location and returns it with its id. */
    fun add(
        name: String,
        address: String,
        area: LocationArea,
    ): SavedLocation =
        synchronized(lock) {
            val locations = all()
            val stored = SavedLocation((locations.maxOfOrNull { it.id } ?: 0) + 1, name, address, area)
            write(locations + stored)
            stored
        }

    fun update(
        id: Int,
        transform: (SavedLocation) -> SavedLocation,
    ) = synchronized(lock) { write(all().map { if (it.id == id) transform(it) else it }) }

    fun delete(id: Int) = synchronized(lock) { write(all().filterNot { it.id == id }) }

    /** Adds [item] unless the location already has it. */
    fun addItem(
        id: Int,
        item: CustomWidgetButtonAction,
    ) = update(id) { if (item in it.items) it else it.copy(items = it.items + item) }

    fun removeItem(
        id: Int,
        item: CustomWidgetButtonAction,
    ) = update(id) { it.copy(items = it.items - item) }

    private fun write(locations: List<SavedLocation>) {
        prefs.edit().putString(KEY_LOCATIONS, encodeSavedLocations(locations)).apply()
        changeCount.update { it + 1 }
    }

    companion object {
        const val PREFS_NAME = "location_items"
        private const val KEY_LOCATIONS = "locations"
        private val lock = Any()
        private val changeCount = MutableStateFlow(0)
        val changes: StateFlow<Int> = changeCount.asStateFlow()
    }
}

internal fun encodeSavedLocations(locations: List<SavedLocation>): String =
    JSONArray()
        .apply {
            locations.forEach { location ->
                put(
                    JSONObject()
                        .put("id", location.id)
                        .put("name", location.name)
                        .put("address", location.address)
                        .put("latitude", location.area.latitude)
                        .put("longitude", location.area.longitude)
                        .put("radius", location.area.radiusMeters)
                        .put("items", JSONArray().apply { location.items.forEach { put(it.toJson()) } }),
                )
            }
        }.toString()

/** Skips entries it can't read, so one bad entry doesn't lose the rest. */
internal fun decodeSavedLocations(raw: String?): List<SavedLocation> {
    val array = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        runCatching {
            val json = array.getJSONObject(index)
            val items = json.optJSONArray("items") ?: JSONArray()
            SavedLocation(
                id = json.getInt("id"),
                name = json.getString("name"),
                address = json.optString("address"),
                area =
                    LocationArea(
                        latitude = json.getDouble("latitude"),
                        longitude = json.getDouble("longitude"),
                        radiusMeters = json.optInt("radius", LocationArea.DEFAULT_RADIUS_METERS),
                    ),
                items = (0 until items.length()).mapNotNull { CustomWidgetButtonAction.fromJson(items.optString(it)) },
            )
        }.getOrNull()
    }
}
