package com.tk.quicksearch.widgets.utils

import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import com.tk.quicksearch.widgets.customButtonsWidget.CustomWidgetButtonAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `note widget saved with a single note keeps it`() {
        val stored = preferencesOf(longPreferencesKey("quick_search_widget_note_id") to 7L)

        assertEquals(listOf(7L), stored.storedNoteIds())
    }
}
