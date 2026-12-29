package com.tk.quicksearch.tools.aiTools

import android.content.Context
import android.util.LruCache
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit
import com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.location.DeviceLocation
import com.tk.quicksearch.shared.permissions.hasLocationPermission
import com.tk.quicksearch.tools.quickAnswer.trackCancellation
import com.tk.quicksearch.tools.quickAnswer.withCancellableHttp
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

// Open-Meteo: free for non-commercial use, no API key, data under CC BY 4.0 (credited on the card).
private const val GEOCODING_URL = "https://geocoding-api.open-meteo.com/v1/search"
private const val FORECAST_URL = "https://api.open-meteo.com/v1/forecast"
private const val CURRENT_VARIABLES =
    "temperature_2m,apparent_temperature,weather_code,wind_speed_10m,wind_gusts_10m,is_day"
private const val HOURLY_VARIABLES =
    "temperature_2m,weather_code,precipitation_probability,wind_gusts_10m,is_day"
private const val DAILY_VARIABLES =
    "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max"
// The current hour plus the 12 ahead, which the outlook and alerts look across.
private const val FORECAST_HOURS = 1 + WEATHER_LOOKAHEAD_HOURS
// Today, tomorrow, and the collapsed "next 7 days".
private const val FORECAST_DAYS = 9
// Matches need two characters; a qualifier retry fetches enough candidates to pick between.
private const val QUALIFIER_RETRY_COUNT = 10
// Open-Meteo refreshes current conditions every 15 minutes. A cached forecast also ends at the
// location's next hour, so the hourly row never shows a past hour as "Now".
private const val FORECAST_CACHE_DURATION_MS = 10 * 60 * 1000L

