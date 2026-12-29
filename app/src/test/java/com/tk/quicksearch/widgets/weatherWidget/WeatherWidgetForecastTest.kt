package com.tk.quicksearch.widgets.weatherWidget

import com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit
import com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit
import com.tk.quicksearch.tools.aiTools.WeatherCondition
import com.tk.quicksearch.tools.aiTools.WeatherDay
import com.tk.quicksearch.tools.aiTools.WeatherHour
import com.tk.quicksearch.tools.aiTools.WeatherReport
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherWidgetForecastTest {
    private val start = LocalDateTime.of(2026, 12, 28, 22, 0)
    private val offset = ZoneOffset.ofHoursMinutes(5, 30)

    private val report =
        WeatherReport(
            locationName = "Hyderabad, Telangana",
            temperature = 20.5,
            apparentTemperature = 19.0,
            windSpeed = 10.0,
            windGusts = null,
            condition = WeatherCondition.CLEAR,
            isDay = false,
            hours =
                (0L..5L).map { index ->
                    WeatherHour(
                        time = start.plusHours(index),
                        condition = if (index == 0L) WeatherCondition.CLEAR else WeatherCondition.RAIN,
                        temperature = 20.0 - index,
                        precipitationProbabilityPercent = 10 * index.toInt(),
                        windGusts = null,
                        isDay = false,
                    )
                },
            days =
                listOf(28, 29).map { day ->
                    WeatherDay(
                        date = LocalDate.of(2026, 12, day),
                        condition = WeatherCondition.RAIN,
                        maxTemperature = day.toDouble(),
                        minTemperature = null,
                        precipitationProbabilityPercent = null,
                    )
                },
            temperatureUnit = WeatherTemperatureUnit.CELSIUS,
            windSpeedUnit = WeatherWindSpeedUnit.KILOMETERS_PER_HOUR,
            utcOffsetSeconds = offset.totalSeconds,
            latitude = 17.38,
            longitude = 78.48,
        )

    private fun millis(time: LocalDateTime) = time.toInstant(offset).toEpochMilli()

    @Test
    fun `a forecast survives being stored`() {
        val forecast = WeatherWidgetForecast(report, fetchedAtMillis = 123L)
        assertEquals(forecast, decodeWeatherWidgetForecast(encodeWeatherWidgetForecast(forecast)))
    }

    @Test
    fun `changing the unit converts temperatures and wind`() {
        val converted = report.inUnit(WeatherTemperatureUnit.FAHRENHEIT)
        assertEquals(68.9, converted.temperature, 0.001)
        assertEquals(66.2, converted.apparentTemperature!!, 0.001)
        assertEquals(6.214, converted.windSpeed!!, 0.001)
        assertEquals(68.0, converted.hours.first().temperature!!, 0.001)
        assertEquals(82.4, converted.days.first().maxTemperature!!, 0.001)
        assertEquals(WeatherWindSpeedUnit.MILES_PER_HOUR, converted.windSpeedUnit)
        assertEquals(20.5, converted.inUnit(WeatherTemperatureUnit.CELSIUS).temperature, 0.001)
    }

    @Test
    fun `unreadable text counts as no forecast`() {
        assertNull(decodeWeatherWidgetForecast("{\"location\":\"x\"}"))
    }

    @Test
    fun `within the fetched hour the report is unchanged`() {
        assertEquals(report, report.asOf(millis(start.plusMinutes(50))))
    }

    @Test
    fun `later hours take over in the place's own time zone`() {
        val later = checkNotNull(report.asOf(millis(start.plusHours(3).plusMinutes(10))))
        assertEquals(17.0, later.temperature, 0.0)
        assertEquals(WeatherCondition.RAIN, later.condition)
        assertNull(later.apparentTemperature)
        assertEquals(3, later.hours.size)
        // Past midnight there, so the next day is today.
        assertEquals(LocalDate.of(2026, 12, 29), later.days.first().date)
    }

    @Test
    fun `a forecast that has run out is not shown`() {
        assertNull(report.asOf(millis(start.plusHours(6))))
    }
}
