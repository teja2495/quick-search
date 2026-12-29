package com.tk.quicksearch.shared.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/** Square size for the icon buttons beside the sort button, so the row reads as one band. */
val SortRowIconButtonSize = DesignTokens.TonalSettingsButtonHeight

/** The sort button's own fill and content colors, for the icon buttons beside it. */
@Composable
internal fun sortRowIconButtonColors(): IconButtonColors {
    val colors = AppButtonTone.Accent.tonalColors()
    return IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = colors.containerColor,
        contentColor = colors.contentColor,
    )
}

/**
 * A full-width sort row: a Material 3 split button whose leading part ("Sort by" over the chosen
 * order) stretches across the free space and opens the criteria menu, and whose trailing part
 * flips the direction; then [trailingActions] (use [SortRowIconButtonSize] and
 * [sortRowIconButtonColors] for their buttons).
 */
@Composable
fun <T> AppSortControls(
    options: List<T>,
    selectedOption: T,
    optionLabel: @Composable (T) -> String,
    onOptionSelected: (T) -> Unit,
    isAscending: Boolean,
    onAscendingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    trailingActions: @Composable RowScope.() -> Unit = {},
) {
    var isMenuExpanded by remember { mutableStateOf(false) }
    var buttonWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val pillLabel = stringResource(R.string.settings_app_sort_by_format, optionLabel(selectedOption))

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        Row(
            modifier = Modifier.weight(1f).onSizeChanged { buttonWidthPx = it.width },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                // Two lines, a small "Sort by" over the chosen order, so the order name has the
                // full width instead of being truncated after the prefix.
                AppTonalButton(
                    onClick = { isMenuExpanded = true },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = DesignTokens.TonalSettingsButtonHeight),
                    shapes = connectedButtonShapes(isStart = true, isEnd = false),
                    contentPadding =
                        PaddingValues(
                            start = DesignTokens.SpacingXXLarge,
                            end = DesignTokens.SpacingMedium,
                            top = DesignTokens.SpacingXSmall,
                            bottom = DesignTokens.SpacingXSmall,
                        ),
                ) {
                    Column(
                        modifier = Modifier.weight(1f).clearAndSetSemantics { contentDescription = pillLabel },
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_app_sort_by_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalContentColor.current.copy(alpha = AppColors.ContentStrongAlpha),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = optionLabel(selectedOption),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val arrowRotation by animateFloatAsState(
                        targetValue = if (isMenuExpanded) 180f else 0f,
                        animationSpec = AppMotion.fastSpatial(),
                        label = "sortMenuArrow",
                    )
                    Icon(
                        imageVector = MaterialSymbols.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(DesignTokens.IconSize).rotate(arrowRotation),
                    )
                }
                AppDropdownMenu(
                    expanded = isMenuExpanded,
                    onDismissRequest = { isMenuExpanded = false },
                    modifier = Modifier.width(with(density) { buttonWidthPx.toDp() }),
                    offset = DpOffset(0.dp, DesignTokens.SpacingXSmall),
                    focusable = true,
                ) {
                    options.forEach { option ->
                        AppSelectableDropdownMenuItem(
                            text = optionLabel(option),
                            selected = option == selectedOption,
                            onClick = {
                                onOptionSelected(option)
                                isMenuExpanded = false
                            },
                        )
                    }
                }
            }
            val ascendingLabel = stringResource(R.string.settings_app_sort_ascending)
            val descendingLabel = stringResource(R.string.settings_app_sort_descending)
            val directionAction = if (isAscending) descendingLabel else ascendingLabel
            val directionState = if (isAscending) ascendingLabel else descendingLabel
            AppPlainTooltip(text = directionAction) {
                AppTonalButton(
                    onClick = { onAscendingChange(!isAscending) },
                    modifier =
                        Modifier
                            .size(SortRowIconButtonSize)
                            .semantics { stateDescription = directionState },
                    shapes = connectedButtonShapes(isStart = false, isEnd = true),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    Icon(
                        imageVector = if (isAscending) MaterialSymbols.ArrowUpward else MaterialSymbols.ArrowDownward,
                        contentDescription = directionAction,
                        modifier = Modifier.size(DesignTokens.IconSize),
                    )
                }
            }
        }
        trailingActions()
    }
}
