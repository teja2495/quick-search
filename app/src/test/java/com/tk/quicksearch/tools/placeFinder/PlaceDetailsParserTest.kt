package com.tk.quicksearch.tools.placeFinder

import com.tk.quicksearch.shared.location.UserLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class PlaceDetailsParserTest {
    @Test
    fun readsEveryFieldFromFencedJson() {
        val place =
            parsePlaceDetails(
                """
                ```json
                {"name": "Joe's Pizza", "address": "7 Carmine St, New York, NY", "tagline": "Pizza restaurant.", "rating": 4.5, "phone": "+1 212-366-1182", "hours_today": ["10:00-04:00"], "website": "https://example.com/"}
                ```
                """.trimIndent(),
            )

        assertEquals(
            PlaceDetails(
                name = "Joe's Pizza",
                address = "7 Carmine St, New York, NY",
                tagline = "Pizza restaurant",
                rating = 4.5,
                phone = "+12123661182",
                hoursToday = listOf(OpenHours(LocalTime.of(10, 0), LocalTime.of(4, 0))),
                websiteUrl = "https://example.com/",
            ),
            place,
        )
    }

    @Test
    fun missingDetailsStayEmpty() {
        val place = parsePlaceDetails("""{"name": "City Park", "address": null, "rating": "N/A", "phone": "unknown"}""")

        assertEquals(PlaceDetails(name = "City Park"), place)
    }

    @Test
    fun noPlaceOrNoJsonIsNull() {
        assertNull(parsePlaceDetails("""{"name": null}"""))
        assertNull(parsePlaceDetails("""{"name": ""}"""))
        assertNull(parsePlaceDetails("Sorry, I couldn't find that place."))
    }

    @Test
    fun removesCitationsAndLinks() {
        val place =
            parsePlaceDetails("""{"name": "**Cafe** [1]", "tagline": "See [their site](https://example.com) for hours [2, 3]"}""")

        assertEquals("Cafe", place?.name)
        assertEquals("See their site for hours", place?.tagline)
    }

    @Test
    fun readsRatingsWrittenAsText() {
        assertEquals(4.5, rating("\"4.5/5\"")!!, 0.0)
        assertEquals(4.5, rating("\"4,5\"")!!, 0.0)
        assertNull(rating("0"))
        assertNull(rating("9.1"))
    }

    @Test
    fun normalizesPhoneNumbers() {
        assertEquals("+442079460000", phone("+44 (0)20 7946 0000"))
        assertEquals("02079460000", phone("(020) 7946 0000"))
        assertEquals("+12125550100", phone("+1 212 555 0100 ext. 12"))
        assertNull(phone("call"))
    }

    @Test
    fun readsTodaysHours() {
        val lunch = OpenHours(LocalTime.of(11, 30), LocalTime.of(14, 30))
        val dinner = OpenHours(LocalTime.of(17, 0), LocalTime.MIDNIGHT)
        assertEquals(listOf(lunch, dinner), hours("""["11:30-14:30", "17:00 – 24:00"]"""))
        assertEquals(listOf(lunch, dinner), hours("\"11:30-14:30, 17:00-00:00\""))
        assertEquals(emptyList<OpenHours>(), hours("""["closed"]"""))
        assertEquals(emptyList<OpenHours>(), hours("\"Closed\""))
        assertTrue(hours("""["00:00-24:00"]""")!!.single().isAllDay)
        assertTrue(hours("""["00:00-23:59"]""")!!.single().isAllDay)
    }

    @Test
    fun unreadableHoursAreUnknownRatherThanClosed() {
        assertNull(hours("null"))
        assertNull(hours("[]"))
        assertNull(hours("[null]"))
        assertNull(hours("""["11:00 AM-9:30 PM"]"""))
        assertNull(hours("""["11:30-14:30", "evening"]"""))
        assertNull(hours("""["25:00-26:00"]"""))
        assertNull(hours("""["09:00-09:00"]"""))
    }

    @Test
    fun readsNextOpeningOnlyWhenClosedToday() {
        val sunday = LocalDateTime.of(2026, 12, 27, 9, 0)
        assertEquals(sunday, nextOpen("2026-12-27 09:00"))
        assertEquals(sunday, nextOpen("2026-12-27T09:00:00"))
        assertNull(nextOpen("2026-12-27 09:00", hoursToday = "10:00-17:00"))
        assertNull(nextOpen("2026-12-27 09:00", hoursToday = "unknown"))
    }

    @Test
    fun ignoresUnreadableOrPastNextOpening() {
        assertNull(nextOpen("2026-12-25 09:00"))
        assertNull(nextOpen("2026-12-24 09:00"))
        assertNull(nextOpen("2026-13-27 09:00"))
        assertNull(nextOpen("Sunday 9 AM"))
        assertNull(nextOpen("null"))
    }

    @Test
    fun keepsOnlyWebsiteLinks() {
        assertEquals("https://example.com/menu", website("[Site](https://example.com/menu)"))
        assertEquals("https://www.example.com", website("www.example.com"))
        assertNull(website("intent://example.com/menu"))
        assertNull(website("https://menu"))
        assertNull(website("N/A"))
    }

    @Test
    fun promptGivesTheDate() {
        val prompt = buildPlacePrompt("best pizza", null, LocalDate.of(2026, 12, 25))
        assertTrue(prompt.contains("Today is Friday, December 25, 2026."))
    }

    @Test
    fun promptMentionsTheLocationOnlyWhenKnown() {
        assertFalse(buildPlacePrompt("best pizza", null).contains("latitude"))

        val prompt = buildPlacePrompt("best pizza", UserLocation(40.712776, -74.005974, "New York"))
        assertTrue(prompt.contains("best pizza"))
        assertTrue(prompt.contains("New York, latitude 40.7128, longitude -74.0060"))
    }

    private fun rating(json: String) = parsePlaceDetails("""{"name": "A", "rating": $json}""")?.rating

    private fun hours(json: String) = parsePlaceDetails("""{"name": "A", "hours_today": $json}""")?.hoursToday

    private fun nextOpen(
        text: String,
        hoursToday: String = "closed",
    ) = parsePlaceDetails(
        """{"name": "A", "hours_today": ["$hoursToday"], "next_open": "$text"}""",
        today = LocalDate.of(2026, 12, 25),
    )?.nextOpen

    private fun website(text: String) = parsePlaceDetails("""{"name": "A", "website": "$text"}""")?.websiteUrl

    private fun phone(text: String) = parsePlaceDetails("""{"name": "A", "phone": "$text"}""")?.phone
}
