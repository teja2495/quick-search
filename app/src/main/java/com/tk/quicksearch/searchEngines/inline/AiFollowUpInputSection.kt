package com.tk.quicksearch.searchEngines.inline

import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.search.searchScreen.insetCardBackdrop
import com.tk.quicksearch.search.searchScreen.insetCardBackground
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppOutlinedTextField
import com.tk.quicksearch.shared.ui.components.dialogTextFieldColors
import androidx.compose.ui.graphics.Color
import com.tk.quicksearch.search.core.SearchBarStyle
import com.tk.quicksearch.search.core.SearchTarget
import com.tk.quicksearch.searchEngines.getId
import com.tk.quicksearch.searchEngines.compact.SearchEngineCard
import com.tk.quicksearch.searchEngines.extendToScreenEdges
import com.tk.quicksearch.searchEngines.shared.SearchTargetConstants
import com.tk.quicksearch.search.searchScreen.PredictedSubmitTarget
import com.tk.quicksearch.search.apps.rememberAppIcon
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.util.isLandscape
import com.tk.quicksearch.shared.util.isTablet
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm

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

    val dividerColor = compactTopDividerColor(showWallpaperBackground)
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
        Surface(
            modifier = modifier.extendToScreenEdges().insetCardBackdrop(true, RectangleShape),
            color =
                insetCardBackground(true, AppColors.getSearchEngineSectionBackground(showWallpaperBackground)),
            shape = RectangleShape,
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                HorizontalDivider(
                    color = dividerColor,
                    thickness = SearchEngineSectionConstants.COMPACT_TOP_DIVIDER_THICKNESS,
                )
                inputContent()
                LocalSearchEngineAreaFooter.current?.invoke(this)
            }
        }
    }
}

/** Overlay expand/collapse chevron shown when overlay controls are enabled. */
