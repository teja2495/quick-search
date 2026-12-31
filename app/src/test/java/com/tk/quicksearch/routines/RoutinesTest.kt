package com.tk.quicksearch.routines

import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.routineGlanceItems
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime

/** Uses the Eiffel Tower, a public landmark, as the saved place. */
class RoutinesTest {
    private val area = LocationArea(48.8584, 2.2945, radiusMeters = 200)

    /** One degree of latitude is about 111,195 m. */
    private fun northBy(meters: Double) = area.latitude + meters / 111_195.0

    private fun isInside(
        meters: Double,
        accuracy: Float = 10f,
        wasInside: Boolean = false,
    ) = area.contains(northBy(meters), area.longitude, accuracy, wasInside)

    private val calculator = CustomWidgetButtonAction.App("com.example.app", "Example")

    @Test
    fun distanceIsCloseToTheKnownValue() {
        // Eiffel Tower to the Louvre, about 3.2 km.
        assertEquals(3_190.0, distanceMeters(48.8584, 2.2945, 48.8606, 2.3376), 100.0)
        assertEquals(0.0, distanceMeters(1.0, 2.0, 1.0, 2.0), 0.0)
    }

    @Test
    fun arrivingNeedsToBeWithinTheRadius() {
        assertTrue(isInside(150.0))
        assertFalse(isInside(260.0))
    }

    @Test
    fun vagueFixNeverCountsAsArriving() {
        assertFalse(isInside(0.0, accuracy = 2_000f))
    }

    @Test
    fun edgeOfTheRadiusDoesNotFlicker() {
        assertFalse(isInside(230.0))
        assertTrue(isInside(230.0, wasInside = true))
        assertFalse(isInside(400.0, wasInside = true))
    }

    @Test
    fun vagueFixOnlyCountsAsLeavingWhenClearlyOutside() {
        assertTrue(isInside(1_500.0, accuracy = 2_000f, wasInside = true))
        assertFalse(isInside(5_000.0, accuracy = 2_000f, wasInside = true))
    }

    @Test
    fun readsPastedCoordinates() {
        val match = parseCoordinates(" 48.8584, -2.2945 ")
        assertEquals(48.8584, match!!.latitude, 0.0)
        assertEquals(-2.2945, match.longitude, 0.0)
        assertEquals(48.8584, parseCoordinates("(48.8584 2.2945)")!!.latitude, 0.0)
        listOf("221 Baker Street", "12, 34", "95.5, 10.5", "10.5, 190.5", "48.8584", "").forEach {
            assertNull(it, parseCoordinates(it))
        }
    }

    @Test
    fun currentSpotIsNamedAfterItsStreet() {
        fun match(line: String?, street: String?, number: String?) =
            addressMatch(line, street, number, 48.8584, 2.2945).let { it.name to it.address }
        assertEquals("10 Downing St" to "London SW1A 2AA, UK", match("10 Downing St, London SW1A 2AA, UK", "Downing St", "10"))
        assertEquals("Pariser Platz 1" to "10117 Berlin", match("Pariser Platz 1, 10117 Berlin", "Pariser Platz", "1"))
        assertEquals("Via Roma, 5" to "00100 Roma", match("Via Roma, 5, 00100 Roma", "Via Roma", "5"))
        assertEquals("48.85840, 2.29450" to "Paris, France", match("Paris, France", null, null))
        assertEquals("48.85840, 2.29450" to "48.85840, 2.29450", match(null, null, null))
    }

    @Test
    fun readsPhotonMatches() {
        val body =
            """
            {"type":"FeatureCollection","features":[
              {"geometry":{"coordinates":[2.2945,48.8584]},"properties":{"name":"Tour Eiffel","housenumber":"5","street":"Avenue Anatole France","city":"Paris","postcode":"75007","country":"France"}},
              {"geometry":{"coordinates":[2.1,48.1]},"properties":{"name":"Paris"}},
              {"geometry":{},"properties":{"name":"Broken"}}
            ]}
            """.trimIndent()
        assertEquals(
            listOf(
                PlaceMatch("Tour Eiffel", "5 Avenue Anatole France, Paris, 75007, France", 48.8584, 2.2945),
                PlaceMatch("Paris", "Paris", 48.1, 2.1),
            ),
            parsePhotonMatches(body),
        )
        assertTrue(parsePhotonMatches("""{"features":[]}""").isEmpty())
    }

