package com.tk.quicksearch.widgets.calendarWidget

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.CalendarPreferences
import com.tk.quicksearch.settings.calendarSettings.CalendarAppTarget
import com.tk.quicksearch.settings.calendarSettings.DefaultCalendarDialog
import com.tk.quicksearch.settings.calendarSettings.discoverCalendarApps
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.TonalIconBadge
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Which app the widget's taps open. Until another app (or the system's choice) is picked here, it
 * shows and uses the app chosen in the Calendar Events settings.
 */
@Composable
internal fun CalendarWidgetAppSection(
    calendarApp: String?,
    onCalendarAppChange: (String?) -> Unit,
) {
    val context = LocalContext.current
    var showPicker by rememberSaveable { mutableStateOf(false) }
    val apps by produceState(initialValue = emptyList<CalendarAppTarget>(), context) {
        value = withContext(Dispatchers.IO) { discoverCalendarApps(context) }
    }
    val settingPackage = remember(context) { CalendarPreferences(context).getDefaultCalendarPackage() }
    val systemLabel = stringResource(R.string.common_theme_system)
    fun labelOf(packageName: String?): String =
        packageName?.let { pkg -> apps.firstOrNull { it.packageName == pkg }?.label ?: pkg } ?: systemLabel
    // The package the widget opens, or null for the system's choice.
    val selectedPackage =
        when (calendarApp) {
            null -> settingPackage
            CalendarWidgetConfig.SYSTEM_CALENDAR_APP -> null
            else -> calendarApp
        }
    val subtitle = labelOf(selectedPackage)

    SegmentedGroup {
        SegmentedTile(index = 0, count = 1, onClick = { showPicker = true }) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 72.dp)
                        .padding(horizontal = DesignTokens.SpacingLarge, vertical = DesignTokens.SpacingSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
            ) {
                TonalIconBadge(icon = MaterialSymbols.CalendarMonth)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.widget_calendar_app_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = MaterialSymbols.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(DesignTokens.IconSize),
                )
            }
        }
    }

    if (showPicker) {
        DefaultCalendarDialog(
            title = stringResource(R.string.widget_calendar_app_title),
            selectedPackageName = selectedPackage,
            onCalendarSelected = { packageName ->
                onCalendarAppChange(packageName ?: CalendarWidgetConfig.SYSTEM_CALENDAR_APP)
                showPicker = false
            },
            onDismiss = { showPicker = false },
        )
    }
}
