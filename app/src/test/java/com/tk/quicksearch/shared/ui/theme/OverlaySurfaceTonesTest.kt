package com.tk.quicksearch.shared.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlaySurfaceTonesTest {
    private val pairs =
        listOf(
            Color(0xFF1D1D20) to Color(0xFF2F2F32),
            Color(0xFFEDEDF0) to Color(0xFFFBFBFC),
            Color(0xFF203040) to Color(0xFF303038),
        )

    @Test
    fun rowFillGivesTheRowToneOverTheCard() {
        pairs.forEach { (card, row) ->
            val shown = OverlaySurfaceTones(card, row, opacity = 0.9f).rowFill.compositeOver(card)
            assertEquals(row.red, shown.red, 0.01f)
            assertEquals(row.green, shown.green, 0.01f)
            assertEquals(row.blue, shown.blue, 0.01f)
        }
    }

    @Test
    fun darkRowsStayAboutAsSeeThroughAsTheirCard() {
        val tones = OverlaySurfaceTones(pairs[0].first, pairs[0].second, opacity = 0.5f)
        assertTrue(tones.rowFill.compositeOver(tones.cardFill).alpha < 0.56f)
    }

    @Test
    fun fullOpacityKeepsTheTonesSolid() {
        val (card, row) = pairs[0]
        val tones = OverlaySurfaceTones(card, row, opacity = 1f)
        assertEquals(card, tones.cardFill)
        assertEquals(row, tones.rowFill)
        assertEquals(row, tones.fill(row))
    }
}
