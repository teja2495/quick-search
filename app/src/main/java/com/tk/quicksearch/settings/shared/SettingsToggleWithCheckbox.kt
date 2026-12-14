package com.tk.quicksearch.settings.shared

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.tk.quicksearch.shared.ui.components.SegmentedTileContentPadding
import com.tk.quicksearch.shared.ui.components.SegmentedTileToggleHorizontalPadding
import com.tk.quicksearch.shared.ui.components.SettingsRevealVisibility

/**
 * A [SettingsToggleRow] with one [SettingsNestedCheckbox] below it that shows only while the toggle
 * is on. Place it inside a segmented tile.
 */
@Composable
fun SettingsToggleWithCheckbox(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    checkboxLabel: String,
    checkboxChecked: Boolean,
    onCheckboxChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
) {
    Column(modifier = modifier) {
        SettingsToggleRow(
            title = title,
            subtitle = subtitle,
            checked = checked,
            onCheckedChange = onCheckedChange,
            leadingIcon = leadingIcon,
        )
        SettingsRevealVisibility(visible = checked) {
            SettingsNestedCheckbox(
                label = checkboxLabel,
                checked = checkboxChecked,
                onCheckedChange = onCheckboxChange,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = SegmentedTileToggleHorizontalPadding,
                            end = SegmentedTileToggleHorizontalPadding,
                            bottom = SegmentedTileContentPadding,
                        ),
            )
        }
    }
}
