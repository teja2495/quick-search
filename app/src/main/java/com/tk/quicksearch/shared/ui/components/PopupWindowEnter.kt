package com.tk.quicksearch.shared.ui.components

import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.tk.quicksearch.shared.ui.theme.AppMotion

/*
 * A popup's platform window animation runs while the host's keyboard closes and while Compose grows
 * the dialog window from wrap-content to full height, so the popup appears to jump as it opens.
 * These helpers turn that animation off for the enter and let the popup animate its own content,
 * from the place where it ends up. The platform animation is put back once the enter is done, so
 * closing the popup looks as before.
 */

/**
 * Enter progress, from 0 to 1, for a popup's own content. Call from inside the dialog's content.
 *
 * @param fillWindow Sizes the dialog window to the full screen from its first frame. Pass true for
 *   popups that fill the window (edge-to-edge, `usePlatformDefaultWidth = false`).
 * @param hostKeyboardOpen Whether the host's keyboard was open as the popup opened, from
 *   [rememberHostKeyboardOpen]. The enter then waits until that keyboard is mostly closed, so it
 *   doesn't cover the popup. Only for edge-to-edge dialog windows (`decorFitsSystemWindows = false`).
 */
@Composable
internal fun rememberPopupWindowEnterProgress(
    fillWindow: Boolean,
    durationMillis: Int,
    hostKeyboardOpen: Boolean = false,
): Animatable<Float, *> {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    val dialogView = LocalView.current
    val window = remember(dialogView) { (dialogView.parent as? DialogWindowProvider)?.window }
    // Without a window to control, the platform animation runs, so don't add a second one.
    val progress = remember { Animatable(if (window == null) 1f else 0f) }
    if (window == null) return progress

    // Read and applied as the window is first attached, before its first frame is drawn, which is
    // when the platform picks the enter animation and window size.
    val originalAnimations =
        remember(window) {
            window.attributes.windowAnimations.also {
                window.setWindowAnimations(0)
                if (fillWindow) window.setLayout(MATCH_PARENT, MATCH_PARENT)
            }
        }
    LaunchedEffect(window) {
        if (hostKeyboardOpen) awaitHostKeyboardMostlyClosed(ime, density)
        progress.animateTo(
            1f,
            tween(durationMillis = durationMillis, easing = AppMotion.EmphasizedDecelerateEasing),
        )
        // Restored here rather than on dispose: the window is dismissed before its content is
        // disposed, so a restore then would come too late for the exit animation.
        window.setWindowAnimations(originalAnimations)
    }
    return progress
}
