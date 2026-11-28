package com.tk.quicksearch.tools.aiTools

import com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit
import com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit
import java.time.LocalDateTime

/** How far ahead the outlook and alerts look, in hours after the current one. */
internal const val WEATHER_LOOKAHEAD_HOURS = 12

// A wet hour counts once its precipitation chance reaches this; below it the code alone is a guess.
private const val WET_HOUR_MIN_CHANCE = 40
// Alerts for rain or snow ahead need a firmer chance than the outlook sentence does.
private const val PRECIPITATION_ALERT_MIN_CHANCE = 50
private const val WINDY_GUSTS_KMH = 40.0
private const val FREEZING_CELSIUS = 0.0
private const val HOT_CELSIUS = 32.0

enum class PrecipitationKind { RAIN, SNOW, STORM }

/** The one change worth knowing about in the next hours, shown as a line under the header. */
sealed interface WeatherOutlook {
    data class PrecipitationStarts(val kind: PrecipitationKind, val time: LocalDateTime) : WeatherOutlook

    data class PrecipitationStops(val kind: PrecipitationKind, val time: LocalDateTime) : WeatherOutlook

    data class PrecipitationContinues(val kind: PrecipitationKind) : WeatherOutlook

    data class WindPicksUp(val time: LocalDateTime) : WeatherOutlook

    data class CloudsMoveIn(val time: LocalDateTime) : WeatherOutlook

    data class Clearing(val time: LocalDateTime) : WeatherOutlook
}

/** Unusual conditions in the next hours, shown as chips. Values are in the report's units. */
sealed interface WeatherAlert {
    /** [chancePercent] is null when it's raining now but the hourly chance is missing. */
    data class Precipitation(val kind: PrecipitationKind, val chancePercent: Int?) : WeatherAlert

    data class Wind(val gusts: Double) : WeatherAlert

    data class Freezing(val low: Double) : WeatherAlert

    data class Heat(val high: Double) : WeatherAlert

    data class Fog(val time: LocalDateTime) : WeatherAlert
}

fun WeatherCondition.precipitationKind(): PrecipitationKind? =
    when (this) {
        WeatherCondition.DRIZZLE,
        WeatherCondition.FREEZING_DRIZZLE,
        WeatherCondition.LIGHT_RAIN,
        WeatherCondition.RAIN,
        WeatherCondition.HEAVY_RAIN,
        WeatherCondition.FREEZING_RAIN,
        WeatherCondition.RAIN_SHOWERS,
        WeatherCondition.HEAVY_RAIN_SHOWERS,
        -> PrecipitationKind.RAIN
        WeatherCondition.LIGHT_SNOW,
        WeatherCondition.SNOW,
        WeatherCondition.HEAVY_SNOW,
        WeatherCondition.SNOW_GRAINS,
        WeatherCondition.SNOW_SHOWERS,
        -> PrecipitationKind.SNOW
        WeatherCondition.THUNDERSTORM, WeatherCondition.THUNDERSTORM_WITH_HAIL -> PrecipitationKind.STORM
        else -> null
    }

/** The hours after the current one, up to [WEATHER_LOOKAHEAD_HOURS]. */
internal val WeatherReport.upcomingHours: List<WeatherHour>
    get() = hours.drop(1).take(WEATHER_LOOKAHEAD_HOURS)

/**
 * Picks the first change in the next hours, in order of what matters most: rain or snow starting
 * or stopping, then wind picking up, then the sky clearing or clouding over. Null when nothing
 * changes, so the card shows no line at all.
 */
fun weatherOutlook(report: WeatherReport): WeatherOutlook? {
    val upcoming = report.upcomingHours
    val nowKind = report.condition.precipitationKind()
    if (nowKind != null) {
        val stop = upcoming.firstOrNull { !it.isWet() }
        return stop?.let { WeatherOutlook.PrecipitationStops(nowKind, it.time) }
            ?: WeatherOutlook.PrecipitationContinues(nowKind)
    }
    upcoming.firstOrNull { it.isWet() }?.let { hour ->
        return WeatherOutlook.PrecipitationStarts(checkNotNull(hour.condition.precipitationKind()), hour.time)
    }
    if (!isWindy(report.windGusts, report.windSpeedUnit)) {
        upcoming.firstOrNull { isWindy(it.windGusts, report.windSpeedUnit) }?.let {
            return WeatherOutlook.WindPicksUp(it.time)
        }
    }
    when {
        report.condition.isClearSky() ->
            upcoming.firstLasting { it.condition.isGreySky() }?.let { return WeatherOutlook.CloudsMoveIn(it.time) }
        report.condition.isGreySky() ->
            upcoming.firstLasting { it.condition.isClearSky() }?.let { return WeatherOutlook.Clearing(it.time) }
    }
    return null
}

