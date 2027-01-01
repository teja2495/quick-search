package com.tk.quicksearch.settings.shared

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.TonalIconBadgeContainer
import com.tk.quicksearch.shared.ui.components.TonalIconBadgeIconSize
import com.tk.quicksearch.shared.ui.components.TonalIconBadge

/** A [SettingsCardItem] as a tappable tile with a tonal icon badge. */
@Composable
fun SettingsSegmentNavigationRow(
    item: SettingsCardItem,
    index: Int,
    count: Int,
    /** Shows [SettingsCardItem.actionIcon] at the end, to match neighboring rows that have one. */
    showActionIcon: Boolean = false,
) {
    SegmentedTile(
        index = index,
        count = count,
        onClick = if (item.isEnabled) item.actionOnPress else null,
    ) {
        SegmentedTileRow(
            title = item.title,
            description = item.description,
            leading = { SettingsIconBadge(item) },
            trailing =
                if (showActionIcon) {
                    {
                        Icon(
                            imageVector = item.actionIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    null
                },
        )
    }
}

/**
 * A [SettingsCardItem]'s icon in a [TonalIconBadge]. Vector icons take the accent; drawables
 * with their own colors (brand marks) keep them unless the item sets a tint.
 */
@Composable
fun SettingsIconBadge(item: SettingsCardItem) {
    TonalIconBadgeContainer {
        when {
            item.iconBitmap != null ->
                Image(
                    bitmap = item.iconBitmap,
                    contentDescription = null,
                    modifier = Modifier.size(TonalIconBadgeIconSize),
                    contentScale = ContentScale.Fit,
                )
            item.icon != null ->
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = item.iconTint ?: AppColors.Accent,
                    modifier = Modifier.size(TonalIconBadgeIconSize),
                )
            item.iconResId != null ->
                Icon(
                    painter = painterResource(id = item.iconResId),
                    contentDescription = null,
                    tint = item.iconTint ?: Color.Unspecified,
                    modifier = Modifier.size(TonalIconBadgeIconSize),
                )
        }
    }
}
