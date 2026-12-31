package com.tk.quicksearch.search.searchScreen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.layout
import com.tk.quicksearch.searchEngines.extendToScreenEdges
import com.tk.quicksearch.shared.ui.components.LocalOpenPopupTracker

/**
 * Carries the surface docked above the keyboard down through the space the keyboard left, while a
 * popup has it closed and the layout holds still (`HostImeInsetsHold`). Without it, a popup shorter
 * than the keyboard shows the wallpaper in a gap between that surface and itself. Takes no height,
 * so nothing moves as it comes and goes behind the keyboard.
 *
 * Not a backdrop target like the surface above it: the results would extend down to its bottom edge.
 */
@Composable
internal fun HeldKeyboardBand(color: Color, transparency: Float = 0f) {
    if (LocalOpenPopupTracker.current?.isKeyboardSpaceHeld != true) return
    val ime = WindowInsets.ime
    val navigationBars = WindowInsets.navigationBars
    Box(
        Modifier
            .extendToScreenEdges()
            .layout { measurable, constraints ->
                val height = maxOf(ime.getBottom(this), navigationBars.getBottom(this))
                val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                layout(placeable.width, 0) { placeable.place(0, 0) }
            }
            .then(
                if (LocalSearchChromeBlurEnabled.current) {
                    Modifier.frostedCardBackground(RectangleShape, followCardBlurSetting = false)
                } else {
                    Modifier
                },
            )
            .background(insetCardBackground(true, color, transparency = transparency)),
    )
}
