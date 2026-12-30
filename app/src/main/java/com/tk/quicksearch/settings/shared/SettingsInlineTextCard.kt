package com.tk.quicksearch.settings.shared

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * A long text setting edited in place, such as the AI personal context. Laid out like the Home quick
 * note card, in the settings card color: a title over a borderless field.
 */
@Composable
internal fun SettingsInlineTextCard(
        title: String,
        hint: String,
        value: String,
        onValueChange: (String) -> Unit,
        enabled: Boolean = true,
) {
        val textAlpha = if (enabled) 1f else AppColors.DisabledContentAlpha
        val textState = rememberTextFieldState(value)
        val currentValue by rememberUpdatedState(value)
        val currentOnValueChange by rememberUpdatedState(onValueChange)
        LaunchedEffect(value) {
                if (textState.text.toString() != value) textState.setTextAndPlaceCursorAtEnd(value)
        }
        LaunchedEffect(textState) {
                snapshotFlow { textState.text.toString() }.collect { text ->
                        if (text != currentValue) currentOnValueChange(text)
                }
        }
        // Focusable only after a touch lands on it, so initial or restored focus never parks a
        // caret here when the screen opens; it locks again once focus leaves.
        var focusUnlockedByTouch by remember { mutableStateOf(false) }
        var isFieldFocused by remember { mutableStateOf(false) }
        val focusManager = LocalFocusManager.current
        val density = LocalDensity.current
        val imeInsets = WindowInsets.ime
        val isImeVisible by remember(imeInsets, density) {
                derivedStateOf { imeInsets.getBottom(density) > 0 }
        }
        // Closing the keyboard (back gesture, IME hide button) ends editing so no caret lingers.
        // Wait for the keyboard to show first, so a fresh tap isn't cleared before it opens.
        var imeShownWhileFocused by remember { mutableStateOf(false) }
        LaunchedEffect(isFieldFocused, isImeVisible) {
                if (!isFieldFocused) {
                        imeShownWhileFocused = false
                } else if (isImeVisible) {
                        imeShownWhileFocused = true
                } else if (imeShownWhileFocused) {
                        focusManager.clearFocus()
                }
        }
        Surface(
                modifier = Modifier.fillMaxWidth().heightIn(min = InlineTextCardMinHeight),
                shape = AppShapes.widgetPanelCard,
                color = AppColors.getSettingsCardContainerColor(),
        ) {
                Column(
                        modifier = Modifier.fillMaxWidth().padding(DesignTokens.SpacingLarge),
                        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
                ) {
                        Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha),
                        )
                        BasicTextField(
                                state = textState,
                                enabled = enabled,
                                modifier =
                                        Modifier.fillMaxWidth()
                                                .pointerInput(Unit) {
                                                        awaitEachGesture {
                                                                awaitFirstDown(
                                                                        requireUnconsumed = false,
                                                                        pass = PointerEventPass.Initial,
                                                                )
                                                                focusUnlockedByTouch = true
                                                        }
                                                }
                                                .focusProperties { canFocus = focusUnlockedByTouch }
                                                .onFocusChanged { state ->
                                                        isFieldFocused = state.isFocused
                                                        if (!state.isFocused) focusUnlockedByTouch = false
                                                },
                                lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 8),
                                textStyle =
                                        MaterialTheme.typography.bodyLarge.copy(
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha),
                                        ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                decorator = { inner ->
                                        if (textState.text.isEmpty()) {
                                                Text(
                                                        text = hint,
                                                        style = MaterialTheme.typography.bodyLarge,
                                                        // Dimmed to match the quick note's hint.
                                                        color =
                                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                                        alpha = AppColors.ContentSecondaryAlpha * textAlpha,
                                                                ),
                                                )
                                        }
                                        inner()
                                },
                        )
                }
        }
}

private val InlineTextCardMinHeight = 164.dp
