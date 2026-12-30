package com.tk.quicksearch.widgets.customButtonsWidget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CustomWidgetAppIconTest {
    private val savedSystemIcon = "iVBORw0KGgoAAAANSUhEUgAAAGAAAABgCAYAAADimHc4"

    @Test
    fun savedCopyOfTheSystemIconIsDropped() {
        val action = CustomWidgetButtonAction.fromJson(appJson(savedSystemIcon))
        assertNull(action?.customIconBase64)
    }

    @Test
    fun iconOfAnotherSizeIsKept() {
        assertEquals("icon", CustomWidgetButtonAction.fromJson(appJson("icon"))?.customIconBase64)
    }

    @Test
    fun chosenIconOfTheSameSizeSurvivesSaving() {
        val action = CustomWidgetButtonAction.App("com.example", "Example").withCustomIcon(savedSystemIcon)
        assertEquals(action, CustomWidgetButtonAction.fromJson(action.toJson()))
    }

    private fun appJson(icon: String) =
        """{"type":"app","packageName":"com.example","appName":"Example","customIconBase64":"$icon"}"""
}
