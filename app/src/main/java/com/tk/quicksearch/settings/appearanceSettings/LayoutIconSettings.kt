package com.tk.quicksearch.settings.appearanceSettings

import androidx.compose.material3.Icon
import com.tk.quicksearch.search.data.preferences.AppColumns
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.search.apps.AppIconShape
import com.tk.quicksearch.search.apps.rememberAppIconCornerPercent
import com.tk.quicksearch.settings.settingsScreen.circularAppIconBitmap
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.tk.quicksearch.search.data.preferences.UiPreferences
import com.tk.quicksearch.shared.ui.components.ChoiceOption
import com.tk.quicksearch.shared.ui.components.ConnectedChoiceGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileContent
import com.tk.quicksearch.shared.ui.components.ExpandableSegmentedGroup
import com.tk.quicksearch.settings.shared.SettingsToggleSliderDetails
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import com.tk.quicksearch.shared.ui.components.AppSlider
import com.tk.quicksearch.shared.ui.components.SegmentedTileContentPadding
import com.tk.quicksearch.shared.ui.components.SegmentedTileToggleHorizontalPadding
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.settings.shared.SettingsToggleRow
import com.tk.quicksearch.settings.shared.SettingsToggleWithCheckbox
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticToggle
import com.tk.quicksearch.shared.util.currentAppColumnsRange

/**
 * Collapsible Apps card: icon size, grid columns, app labels (with full names), icon shape, icon
 * pack, and themed icons.
 */