/** Lists what's unusual over the current hour and the ones ahead, most pressing first. */
fun weatherAlerts(report: WeatherReport): List<WeatherAlert> {
    val window = listOfNotNull(report.hours.firstOrNull()) + report.upcomingHours
    val temperatureUnit = report.temperatureUnit
    return buildList {
        precipitationAlert(report, window)?.let(::add)
        val gusts = (listOfNotNull(report.windGusts) + window.mapNotNull { it.windGusts }).maxOrNull()
        if (isWindy(gusts, report.windSpeedUnit)) add(WeatherAlert.Wind(checkNotNull(gusts)))
        val low = (listOf(report.temperature) + window.mapNotNull { it.temperature }).min()
        if (low.toCelsius(temperatureUnit) <= FREEZING_CELSIUS) add(WeatherAlert.Freezing(low))
        val high =
            (listOfNotNull(report.temperature, report.apparentTemperature, report.days.firstOrNull()?.maxTemperature) +
                window.mapNotNull { it.temperature }).max()
        if (high.toCelsius(temperatureUnit) >= HOT_CELSIUS) add(WeatherAlert.Heat(high))
        if (report.condition != WeatherCondition.FOG) {
            report.upcomingHours.firstOrNull { it.condition == WeatherCondition.FOG }?.let {
                add(WeatherAlert.Fog(it.time))
            }
        }
    }
}

private fun precipitationAlert(report: WeatherReport, window: List<WeatherHour>): WeatherAlert.Precipitation? {
    val nowKind = report.condition.precipitationKind()
    val wetHours = window.filter { hour ->
        hour.condition.precipitationKind() != null &&
            (hour.precipitationProbabilityPercent ?: 0) >= PRECIPITATION_ALERT_MIN_CHANCE
    }
    // A storm outranks snow, which outranks rain, so the chip names the worst of the window.
    val kind = (listOfNotNull(nowKind) + wetHours.mapNotNull { it.condition.precipitationKind() }).maxOrNull()
        ?: return null
    val chance = window.mapNotNull { it.precipitationProbabilityPercent }.maxOrNull()?.takeIf { it > 0 }
    return WeatherAlert.Precipitation(kind, chance)
}

// A wet code with a missing chance still counts, since the code is all there is to go on.
private fun WeatherHour.isWet(): Boolean =
    condition.precipitationKind() != null && (precipitationProbabilityPercent ?: 100) >= WET_HOUR_MIN_CHANCE

private fun WeatherCondition.isClearSky(): Boolean =
    this == WeatherCondition.CLEAR || this == WeatherCondition.MAINLY_CLEAR

private fun WeatherCondition.isGreySky(): Boolean =
    this == WeatherCondition.OVERCAST || this == WeatherCondition.FOG

/** Ignores a one-hour blip: the change must hold for the next hour too, unless it's the last. */
private fun List<WeatherHour>.firstLasting(predicate: (WeatherHour) -> Boolean): WeatherHour? =
    indices.firstOrNull { index ->
        predicate(this[index]) && (index == lastIndex || predicate(this[index + 1]))
    }?.let(::get)

private fun isWindy(gusts: Double?, unit: WeatherWindSpeedUnit): Boolean =
    gusts != null && gusts.toKilometersPerHour(unit) >= WINDY_GUSTS_KMH

private fun Double.toKilometersPerHour(unit: WeatherWindSpeedUnit): Double =
    when (unit) {
        WeatherWindSpeedUnit.KILOMETERS_PER_HOUR -> this
        WeatherWindSpeedUnit.MILES_PER_HOUR -> this * 1.609344
        WeatherWindSpeedUnit.METERS_PER_SECOND -> this * 3.6
        WeatherWindSpeedUnit.KNOTS -> this * 1.852
    }

private fun Double.toCelsius(unit: WeatherTemperatureUnit): Double =
    when (unit) {
        WeatherTemperatureUnit.CELSIUS -> this
        WeatherTemperatureUnit.FAHRENHEIT -> (this - 32.0) * 5.0 / 9.0
    }
