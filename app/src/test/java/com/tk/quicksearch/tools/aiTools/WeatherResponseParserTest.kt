package com.tk.quicksearch.tools.aiTools

import com.tk.quicksearch.search.data.preferences.WeatherPreferences
import com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit
import com.tk.quicksearch.search.data.preferences.WeatherWindSpeedUnit
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherResponseParserTest {
    // Trimmed from a real api.open-meteo.com/v1/forecast response.
    private val forecastBody =
        """
        {"latitude":52.512604,"longitude":13.419517,"timezone":"Europe/Berlin","utc_offset_seconds":3600,
         "current":{"time":"2026-11-28T22:45","interval":900,"temperature_2m":-2.0,
           "apparent_temperature":-7.2,"weather_code":2,
           "wind_speed_10m":15.6,"wind_gusts_10m":31.0,"is_day":0},
         "hourly":{"time":["2026-11-28T22:00","2026-11-28T23:00","bad"],"temperature_2m":[-1.8,null,0.0],
           "weather_code":[2,71,0],"precipitation_probability":[5,60,0],"wind_gusts_10m":[30.2,null,0.0],
           "is_day":[0,null,0]},
         "daily":{"time":["2026-11-28","2026-11-29","2026-11-30"],"weather_code":[3,null,51],
           "temperature_2m_max":[0.6,0.0,1.1],"temperature_2m_min":[-2.5,-4.1,-0.3],
           "precipitation_probability_max":[0,null,10]}}
        """.trimIndent()

    @Test
    fun parsesCurrentConditions() {
        val forecast = parseOpenMeteoForecast(forecastBody)!!

        assertEquals(-2.0, forecast.temperature, 0.0)
        assertEquals(-7.2, forecast.apparentTemperature!!, 0.0)
        assertEquals(31.0, forecast.windGusts!!, 0.0)
        assertEquals(15.6, forecast.windSpeed!!, 0.0)
        assertEquals(WeatherCondition.PARTLY_CLOUDY, forecast.condition)
        assertFalse(forecast.isDay)
        assertEquals(3600, forecast.utcOffsetSeconds)
    }

    @Test
    fun parsesDailyForecastWithNullValues() {
        val days = parseOpenMeteoForecast(forecastBody)!!.days

        assertEquals(3, days.size)
        assertEquals(LocalDate.of(2026, 11, 28), days[0].date)
        assertEquals(WeatherCondition.OVERCAST, days[0].condition)
        assertEquals(WeatherCondition.UNKNOWN, days[1].condition)
        assertNull(days[1].precipitationProbabilityPercent)
        assertEquals(WeatherCondition.DRIZZLE, days[2].condition)
        assertEquals(10, days[2].precipitationProbabilityPercent)
        assertEquals(-0.3, days[2].minTemperature!!, 0.0)
    }

    @Test
    fun parsesHourlyForecastAndSkipsBadTimes() {
        val hours = parseOpenMeteoForecast(forecastBody)!!.hours

        assertEquals(2, hours.size)
        assertEquals(LocalDateTime.of(2026, 11, 28, 22, 0), hours[0].time)
        assertEquals(-1.8, hours[0].temperature!!, 0.0)
        assertEquals(30.2, hours[0].windGusts!!, 0.0)
        assertFalse(hours[0].isDay)
        assertEquals(WeatherCondition.LIGHT_SNOW, hours[1].condition)
        assertEquals(60, hours[1].precipitationProbabilityPercent)
        assertNull(hours[1].temperature)
        assertNull(hours[1].windGusts)
        assertTrue(hours[1].isDay)
    }

    @Test
    fun errorBodyIsRejected() {
        assertNull(parseOpenMeteoForecast("""{"error":true,"reason":"Latitude must be in range"}"""))
        assertNull(parseOpenMeteoForecast("<html>busy</html>"))
    }

    @Test
    fun mapsWmoCodes() {
        assertEquals(WeatherCondition.CLEAR, WeatherCondition.fromWmoCode(0))
        assertEquals(WeatherCondition.FOG, WeatherCondition.fromWmoCode(48))
        assertEquals(WeatherCondition.HEAVY_RAIN_SHOWERS, WeatherCondition.fromWmoCode(82))
        assertEquals(WeatherCondition.THUNDERSTORM, WeatherCondition.fromWmoCode(97))
        assertEquals(WeatherCondition.THUNDERSTORM_WITH_HAIL, WeatherCondition.fromWmoCode(99))
        assertEquals(WeatherCondition.UNKNOWN, WeatherCondition.fromWmoCode(42))
        assertEquals(WeatherCondition.UNKNOWN, WeatherCondition.fromWmoCode(null))
    }

    @Test
    fun parsesGeocodingResults() {
        val body =
            """
            {"results":[{"id":2988507,"name":"Paris","latitude":48.85341,"longitude":2.3488,
              "country_code":"FR","country":"France","admin1":"Île-de-France"},
              {"id":4717560,"name":"Paris","latitude":33.66094,"longitude":-95.55551,
              "country_code":"US","country":"United States","admin1":"Texas"}],
             "generationtime_ms":0.17}
            """.trimIndent()
        val results = parseGeocodingResults(body)

        assertEquals(2, results.size)
        assertEquals("Paris, Île-de-France, France", results[0].displayName)
        assertEquals(-95.55551, results[1].longitude, 0.0)
        assertEquals(results[1], pickGeocodedLocation(results, "tex"))
        assertEquals(results[1], pickGeocodedLocation(results, "US"))
        assertEquals(results[0], pickGeocodedLocation(results, "Nowhere"))
        assertEquals(results[0], pickGeocodedLocation(results, null))
    }

    @Test
    fun unmatchedGeocodingSearchHasNoResults() {
        assertTrue(parseGeocodingResults("""{"generationtime_ms":0.13}""").isEmpty())
    }

    @Test
    fun displayNameSkipsRepeatedParts() {
        val berlin = GeocodedLocation("Berlin", "Berlin", "Germany", "DE", 52.5, 13.4)
        assertEquals("Berlin, Germany", berlin.displayName)
    }

    @Test
    fun splitsLocationQualifier() {
        assertEquals("Austin" to "TX", splitLocationQuery(" Austin , TX "))
        assertEquals("Hyderabad" to null, splitLocationQuery("Hyderabad"))
        assertEquals("Springfield" to "Illinois, US", splitLocationQuery("Springfield, Illinois, US"))
    }

    @Test
    fun windSpeedFollowsTemperatureUnit() {
        assertEquals(WeatherWindSpeedUnit.MILES_PER_HOUR, windSpeedUnitFor(WeatherTemperatureUnit.FAHRENHEIT))
        assertEquals(WeatherWindSpeedUnit.KILOMETERS_PER_HOUR, windSpeedUnitFor(WeatherTemperatureUnit.CELSIUS))
    }

    @Test
    fun currentLocationIsRecognizedFromTheSettingAndTheSearchBar() {
        assertTrue(isCurrentWeatherLocation(WeatherPreferences.CURRENT_LOCATION, "Current Location"))
        assertTrue(isCurrentWeatherLocation("current location", "Current Location"))
        assertFalse(isCurrentWeatherLocation("Austin, Texas", "Current Location"))
    }
}
