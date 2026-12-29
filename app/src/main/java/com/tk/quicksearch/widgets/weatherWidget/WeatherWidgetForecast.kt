package com.tk.quicksearch.widgets.weatherWidget

import com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit
import com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit
import com.tk.quicksearch.tools.aiTools.WeatherCondition
import com.tk.quicksearch.tools.aiTools.WeatherDay
import com.tk.quicksearch.tools.aiTools.WeatherHour
import com.tk.quicksearch.tools.aiTools.WeatherReport
import com.tk.quicksearch.tools.aiTools.windSpeedUnitFor
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import org.json.JSONArray
import org.json.JSONObject

/** Today, plus tomorrow for a widget that isn't refreshed before midnight. */
private const val STORED_DAYS = 2

/** A fetched report, kept in the widget's state so it can redraw without the network. */
internal data class WeatherWidgetForecast(
    val report: WeatherReport,
    val fetchedAtMillis: Long,
)

/**
 * The report as of [nowMillis]: past hours and days are dropped, and once the hour it was fetched in
 * has passed, the current values come from the hourly forecast. Null when it no longer covers now.
 */
internal fun WeatherReport.asOf(nowMillis: Long): WeatherReport? {
    val offset = utcOffsetSeconds ?: return this
    val firstHour = hours.firstOrNull() ?: return this
    val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), ZoneOffset.ofTotalSeconds(offset))
    val currentHour = now.truncatedTo(ChronoUnit.HOURS)
    val remainingHours = hours.dropWhile { it.time < currentHour }
    val current = remainingHours.firstOrNull() ?: return null
    val remainingDays = days.dropWhile { it.date < now.toLocalDate() }
    if (current == firstHour) return copy(days = remainingDays)
    return copy(
        temperature = current.temperature ?: return null,
        apparentTemperature = null,
        windSpeed = null,
        windGusts = current.windGusts,
        condition = current.condition,
        isDay = current.isDay,
        hours = remainingHours,
        days = remainingDays,
    )
}

/** The report in [unit], and the wind speed unit that goes with it, without fetching it again. */
internal fun WeatherReport.inUnit(unit: WeatherTemperatureUnit): WeatherReport {
    if (unit == temperatureUnit) return this
    val speedUnit = windSpeedUnitFor(unit)

    fun Double.degrees(): Double =
        when (unit) {
            WeatherTemperatureUnit.CELSIUS -> (this - 32) / 1.8
            WeatherTemperatureUnit.FAHRENHEIT -> this * 1.8 + 32
        }

    fun Double.speed(): Double = this * windSpeedUnit.kilometersPerHour / speedUnit.kilometersPerHour
    return copy(
        temperature = temperature.degrees(),
        apparentTemperature = apparentTemperature?.degrees(),
        windSpeed = windSpeed?.speed(),
        windGusts = windGusts?.speed(),
        hours = hours.map { it.copy(temperature = it.temperature?.degrees(), windGusts = it.windGusts?.speed()) },
        days =
            days.map {
                it.copy(
                    maxTemperature = it.maxTemperature?.degrees(),
                    minTemperature = it.minTemperature?.degrees(),
                )
            },
        temperatureUnit = unit,
        windSpeedUnit = speedUnit,
    )
}

private val WeatherWindSpeedUnit.kilometersPerHour: Double
    get() =
        when (this) {
            WeatherWindSpeedUnit.KILOMETERS_PER_HOUR -> 1.0
            WeatherWindSpeedUnit.MILES_PER_HOUR -> 1.609344
            WeatherWindSpeedUnit.METERS_PER_SECOND -> 3.6
            WeatherWindSpeedUnit.KNOTS -> 1.852
        }

