package com.tk.quicksearch.widgets.utils

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetColorUtilsTest {
    @Test
    fun `white and black text stay exact on every theme and opacity`() {
        for (theme in WidgetTheme.entries) {
            for (alpha in listOf(0f, 0.5f, 1f)) {
                assertEquals(
                    Color.White,
                    WidgetColorUtils.getTextIconColor(theme, alpha, TextIconColorOverride.WHITE),
                )
                assertEquals(
                    Color.Black,
                    WidgetColorUtils.getTextIconColor(theme, alpha, TextIconColorOverride.BLACK),
                )
            }
        }
    }
}
