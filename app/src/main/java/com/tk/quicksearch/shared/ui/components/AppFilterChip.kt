package com.tk.quicksearch.shared.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/** Unselected look of an [AppFilterChip]. */
enum class AppFilterChipStyle {
    /** Transparent with a divider-colored outline (Material's default filter chip). */
    Outlined,

    /** Filled with the accent's tonal tint and no outline, for chips inside a tonal surface. */
    Tonal,
}

/**
 * Material 3 filter chip: a pill that fills with the accent when selected. [showSelectedCheck]
 * adds the leading check Material uses for multi-select chips; leave it off for single-select
 * rows such as type filters. Over a wallpaper, pass the wallpaper-aware [unselectedLabelColor]
 * and [unselectedBorderColor].
 *
 * [icon] turns the chip into a taller rounded-rectangle option box: the option's icon leads the
 * label and swaps to a check while selected, as Material does for filter chips with icons, and both
 * center in the chip so chips given equal widths (`Modifier.weight(1f)`) fill a row evenly. Only
 * pass it to chips that get a width from their parent: the centered content fills that width.
 */
@Composable
fun AppFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    style: AppFilterChipStyle = AppFilterChipStyle.Outlined,
    showSelectedCheck: Boolean = false,
    unselectedLabelColor: Color = MaterialTheme.colorScheme.onSurface,
    unselectedBorderColor: Color = AppColors.SettingsDivider,
    icon: ImageVector? = null,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = {
            if (icon == null) {
                Text(text = label)
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (selected) MaterialSymbols.Check else icon,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                    Text(
                        text = label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
        },
        modifier = if (icon == null) modifier else modifier.heightIn(min = DesignTokens.ButtonHeightSmall),
        leadingIcon =
            if (icon == null && showSelectedCheck && selected) {
                {
                    Icon(
                        imageVector = MaterialSymbols.Check,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                }
            } else {
                null
            },
        shape = if (icon == null) AppShapes.full else AppShapes.medium,
        colors =
            FilterChipDefaults.filterChipColors(
                containerColor =
                    when (style) {
                        AppFilterChipStyle.Outlined -> Color.Transparent
                        AppFilterChipStyle.Tonal -> AppColors.AccentTintTonal
                    },
                labelColor = unselectedLabelColor,
                selectedContainerColor = AppColors.Accent,
                selectedLabelColor = AppColors.OnAccent,
                selectedLeadingIconColor = AppColors.OnAccent,
            ),
        border =
            when (style) {
                AppFilterChipStyle.Outlined ->
                    FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = selected,
                        borderColor = unselectedBorderColor,
                        selectedBorderColor = Color.Transparent,
                    )
                AppFilterChipStyle.Tonal -> null
            },
    )
}
