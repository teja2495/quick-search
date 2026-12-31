package com.tk.quicksearch.routines

import android.content.Context
import android.location.Geocoder
import android.os.Parcelable
import com.tk.quicksearch.tools.quickAnswer.trackCancellation
import com.tk.quicksearch.tools.quickAnswer.withCancellableHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

/** A place found by address or name. [name] is empty when the match is a plain address. */
@Parcelize
internal data class PlaceMatch(
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
) : Parcelable

/**
 * Finds places by address, business name, or pasted coordinates. Text goes to Photon, a free
 * OpenStreetMap search that needs no key, then to Android's own geocoder. Only the typed text is
 * sent to Photon, never where the user is.
 */
internal object PlaceLookup {
    private const val PHOTON_URL = "https://photon.komoot.io/api/"
    private const val MAX_MATCHES = 5
    private const val TIMEOUT_MS = 10_000

    /** Empty when nothing matches; a failure when no service could be reached. */
    suspend fun search(
        context: Context,
        query: String,
    ): Result<List<PlaceMatch>> {
        val text = query.trim()
        parseCoordinates(text)?.let { return Result.success(listOf(it)) }
        return withCancellableHttp {
            val photon = photonMatches(text)
            ensureActive()
            if (!photon.getOrNull().isNullOrEmpty()) return@withCancellableHttp photon
            val device = deviceMatches(context, text)
            ensureActive()
            if (device.isSuccess) device else photon
        }
    }

    /** The street address at an exact spot, from Android's geocoder; its coordinates when there is none. */
    suspend fun addressAt(
        context: Context,
        latitude: Double,
        longitude: Double,
    ): PlaceMatch =
        withContext(Dispatchers.IO) {
            // The callback version needs Android 13; this one is fine off the main thread.
            @Suppress("DEPRECATION")
            val addresses =
                runCatching {
                    check(Geocoder.isPresent()) { "No geocoder" }
                    Geocoder(context, Locale.getDefault()).getFromLocation(latitude, longitude, MAX_MATCHES)
                }.getOrNull().orEmpty()
            // The first answer can be a whole town, so prefer one with a street.
            val best =
                addresses.firstOrNull { it.thoroughfare != null && it.subThoroughfare != null }
                    ?: addresses.firstOrNull { it.thoroughfare != null }
                    ?: addresses.firstOrNull()
            addressMatch(best?.getAddressLine(0), best?.thoroughfare, best?.subThoroughfare, latitude, longitude)
        }

    private fun CoroutineScope.photonMatches(text: String): Result<List<PlaceMatch>> =
        runCatching {
            val url = "$PHOTON_URL?limit=$MAX_MATCHES&q=${URLEncoder.encode(text, "UTF-8")}"
            val connection = (URL(url).openConnection() as HttpURLConnection).trackCancellation()
            try {
                connection.connectTimeout = TIMEOUT_MS
                connection.readTimeout = TIMEOUT_MS
                connection.setRequestProperty("Accept", "application/json")
                connection.setRequestProperty("User-Agent", "QuickSearch/1.0")
                ensureActive()
                check(connection.responseCode in 200..299) { "HTTP ${connection.responseCode}" }
                parsePhotonMatches(connection.inputStream.bufferedReader().use { it.readText() })
            } finally {
                connection.disconnect()
            }
        }

    // The callback version needs Android 13; this one is fine off the main thread.
    @Suppress("DEPRECATION")
    private fun deviceMatches(
        context: Context,
        text: String,
    ): Result<List<PlaceMatch>> =
        runCatching {
            check(Geocoder.isPresent()) { "No geocoder" }
            Geocoder(context, Locale.getDefault())
                .getFromLocationName(text, MAX_MATCHES)
                .orEmpty()
                .map { PlaceMatch("", it.getAddressLine(0).orEmpty().ifBlank { text }, it.latitude, it.longitude) }
        }
}

/**
 * Names a spot after its street ("12 Main St"), with the rest of [line] as the address. Without a
 * street, the name is the coordinates, as a town alone wouldn't say where in it the spot is.
 */
internal fun addressMatch(
    line: String?,
    street: String?,
    number: String?,
    latitude: Double,
    longitude: Double,
): PlaceMatch {
    val full = line.orEmpty().trim()
    val streetStart = if (street.isNullOrBlank()) -1 else full.indexOf(street)
    if (streetStart < 0) {
        val coordinates = String.format(Locale.US, "%.5f, %.5f", latitude, longitude)
        return PlaceMatch(coordinates, full.ifEmpty { coordinates }, latitude, longitude)
    }
    var end = streetStart + street.orEmpty().length
    // Some countries write the number after the street, and some after a comma ("Via Roma, 5").
    if (!number.isNullOrBlank() && full.startsWith(", $number", end)) end += number.length + 2
    end = full.indexOf(',', end).takeIf { it >= 0 } ?: full.length
    val name = full.substring(0, end)
    return PlaceMatch(name, full.substring(end).trimStart(',', ' ').ifEmpty { name }, latitude, longitude)
}

private val CoordinatesPattern = Regex("""^\(?\s*([+-]?\d{1,2}(?:\.\d+)?)\s*[,;\s]\s*([+-]?\d{1,3}(?:\.\d+)?)\s*\)?$""")

/** Reads "30.2672, -97.7431", as copied from a map app. Null for anything else. */
internal fun parseCoordinates(text: String): PlaceMatch? {
    val (latitudeText, longitudeText) = CoordinatesPattern.find(text.trim())?.destructured ?: return null
    // Whole numbers are more likely a street or a postcode.
    if ('.' !in latitudeText || '.' !in longitudeText) return null
    val latitude = latitudeText.toDouble().takeIf { it in -90.0..90.0 } ?: return null
    val longitude = longitudeText.toDouble().takeIf { it in -180.0..180.0 } ?: return null
    return PlaceMatch("", "$latitude, $longitude", latitude, longitude)
}

/** Photon answers in GeoJSON, whose coordinates are longitude first. */
internal fun parsePhotonMatches(body: String): List<PlaceMatch> {
    val features = JSONObject(body).getJSONArray("features")
    return (0 until features.length())
        .mapNotNull { index ->
            runCatching {
                val feature = features.getJSONObject(index)
                val coordinates = feature.getJSONObject("geometry").getJSONArray("coordinates")
                val properties = feature.getJSONObject("properties")

                fun text(key: String) = properties.optString(key).trim()
                val name = text("name")
                val street =
                    listOf(text("housenumber"), text("street"))
                        .filter { it.isNotEmpty() }
                        .joinToString(" ")
                val address =
                    listOf(street, text("city"), listOf(text("state"), text("postcode")).filter { it.isNotEmpty() }.joinToString(" "), text("country"))
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .joinToString(", ")
                PlaceMatch(name, address.ifEmpty { name }, coordinates.getDouble(1), coordinates.getDouble(0))
            }.getOrNull()
        }.filter { it.address.isNotEmpty() }
        .distinct()
}
