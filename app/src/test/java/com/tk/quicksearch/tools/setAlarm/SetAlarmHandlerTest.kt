package com.tk.quicksearch.tools.setAlarm

import com.tk.quicksearch.reminders.ReminderNaturalLanguageParser
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SetAlarmHandlerTest {

    private fun detect(query: String): LocalTime? =
        SetAlarmHandler.detectAlarmTime(query, ReminderNaturalLanguageParser.parse(query))

    @Test
    fun `detects standalone times`() {
        assertEquals(LocalTime.of(7, 0), detect("7am"))
        assertEquals(LocalTime.of(7, 0), detect("7 AM"))
        assertEquals(LocalTime.of(19, 30), detect("7:30 pm"))
        assertEquals(LocalTime.of(19, 0), detect("19:00"))
    }

    @Test
    fun `ignores the rest of the query around a time`() {
        assertEquals(LocalTime.of(7, 0), detect("alarm 7am"))
        assertEquals(LocalTime.of(7, 0), detect("7am alarm"))
        assertEquals(LocalTime.of(7, 0), detect("set alarm for 7am"))
        assertEquals(LocalTime.of(7, 0), detect("wake me up at 7am"))
        assertEquals(LocalTime.of(19, 0), detect("call mom at 7pm"))
        assertEquals(LocalTime.of(7, 0), detect("at 7am"))
        assertEquals(LocalTime.of(7, 0), detect("7am tomorrow"))
    }

    @Test
    fun `offers no alarm without a time of day`() {
        assertNull(detect("7"))
        assertNull(detect("call mom tomorrow"))
        assertNull(detect("weather"))
    }
}