@Composable
fun AppIconCard(
        showAppLabels: Boolean,
        onToggleAppLabels: (Boolean) -> Unit,
        showFullAppNames: Boolean = false,
        onToggleFullAppNames: (Boolean) -> Unit = {},
        appGridColumns: AppColumns = AppColumns.Default,
        onSetAppGridColumns: (AppColumns) -> Unit = {},
        allAppsColumns: AppColumns = AppColumns.Default,
        onSetAllAppsColumns: (AppColumns) -> Unit = {},
        appIconSizeStep: Int = UiPreferences.DEFAULT_APP_ICON_SIZE_STEP,
        onSetAppIconSizeStep: (Int) -> Unit = {},
        iconPackTitle: String,
        iconPackDescription: String,
        onIconPackClick: () -> Unit,
        appIconShape: AppIconShape,
        onSetAppIconShape: (AppIconShape) -> Unit,
        onSetAppIconCornerPercent: (Int) -> Unit = {},
        showThemedIconsToggle: Boolean = false,
        themedIconsEnabled: Boolean = false,
        onThemedIconsToggle: (Boolean) -> Unit = {},
        expanded: Boolean = true,
        onExpandedChange: (Boolean) -> Unit = {},
        modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    var lastIconSizeStep by remember { mutableStateOf(appIconSizeStep) }
    LaunchedEffect(appIconSizeStep) {
        lastIconSizeStep = appIconSizeStep
    }

    // The header tile, then size, labels, icon pack and shape, plus columns and themed icons.
    val count = 6 + (if (showThemedIconsToggle) 1 else 0)
    ExpandableSegmentedGroup(
        title = stringResource(R.string.section_apps),
        icon = MaterialSymbols.Apps,
        description = stringResource(R.string.settings_apps_card_desc),
        expanded = expanded,
        onExpandedChange = onExpandedChange,
        tileCount = count,
        modifier = modifier,
        firstTileContent = null,
    ) {
        var index = 1
        SegmentedTile(index = index++, count = count) {
                SettingsToggleRow(
                        title = stringResource(R.string.settings_app_icon_size_title),
                        checked = true,
                        onCheckedChange = {},
                        sliderDetails =
                                SettingsToggleSliderDetails(
                                        value = appIconSizeStep.toFloat(),
                                        onValueChange = { value ->
                                            val step = value.toInt()
                                            if (step != lastIconSizeStep) {
                                                hapticToggle(view)()
                                                lastIconSizeStep = step
                                            }
                                            onSetAppIconSizeStep(step)
                                        },
                                        valueRange =
                                                UiPreferences.MIN_APP_ICON_SIZE_STEP.toFloat()..
                                                        UiPreferences.MAX_APP_ICON_SIZE_STEP.toFloat(),
                                        steps =
                                                UiPreferences.MAX_APP_ICON_SIZE_STEP -
                                                        UiPreferences.MIN_APP_ICON_SIZE_STEP - 1,
                                        valueLabel =
                                                stringResource(
                                                        R.string.settings_app_icon_size_percent,
                                                        UiPreferences.appIconSizePercent(appIconSizeStep),
                                                ),
                                        valueLabelWidth = 44.dp,
                                ),
                        isFirstItem = true,
                        showSwitch = false,
                )
        }

        SegmentedTile(index = index++, count = count) {
            SegmentedTileContent {
                Text(
                        text = stringResource(R.string.settings_app_columns_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                )
                AppColumnsChoices(
                        appColumns = appGridColumns,
                        onSelectAppColumns = onSetAppGridColumns,
                        allAppsColumns = allAppsColumns,
                        onSelectAllAppsColumns = onSetAllAppsColumns,
                )
            }
        }

        SegmentedTile(index = index++, count = count) {
            // App Labels, with the full-names option nested below while labels are on.
            SettingsToggleWithCheckbox(
                    title = stringResource(R.string.settings_show_app_labels_title),
                    subtitle = stringResource(R.string.settings_show_app_labels_desc),
                    checked = showAppLabels,
                    onCheckedChange = onToggleAppLabels,
                    checkboxLabel = stringResource(R.string.full_app_names_checkbox_label),
                    checkboxChecked = showFullAppNames,
                    onCheckboxChange = onToggleFullAppNames,
            )
        }

        if (showThemedIconsToggle) {
            SegmentedTile(index = index++, count = count) {
                SettingsToggleRow(
                        title = stringResource(R.string.settings_themed_icons_title),
                        subtitle = stringResource(R.string.settings_themed_icons_desc),
                        checked = themedIconsEnabled,
                        onCheckedChange = onThemedIconsToggle,
                        showDivider = false,
                )
            }
        }

        SegmentedTile(index = index++, count = count, onClick = onIconPackClick) {
            SegmentedTileRow(
                title = iconPackTitle,
                description = iconPackDescription,
                trailing = {
                    Icon(
                        imageVector = MaterialSymbols.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
            )
        }

        SegmentedTile(index = index, count = count) {
                AppIconShapeRow(
                        appIconShape = appIconShape,
                        onSetAppIconShape = onSetAppIconShape,
                        onSetAppIconCornerPercent = onSetAppIconCornerPercent,
                )
        }
    }
}

/**
 * Circular App Icons switch with its description. When on, a full-width corner radius slider
 * appears below, with a live preview of the Quick Search icon aligned under the switch.
 */
@Composable
private fun AppIconShapeRow(
        appIconShape: AppIconShape,
        onSetAppIconShape: (AppIconShape) -> Unit,
        onSetAppIconCornerPercent: (Int) -> Unit,
) {
    val enabled = appIconShape == AppIconShape.CIRCLE
    Column(modifier = Modifier.animateContentSize(animationSpec = AppMotion.defaultSpatial())) {
        SettingsToggleRow(
                title = stringResource(R.string.settings_circular_app_icons_title),
                subtitle = stringResource(R.string.settings_circular_app_icons_desc),
                checked = enabled,
                onCheckedChange = { checked ->
                    onSetAppIconShape(if (checked) AppIconShape.CIRCLE else AppIconShape.DEFAULT)
                },
                isFirstItem = false,
                isLastItem = false,
        )
        if (enabled) {
            AppIconCornerSlider(
                    onSetAppIconCornerPercent = onSetAppIconCornerPercent,
                    modifier =
                            Modifier.padding(
                                    start = SegmentedTileToggleHorizontalPadding,
                                    end = SegmentedTileToggleHorizontalPadding,
                                    bottom = SegmentedTileContentPadding,
                            ),
            )
        }
    }
}

/** Corner radius slider for circular app icons, with a live preview of the Quick Search icon. */
@Composable
internal fun AppIconCornerSlider(
        onSetAppIconCornerPercent: (Int) -> Unit,
        modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val cornerPercent = rememberAppIconCornerPercent()
    var lastCornerPercent by remember { mutableStateOf(cornerPercent) }
    LaunchedEffect(cornerPercent) { lastCornerPercent = cornerPercent }
    Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
    ) {
        AppSlider(
                value = cornerPercent.toFloat(),
                onValueChange = { value ->
                    val percent = UiPreferences.normalizeAppIconCornerPercent(value.roundToInt())
                    if (percent != lastCornerPercent) {
                        hapticToggle(view)()
                        lastCornerPercent = percent
                        onSetAppIconCornerPercent(percent)
                    }
                },
                valueRange =
                        UiPreferences.MIN_APP_ICON_CORNER_PERCENT.toFloat()..
                                UiPreferences.MAX_APP_ICON_CORNER_PERCENT.toFloat(),
                steps =
                        (UiPreferences.MAX_APP_ICON_CORNER_PERCENT -
                                UiPreferences.MIN_APP_ICON_CORNER_PERCENT) /
                                UiPreferences.APP_ICON_CORNER_PERCENT_STEP - 1,
                modifier = Modifier.weight(1f),
        )
        AppIconCornerPreview(cornerPercent = cornerPercent)
    }
}

/** The Quick Search icon, full-bleed and clipped to [cornerPercent] so slider changes show at once. */
@Composable
private fun AppIconCornerPreview(cornerPercent: Int) {
    val context = LocalContext.current
    val icon by
            produceState<ImageBitmap?>(initialValue = null, context) {
                value =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                circularAppIconBitmap(
                                                context.packageManager.getApplicationIcon(context.packageName),
                                        )
                                        .asImageBitmap()
                            }.getOrNull()
                        }
            }
    val shape = remember(cornerPercent) { RoundedCornerShape(cornerPercent) }
    Box(modifier = Modifier.size(DesignTokens.IconSizeXLarge).clip(shape)) {
        icon?.let { bitmap ->
            Image(
                    bitmap = bitmap,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Apps Per Row choices: one for the app suggestions and app results, one for the All Apps drawer.
 * Offers the options for the current window width; each width range keeps its own choice.
 * Shared by the settings tile and the setting's search result.
 */
@Composable
internal fun AppColumnsChoices(
        appColumns: AppColumns,
        onSelectAppColumns: (AppColumns) -> Unit,
        allAppsColumns: AppColumns,
        onSelectAllAppsColumns: (AppColumns) -> Unit,
        modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium)) {
        AppColumnsChoice(
                label = stringResource(R.string.settings_app_columns_suggestions_and_results),
                columns = appColumns,
                onSelectColumns = onSelectAppColumns,
        )
        AppColumnsChoice(
                label = stringResource(R.string.settings_app_columns_all_apps_drawer),
                columns = allAppsColumns,
                onSelectColumns = onSelectAllAppsColumns,
        )
    }
}

@Composable
private fun AppColumnsChoice(
        label: String,
        columns: AppColumns,
        onSelectColumns: (AppColumns) -> Unit,
) {
    val range = currentAppColumnsRange()
    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
        Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ConnectedChoiceGroup(
                options = range.options.map { ChoiceOption(it, it.toString()) },
                selected = columns[range],
                onSelect = { count -> if (count != columns[range]) onSelectColumns(columns.with(range, count)) },
        )
    }
}
