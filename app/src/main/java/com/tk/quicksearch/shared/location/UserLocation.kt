package com.tk.quicksearch.shared.location

import android.content.Context
import com.tk.quicksearch.shared.permissions.hasLocationPermission
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

private const val LOCATION_TIMEOUT_MS = 5_000L

/** Where the user is, in the form AI prompts use. */
internal data class UserLocation(
    val latitude: Double,
    val longitude: Double,
    val placeName: String?,
) {
    /** "Austin, Texas, latitude 30.2672, longitude -97.7431". */
    fun promptText(): String =
        buildString {
            placeName?.let { append(it).append(", ") }
            append(String.format(Locale.US, "latitude %.4f, longitude %.4f", latitude, longitude))
        }

    companion object {
        /** Null without permission or a quick fix, so callers carry on without a location. */
        suspend fun current(context: Context): UserLocation? {
            if (!hasLocationPermission(context)) return null
            return try {
                withTimeoutOrNull(LOCATION_TIMEOUT_MS) { DeviceLocation.current(context) }?.let { location ->
                    UserLocation(
                        latitude = location.latitude,
                        longitude = location.longitude,
                        placeName = withTimeoutOrNull(LOCATION_TIMEOUT_MS) { DeviceLocation.placeName(context, location) },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }
}