class WeatherHandler(
    private val context: Context,
    private val userPreferences: UserAppPreferences,
) {
    // Place names never move, so resolved locations are kept for the process lifetime.
    private val geocodeCache = LruCache<String, GeocodedLocation>(32)
    private val forecastCache = LruCache<String, CachedForecast>(8)

    suspend fun getWeather(confirmed: ConfirmedWeatherQuery): Result<WeatherReport> {
        val location =
            confirmed.requestedLocation?.trim().orEmpty().ifBlank { userPreferences.getWeatherLocation() }
        if (location.isBlank()) {
            return Result.failure(
                IllegalStateException(context.getString(R.string.weather_error_location_required)),
            )
        }
        val useCurrentLocation =
            BuildConfig.DEVICE_LOCATION &&
                isCurrentWeatherLocation(location, context.getString(R.string.weather_current_location))
        val language = Locale.getDefault().language.ifBlank { "en" }
        return report {
            if (useCurrentLocation) {
                currentPlace()
            } else {
                geocode(location, language)
                    ?: error(context.getString(R.string.weather_location_not_found, location))
            }
        }
    }

    /** Weather for coordinates from an earlier report, for when the device's position can't be read. */
    suspend fun getWeatherAt(
        locationName: String,
        latitude: Double,
        longitude: Double,
    ): Result<WeatherReport> =
        report {
            GeocodedLocation(
                name = locationName,
                admin1 = "",
                country = "",
                countryCode = "",
                latitude = latitude,
                longitude = longitude,
            )
        }

    /** The forecast for the place [findPlace] returns, or a failure with a message to show. */
    private suspend fun report(findPlace: suspend () -> GeocodedLocation): Result<WeatherReport> {
        val temperatureUnit = userPreferences.getWeatherTemperatureUnit()
        val windSpeedUnit = windSpeedUnitFor(temperatureUnit)
        return withCancellableHttp {
            try {
                val place = findPlace()
                val forecast = forecast(place, temperatureUnit, windSpeedUnit)
                Result.success(
                    WeatherReport(
                        locationName = place.displayName,
                        temperature = forecast.temperature,
                        apparentTemperature = forecast.apparentTemperature,
                        windSpeed = forecast.windSpeed,
                        windGusts = forecast.windGusts,
                        condition = forecast.condition,
                        isDay = forecast.isDay,
                        hours = forecast.hours,
                        days = forecast.days,
                        temperatureUnit = temperatureUnit,
                        windSpeedUnit = windSpeedUnit,
                        utcOffsetSeconds = forecast.utcOffsetSeconds,
                        latitude = place.latitude,
                        longitude = place.longitude,
                    ),
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Result.failure(failure)
            }
        }
    }

    /** Finds the device's position now, so the weather follows it. Throws with a message to show. */
    private suspend fun currentPlace(): GeocodedLocation {
        check(hasLocationPermission(context)) { context.getString(R.string.weather_location_permission_error) }
        val location =
            checkNotNull(DeviceLocation.current(context)) {
                context.getString(R.string.weather_current_location_error)
            }
        val name =
            DeviceLocation.placeName(context, location)
                ?: context.getString(R.string.weather_current_location)
        // About a kilometer: enough for weather without sending the exact position.
        return GeocodedLocation(
            name = name,
            admin1 = "",
            country = "",
            countryCode = "",
            latitude = location.latitude.roundedToHundredths(),
            longitude = location.longitude.roundedToHundredths(),
        )
    }

    /**
     * Searches the full text first, since Open-Meteo matches "Austin, TX" itself. If that finds
     * nothing, it retries the bare name and picks by the qualifier, so near-misses still resolve.
     */
    private suspend fun geocode(location: String, language: String): GeocodedLocation? {
        val cacheKey = "$language|${location.lowercase(Locale.ROOT)}"
        geocodeCache.get(cacheKey)?.let { return it }
        val (name, qualifier) = splitLocationQuery(location)
        if (name.isBlank()) return null
        val direct = searchPlaces(location, language, count = 1)
        val place =
            direct.firstOrNull()
                ?: if (qualifier != null) {
                    pickGeocodedLocation(searchPlaces(name, language, QUALIFIER_RETRY_COUNT), qualifier)
                } else {
                    null
                }
        place?.let { geocodeCache.put(cacheKey, it) }
        return place
    }

    private suspend fun searchPlaces(
        name: String,
        language: String,
        count: Int,
    ): List<GeocodedLocation> {
        val url =
            "$GEOCODING_URL?name=${name.urlEncoded()}&count=$count" +
                "&language=${language.urlEncoded()}&format=json"
        return parseGeocodingResults(get(url))
    }

    private suspend fun forecast(
        place: GeocodedLocation,
        temperatureUnit: WeatherTemperatureUnit,
        windSpeedUnit: WeatherWindSpeedUnit,
    ): ParsedForecast {
        val cacheKey = "${place.latitude},${place.longitude}|${temperatureUnit.name}|${windSpeedUnit.name}"
        forecastCache.get(cacheKey)?.takeIf { it.isFresh() }?.let { return it.forecast }
        val url =
            "$FORECAST_URL?latitude=${place.latitude.coordinate()}&longitude=${place.longitude.coordinate()}" +
                "&current=$CURRENT_VARIABLES&hourly=$HOURLY_VARIABLES&daily=$DAILY_VARIABLES" +
                "&timezone=auto&forecast_hours=$FORECAST_HOURS&forecast_days=$FORECAST_DAYS" +
                "&temperature_unit=${temperatureUnit.openMeteoValue}" +
                "&wind_speed_unit=${windSpeedUnit.openMeteoValue}"
        val forecast = parseOpenMeteoForecast(get(url)) ?: error(unavailableMessage())
        val expiresAt = forecastCacheExpiryMillis(forecast, System.currentTimeMillis())
        forecastCache.put(cacheKey, CachedForecast(expiresAt, forecast))
        return forecast
    }

    /** GETs [url]; any network, TLS, or HTTP failure becomes the generic "unavailable" message. */
    private suspend fun get(url: String): String {
        currentCoroutineContext().ensureActive()
        var connection: HttpURLConnection? = null
        try {
            val body =
                runCatching {
                    connection = (URL(url).openConnection() as HttpURLConnection).trackCancellation().apply {
                        connectTimeout = 10_000
                        readTimeout = 10_000
                        requestMethod = "GET"
                        setRequestProperty("Accept", "application/json")
                    }
                    val active = checkNotNull(connection)
                    check(active.responseCode in 200..299) { "HTTP ${active.responseCode}" }
                    active.inputStream.bufferedReader().use { it.readText() }
                }.getOrNull()
            currentCoroutineContext().ensureActive()
            return body ?: error(unavailableMessage())
        } finally {
            connection?.disconnect()
        }
    }

    private fun unavailableMessage(): String = context.getString(R.string.weather_unavailable)

    private data class CachedForecast(
        val expiresAtMillis: Long,
        val forecast: ParsedForecast,
    ) {
        fun isFresh(): Boolean = System.currentTimeMillis() < expiresAtMillis
    }
}

/** Ten minutes after fetching, or the location's next hour if that comes first. */
internal fun forecastCacheExpiryMillis(forecast: ParsedForecast, fetchedAtMillis: Long): Long =
    minOf(fetchedAtMillis + FORECAST_CACHE_DURATION_MS, forecast.currentHourEndMillis() ?: Long.MAX_VALUE)

/** Settings only offer a temperature unit, so wind follows it: mph with °F, km/h with °C. */
internal fun windSpeedUnitFor(temperatureUnit: WeatherTemperatureUnit): WeatherWindSpeedUnit =
    when (temperatureUnit) {
        WeatherTemperatureUnit.CELSIUS -> WeatherWindSpeedUnit.KILOMETERS_PER_HOUR
        WeatherTemperatureUnit.FAHRENHEIT -> WeatherWindSpeedUnit.MILES_PER_HOUR
    }

private val WeatherTemperatureUnit.openMeteoValue: String
    get() =
        when (this) {
            WeatherTemperatureUnit.CELSIUS -> "celsius"
            WeatherTemperatureUnit.FAHRENHEIT -> "fahrenheit"
        }

private val WeatherWindSpeedUnit.openMeteoValue: String
    get() =
        when (this) {
            WeatherWindSpeedUnit.KILOMETERS_PER_HOUR -> "kmh"
            WeatherWindSpeedUnit.MILES_PER_HOUR -> "mph"
            WeatherWindSpeedUnit.METERS_PER_SECOND -> "ms"
            WeatherWindSpeedUnit.KNOTS -> "kn"
        }

// Fixed-point so a value near zero never prints as "1.2E-4", which the API rejects.
private fun Double.coordinate(): String = String.format(Locale.ROOT, "%.4f", this)

private fun Double.roundedToHundredths(): Double = Math.round(this * 100) / 100.0

private fun String.urlEncoded(): String = URLEncoder.encode(this, "UTF-8").replace("+", "%20")
