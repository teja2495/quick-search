package com.tk.quicksearch.floatingButton

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.os.Build
import android.view.inputmethod.EditorInfo
import androidx.annotation.RequiresApi

/**
 * Types into the selected text field of any app next to the user's keyboard. It knows where the
 * cursor is, but never reads the field's text.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class VoiceTypingInputMethod(
    service: AccessibilityService,
    /** A text field was selected or left. [hasTextField] is up to date only after this returns. */
    private val onTextFieldChange: () -> Unit,
) : InputMethod(service) {
    private val spacing = DictationSpacing()

    val hasTextField: Boolean get() = currentInputStarted && currentInputConnection != null

    /** Types [text] at the cursor. Returns false when no text field is selected anymore. */
    fun type(text: String): Boolean {
        val connection = currentInputConnection?.takeIf { currentInputStarted } ?: return false
        connection.commitText(spacing.next(text), 1, null)
        return true
    }

    override fun onStartInput(
        attribute: EditorInfo,
        restarting: Boolean,
    ) {
        super.onStartInput(attribute, restarting)
        if (!restarting) spacing.reset()
        spacing.onCursorMoved(attribute.initialSelStart)
        onTextFieldChange()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        onTextFieldChange()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        spacing.onCursorMoved(newSelStart)
    }
}
