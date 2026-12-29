package com.tk.quicksearch.routines

import android.content.Context
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** The user's routines. They can hold places, so [PREFS_NAME] is left out of every backup. */
internal class RoutineRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun all(): List<Routine> = synchronized(lock) { decodeRoutines(prefs.getString(KEY_ROUTINES, null)) }

    fun get(id: Int): Routine? = all().firstOrNull { it.id == id }

    /** Stores a new routine under its own id. */
    fun add(routine: Routine) =
        synchronized(lock) {
            val routines = all()
            write(routines + routine.copy(id = (routines.maxOfOrNull { it.id } ?: 0) + 1))
        }

    /** Replaces the routine with the same id. Does nothing once it has been deleted. */
    fun update(routine: Routine) =
        synchronized(lock) { write(all().map { if (it.id == routine.id) routine else it }) }

    fun delete(id: Int) = synchronized(lock) { write(all().filterNot { it.id == id }) }

    private fun write(routines: List<Routine>) {
        prefs.edit().putString(KEY_ROUTINES, encodeRoutines(routines)).apply()
        changeCount.update { it + 1 }
    }

    companion object {
        const val PREFS_NAME = "routines"
        private const val KEY_ROUTINES = "routines"
        private val lock = Any()
        private val changeCount = MutableStateFlow(0)
        val changes: StateFlow<Int> = changeCount.asStateFlow()
    }
}

internal fun encodeRoutines(routines: List<Routine>): String =
    JSONArray().apply { routines.forEach { put(it.toJson()) } }.toString()

private fun Routine.toJson(): JSONObject =
    JSONObject().also { json ->
        json.put("id", id)
        json.put("name", name)
        time?.let { json.put("start", it.start.toString()).put("end", it.end.toString()) }
        if (days.isNotEmpty()) json.put("days", JSONArray(days.map { it.value }))
        date?.let { json.put("date", it.toString()) }
        place?.let {
            json.put(
                "place",
                JSONObject()
                    .put("label", it.label)
                    .put("latitude", it.area.latitude)
                    .put("longitude", it.area.longitude)
                    .put("radius", it.area.radiusMeters),
            )
        }
        json.put("items", JSONArray(items.map { it.toJson() }))
    }

/** Skips entries it can't read, so one bad entry doesn't lose the rest. */
internal fun decodeRoutines(raw: String?): List<Routine> {
    val array = raw?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptyList()
    return (0 until array.length()).mapNotNull { index -> runCatching { array.getJSONObject(index).toRoutine() }.getOrNull() }
}

private fun JSONObject.toRoutine(): Routine {
    val dayValues = optJSONArray("days") ?: JSONArray()
    val itemValues = optJSONArray("items") ?: JSONArray()
    return Routine(
        id = getInt("id"),
        name = getString("name"),
        time = if (has("start")) RoutineTime(LocalTime.parse(getString("start")), LocalTime.parse(getString("end"))) else null,
        days = (0 until dayValues.length()).mapTo(mutableSetOf()) { DayOfWeek.of(dayValues.getInt(it)) },
        date = if (has("date")) LocalDate.parse(getString("date")) else null,
        place =
            optJSONObject("place")?.let {
                RoutinePlace(
                    label = it.optString("label"),
                    area =
                        LocationArea(
                            latitude = it.getDouble("latitude"),
                            longitude = it.getDouble("longitude"),
                            radiusMeters = it.optInt("radius", LocationArea.DEFAULT_RADIUS_METERS),
                        ),
                )
            },
        items = (0 until itemValues.length()).mapNotNull { CustomWidgetButtonAction.fromJson(itemValues.optString(it)) },
    )
}
