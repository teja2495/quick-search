package com.tk.quicksearch.widgets.utils

import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import com.tk.quicksearch.widgets.searchWidget.MicAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetPreferencesTest {
    @Test
    fun `standard widget with custom buttons keeps search affordance visible`() {
        val preferences =
            WidgetPreferences(
                showLabel = false,
                searchIconDisplay = SearchIconDisplay.OFF,
                customButtons = listOf(CustomWidgetButtonAction.App("com.example.app", "Example")),
            )

        val constrained = preferences.enforceVariantConstraints(WidgetVariant.STANDARD)

        assertEquals(SearchIconDisplay.LEFT, constrained.searchIconDisplay)
        assertFalse(constrained.showLabel)
    }

    @Test
    fun `standard widget can center its icon and label with a single button`() {
        val button = CustomWidgetButtonAction.App("com.example.app", "Example")
        val centered = WidgetPreferences(showLabel = true, searchIconDisplay = SearchIconDisplay.CENTER)
        val singleButtons =
            listOf(
                centered.copy(micAction = MicAction.DEFAULT_VOICE_SEARCH),
                centered.copy(micAction = MicAction.OFF, customButtons = listOf(null, button)),
            )

        singleButtons.forEach { preferences ->
            val constrained = preferences.enforceVariantConstraints(WidgetVariant.STANDARD)
            assertEquals(SearchIconDisplay.CENTER, constrained.searchIconDisplay)
            assertTrue(constrained.showLabel)
        }
    }

    @Test
    fun `standard widget keeps its icon left with two custom buttons and no mic`() {
        val button = CustomWidgetButtonAction.App("com.example.app", "Example")
        val preferences =
            WidgetPreferences(
                showLabel = true,
                searchIconDisplay = SearchIconDisplay.CENTER,
                micAction = MicAction.OFF,
                customButtons = listOf(button, button),
            )

        val constrained = preferences.enforceVariantConstraints(WidgetVariant.STANDARD)

        assertEquals(SearchIconDisplay.LEFT, constrained.searchIconDisplay)
        assertFalse(constrained.showLabel)
    }

    @Test
    fun `custom buttons widget still has no search affordance`() {
        val preferences =
            WidgetPreferences(
                searchIconDisplay = SearchIconDisplay.LEFT,
                customButtons = listOf(CustomWidgetButtonAction.App("com.example.app", "Example")),
            )

        val constrained = preferences.enforceVariantConstraints(WidgetVariant.CUSTOM_BUTTONS_ONLY)

        assertEquals(SearchIconDisplay.OFF, constrained.searchIconDisplay)
        assertFalse(constrained.showLabel)
    }

    @Test
    fun `custom buttons widget keeps every button and drops empty slots`() {
        val buttons = List(9) { CustomWidgetButtonAction.App("com.example.app$it", "Example $it") }
        val preferences = WidgetPreferences(customButtons = listOf(null) + buttons + null)

        val constrained = preferences.enforceVariantConstraints(WidgetVariant.CUSTOM_BUTTONS_ONLY)

        assertEquals(buttons, constrained.customButtons)
    }

    @Test
    fun `note ids keep the order they were picked in`() {
        val noteIds = listOf(12L, 3L, 45L)

        assertEquals(noteIds, decodeNoteIds(encodeNoteIds(noteIds)))
        assertEquals(emptyList<Long>(), decodeNoteIds(""))
        assertEquals(listOf(3L), decodeNoteIds("x,3,3"))
    }

    @Test
    fun `outer layer opacity is its own, or half the background's when never saved`() {
        val background = floatPreferencesKey("quick_search_widget_background_alpha") to 0.6f
        val outerLayer = floatPreferencesKey("quick_search_widget_outer_layer_alpha") to 0.9f

        assertEquals(0.3f, preferencesOf(background).storedOuterLayerAlpha(), 0.001f)
        assertEquals(0.9f, preferencesOf(background, outerLayer).storedOuterLayerAlpha(), 0.001f)
    }

    @Test
    fun `note widget saved with a single note keeps it`() {
        val stored = preferencesOf(longPreferencesKey("quick_search_widget_note_id") to 7L)

        assertEquals(listOf(7L), stored.storedNoteIds())
    }
}
