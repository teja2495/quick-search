package com.tk.quicksearch.tools.aiTools

import com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit
import com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherInsightsTest {
    private val start = LocalDateTime.of(2026, 11, 28, 14, 0)

    private fun at(offset: Int): LocalDateTime = start.plusHours(offset.toLong())

    private fun hour(
        offset: Int,
        condition: WeatherCondition = WeatherCondition.PARTLY_CLOUDY,
        temperature: Double = 10.0,
        chance: Int? = 0,
        gusts: Double? = 10.0,
    ) = WeatherHour(at(offset), condition, temperature, chance, gusts, isDay = true)

    private fun report(
        condition: WeatherCondition = WeatherCondition.PARTLY_CLOUDY,
        upcoming: List<WeatherHour> = (1..12).map { hour(it) },
        temperature: Double = 10.0,
        gusts: Double? = 10.0,
        todayHigh: Double? = 12.0,
        temperatureUnit: WeatherTemperatureUnit = WeatherTemperatureUnit.CELSIUS,
        windSpeedUnit: WeatherWindSpeedUnit = WeatherWindSpeedUnit.KILOMETERS_PER_HOUR,
    ) = WeatherReport(
        locationName = "Berlin, Germany",
        temperature = temperature,
        apparentTemperature = temperature,
        windSpeed = 5.0,
        windGusts = gusts,
        condition = condition,
        isDay = true,
        hours = listOf(hour(0, condition, temperature, gusts = gusts)) + upcoming,
        days = listOf(WeatherDay(LocalDate.of(2026, 11, 28), condition, todayHigh, 2.0, 0)),
        temperatureUnit = temperatureUnit,
        windSpeedUnit = windSpeedUnit,
    )

    private fun upcomingWith(
        vararg changes: Pair<Int, WeatherHour>,
        temperature: Double = 10.0,
    ): List<WeatherHour> {
        val byOffset = changes.toMap()
        return (1..12).map { byOffset[it] ?: hour(it, temperature = temperature) }
    }

    @Test
    fun mapsPrecipitationKinds() {
        assertEquals(PrecipitationKind.RAIN, WeatherCondition.FREEZING_DRIZZLE.precipitationKind())
        assertEquals(PrecipitationKind.SNOW, WeatherCondition.SNOW_SHOWERS.precipitationKind())
        assertEquals(PrecipitationKind.STORM, WeatherCondition.THUNDERSTORM_WITH_HAIL.precipitationKind())
        assertNull(WeatherCondition.FOG.precipitationKind())
    }

    @Test
    fun rainStartingIsTheOutlook() {
        val report = report(upcoming = upcomingWith(3 to hour(3, WeatherCondition.RAIN, chance = 70)))
        assertEquals(WeatherOutlook.PrecipitationStarts(PrecipitationKind.RAIN, at(3)), weatherOutlook(report))
    }

    @Test
    fun unlikelyRainIsIgnored() {
        val report = report(upcoming = upcomingWith(3 to hour(3, WeatherCondition.RAIN, chance = 20)))
        assertNull(weatherOutlook(report))
        assertTrue(weatherAlerts(report).isEmpty())
    }

    @Test
    fun snowStoppingIsTheOutlook() {
        val snowing = (1..4).map { hour(it, WeatherCondition.SNOW, chance = 80) } + (5..12).map { hour(it) }
        val report = report(condition = WeatherCondition.SNOW, upcoming = snowing)
        assertEquals(WeatherOutlook.PrecipitationStops(PrecipitationKind.SNOW, at(5)), weatherOutlook(report))
    }

    @Test
    fun rainAllWindowContinues() {
        val raining = (1..12).map { hour(it, WeatherCondition.RAIN, chance = 90) }
        val report = report(condition = WeatherCondition.LIGHT_RAIN, upcoming = raining)
        assertEquals(WeatherOutlook.PrecipitationContinues(PrecipitationKind.RAIN), weatherOutlook(report))
    }

    @Test
    fun windPickingUpIsTheOutlook() {
        val report = report(upcoming = upcomingWith(6 to hour(6, gusts = 45.0)))
        assertEquals(WeatherOutlook.WindPicksUp(at(6)), weatherOutlook(report))
    }

    @Test
    fun cloudsMoveInOnlyWhenTheyLast() {
        val blip = upcomingWith(2 to hour(2, WeatherCondition.OVERCAST))
        val lasting = upcomingWith(
            2 to hour(2, WeatherCondition.OVERCAST),
            5 to hour(5, WeatherCondition.OVERCAST),
            6 to hour(6, WeatherCondition.FOG),
        )
        assertNull(weatherOutlook(report(WeatherCondition.CLEAR, blip)))
        assertEquals(WeatherOutlook.CloudsMoveIn(at(5)), weatherOutlook(report(WeatherCondition.CLEAR, lasting)))
    }

    @Test
    fun clearingFromOvercast() {
        val clearing = (1..3).map { hour(it, WeatherCondition.OVERCAST) } +
            (4..12).map { hour(it, WeatherCondition.MAINLY_CLEAR) }
        assertEquals(WeatherOutlook.Clearing(at(4)), weatherOutlook(report(WeatherCondition.OVERCAST, clearing)))
    }

    @Test
    fun precipitationAlertNamesTheWorstKindAndMaxChance() {
        val upcoming = upcomingWith(
            2 to hour(2, WeatherCondition.RAIN, chance = 60),
            5 to hour(5, WeatherCondition.THUNDERSTORM, chance = 55),
            8 to hour(8, WeatherCondition.RAIN, chance = 85),
        )
        val alerts = weatherAlerts(report(upcoming = upcoming))
        assertEquals(listOf(WeatherAlert.Precipitation(PrecipitationKind.STORM, 85)), alerts)
    }

    @Test
    fun windAlertConvertsUnits() {
        // 26 mph is about 42 km/h, past the threshold; 24 mph is not.
        val windy = report(gusts = 26.0, windSpeedUnit = WeatherWindSpeedUnit.MILES_PER_HOUR)
        val calm = report(gusts = 24.0, windSpeedUnit = WeatherWindSpeedUnit.MILES_PER_HOUR)
        assertEquals(listOf(WeatherAlert.Wind(26.0)), weatherAlerts(windy))
        assertTrue(weatherAlerts(calm).isEmpty())
    }

    @Test
    fun freezingAndHeatFollowTheTemperatureUnit() {
        val freezing = report(
            temperature = 35.0,
            todayHigh = 38.0,
            upcoming = upcomingWith(9 to hour(9, temperature = 31.0), temperature = 40.0),
            temperatureUnit = WeatherTemperatureUnit.FAHRENHEIT,
        )
        assertEquals(listOf(WeatherAlert.Freezing(31.0)), weatherAlerts(freezing))

        val hot = report(
            temperature = 88.0,
            todayHigh = 91.0,
            upcoming = upcomingWith(temperature = 80.0),
            temperatureUnit = WeatherTemperatureUnit.FAHRENHEIT)
        assertEquals(listOf(WeatherAlert.Heat(91.0)), weatherAlerts(hot))
    }

    @Test
    fun fogAlertOnlyWhenItIsComing() {
        val coming = report(upcoming = upcomingWith(4 to hour(4, WeatherCondition.FOG)))
        assertEquals(listOf(WeatherAlert.Fog(at(4))), weatherAlerts(coming))

        val alreadyFoggy = report(
            condition = WeatherCondition.FOG,
            upcoming = upcomingWith(4 to hour(4, WeatherCondition.FOG)),
        )
        assertTrue(weatherAlerts(alreadyFoggy).isEmpty())
    }
}
