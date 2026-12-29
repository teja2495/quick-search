package com.tk.quicksearch.locationItems

import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A place the user saved, and the search results Home shows At a Glance while they are there. */
internal data class SavedLocation(
    val id: Int,
    val name: String,
    val address: String,
    val area: LocationArea,
    val items: List<CustomWidgetButtonAction> = emptyList(),
)

/** A circle on the map. */
internal data class LocationArea(
    val latitude: Double,
    val longitude: Double,
    val radiusMeters: Int = DEFAULT_RADIUS_METERS,
) {
    /**
     * Whether a position with [accuracyMeters] of uncertainty counts as being here. Arriving needs a
     * reasonably exact fix; leaving needs one that is clearly outside, so rows don't flicker at the edge.
     */
    fun contains(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float,
        wasInside: Boolean,
    ): Boolean {
        val distance = distanceMeters(this.latitude, this.longitude, latitude, longitude)
        if (wasInside) return distance - accuracyMeters <= radiusMeters + max(MIN_EXIT_MARGIN_METERS, radiusMeters / 4.0)
        return accuracyMeters <= max(MAX_ENTRY_ACCURACY_METERS, radiusMeters) &&
            distance <= radiusMeters + min(accuracyMeters, MAX_ENTRY_SLACK_METERS)
    }

    companion object {
        const val DEFAULT_RADIUS_METERS = 200
        val RadiusOptions = listOf(100, DEFAULT_RADIUS_METERS, 500, 1_000)
        private const val MIN_EXIT_MARGIN_METERS = 50.0
        private const val MAX_ENTRY_ACCURACY_METERS = 200
        private const val MAX_ENTRY_SLACK_METERS = 50f
    }
}

private const val EARTH_RADIUS_METERS = 6_371_000.0

internal fun distanceMeters(
    fromLatitude: Double,
    fromLongitude: Double,
    toLatitude: Double,
    toLongitude: Double,
): Double {
    val halfLatitude = Math.toRadians(toLatitude - fromLatitude) / 2
    val halfLongitude = Math.toRadians(toLongitude - fromLongitude) / 2
    val a =
        sin(halfLatitude).pow(2) +
            cos(Math.toRadians(fromLatitude)) * cos(Math.toRadians(toLatitude)) * sin(halfLongitude).pow(2)
    return 2 * EARTH_RADIUS_METERS * asin(min(1.0, sqrt(a)))
}