    private fun time(
        start: String,
        end: String,
    ) = RoutineTime(LocalTime.parse(start), LocalTime.parse(end))

    /** 2026-01-05 is a Monday. */
    private fun Routine.isDueAt(dateTime: String) = isDue(LocalDateTime.parse(dateTime))

    @Test
    fun timePeriodIncludesItsStartButNotItsEnd() {
        val routine = Routine(time = time("09:00", "17:00"))
        assertFalse(routine.isDueAt("2026-01-05T08:59"))
        assertTrue(routine.isDueAt("2026-01-05T09:00"))
        assertTrue(routine.isDueAt("2026-01-05T16:59"))
        assertFalse(routine.isDueAt("2026-01-05T17:00"))
    }

    @Test
    fun overnightPeriodBelongsToTheDayItStartedOn() {
        val routine = Routine(time = time("22:00", "06:00"), days = setOf(DayOfWeek.MONDAY))
        assertFalse(routine.isDueAt("2026-01-05T05:00"))
        assertTrue(routine.isDueAt("2026-01-05T23:00"))
        assertTrue(routine.isDueAt("2026-01-06T05:59"))
        assertFalse(routine.isDueAt("2026-01-06T06:00"))
        assertFalse(routine.isDueAt("2026-01-06T23:00"))
    }

    @Test
    fun equalStartAndEndLastAWholeDay() {
        val routine = Routine(time = time("08:00", "08:00"))
        assertTrue(routine.isDueAt("2026-01-05T07:59"))
        assertTrue(routine.isDueAt("2026-01-05T08:00"))
    }

    @Test
    fun everySetConditionMustMatch() {
        val weekdayMornings = Routine(time = time("07:00", "10:00"), days = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY))
        assertTrue(weekdayMornings.isDueAt("2026-01-06T08:00"))
        assertFalse(weekdayMornings.isDueAt("2026-01-07T08:00"))
        assertFalse(weekdayMornings.isDueAt("2026-01-06T12:00"))
        assertFalse(Routine().isDueAt("2026-01-05T08:00"))
    }

    @Test
    fun needsANameAConditionAndAnItem() {
        val routine = Routine(name = "Gym", days = setOf(DayOfWeek.MONDAY), items = listOf(calculator))
        assertTrue(routine.isComplete)
        assertFalse(routine.copy(name = " ").isComplete)
        assertFalse(routine.copy(days = emptySet()).isComplete)
        assertTrue(routine.copy(days = emptySet(), place = RoutinePlace("Tower", area)).isComplete)
        assertFalse(routine.copy(items = emptyList()).isComplete)
    }

    @Test
    fun routinesSurviveStorage() {
        val saved =
            listOf(
                Routine(
                    id = 3,
                    name = "Work",
                    time = time("09:00", "17:30"),
                    days = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY),
                    place = RoutinePlace("Tower", area),
                    items = listOf(calculator),
                ),
                Routine(id = 4, name = "Trip", days = setOf(DayOfWeek.SUNDAY)),
            )
        assertEquals(saved, decodeRoutines(encodeRoutines(saved)))
    }

    @Test
    fun unreadableStorageIsSkipped() {
        assertTrue(decodeRoutines(null).isEmpty())
        assertTrue(decodeRoutines("not json").isEmpty())
        val good = encodeRoutines(listOf(Routine(id = 1, name = "Work")))
        assertEquals(1, decodeRoutines("[{\"id\":9}," + good.drop(1)).size)
    }

    @Test
    fun routineWithAPlaceShowsOnlyThere() {
        val routine = Routine(id = 1, name = "Work", place = RoutinePlace("Tower", area), items = listOf(calculator))
        assertTrue(routineGlanceItems(listOf(routine), emptySet()).isEmpty())
        assertEquals(1, routineGlanceItems(listOf(routine), setOf(area)).size)
        assertEquals(1, routineGlanceItems(listOf(routine.copy(place = null)), emptySet()).size)
    }

    @Test
    fun itemInTwoRoutinesShowsOnce() {
        val first = Routine(id = 1, name = "Work", items = listOf(calculator))
        val rows = routineGlanceItems(listOf(first, first.copy(id = 2, name = "Gym")), emptySet())
        assertEquals(listOf("Work"), rows.map { it.routineName })
    }
}
