package com.tk.quicksearch.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayBlurSourceTest {
    @Test
    fun androidBlurComesFirst() {
        assertEquals(OverlayBlurSource.ANDROID, resolve(android = true, samsung = true))
    }

    @Test
    fun samsungBlurIsUsedWhenAndroidBlurIsOff() {
        assertEquals(OverlayBlurSource.SAMSUNG, resolve(android = false, samsung = true))
    }

    @Test
    fun nothingBlursWhenSamsungBlurIsPausedOrMissing() {
        assertEquals(OverlayBlurSource.NONE, resolve(android = false, samsung = true, paused = true))
        assertEquals(OverlayBlurSource.NONE, resolve(android = false, samsung = false))
    }

    private fun resolve(android: Boolean, samsung: Boolean, paused: Boolean = false) =
        resolveOverlayBlurSource(
            androidBlurEnabled = android,
            samsungBlurSupported = samsung,
            samsungBlurPaused = paused,
        )
}
