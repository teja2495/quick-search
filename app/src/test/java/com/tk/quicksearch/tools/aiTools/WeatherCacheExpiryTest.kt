package com.tk.quicksearch.tools.aiTools

import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeatherCacheExpiryTest {
    private val tenMinutes = 10 * 60 * 1000L

    private fun forecast(firstHour: LocalDateTime?, offsetSeconds: Int?) =
        ParsedForecast(
            temperature = 20.0,
            apparentTemperature = null,
            windSpeed = null,
            windGusts = null,
            condition = WeatherCondition.CLEAR,
            isDay = true,
            hours =
                listOfNotNull(firstHour).map {
                    WeatherHour(it, WeatherCondition.CLEAR, 20.0, 0, null, true)
                },
            days = emptyList(),
            utcOffsetSeconds = offsetSeconds,
        )

    private fun millis(time: LocalDateTime, offsetSeconds: Int): Long =
        time.toEpochSecond(ZoneOffset.ofTotalSeconds(offsetSeconds)) * 1000

    @Test
    fun hourEndFollowsANonWholeHourOffset() {
        // India is +5:30: the 14:00 local hour ends at 15:00 local, which is 09:30 UTC.
        val india = forecast(LocalDateTime.of(2026, 11, 28, 14, 0), 19800)

        assertEquals(millis(LocalDateTime.of(2026, 11, 28, 9, 30), 0), india.currentHourEndMillis())
    }

    @Test
    fun fetchNearTheHourExpiresAtTheHour() {
        val berlin = forecast(LocalDateTime.of(2026, 11, 28, 22, 0), 3600)
        val fetchedAt = millis(LocalDateTime.of(2026, 11, 28, 22, 55), 3600)

        assertEquals(millis(LocalDateTime.of(2026, 11, 28, 23, 0), 3600), forecastCacheExpiryMillis(berlin, fetchedAt))
    }

    @Test
    fun fetchEarlyInTheHourKeepsTenMinutes() {
        val berlin = forecast(LocalDateTime.of(2026, 11, 28, 22, 0), 3600)
        val fetchedAt = millis(LocalDateTime.of(2026, 11, 28, 22, 5), 3600)

        assertEquals(fetchedAt + tenMinutes, forecastCacheExpiryMillis(berlin, fetchedAt))
    }

    @Test
    fun missingOffsetOrHoursKeepsTenMinutes() {
        val fetchedAt = 1_000_000L
        val noOffset = forecast(LocalDateTime.of(2026, 11, 28, 22, 0), null)
        val noHours = forecast(null, 3600)

        assertNull(noOffset.currentHourEndMillis())
        assertNull(noHours.currentHourEndMillis())
        assertEquals(fetchedAt + tenMinutes, forecastCacheExpiryMillis(noOffset, fetchedAt))
        assertEquals(fetchedAt + tenMinutes, forecastCacheExpiryMillis(noHours, fetchedAt))
    }
}
