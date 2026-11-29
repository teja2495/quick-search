package com.tk.quicksearch.search.searchScreen.numberPad

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.HapticFeedbackConstantsCompat
import com.tk.quicksearch.R
import com.tk.quicksearch.search.searchScreen.opaqueInsetCardBackground
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.pressMorphShape
import com.tk.quicksearch.shared.util.performHapticFeedbackSafely
import kotlinx.coroutines.delay

/** What a key looks like: Material 3 Expressive calculator roles, from quietest to loudest. */
private enum class NumberPadKeyRole { Digit, Operator, Letters, Delete }

private sealed interface NumberPadKey {
    val role: NumberPadKeyRole

    /** Types [text]; [label] is what the key shows when it differs (the minus sign). */
    data class Input(
        val text: String,
        val label: String = text,
        override val role: NumberPadKeyRole,
    ) : NumberPadKey

    data object Letters : NumberPadKey {
        override val role = NumberPadKeyRole.Letters
    }

    data object Delete : NumberPadKey {
        override val role = NumberPadKeyRole.Delete
    }
}

private fun digit(text: String) = NumberPadKey.Input(text, role = NumberPadKeyRole.Digit)

private fun operator(
    text: String,
    label: String = text,
) = NumberPadKey.Input(text, label, NumberPadKeyRole.Operator)

// Phone-keypad digit order (1 2 3 on top), like the system number keyboards it replaces. Every
// symbol here is one the calculator understands.
private val NumberPadRows: List<List<NumberPadKey>> =
    listOf(
        listOf(digit("1"), digit("2"), digit("3"), operator("("), operator(")")),
        listOf(digit("4"), digit("5"), digit("6"), operator("+"), operator("-", label = "−")),
        listOf(digit("7"), digit("8"), digit("9"), operator("×"), operator("÷")),
        listOf(NumberPadKey.Letters, digit("0"), operator("."), operator("%"), NumberPadKey.Delete),
    )

/**
 * Quick Search's number pad: a Material 3 Expressive keypad of filled tonal keys (digits on the
 * surface container, symbols on secondary, delete on primary) that are pills at rest and morph to
 * rounded squares while pressed, like Material's expressive buttons.
 *
 * It sits where the system keyboard would, on an opaque [containerColor] matching the engine card
 * above it, and carries that surface down behind the navigation bar when [extendBehindNavigationBar].
 */
@Composable
internal fun SearchNumberPad(
    state: SearchNumberPadState,
    containerColor: Color,
    modifier: Modifier = Modifier,
    isOverlayPresentation: Boolean = false,
    extendBehindNavigationBar: Boolean = false,
) {
    val backgroundColor =
        if (isOverlayPresentation) {
            MaterialTheme.colorScheme.surfaceContainer
        } else {
            // Opaque, so neither the theme background nor the results show through.
            opaqueInsetCardBackground(containerColor)
        }
    val navigationBarBottom =
        if (extendBehindNavigationBar) WindowInsets.navigationBars.getBottom(LocalDensity.current) else 0
    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .drawBehind {
                    if (navigationBarBottom > 0) {
                        drawRect(
                            color = backgroundColor,
                            topLeft = Offset(0f, size.height),
                            size = Size(size.width, navigationBarBottom.toFloat()),
                        )
                    }
                },
        color = backgroundColor,
        tonalElevation = DesignTokens.ElevationLevel0,
    ) {
        // A keypad keeps its digit order in right-to-left languages, as phone dialers do.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(contentAlignment = Alignment.TopCenter) {
                Column(
                    modifier =
                        Modifier
                            .widthIn(max = NumberPadMaxWidth)
                            .fillMaxWidth()
                            .padding(
                                horizontal = DesignTokens.SpacingMedium,
                                vertical = DesignTokens.SpacingSmall,
                            ),
                    verticalArrangement = Arrangement.spacedBy(NumberPadKeySpacing),
                ) {
                    NumberPadRows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(NumberPadKeySpacing)) {
                            row.forEach { key -> NumberPadKeyButton(key, state) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.NumberPadKeyButton(
    key: NumberPadKey,
    state: SearchNumberPadState,
) {
    val view = LocalView.current
    val interactionSource = remember { MutableInteractionSource() }
    val keyTap = { performHapticFeedbackSafely(view, HapticFeedbackConstantsCompat.KEYBOARD_TAP) }
    // Holding delete repeats it, as on a keyboard; the release then must not delete once more.
    var repeatedWhilePressed by remember { mutableStateOf(false) }
    if (key is NumberPadKey.Delete) {
        val pressed by interactionSource.collectIsPressedAsState()
        LaunchedEffect(pressed) {
            if (!pressed) return@LaunchedEffect
            repeatedWhilePressed = false
            delay(DeleteRepeatStartMs)
            while (state.backspace()) {
                repeatedWhilePressed = true
                keyTap()
                delay(DeleteRepeatIntervalMs)
            }
        }
    }
    val (containerColor, contentColor) = key.role.colors()
    val lettersDescription = stringResource(R.string.keyboard_switch_back)
    Surface(
        onClick = {
            when (key) {
                is NumberPadKey.Input -> {
                    keyTap()
                    state.type(key.text)
                }
                NumberPadKey.Delete -> {
                    if (!repeatedWhilePressed) {
                        keyTap()
                        state.backspace()
                    }
                    repeatedWhilePressed = false
                }
                NumberPadKey.Letters -> {
                    keyTap()
                    state.onLetters()
                }
            }
        },
        modifier =
            Modifier
                .weight(1f)
                .height(NumberPadKeyHeight)
                .then(
                    if (key is NumberPadKey.Letters) {
                        Modifier.semantics { contentDescription = lettersDescription }
                    } else {
                        Modifier
                    },
                ),
        shape =
            pressMorphShape(
                interactionSource = interactionSource,
                rest = NumberPadKeyHeight / 2,
                pressed = DesignTokens.ButtonPressedCornerMedium,
            ),
        color = containerColor,
        contentColor = contentColor,
        interactionSource = interactionSource,
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (key) {
                is NumberPadKey.Input ->
                    Text(text = key.label, style = MaterialTheme.typography.headlineSmall)
                NumberPadKey.Letters ->
                    Text(
                        text = stringResource(R.string.number_pad_letters_key),
                        style = MaterialTheme.typography.titleMedium,
                    )
                NumberPadKey.Delete ->
                    Icon(
                        imageVector = MaterialSymbols.Backspace,
                        contentDescription = stringResource(R.string.dialog_delete),
                        modifier = Modifier.size(DesignTokens.IconSize),
                    )
            }
        }
    }
}

@Composable
private fun NumberPadKeyRole.colors(): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    return when (this) {
        NumberPadKeyRole.Digit -> scheme.surfaceContainerHighest to scheme.onSurface
        NumberPadKeyRole.Operator -> scheme.secondaryContainer to scheme.onSecondaryContainer
        NumberPadKeyRole.Letters -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        NumberPadKeyRole.Delete -> scheme.primaryContainer to scheme.onPrimaryContainer
    }
}

private val NumberPadKeyHeight = 52.dp
private val NumberPadKeySpacing = DesignTokens.SpacingSmall

// Keeps keys from stretching into wide bars on tablets and in landscape.
private val NumberPadMaxWidth = 560.dp
private const val DeleteRepeatStartMs = 400L
private const val DeleteRepeatIntervalMs = 60L
