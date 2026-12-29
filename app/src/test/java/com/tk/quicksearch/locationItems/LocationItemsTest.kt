package com.tk.quicksearch.locationItems

import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.locationGlanceItems
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Uses the Eiffel Tower, a public landmark, as the saved place. */
class LocationItemsTest {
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

    @Test
    fun savedLocationsSurviveStorage() {
        val saved = listOf(SavedLocation(3, "Tower", "Paris", area, listOf(calculator)), SavedLocation(4, "Empty", "", area))
        assertEquals(saved, decodeSavedLocations(encodeSavedLocations(saved)))
    }

    @Test
    fun unreadableStorageIsSkipped() {
        assertTrue(decodeSavedLocations(null).isEmpty())
        assertTrue(decodeSavedLocations("not json").isEmpty())
        val good = encodeSavedLocations(listOf(SavedLocation(1, "Tower", "Paris", area)))
        assertEquals(1, decodeSavedLocations("[{\"id\":9}," + good.drop(1)).size)
    }

    @Test
    fun itemSavedForTwoPlacesShowsOnce() {
        val first = SavedLocation(1, "Tower", "Paris", area, listOf(calculator))
        val rows = locationGlanceItems(listOf(first, first.copy(id = 2, name = "Park")))
        assertEquals(listOf("Tower"), rows.map { it.locationName })
    }
}
