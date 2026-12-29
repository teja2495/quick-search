package com.tk.quicksearch.widgets.weatherWidget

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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.WeatherPreferences
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.settings.toolsSettings.WeatherLocationChoiceTile
import com.tk.quicksearch.settings.toolsSettings.WeatherUnitSettingsSection
import com.tk.quicksearch.shared.permissions.hasLocationPermission
import com.tk.quicksearch.shared.ui.components.AnimatedSegmentedTiles
import com.tk.quicksearch.shared.ui.components.CardTextField
import com.tk.quicksearch.shared.ui.components.SegmentedGroup
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.LocalDeviceDynamicColorsActive
import com.tk.quicksearch.tools.aiTools.ConfirmedWeatherQuery
import com.tk.quicksearch.tools.aiTools.WeatherHandler
import com.tk.quicksearch.tools.aiTools.WeatherReport
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetBackgroundSection
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetTextColorSection
import com.tk.quicksearch.widgets.utils.WidgetConfigConstants
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.utils.drawNow
import com.tk.quicksearch.widgets.utils.rememberWidgetPreviewWallpaper
import com.tk.quicksearch.widgets.utils.withMaterialYouBackground
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetConfigScaffold
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetLoadingState
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetSlidersSection
import com.tk.quicksearch.widgets.widgetConfigScreen.components.WidgetTextSizeSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Waits for a pause in typing before looking the place up. */
private const val LOCATION_LOOKUP_DELAY_MILLIS = 800L

/** The forecast found for [location], or why there is none. */
private class WeatherLookup(
    val location: String,
    val forecast: WeatherWidgetForecast? = null,
    val error: String? = null,
)

/** Loads [appWidgetId]'s Weather widget settings, shows [WeatherWidgetConfigScreen] and saves on Save. */
@Composable
fun WeatherWidgetConfigContent(
    appWidgetId: Int,
    onSaved: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val materialYouDefault = LocalDeviceDynamicColorsActive.current
    var config by rememberSaveable { mutableStateOf<WeatherWidgetConfig?>(null) }
    var lookup by remember { mutableStateOf<WeatherLookup?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(appWidgetId) {
        if (config == null) config = loadWeatherConfig(context, appWidgetId, materialYouDefault)
    }

    val loaded = config
    if (loaded == null) {
        Surface(modifier = Modifier.fillMaxSize()) { WidgetLoadingState(innerPadding = PaddingValues()) }
        return
    }
    // The permission can be taken away in system settings, so it's checked again on return.
    val resumeKey = rememberResumeRefreshKey()
    val hasPermission = remember(resumeKey, loaded.useCurrentLocation) { hasLocationPermission(context) }
    val current =
        if (loaded.useCurrentLocation && !hasPermission) loaded.copy(useCurrentLocation = false) else loaded
    val location = current.location
    val handler = remember { WeatherHandler(context.applicationContext, UserAppPreferences(context.applicationContext)) }

    LaunchedEffect(location) {
        if (location == null || lookup?.let { it.location == location && it.forecast != null } == true) {
            return@LaunchedEffect
        }
        if (!current.useCurrentLocation) delay(LOCATION_LOOKUP_DELAY_MILLIS)
        lookup =
            withContext(Dispatchers.IO) {
                handler.getWeather(ConfirmedWeatherQuery(requestedLocation = location, originalQuery = location))
            }.fold(
                onSuccess = { WeatherLookup(location, WeatherWidgetForecast(it, System.currentTimeMillis())) },
                onFailure = {
                    WeatherLookup(location, error = it.message ?: context.getString(R.string.weather_unavailable))
                },
            )
    }

    val currentLookup = lookup?.takeIf { it.location == location }
    WeatherWidgetConfigScreen(
        config = current,
        // While a new place loads, the last one stays up instead of flashing the sample.
        report = if (location == null) null else (currentLookup ?: lookup)?.forecast?.report,
        locationError = currentLookup?.error,
        onConfigChange = { config = it },
        onSave = {
            scope.launch {
                saveWeatherConfig(context, appWidgetId, current, currentLookup?.forecast)
                onSaved()
            }
        },
        onCancel = onCancel,
    )
}

/** Settings for a Weather widget's place and look. Save waits for a place. */
@Composable
internal fun WeatherWidgetConfigScreen(
    config: WeatherWidgetConfig,
    report: WeatherReport?,
    locationError: String?,
    onConfigChange: (WeatherWidgetConfig) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val onStyleChange: (WidgetPreferences) -> Unit = { onConfigChange(config.copy(style = it)) }
    WidgetConfigScaffold(
        title = stringResource(R.string.widget_weather_widget_title),
        saveEnabled = config.location != null,
        onCancel = onCancel,
        onSave = onSave,
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            Box(modifier = Modifier.padding(horizontal = WidgetConfigConstants.HORIZONTAL_PADDING)) {
                WeatherWidgetPreview(
                    config = config,
                    report = report,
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
                WeatherLocationSection(config, locationError, onConfigChange)
                SegmentedGroup {
                    NoteWidgetBackgroundSection(
                        state = config.style,
                        index = 0,
                        count = 2,
                        onStateChange = onStyleChange,
                    )
                    NoteWidgetTextColorSection(
                        state = config.style,
                        index = 1,
                        count = 2,
                        onStateChange = onStyleChange,
                    )
                }
                WidgetSlidersSection(
                    state = config.style,
                    showBorderControls = false,
                    onStateChange = onStyleChange,
                )
                WidgetTextSizeSection(state = config.style, onStateChange = onStyleChange)
            }
        }
    }
}

/** Current Location, in builds that can read it, or a typed place; then the temperature unit. */
@Composable
private fun WeatherLocationSection(
    config: WeatherWidgetConfig,
    error: String?,
    onConfigChange: (WeatherWidgetConfig) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
        SegmentedGroup {
            AnimatedSegmentedTiles {
                item(visible = BuildConfig.DEVICE_LOCATION) { index, count ->
                    WeatherLocationChoiceTile(
                        useCurrentLocation = config.useCurrentLocation,
                        onUseCurrentLocationChange = { onConfigChange(config.copy(useCurrentLocation = it)) },
                        index = index,
                        count = count,
                        title = stringResource(R.string.settings_shortcut_location),
                    )
                }
                tile(visible = !config.useCurrentLocation) {
                    CardTextField(
                        value = config.customLocation,
                        onValueChange = { onConfigChange(config.copy(customLocation = it)) },
                        label = stringResource(R.string.settings_shortcut_location),
                        placeholder = stringResource(R.string.weather_location_hint),
                        singleLine = true,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = DesignTokens.SpacingSmall,
                                    vertical = DesignTokens.SpacingXSmall,
                                ),
                    )
                }
                item { index, count ->
                    WeatherUnitSettingsSection(
                        temperatureUnit = config.temperatureUnit,
                        onTemperatureUnitSelected = { onConfigChange(config.copy(temperatureUnit = it)) },
                        index = index,
                        count = count,
                    )
                }
            }
        }
        if (error != null) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = DesignTokens.SpacingLarge),
            )
        }
    }
}

