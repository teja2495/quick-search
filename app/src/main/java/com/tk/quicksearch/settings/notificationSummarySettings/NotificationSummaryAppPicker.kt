package com.tk.quicksearch.settings.notificationSummarySettings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.AppsRepository
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerAppIcon
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerIconBadge
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerMessage
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRow
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerRowSpacing
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerSearch
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PickerApp(
    val packageName: String,
    val label: String,
)

/** Picks the apps to summarize; an empty [selected] means all of them. Changes apply as they're made. */
@Composable
internal fun NotificationSummaryAppPicker(
    selected: Set<String>,
    onSelectedChange: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    // Apps picked earlier come first; the order then stays put while rows are toggled.
    val pickedAtOpen = remember { selected }
    val apps by produceState<List<PickerApp>?>(null, context) {
        value = withContext(Dispatchers.IO) { readApps(context, pickedAtOpen) }
    }
    var query by remember { mutableStateOf(TextFieldValue("")) }
    val searchText = query.text.trim()
    val visibleApps =
        remember(apps, searchText) { apps?.filter { it.label.contains(searchText, ignoreCase = true) } }

    AppPickerDrawer(
        title = stringResource(R.string.notification_summary_apps_title),
        onDismiss = onDismiss,
        search =
            AppPickerDrawerSearch(
                query = query,
                onQueryChange = { query = it },
                placeholder = stringResource(R.string.app_notifications_search_apps),
            ),
    ) {
        if (visibleApps != null && visibleApps.isEmpty()) {
            AppPickerDrawerMessage(stringResource(R.string.widget_custom_buttons_no_results), centered = true)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(AppPickerDrawerRowSpacing)) {
                if (searchText.isEmpty()) {
                    item(key = "all_apps") {
                        AppPickerDrawerRow(
                            title = stringResource(R.string.settings_app_shortcuts_filter_all_apps),
                            onClick = { onSelectedChange(emptySet()) },
                            leading = { AppPickerDrawerIconBadge(MaterialSymbols.Apps) },
                            checked = selected.isEmpty(),
                        )
                    }
                }
                items(visibleApps.orEmpty(), key = { it.packageName }) { app ->
                    val checked = app.packageName in selected
                    AppPickerDrawerRow(
                        title = app.label,
                        onClick = {
                            onSelectedChange(if (checked) selected - app.packageName else selected + app.packageName)
                        },
                        leading = { AppPickerDrawerAppIcon(app.packageName) },
                        checked = checked,
                        titleMaxLines = 1,
                    )
                }
            }
        }
    }
}

private suspend fun readApps(
    context: Context,
    pickedFirst: Set<String>,
): List<PickerApp> {
    val repository = AppsRepository(context)
    return (repository.loadCachedApps() ?: repository.loadLaunchableApps())
        .filter { it.packageName != context.packageName }
        .distinctBy { it.packageName }
        .map { PickerApp(it.packageName, it.appName) }
        .sortedWith(compareBy({ it.packageName !in pickedFirst }, { it.label.lowercase() }))
}
