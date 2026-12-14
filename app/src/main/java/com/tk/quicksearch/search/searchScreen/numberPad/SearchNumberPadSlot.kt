package com.tk.quicksearch.search.searchScreen.numberPad

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.tk.quicksearch.search.searchScreen.collapseUnderRisingKeyboard
import com.tk.quicksearch.search.searchScreen.rememberKeyboardOnScreen
import com.tk.quicksearch.shared.ui.theme.AppMotion

/**
 * Where the in-app number pad goes, in place of the system keyboard: directly under the bottom
 * chrome, so a search bar card above it meets it. A null [numberPad] animates the pad away.
 */
@Composable
internal fun SearchNumberPadSlot(
    numberPad: SearchNumberPadState?,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    // The last pad stays composed through the exit animation.
    var lastNumberPad by remember { mutableStateOf(numberPad) }
    if (numberPad != null) lastNumberPad = numberPad
    // Coming from the keyboard, the pad is already in place underneath it and is uncovered as the
    // keyboard slides away, so it must not also grow in, or the search bar jumps.
    val isKeyboardOnScreen by rememberKeyboardOnScreen()
    AnimatedVisibility(
        visible = numberPad != null,
        modifier = modifier.fillMaxWidth(),
        enter =
            if (isKeyboardOnScreen) {
                EnterTransition.None
            } else {
                fadeIn(tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedDecelerateEasing)) +
                    expandVertically(
                        expandFrom = Alignment.Top,
                        animationSpec = tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedDecelerateEasing),
                    )
            },
        exit =
            fadeOut(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)) +
                shrinkVertically(
                    shrinkTowards = Alignment.Top,
                    animationSpec = tween(AppMotion.DurationShort, easing = AppMotion.EmphasizedAccelerateEasing),
                ),
    ) {
        lastNumberPad?.let { pad ->
            SearchNumberPad(
                state = pad,
                // Takes the keyboard's place: as it rises the pad gives up its height and the
                // search bar rides on whichever of the two is taller.
                modifier = Modifier.collapseUnderRisingKeyboard(),
                containerColor = containerColor,
                extendBehindNavigationBar = true,
            )
        }
    }
}
