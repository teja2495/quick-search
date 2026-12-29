package com.tk.quicksearch.tools.aiTools

import android.content.Context
import androidx.annotation.StringRes
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.WeatherPreferences
import com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit
import com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

/** Conditions grouped from the WMO weather codes Open-Meteo returns. */
enum class WeatherCondition(
    @param:StringRes val labelRes: Int?,
) {
    CLEAR(R.string.weather_condition_clear),
    MAINLY_CLEAR(R.string.weather_condition_mainly_clear),
    PARTLY_CLOUDY(R.string.weather_condition_partly_cloudy),
    OVERCAST(R.string.weather_condition_overcast),
    FOG(R.string.weather_condition_fog),
    DRIZZLE(R.string.weather_condition_drizzle),
    FREEZING_DRIZZLE(R.string.weather_condition_freezing_drizzle),
    LIGHT_RAIN(R.string.weather_condition_light_rain),
    RAIN(R.string.weather_condition_rain),
    HEAVY_RAIN(R.string.weather_condition_heavy_rain),
    FREEZING_RAIN(R.string.weather_condition_freezing_rain),
    LIGHT_SNOW(R.string.weather_condition_light_snow),
    SNOW(R.string.weather_condition_snow),
    HEAVY_SNOW(R.string.weather_condition_heavy_snow),
    SNOW_GRAINS(R.string.weather_condition_light_snow),
    RAIN_SHOWERS(R.string.weather_condition_rain_showers),
    HEAVY_RAIN_SHOWERS(R.string.weather_condition_heavy_rain_showers),
    SNOW_SHOWERS(R.string.weather_condition_snow_showers),
    THUNDERSTORM(R.string.weather_condition_thunderstorm),
    THUNDERSTORM_WITH_HAIL(R.string.weather_condition_thunderstorm_hail),
    UNKNOWN(null),
    ;

    companion object {
        /** Maps a WMO code per the Open-Meteo docs table; unlisted codes become [UNKNOWN]. */
        fun fromWmoCode(code: Int?): WeatherCondition =
            when (code) {
                0 -> CLEAR
                1 -> MAINLY_CLEAR
                2 -> PARTLY_CLOUDY
                3 -> OVERCAST
                45, 48 -> FOG
                51, 53, 55 -> DRIZZLE
                56, 57 -> FREEZING_DRIZZLE
                61 -> LIGHT_RAIN
                63 -> RAIN
                65 -> HEAVY_RAIN
                66, 67 -> FREEZING_RAIN
                71 -> LIGHT_SNOW
                73 -> SNOW
                75 -> HEAVY_SNOW
                77 -> SNOW_GRAINS
                80, 81 -> RAIN_SHOWERS
                82 -> HEAVY_RAIN_SHOWERS
                85, 86 -> SNOW_SHOWERS
                95, 97 -> THUNDERSTORM
                96, 99 -> THUNDERSTORM_WITH_HAIL
                else -> UNKNOWN
            }
    }
}

data class WeatherDay(
    val date: LocalDate,
    val condition: WeatherCondition,
    val maxTemperature: Double?,
    val minTemperature: Double?,
    val precipitationProbabilityPercent: Int?,
)

/** One forecast hour, in the location's own time zone. */
data class WeatherHour(
    val time: LocalDateTime,
    val condition: WeatherCondition,
    val temperature: Double?,
    val precipitationProbabilityPercent: Int?,
    val windGusts: Double?,
    val isDay: Boolean,
)