private suspend fun glanceIdFor(
    context: Context,
    appWidgetId: Int,
): GlanceId? = runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) }.getOrNull()

/**
 * A new widget starts on the weather tool's temperature unit and default place, or on the device's location when that is
 * already allowed, and on the Device background while the app uses Material You ([materialYouDefault]).
 */
private suspend fun loadWeatherConfig(
    context: Context,
    appWidgetId: Int,
    materialYouDefault: Boolean,
): WeatherWidgetConfig =
    withContext(Dispatchers.IO) {
        val glanceId = glanceIdFor(context, appWidgetId)
        val prefs = glanceId?.let { getAppWidgetState(context, PreferencesGlanceStateDefinition, it) }
        if (prefs?.isWeatherWidgetSaved == true) return@withContext prefs.toWeatherWidgetConfig(context)
        val defaults = WeatherWidgetConfig()
        val appPreferences = UserAppPreferences(context)
        val savedLocation = appPreferences.getWeatherLocation()
        val isPlace = savedLocation.isNotBlank() && savedLocation != WeatherPreferences.CURRENT_LOCATION
        WeatherWidgetConfig(
            style = if (materialYouDefault) defaults.style.withMaterialYouBackground() else defaults.style,
            useCurrentLocation = !isPlace && BuildConfig.DEVICE_LOCATION && hasLocationPermission(context),
            customLocation = if (isPlace) savedLocation else "",
            temperatureUnit = appPreferences.getWeatherTemperatureUnit(),
        )
    }

/** Saves [config] with the [forecast] already loaded for its place, or fetches one. */
private suspend fun saveWeatherConfig(
    context: Context,
    appWidgetId: Int,
    config: WeatherWidgetConfig,
    forecast: WeatherWidgetForecast?,
) {
    val glanceId = glanceIdFor(context, appWidgetId) ?: return
    updateAppWidgetState(context, glanceId) { prefs ->
        prefs.applyWeatherWidgetConfig(config, context)
        forecast?.let(prefs::setWeatherWidgetForecast)
    }
    val widget = WeatherWidget()
    widget.drawNow(context, appWidgetId, glanceId, WeatherWidget.DEFAULT_SIZE)
    widget.update(context, glanceId)
    WeatherWidgetUpdater.schedulePeriodic(context)
    if (forecast == null) WeatherWidgetUpdater.requestRefresh(context)
}
