package com.tk.quicksearch.widgets.calendarWidget

import com.tk.quicksearch.shared.ui.theme.LocalDeviceDynamicColorsActive
import com.tk.quicksearch.widgets.utils.withMaterialYouBackground
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetBackgroundSection
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetTextColorSection
import com.tk.quicksearch.widgets.utils.WidgetConfigConstants
import com.tk.quicksearch.widgets.utils.drawNow
import com.tk.quicksearch.widgets.utils.rememberWidgetPreviewWallpaper
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetConfigScaffold
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetLoadingState
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetSlidersSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetTextSizeSection
import kotlinx.coroutines.launch

/** Loads [appWidgetId]'s Calendar widget settings, shows [CalendarWidgetConfigScreen] and saves on Save. */
@Composable
fun CalendarWidgetConfigContent(
    appWidgetId: Int,
    onSaved: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val materialYouDefault = LocalDeviceDynamicColorsActive.current
    var config by rememberSaveable { mutableStateOf<CalendarWidgetConfig?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(appWidgetId) {
        if (config == null) config = loadCalendarConfig(context, appWidgetId, materialYouDefault)
    }

    val loaded = config
    if (loaded == null) {
        Surface(modifier = Modifier.fillMaxSize()) { WidgetLoadingState(innerPadding = PaddingValues()) }
        return
    }
    CalendarWidgetConfigScreen(
        config = loaded,
        onConfigChange = { config = it },
        onSave = {
            scope.launch {
                saveCalendarConfig(context, appWidgetId, loaded)
                onSaved()
            }
        },
        onCancel = onCancel,
    )
}

/** Settings for a Calendar widget: the app its taps open, and its look. */
@Composable
fun CalendarWidgetConfigScreen(
    config: CalendarWidgetConfig,
    onConfigChange: (CalendarWidgetConfig) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    WidgetConfigScaffold(
        title = stringResource(R.string.widget_calendar_widget_title),
        onCancel = onCancel,
        onSave = onSave,
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Box(modifier = Modifier.padding(horizontal = WidgetConfigConstants.HORIZONTAL_PADDING)) {
                CalendarWidgetPreview(config = config, wallpaperBitmap = rememberWidgetPreviewWallpaper())
            }
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = WidgetConfigConstants.HORIZONTAL_PADDING,
                            top = WidgetConfigConstants.SECTION_SPACING,
                            end = WidgetConfigConstants.HORIZONTAL_PADDING,
                            bottom = WidgetConfigConstants.SCROLLABLE_SECTION_BOTTOM_PADDING,
                        ),
                verticalArrangement = Arrangement.spacedBy(WidgetConfigConstants.SECTION_SPACING),
            ) {
                CalendarWidgetAppSection(
                    calendarApp = config.calendarApp,
                    onCalendarAppChange = { onConfigChange(config.copy(calendarApp = it)) },
                )
                SegmentedGroup {
                    NoteWidgetBackgroundSection(
                        state = config.style,
                        index = 0,
                        count = 2,
                        onStateChange = { onConfigChange(config.copy(style = it)) },
                    )
                    NoteWidgetTextColorSection(
                        state = config.style,
                        index = 1,
                        count = 2,
                        onStateChange = { onConfigChange(config.copy(style = it)) },
                    )
                }
                WidgetSlidersSection(
                    state = config.style,
                    showBorderControls = false,
                    onStateChange = { onConfigChange(config.copy(style = it)) },
                )
                WidgetTextSizeSection(
                    state = config.style,
                    onStateChange = { onConfigChange(config.copy(style = it)) },
                )
            }
        }
    }
}

private suspend fun glanceIdFor(
    context: Context,
    appWidgetId: Int,
): GlanceId? = runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) }.getOrNull()

/** A new widget starts on the Device background while the app uses Material You ([materialYouDefault]). */
private suspend fun loadCalendarConfig(
    context: Context,
    appWidgetId: Int,
    materialYouDefault: Boolean,
): CalendarWidgetConfig {
    val glanceId = glanceIdFor(context, appWidgetId)
    val prefs = glanceId?.let { getAppWidgetState(context, PreferencesGlanceStateDefinition, it) }
    val config = prefs?.toCalendarWidgetConfig(context) ?: CalendarWidgetConfig()
    val isNew = prefs == null || prefs[CalendarWidgetKeys.SAVED] != true
    return if (isNew && materialYouDefault) config.copy(style = config.style.withMaterialYouBackground()) else config
}

private suspend fun saveCalendarConfig(
    context: Context,
    appWidgetId: Int,
    config: CalendarWidgetConfig,
) {
    val glanceId = glanceIdFor(context, appWidgetId) ?: return
    updateAppWidgetState(context, glanceId) { prefs -> prefs.applyCalendarWidgetConfig(config, context) }
    val widget = CalendarWidget()
    widget.drawNow(context, appWidgetId, glanceId, CalendarWidget.DEFAULT_SIZE)
    widget.update(context, glanceId)
}