data class WeatherReport(
    val locationName: String,
    val temperature: Double,
    val apparentTemperature: Double?,
    val windSpeed: Double?,
    val windGusts: Double?,
    val condition: WeatherCondition,
    val isDay: Boolean,
    /** Starts at the current hour; the rest are the hours ahead. */
    val hours: List<WeatherHour>,
    /** Starts with today; the second entry is tomorrow. */
    val days: List<WeatherDay>,
    val temperatureUnit: WeatherTemperatureUnit,
    val windSpeedUnit: WeatherWindSpeedUnit,
    /** The location's offset from UTC, for telling which of [hours] is current later on. */
    val utcOffsetSeconds: Int? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

internal data class GeocodedLocation(
    val name: String,
    val admin1: String,
    val country: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double,
) {
    /** "Austin, Texas, United States", skipping blank or repeated parts ("Berlin, Germany"). */
    val displayName: String
        get() =
            listOf(name, admin1, country)
                .map(String::trim)
                .filter(String::isNotEmpty)
                .distinctBy { it.lowercase(Locale.ROOT) }
                .joinToString(", ")
}

/** Forecast values without the place, which comes from geocoding. */
internal data class ParsedForecast(
    val temperature: Double,
    val apparentTemperature: Double?,
    val windSpeed: Double?,
    val windGusts: Double?,
    val condition: WeatherCondition,
    val isDay: Boolean,
    val hours: List<WeatherHour>,
    val days: List<WeatherDay>,
    /** The location's offset from UTC; hourly times are local to it (India is +5:30, not whole hours). */
    val utcOffsetSeconds: Int? = null,
) {
    /**
     * When the first hourly entry stops being "now": the top of the location's next hour. Null
     * without hourly data or an offset.
     */
    fun currentHourEndMillis(): Long? {
        val offset = utcOffsetSeconds ?: return null
        val firstHour = hours.firstOrNull()?.time ?: return null
        return firstHour.plusHours(1).toEpochSecond(ZoneOffset.ofTotalSeconds(offset)) * 1000
    }
}

/**
 * Splits "Austin, TX" into the name Open-Meteo matches and the state or country that picks
 * between same-named places. Without a comma there is no qualifier.
 */
internal fun splitLocationQuery(query: String): Pair<String, String?> {
    val parts = query.split(',').map(String::trim).filter(String::isNotEmpty)
    return (parts.firstOrNull().orEmpty()) to parts.drop(1).joinToString(", ").ifBlank { null }
}

/** What to show for a saved default location, and what a typed one is matched against. */
internal fun weatherLocationLabel(context: Context, location: String): String =
    if (location == WeatherPreferences.CURRENT_LOCATION) {
        context.getString(R.string.weather_current_location)
    } else {
        location
    }

/**
 * Whether [location], saved or typed, means the device's position. The search bar holds
 * [currentLocationLabel] after the weather alias runs, so that text counts too.
 */
internal fun isCurrentWeatherLocation(location: String, currentLocationLabel: String): Boolean =
    location == WeatherPreferences.CURRENT_LOCATION || location.equals(currentLocationLabel, ignoreCase = true)

/** Returns geocoding matches in API order; an unmatched search has no `results` key. */
internal fun parseGeocodingResults(body: String): List<GeocodedLocation> =
    runCatching {
        val results = JSONObject(body).optJSONArray("results") ?: return@runCatching emptyList()
        (0 until results.length()).mapNotNull { index ->
            val item = results.optJSONObject(index) ?: return@mapNotNull null
            val latitude = item.optFiniteDouble("latitude") ?: return@mapNotNull null
            val longitude = item.optFiniteDouble("longitude") ?: return@mapNotNull null
            val name = item.optString("name").trim().ifEmpty { return@mapNotNull null }
            GeocodedLocation(
                name = name,
                admin1 = item.optString("admin1").trim(),
                country = item.optString("country").trim(),
                countryCode = item.optString("country_code").trim(),
                latitude = latitude,
                longitude = longitude,
            )
        }
    }.getOrDefault(emptyList())

/**
 * Picks the first result whose state, country, or country code matches [qualifier] by prefix,
 * for when Open-Meteo's own exact qualifier match found nothing ("Paris, Fra"). Falls back to
 * the top result, which Open-Meteo ranks by population.
 */
internal fun pickGeocodedLocation(
    results: List<GeocodedLocation>,
    qualifier: String?,
): GeocodedLocation? {
    val wanted = qualifier?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        ?: return results.firstOrNull()
    return results.firstOrNull { result ->
        listOf(result.admin1, result.country, result.countryCode).any { part ->
            val candidate = part.lowercase(Locale.ROOT)
            candidate.isNotEmpty() && (candidate == wanted || candidate.startsWith(wanted))
        }
    } ?: results.firstOrNull()
}

/** Parses an Open-Meteo forecast body. Returns null for error bodies or missing current data. */
internal fun parseOpenMeteoForecast(body: String): ParsedForecast? =
    runCatching {
        val json = JSONObject(body)
        if (json.optBoolean("error", false)) return@runCatching null
        val current = json.optJSONObject("current") ?: return@runCatching null
        val temperature = current.optFiniteDouble("temperature_2m") ?: return@runCatching null
        ParsedForecast(
            temperature = temperature,
            apparentTemperature = current.optFiniteDouble("apparent_temperature"),
            windSpeed = current.optFiniteDouble("wind_speed_10m"),
            windGusts = current.optFiniteDouble("wind_gusts_10m"),
            condition = WeatherCondition.fromWmoCode(current.optFiniteDouble("weather_code")?.toInt()),
            // Missing is_day defaults to day so the icon stays the familiar sun/cloud set.
            isDay = current.optFiniteDouble("is_day")?.let { it != 0.0 } ?: true,
            hours = json.optJSONObject("hourly")?.let(::parseHourlyForecast).orEmpty(),
            days = json.optJSONObject("daily")?.let(::parseDailyForecast).orEmpty(),
            utcOffsetSeconds = json.optFiniteDouble("utc_offset_seconds")?.toInt(),
        )
    }.getOrNull()

private fun parseHourlyForecast(hourly: JSONObject): List<WeatherHour> {
    val times = hourly.optJSONArray("time") ?: return emptyList()
    val codes = hourly.optJSONArray("weather_code")
    val temperatures = hourly.optJSONArray("temperature_2m")
    val precipitation = hourly.optJSONArray("precipitation_probability")
    val gusts = hourly.optJSONArray("wind_gusts_10m")
    val isDay = hourly.optJSONArray("is_day")
    return (0 until times.length()).mapNotNull { index ->
        val time = runCatching { LocalDateTime.parse(times.optString(index)) }.getOrNull()
            ?: return@mapNotNull null
        WeatherHour(
            time = time,
            condition = WeatherCondition.fromWmoCode(codes?.optFiniteDouble(index)?.toInt()),
            temperature = temperatures?.optFiniteDouble(index),
            precipitationProbabilityPercent = precipitation?.optFiniteDouble(index)?.roundToInt(),
            windGusts = gusts?.optFiniteDouble(index),
            isDay = isDay?.optFiniteDouble(index)?.let { it != 0.0 } ?: true,
        )
    }
}

private fun parseDailyForecast(daily: JSONObject): List<WeatherDay> {
    val dates = daily.optJSONArray("time") ?: return emptyList()
    val codes = daily.optJSONArray("weather_code")
    val maxima = daily.optJSONArray("temperature_2m_max")
    val minima = daily.optJSONArray("temperature_2m_min")
    val precipitation = daily.optJSONArray("precipitation_probability_max")
    return (0 until dates.length()).mapNotNull { index ->
        val date = runCatching { LocalDate.parse(dates.optString(index).take(10)) }.getOrNull()
            ?: return@mapNotNull null
        WeatherDay(
            date = date,
            condition = WeatherCondition.fromWmoCode(codes?.optFiniteDouble(index)?.toInt()),
            maxTemperature = maxima?.optFiniteDouble(index),
            minTemperature = minima?.optFiniteDouble(index),
            precipitationProbabilityPercent = precipitation?.optFiniteDouble(index)?.roundToInt(),
        )
    }
}

// Open-Meteo sends JSON null for values a model doesn't provide; optDouble would turn those into NaN.
private fun JSONObject.optFiniteDouble(key: String): Double? =
    if (isNull(key)) null else optDouble(key).takeIf { it.isFinite() }

private fun JSONArray.optFiniteDouble(index: Int): Double? =
    if (isNull(index)) null else optDouble(index).takeIf { it.isFinite() }
