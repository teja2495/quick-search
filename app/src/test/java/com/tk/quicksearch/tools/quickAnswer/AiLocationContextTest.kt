package com.tk.quicksearch.tools.quickAnswer

import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.shared.location.UserLocation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiLocationContextTest {
    private val austin = UserLocation(30.267153, -97.743057, "Austin, Texas")

    @Test
    fun locationIsOffByDefault() {
        assertFalse(BooleanSettings.AI_CURRENT_LOCATION.setting.valueIn(emptyMap()))
    }

    @Test
    fun sendsOnlyWhatIsAvailable() {
        assertNull(personalContextWithLocation("  ", null))
        assertEquals("I'm vegetarian", personalContextWithLocation("I'm vegetarian", null))
        assertTrue(personalContextWithLocation("", austin)!!.startsWith("Current location: Austin, Texas, latitude 30.2672"))
    }

    @Test
    fun locationFollowsThePersonalContext() {
        val context = personalContextWithLocation("I'm vegetarian", austin)!!

        assertTrue(context.startsWith("I'm vegetarian\n\nCurrent location: "))
    }
}
