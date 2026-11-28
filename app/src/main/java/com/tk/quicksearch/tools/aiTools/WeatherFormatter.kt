package com.tk.quicksearch.tools.aiTools

import android.content.Context
import android.text.format.DateFormat
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Locale-aware number, time, and sentence formatting shared by the weather card and its copy text. */
internal class WeatherFormatter(
    private val context: Context,
    private val locale: Locale,
) {
    private val integerFormat = NumberFormat.getIntegerInstance(locale)
    private val percentFormat = NumberFormat.getPercentInstance(locale)
    private val weekdayFormat = DateTimeFormatter.ofPattern("EEEE", locale)

    // "3 PM" or "15:00", following the device's 24-hour setting.
    private val hourFormat =
        DateTimeFormatter.ofPattern(
            DateFormat.getBestDateTimePattern(locale, if (DateFormat.is24HourFormat(context)) "Hm" else "ha"),
            locale,
        )

    fun temperature(value: Double): String =
        context.getString(R.string.weather_temperature_degrees, integerFormat.format(value.roundToInt()))

    fun percent(value: Int): String = percentFormat.format(value / 100.0)

    fun hour(time: LocalDateTime): String = time.format(hourFormat)

    fun feelsLike(report: WeatherReport): String? =
        report.apparentTemperature?.let { context.getString(R.string.weather_feels_like, temperature(it)) }

    fun high(day: WeatherDay): String? =
        day.maxTemperature?.let { context.getString(R.string.weather_high, temperature(it)) }

    fun low(day: WeatherDay): String? =
        day.minTemperature?.let { context.getString(R.string.weather_low, temperature(it)) }

    fun range(day: WeatherDay): String =
        context.getString(
            R.string.weather_temperature_range,
            day.maxTemperature?.let(::temperature) ?: "–",
            day.minTemperature?.let(::temperature) ?: "–",
        )

    fun windSpeed(value: Double, unit: WeatherWindSpeedUnit): String =
        context.getString(
            when (unit) {
                WeatherWindSpeedUnit.KILOMETERS_PER_HOUR -> R.string.weather_wind_speed_kmh
                WeatherWindSpeedUnit.MILES_PER_HOUR -> R.string.weather_wind_speed_mph
                WeatherWindSpeedUnit.METERS_PER_SECOND -> R.string.weather_wind_speed_ms
                WeatherWindSpeedUnit.KNOTS -> R.string.weather_wind_speed_knots
            },
            integerFormat.format(value.roundToInt()),
        )

    fun outlook(outlook: WeatherOutlook): String =
        when (outlook) {
            is WeatherOutlook.PrecipitationStarts ->
                context.getString(
                    when (outlook.kind) {
                        PrecipitationKind.RAIN -> R.string.weather_outlook_rain_starts
                        PrecipitationKind.SNOW -> R.string.weather_outlook_snow_starts
                        PrecipitationKind.STORM -> R.string.weather_outlook_storm_starts
                    },
                    hour(outlook.time),
                )
            is WeatherOutlook.PrecipitationStops ->
                context.getString(
                    when (outlook.kind) {
                        PrecipitationKind.RAIN -> R.string.weather_outlook_rain_stops
                        PrecipitationKind.SNOW -> R.string.weather_outlook_snow_stops
                        PrecipitationKind.STORM -> R.string.weather_outlook_storm_stops
                    },
                    hour(outlook.time),
                )
            is WeatherOutlook.PrecipitationContinues ->
                context.getString(
                    when (outlook.kind) {
                        PrecipitationKind.RAIN -> R.string.weather_outlook_rain_continues
                        PrecipitationKind.SNOW -> R.string.weather_outlook_snow_continues
                        PrecipitationKind.STORM -> R.string.weather_outlook_storm_continues
                    },
                )
            is WeatherOutlook.WindPicksUp -> context.getString(R.string.weather_outlook_wind, hour(outlook.time))
            is WeatherOutlook.CloudsMoveIn -> context.getString(R.string.weather_outlook_clouds, hour(outlook.time))
            is WeatherOutlook.Clearing -> context.getString(R.string.weather_outlook_clearing, hour(outlook.time))
        }

    fun alert(alert: WeatherAlert, report: WeatherReport): String =
        when (alert) {
            is WeatherAlert.Precipitation -> {
                val label =
                    context.getString(
                        when (alert.kind) {
                            PrecipitationKind.RAIN -> R.string.weather_condition_rain
                            PrecipitationKind.SNOW -> R.string.weather_condition_snow
                            PrecipitationKind.STORM -> R.string.weather_condition_thunderstorm
                        },
                    )
                alert.chancePercent?.let { context.getString(R.string.weather_alert_chance, label, percent(it)) }
                    ?: label
            }
            is WeatherAlert.Wind ->
                context.getString(R.string.weather_alert_gusts, windSpeed(alert.gusts, report.windSpeedUnit))
            is WeatherAlert.Freezing -> context.getString(R.string.weather_alert_freezing, temperature(alert.low))
            is WeatherAlert.Heat -> context.getString(R.string.weather_alert_heat, temperature(alert.high))
            is WeatherAlert.Fog -> context.getString(R.string.weather_alert_fog, hour(alert.time))
        }

    // Daily entries start with today in the location's own time zone (timezone=auto), which can
    // differ from the device's date, so Today and Tomorrow go by position, not LocalDate.now().
    fun dayLabel(date: LocalDate, index: Int): String =
        when (index) {
            0 -> context.getString(R.string.calendar_relative_today)
            1 -> context.getString(R.string.calendar_relative_tomorrow)
            else -> date.format(weekdayFormat).replaceFirstChar { it.titlecase(locale) }
        }

    fun conditionLabel(condition: WeatherCondition): String? = condition.labelRes?.let(context::getString)

    fun dayDescription(day: WeatherDay, index: Int): String =
        listOfNotNull(
            dayLabel(day.date, index),
            conditionLabel(day.condition),
            range(day),
            day.precipitationProbabilityPercent?.takeIf { it > 0 }?.let {
                context.getString(R.string.weather_precipitation_chance, percent(it))
            },
        ).joinToString(", ")

    fun hourDescription(hour: WeatherHour, isNow: Boolean): String =
        listOfNotNull(
            if (isNow) context.getString(R.string.calendar_relative_now) else hour(hour.time),
            conditionLabel(hour.condition),
            hour.temperature?.let(::temperature),
            hour.precipitationProbabilityPercent?.takeIf { it > 0 }?.let {
                context.getString(R.string.weather_precipitation_chance, percent(it))
            },
        ).joinToString(", ")

    fun copyText(report: WeatherReport, outlook: WeatherOutlook?, alerts: List<WeatherAlert>): String =
        buildString {
            append(report.locationName)
            append('\n').append(temperature(report.temperature))
            conditionLabel(report.condition)?.let { append(' ').append(it) }
            feelsLike(report)?.let { append(" · ").append(it) }
            outlook?.let { append('\n').append(outlook(it)) }
            if (alerts.isNotEmpty()) append('\n').append(alerts.joinToString(" · ") { alert(it, report) })
            report.days.forEachIndexed { index, day -> append('\n').append(dayDescription(day, index)) }
        }
}
