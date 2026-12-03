package com.tk.quicksearch.widgets.worldClockWidget

import com.tk.quicksearch.shared.ui.theme.LocalDeviceDynamicColorsActive
import com.tk.quicksearch.widgets.utils.withMaterialYouBackground
import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.glance.GlanceId
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tk.quicksearch.search.core.SearchViewModel
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.tk.quicksearch.widgets.utils.drawNow
import com.tk.quicksearch.widgets.utils.reportedWidgetSize
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetLoadingState
import kotlinx.coroutines.launch

/** Loads [appWidgetId]'s World Clock settings, shows [WorldClockWidgetConfigScreen] and saves on Save. */
@Composable
fun WorldClockWidgetConfigContent(
    appWidgetId: Int,
    onSaved: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val materialYouDefault = LocalDeviceDynamicColorsActive.current
    var config by rememberSaveable { mutableStateOf<WorldClockWidgetConfig?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(appWidgetId) {
        if (config == null) config = loadWorldClockConfig(context, appWidgetId, materialYouDefault)
    }

    val loaded = config
    if (loaded == null) {
        Surface(modifier = Modifier.fillMaxSize()) { WidgetLoadingState(innerPadding = PaddingValues()) }
        return
    }
    // Previewed at the placed widget's size, so the font size slider stops where the widget does.
    val widgetSize = remember(appWidgetId) { reportedWidgetSize(context, appWidgetId) }
    WorldClockWidgetConfigScreen(
        config = loaded,
        widgetSize = widgetSize,
        // The configure activity's own view model, which the action picker searches through.
        searchViewModel = viewModel<SearchViewModel>(),
        onConfigChange = { config = it },
        onSave = {
            scope.launch {
                saveWorldClockConfig(context, appWidgetId, loaded)
                onSaved()
            }
        },
        onCancel = onCancel,
    )
}

private suspend fun glanceIdFor(
    context: Context,
    appWidgetId: Int,
): GlanceId? = runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) }.getOrNull()

/** A new widget starts on the Device background while the app uses Material You ([materialYouDefault]). */
private suspend fun loadWorldClockConfig(
    context: Context,
    appWidgetId: Int,
    materialYouDefault: Boolean,
): WorldClockWidgetConfig {
    val glanceId = glanceIdFor(context, appWidgetId)
    val prefs = glanceId?.let { getAppWidgetState(context, PreferencesGlanceStateDefinition, it) }
    val config = prefs?.toWorldClockWidgetConfig(context) ?: WorldClockWidgetConfig()
    val isNew = prefs == null || prefs[WorldClockKeys.LOCATIONS] == null
    return if (isNew && materialYouDefault) config.copy(style = config.style.withMaterialYouBackground()) else config
}

private suspend fun saveWorldClockConfig(
    context: Context,
    appWidgetId: Int,
    config: WorldClockWidgetConfig,
) {
    val glanceId = glanceIdFor(context, appWidgetId) ?: return
    updateAppWidgetState(context, glanceId) { prefs -> prefs.applyWorldClockWidgetConfig(config, context) }
    val widget = WorldClockWidget()
    widget.drawNow(context, appWidgetId, glanceId, WorldClockWidget.DEFAULT_SIZE)
    widget.update(context, glanceId)
}
