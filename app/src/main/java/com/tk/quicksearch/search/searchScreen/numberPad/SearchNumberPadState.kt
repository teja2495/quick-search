package com.tk.quicksearch.search.searchScreen.numberPad

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Quick Search's own number pad, shown in place of the system keyboard.
 *
 * The search field attaches its [TextFieldState] so keys edit at the cursor, and reports its focus.
 * While the pad is requested the field blocks the system keyboard (see `SearchBar`), and
 * [NumberPadKeyboardController] turns every "hide keyboard" call (scroll, swipe, submit) into
 * hiding the pad, so it behaves like the keyboard it replaces.
 */
@Stable
class SearchNumberPadState internal constructor() {
    /** The user (or calculator mode) asked for the number pad instead of the system keyboard. */
    var isRequested by mutableStateOf(false)
        internal set

    /** Closed like a keyboard (back, scroll, swipe) while still requested; a field tap reopens it. */
    var isHiddenByUser by mutableStateOf(false)
        internal set

    var isFieldFocused by mutableStateOf(false)
        internal set

    /** Another surface (expanded section, search history) owns the bottom of the screen. */
    var isBlocked by mutableStateOf(false)

    val isVisible: Boolean
        get() = isRequested && !isHiddenByUser && isFieldFocused && !isBlocked

    /**
     * Switched back to letters and the system keyboard is on its way: the pad stays in place until
     * the keyboard has risen over it, so the search bar holds still instead of dropping and rising.
     */
    var isAwaitingKeyboard by mutableStateOf(false)
        private set

    /** Laid out where the keyboard goes: shown, or waiting for the keyboard to cover it. */
    val isOnScreen: Boolean
        get() = (isVisible || isAwaitingKeyboard) && isFieldFocused && !isBlocked

    internal suspend fun awaitKeyboardHandOff(keyboardRisen: suspend () -> Unit) {
        isAwaitingKeyboard = true
        try {
            withTimeoutOrNull(KeyboardHandOffTimeoutMs) { keyboardRisen() }
        } finally {
            isAwaitingKeyboard = false
        }
    }

    private var input: TextFieldState? = null
    private var onBackspaceWhenEmpty: () -> Unit = {}
    internal var onLettersKey: () -> Unit = {}

    internal fun attach(
        state: TextFieldState,
        onBackspaceWhenEmpty: () -> Unit,
    ) {
        input = state
        this.onBackspaceWhenEmpty = onBackspaceWhenEmpty
    }

    internal fun detach(state: TextFieldState) {
        if (input === state) {
            input = null
            isFieldFocused = false
        }
    }

    internal fun onFieldFocusChanged(focused: Boolean) {
        isFieldFocused = focused
    }

    internal fun type(text: String) {
        val state = input ?: return
        state.edit {
            val start = selection.min
            replace(start, selection.max, text)
            selection = TextRange(start + text.length)
        }
    }

    /** Returns false when there was nothing left to delete. */
    internal fun backspace(): Boolean {
        val state = input ?: return false
        val selection = state.selection
        if (state.text.isEmpty()) {
            onBackspaceWhenEmpty()
            return false
        }
        if (selection.collapsed && selection.min == 0) return false
        state.edit {
            if (selection.collapsed) {
                val end = selection.min
                delete(end - 1, end)
                this.selection = TextRange(end - 1)
            } else {
                val start = selection.min
                delete(start, selection.max)
                this.selection = TextRange(start)
            }
        }
        return true
    }

    internal fun onLetters() = onLettersKey()

    internal fun hide() {
        if (isRequested) isHiddenByUser = true
    }

    internal fun reveal() {
        isHiddenByUser = false
    }

    internal fun updateRequested(requested: Boolean) {
        if (requested && !isRequested) isHiddenByUser = false
        isRequested = requested
    }
}

// No keyboard comes (a hardware keyboard is attached, say): stop waiting and let the pad go.
private const val KeyboardHandOffTimeoutMs = 1_000L

internal val LocalSearchNumberPad = staticCompositionLocalOf<SearchNumberPadState?> { null }

/** Routes keyboard show/hide requests to the number pad while it stands in for the keyboard. */
private class NumberPadKeyboardController(
    private val padState: SearchNumberPadState,
    private val delegate: SoftwareKeyboardController?,
) : SoftwareKeyboardController {
    override fun show() {
        if (padState.isRequested) {
            padState.reveal()
        } else {
            delegate?.show()
        }
    }

    override fun hide() {
        padState.hide()
        delegate?.hide()
    }
}

/**
 * Remembers the search screen's number pad and provides it, plus a keyboard controller that drives
 * it, to [content].
 *
 * The pad is requested when [manuallySwitched] (the Number Keyboard pill) or in calculator mode,
 * unless the user switched calculator mode back to letters with the pad's ABC key.
 */
@Composable
internal fun ProvideSearchNumberPad(
    manuallySwitched: Boolean,
    isCalculatorMode: Boolean,
    focusRequester: FocusRequester,
    onToggleManualSwitch: () -> Unit,
    content: @Composable (SearchNumberPadState) -> Unit,
) {
    val padState = remember { SearchNumberPadState() }
    val systemKeyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val imeTarget = WindowInsets.imeAnimationTarget
    var calculatorUsesLetters by remember(isCalculatorMode) { mutableStateOf(false) }
    val requested = manuallySwitched || (isCalculatorMode && !calculatorUsesLetters)
    val latestManual by rememberUpdatedState(manuallySwitched)
    padState.onLettersKey = {
        if (latestManual) onToggleManualSwitch() else calculatorUsesLetters = true
    }
    padState.updateRequested(requested)

    var hadRequestedPad by remember { mutableStateOf(false) }
    LaunchedEffect(requested) {
        if (requested) {
            hadRequestedPad = true
            systemKeyboard?.hide()
            if (!padState.isFieldFocused) runCatching { focusRequester.requestFocus() }
        } else if (hadRequestedPad && padState.isFieldFocused) {
            hadRequestedPad = false
            padState.awaitKeyboardHandOff {
                // Let the field restart its input session with the keyboard unblocked first.
                withFrameNanos { }
                systemKeyboard?.show()
                snapshotFlow {
                    val target = imeTarget.getBottom(density)
                    target > 0 && ime.getBottom(density) >= target
                }.first { it }
            }
        } else {
            hadRequestedPad = false
        }
    }

    BackHandler(enabled = padState.isVisible) { padState.hide() }

    val controller = remember(padState, systemKeyboard) { NumberPadKeyboardController(padState, systemKeyboard) }
    CompositionLocalProvider(
        LocalSearchNumberPad provides padState,
        LocalSoftwareKeyboardController provides controller,
    ) {
        content(padState)
    }
}
