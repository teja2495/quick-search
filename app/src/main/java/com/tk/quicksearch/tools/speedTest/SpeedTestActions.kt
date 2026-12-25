package com.tk.quicksearch.tools.speedTest

import androidx.compose.runtime.staticCompositionLocalOf

/** What the speed test's button and result card can do. */
class SpeedTestActions(
    /** Starts a test, or shows the consent notice when it hasn't been accepted yet. */
    val start: () -> Unit = {},
    val acceptConsent: () -> Unit = {},
)

/** Provided by the search route, so the button and the card don't pass callbacks through every layout. */
val LocalSpeedTestActions = staticCompositionLocalOf { SpeedTestActions() }