internal fun encodeWeatherWidgetForecast(forecast: WeatherWidgetForecast): String {
    val report = forecast.report
    return JSONObject()
        .put("fetchedAt", forecast.fetchedAtMillis)
        .put("location", report.locationName)
        .put("temperature", report.temperature)
        .putOpt("apparentTemperature", report.apparentTemperature)
        .putOpt("windSpeed", report.windSpeed)
        .putOpt("windGusts", report.windGusts)
        .put("condition", report.condition.name)
        .put("isDay", report.isDay)
        .put("temperatureUnit", report.temperatureUnit.name)
        .put("windSpeedUnit", report.windSpeedUnit.name)
        .putOpt("utcOffset", report.utcOffsetSeconds)
        .putOpt("latitude", report.latitude)
        .putOpt("longitude", report.longitude)
        .put("hours", JSONArray(report.hours.map(::encodeHour)))
        .put("days", JSONArray(report.days.take(STORED_DAYS).map(::encodeDay)))
        .toString()
}

private fun encodeHour(hour: WeatherHour): JSONObject =
    JSONObject()
        .put("time", hour.time.toString())
        .put("condition", hour.condition.name)
        .putOpt("temperature", hour.temperature)
        .putOpt("chance", hour.precipitationProbabilityPercent)
        .putOpt("windGusts", hour.windGusts)
        .put("isDay", hour.isDay)

private fun encodeDay(day: WeatherDay): JSONObject =
    JSONObject()
        .put("date", day.date.toString())
        .put("condition", day.condition.name)
        .putOpt("max", day.maxTemperature)
        .putOpt("min", day.minTemperature)
        .putOpt("chance", day.precipitationProbabilityPercent)

/** Null for text this version can't read, which counts as having no forecast yet. */
internal fun decodeWeatherWidgetForecast(text: String): WeatherWidgetForecast? =
    runCatching {
        val json = JSONObject(text)
        WeatherWidgetForecast(
            report =
                WeatherReport(
                    locationName = json.getString("location"),
                    temperature = json.getDouble("temperature"),
                    apparentTemperature = json.doubleOrNull("apparentTemperature"),
                    windSpeed = json.doubleOrNull("windSpeed"),
                    windGusts = json.doubleOrNull("windGusts"),
                    condition = WeatherCondition.valueOf(json.getString("condition")),
                    isDay = json.getBoolean("isDay"),
                    hours = json.getJSONArray("hours").objects().map(::decodeHour),
                    days = json.getJSONArray("days").objects().map(::decodeDay),
                    temperatureUnit = WeatherTemperatureUnit.valueOf(json.getString("temperatureUnit")),
                    windSpeedUnit = WeatherWindSpeedUnit.valueOf(json.getString("windSpeedUnit")),
                    utcOffsetSeconds = json.intOrNull("utcOffset"),
                    latitude = json.doubleOrNull("latitude"),
                    longitude = json.doubleOrNull("longitude"),
                ),
            fetchedAtMillis = json.getLong("fetchedAt"),
        )
    }.getOrNull()

private fun decodeHour(json: JSONObject) =
    WeatherHour(
        time = LocalDateTime.parse(json.getString("time")),
        condition = WeatherCondition.valueOf(json.getString("condition")),
        temperature = json.doubleOrNull("temperature"),
        precipitationProbabilityPercent = json.intOrNull("chance"),
        windGusts = json.doubleOrNull("windGusts"),
        isDay = json.getBoolean("isDay"),
    )

private fun decodeDay(json: JSONObject) =
    WeatherDay(
        date = LocalDate.parse(json.getString("date")),
        condition = WeatherCondition.valueOf(json.getString("condition")),
        maxTemperature = json.doubleOrNull("max"),
        minTemperature = json.doubleOrNull("min"),
        precipitationProbabilityPercent = json.intOrNull("chance"),
    )

private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)

private fun JSONObject.doubleOrNull(key: String): Double? = if (isNull(key)) null else getDouble(key)

private fun JSONObject.intOrNull(key: String): Int? = if (isNull(key)) null else getInt(key)
