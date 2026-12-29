package com.tk.quicksearch.search.apps

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.components.SortRowIconButtonSize
import com.tk.quicksearch.shared.ui.components.sortRowIconButtonColors
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.flow.first

/**
 * All Apps search mode header: a borderless tonal pill search field, as tall as the sort row's
 * buttons, with a close button beside it. The keyboard opens only once [isSettled] reports the
 * header swap has finished, so it doesn't resize the drawer mid-animation.
 */
@Composable
internal fun AllAppsSearchRow(
        queryState: TextFieldState,
        focusRequester: FocusRequester,
        isSettled: () -> Boolean,
        onClose: () -> Unit,
) {
    val keyboardController = LocalSoftwareKeyboardController.current
    val currentIsSettled by rememberUpdatedState(isSettled)
    LaunchedEffect(Unit) {
        snapshotFlow { currentIsSettled() }.first { it }
        focusRequester.requestFocus()
        keyboardController?.show()
    }
    val placeholder = stringResource(R.string.app_notifications_search_apps)
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        BasicTextField(
            state = queryState,
            modifier =
                Modifier
                    .weight(1f)
                    .height(SortRowIconButtonSize)
                    .focusRequester(focusRequester)
                    .semantics { contentDescription = placeholder },
            textStyle = textStyle,
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(AppColors.Accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { keyboardController?.hide() },
            decorator = { innerTextField ->
                Row(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .clip(AppShapes.full)
                            .background(AppColors.AccentTintTonal)
                            .padding(horizontal = DesignTokens.SpacingLarge),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
                ) {
                    Icon(
                        imageVector = MaterialSymbols.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(DesignTokens.IconSize),
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (queryState.text.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = textStyle,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    }
                }
            },
        )
        val closeLabel = stringResource(R.string.common_close)
        AppIconButton(
            onClick = onClose,
            tooltip = closeLabel,
            style = AppIconButtonStyle.Tonal,
            colors = sortRowIconButtonColors(),
            modifier = Modifier.size(SortRowIconButtonSize),
        ) {
            Icon(imageVector = MaterialSymbols.Close, contentDescription = closeLabel)
        }
    }
}
