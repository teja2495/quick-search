package com.tk.quicksearch.shared.time

import com.tk.quicksearch.tools.setAlarm.StartTimerHandler
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Quick Search Android only: multilingual duration words are not ported to the other copies.

/** Thursday, June 4 2026, 09:30 UTC. */
class LocalizedDurationUnitsTest {
    private val now = Instant.parse("2026-06-04T09:30:00Z")
    private val zone = ZoneId.of("UTC")
    private val reminders = ScheduleParseOptions(recurrence = false, bareDurations = true)

    private fun parse(text: String, options: ScheduleParseOptions = reminders) =
        NaturalLanguageScheduleParser.parse(text, now, zone, options)

    private fun assertDue(text: String, title: String, due: String) {
        val result = parse(text)
        assertEquals(text, title, result?.title)
        assertEquals(text, Instant.parse(due), result?.dueDate)
        assertEquals(text, true, result?.hasTime)
    }

    @Test
    fun readsTranslatedMinutesAtEitherEnd() {
        assertDue("timer 10 minutos", "timer", "2026-06-04T09:40:00Z")
        assertDue("Tee 5 Minuten", "Tee", "2026-06-04T09:35:00Z")
        assertDue("чай 10 минут", "чай", "2026-06-04T09:40:00Z")
        assertDue("10 минут чай", "чай", "2026-06-04T09:40:00Z")
        assertDue("お茶 5分", "お茶", "2026-06-04T09:35:00Z")
        assertDue("喝水 15分钟", "喝水", "2026-06-04T09:45:00Z")
        assertDue("차 3분", "차", "2026-06-04T09:33:00Z")
        assertDue("चाय 10 मिनट", "चाय", "2026-06-04T09:40:00Z")
        assertDue("çay 10 dakika", "çay", "2026-06-04T09:40:00Z")
    }

    @Test
    fun readsTranslatedHours() {
        assertDue("reunión 2 horas", "reunión", "2026-06-04T11:30:00Z")
        assertDue("Pause 1 Stunde", "Pause", "2026-06-04T10:30:00Z")
        assertDue("отдых 2 часа", "отдых", "2026-06-04T11:30:00Z")
        assertDue("1時間 散歩", "散歩", "2026-06-04T10:30:00Z")
        assertDue("pause 1 heure 30 minutes", "pause", "2026-06-04T11:00:00Z")
    }

    @Test
    fun readsTranslatedUnitsAfterEnglishIn() {
        assertDue("Tea in 10 minutos", "Tea", "2026-06-04T09:40:00Z")
        assertDue("Call in 2 Stunden", "Call", "2026-06-04T11:30:00Z")
        val ago = parse("Log 20 минут ago", ScheduleParseOptions())
        assertEquals(Instant.parse("2026-06-04T09:10:00Z"), ago?.dueDate)
    }

    @Test
    fun keepsEnglishAndOtherTextUnchanged() {
        assertNull(parse("Run 5 minutos intervals"))
        assertNull(parse("10分钟喝水"))
        assertNull(parse("2 год"))
        assertNull(parse("5 மணி"))
        assertEquals("", parse("10 minutos")?.title)
    }

    @Test
    fun startsTimersForTranslatedWords() {
        assertEquals(600, StartTimerHandler.detectTimerSeconds("10 minutos"))
        assertEquals(600, StartTimerHandler.detectTimerSeconds("10minuti"))
        assertEquals(300, StartTimerHandler.detectTimerSeconds("5分"))
        assertEquals(300, StartTimerHandler.detectTimerSeconds("5 분"))
        assertEquals(600, StartTimerHandler.detectTimerSeconds("10 МИНУТ"))
        assertEquals(7200, StartTimerHandler.detectTimerSeconds("2 Stunden"))
        assertEquals(7200, StartTimerHandler.detectTimerSeconds("2 horas"))
        assertEquals(3600, StartTimerHandler.detectTimerSeconds("1 時間"))
        assertEquals(3600, StartTimerHandler.detectTimerSeconds("1 heure"))
        assertNull(StartTimerHandler.detectTimerSeconds("25 horas"))
        assertNull(StartTimerHandler.detectTimerSeconds("10 minutosx"))
    }

    @Test
    fun everyWordIsLowercaseAndListedOnce() {
        val all = LocalizedDurationUnits.hourWords + LocalizedDurationUnits.minuteWords
        all.forEach { assertEquals(it, it.lowercase(java.util.Locale.ROOT), it) }
        assertTrue(LocalizedDurationUnits.hourWords.intersect(LocalizedDurationUnits.minuteWords).isEmpty())
        assertFalse(LocalizedDurationUnits.isUnit("jahr"))
    }
}
