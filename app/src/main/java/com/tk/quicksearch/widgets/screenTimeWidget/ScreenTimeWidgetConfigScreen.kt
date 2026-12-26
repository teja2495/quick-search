package com.tk.quicksearch.widgets.screenTimeWidget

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
import androidx.compose.runtime.remember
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
import com.tk.quicksearch.search.searchScreen.components.SectionPermissionResultCard
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.search.utils.PermissionUtils
import com.tk.quicksearch.shared.permissions.PermissionHelper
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

/** Loads [appWidgetId]'s Screen Time widget settings, shows [ScreenTimeWidgetConfigScreen] and saves on Save. */
@Composable
fun ScreenTimeWidgetConfigContent(
    appWidgetId: Int,
    onSaved: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val materialYouDefault = LocalDeviceDynamicColorsActive.current
    var config by rememberSaveable { mutableStateOf<ScreenTimeWidgetConfig?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(appWidgetId) {
        if (config == null) config = loadScreenTimeConfig(context, appWidgetId, materialYouDefault)
    }

    val loaded = config
    if (loaded == null) {
        Surface(modifier = Modifier.fillMaxSize()) { WidgetLoadingState(innerPadding = PaddingValues()) }
        return
    }
    ScreenTimeWidgetConfigScreen(
        config = loaded,
        onConfigChange = { config = it },
        onSave = {
            scope.launch {
                saveScreenTimeConfig(context, appWidgetId, loaded)
                onSaved()
            }
        },
        onCancel = onCancel,
    )
}

/** Settings for a Screen Time widget's look. Save waits for Usage Access, which the card under the preview asks for. */
@Composable
fun ScreenTimeWidgetConfigScreen(
    config: ScreenTimeWidgetConfig,
    onConfigChange: (ScreenTimeWidgetConfig) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    // Usage Access is granted in system settings, so it's checked again on return.
    val resumeKey = rememberResumeRefreshKey()
    val hasUsageAccess = remember(resumeKey) { PermissionUtils.hasUsageStatsPermission(context) }
    WidgetConfigScaffold(
        title = stringResource(R.string.widget_screen_time_widget_title),
        saveEnabled = hasUsageAccess,
        onCancel = onCancel,
        onSave = onSave,
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Box(modifier = Modifier.padding(horizontal = WidgetConfigConstants.HORIZONTAL_PADDING)) {
                ScreenTimeWidgetPreview(
                    config = config,
                    hasUsageAccess = hasUsageAccess,
                    wallpaperBitmap = rememberWidgetPreviewWallpaper(),
                )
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
                if (!hasUsageAccess) {
                    SectionPermissionResultCard(
                        title = stringResource(R.string.other_screen_time_allow_access),
                        message = stringResource(R.string.permissions_usage_desc),
                        showWallpaperBackground = false,
                        onActionClick = { PermissionHelper.launchUsageAccessRequest(context) },
                    )
                }
                SegmentedGroup {
                    NoteWidgetBackgroundSection(
                        state = config.style,
                        index = 0,
                        count = 2,
                        onStateChange = { onConfigChange(ScreenTimeWidgetConfig(it)) },
                    )
                    NoteWidgetTextColorSection(
                        state = config.style,
                        index = 1,
                        count = 2,
                        onStateChange = { onConfigChange(ScreenTimeWidgetConfig(it)) },
                    )
                }
                WidgetSlidersSection(
                    state = config.style,
                    showBorderControls = false,
                    onStateChange = { onConfigChange(ScreenTimeWidgetConfig(it)) },
                )
                WidgetTextSizeSection(
                    state = config.style,
                    onStateChange = { onConfigChange(ScreenTimeWidgetConfig(it)) },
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
private suspend fun loadScreenTimeConfig(
    context: Context,
    appWidgetId: Int,
    materialYouDefault: Boolean,
): ScreenTimeWidgetConfig {
    val glanceId = glanceIdFor(context, appWidgetId)
    val prefs = glanceId?.let { getAppWidgetState(context, PreferencesGlanceStateDefinition, it) }
    val config = prefs?.toScreenTimeWidgetConfig(context) ?: ScreenTimeWidgetConfig()
    val isNew = prefs == null || prefs[ScreenTimeWidgetKeys.SAVED] != true
    return if (isNew && materialYouDefault) ScreenTimeWidgetConfig(config.style.withMaterialYouBackground()) else config
}

private suspend fun saveScreenTimeConfig(
    context: Context,
    appWidgetId: Int,
    config: ScreenTimeWidgetConfig,
) {
    val glanceId = glanceIdFor(context, appWidgetId) ?: return
    updateAppWidgetState(context, glanceId) { prefs -> prefs.applyScreenTimeWidgetConfig(config, context) }
    val widget = ScreenTimeWidget()
    widget.drawNow(context, appWidgetId, glanceId, ScreenTimeWidget.DEFAULT_SIZE)
    widget.update(context, glanceId)
}

/**
 * Gives a widget placed without its settings screen (pinned from search) the look that screen would
 * have started from.
 */
internal suspend fun saveDefaultScreenTimeConfig(
    context: Context,
    appWidgetId: Int,
    materialYouDefault: Boolean,
) = saveScreenTimeConfig(context, appWidgetId, loadScreenTimeConfig(context, appWidgetId, materialYouDefault))
