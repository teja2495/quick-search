package com.tk.quicksearch.search.searchScreen

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.search.data.preferences.HomeGesture
import com.tk.quicksearch.search.data.preferences.HomeSwipeGestureAction
import com.tk.quicksearch.search.data.preferences.homeDoubleTapDefaultAction
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.permissions.LockScreenAccessibilityDisclosureDialog
import com.tk.quicksearch.shared.permissions.shouldShowAccessibilityDisclosure
import com.tk.quicksearch.shared.util.cachedDefaultHomeAppStatus

/**
 * The double-tap action used while the user hasn't picked one: Sleep as the default launcher with
 * the accessibility service turned on, otherwise None. It is never saved, so it follows both.
 */
internal fun homeDoubleTapDefault(context: Context, isDefaultLauncher: Boolean): HomeSwipeGestureAction =
    homeDoubleTapDefaultAction(isDefaultLauncher) {
        canLockScreen && hasAccessibilityGrant(context)
    }

/** Accessibility services can lock the screen from Android 9. */
private val canLockScreen: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

private fun hasAccessibilityGrant(context: Context): Boolean =
    LockScreenAccessibilityService.isEnabled(context) ||
        LockScreenAccessibilityService.isTurnedOnInSettings(context)

/** The user's double-tap choice, or the default. Looks up the service only when nothing is saved. */
internal fun UserAppPreferences.homeDoubleTapAction(
    context: Context,
    isDefaultLauncher: Boolean,
): HomeSwipeGestureAction =
    savedActionFor(HomeGesture.DOUBLE_TAP) ?: homeDoubleTapDefault(context, isDefaultLauncher)

/** True when only the missing accessibility permission keeps an unset double tap from being Sleep. */
internal fun UserAppPreferences.homeDoubleTapNeedsAccessibility(
    context: Context,
    isDefaultLauncher: Boolean,
): Boolean =
    isDefaultLauncher &&
        canLockScreen &&
        savedActionFor(HomeGesture.DOUBLE_TAP) == null &&
        !hasAccessibilityGrant(context)

/**
 * Hosts the accessibility popup for an unset double tap. The returned function opens it when the
 * permission is what's missing, and returns whether it did.
 */
@Composable
internal fun rememberDoubleTapAccessibilityPrompt(): () -> Boolean {
    val context = LocalContext.current
    var isVisible by remember { mutableStateOf(false) }
    if (isVisible) {
        LockScreenAccessibilityDisclosureDialog(
            onAgree = {
                isVisible = false
                LockScreenAccessibilityService.openAccessibilitySettings(context)
            },
            onDismiss = { isVisible = false },
        )
    }
    return remember(context) {
        {
            UserAppPreferences(context.applicationContext)
                .homeDoubleTapNeedsAccessibility(context, context.cachedDefaultHomeAppStatus())
                .also { needsAccessibility ->
                    if (!needsAccessibility) return@also
                    if (shouldShowAccessibilityDisclosure) {
                        isVisible = true
                    } else {
                        LockScreenAccessibilityService.openAccessibilitySettings(context)
                    }
                }
        }
    }
}
