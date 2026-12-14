package com.tk.quicksearch.searchEngines.engineStrip

import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.search.searchScreen.BottomChromeBand
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppOutlinedTextField
import com.tk.quicksearch.shared.ui.components.dialogTextFieldColors
import androidx.compose.ui.graphics.Color
import com.tk.quicksearch.search.core.SearchBarStyle
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens

@Composable
internal fun AiFollowUpInputSection(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    showWallpaperBackground: Boolean,
    modifier: Modifier = Modifier,
    useInsetContainer: Boolean = false,
    insetOverlap: Dp = SearchEngineSectionConstants.INSET_CONTAINER_OVERLAP,
    insetFullBleedFraction: () -> Float = { 0f },
    insetCardStyle: InsetCardStyle? = null,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val submit = {
        if (value.isNotBlank()) {
            onSend()
        }
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    val inputContent: @Composable ColumnScope.() -> Unit = {
        AppOutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = SearchEngineSectionConstants.HORIZONTAL_PADDING,
                        // The unfilled field's 56dp min height already gives the text room.
                        vertical = DesignTokens.SpacingXSmall,
                    )
                    .focusRequester(focusRequester),
            // Borderless, unfilled field with a hint instead of a floating label.
            label = null,
            placeholder = { Text(stringResource(R.string.direct_search_follow_up_hint)) },
            trailingIcon = {
                AppIconButton(
                    onClick = submit,
                    enabled = value.isNotBlank(),
                    tooltip = stringResource(R.string.dialog_send),
                ) {
                    Icon(
                        imageVector = MaterialSymbols.Send,
                        contentDescription = stringResource(R.string.dialog_send),
                    )
                }
            },
            singleLine = true,
            shape = AppShapes.inlineInput,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { submit() }),
            colors =
                dialogTextFieldColors(unfocusedIndicatorColor = Color.Transparent).copy(
                    focusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
        )
    }
    if (useInsetContainer) {
        InsetSearchCard(
            style = insetCardStyle ?: rememberInsetCardStyle(SearchBarStyle(), showWallpaperBackground),
            overlap = insetOverlap,
            fullBleedFraction = insetFullBleedFraction,
            modifier = modifier,
            content = inputContent,
        )
    } else {
        BottomChromeBand(showWallpaperBackground = showWallpaperBackground, modifier = modifier) {
            inputContent()
            LocalSearchEngineAreaFooter.current?.invoke(this)
        }
    }
}
