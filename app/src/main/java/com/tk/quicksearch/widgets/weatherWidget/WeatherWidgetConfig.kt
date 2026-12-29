package com.tk.quicksearch.widgets.weatherWidget

import android.content.Context
import android.os.Parcelable
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.tk.quicksearch.search.data.preferences.WeatherPreferences
import com.tk.quicksearch.search.data.preferences.WeatherTemperatureUnit
import com.tk.quicksearch.widgets.noteWidget.withNoteWidgetDefaults
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.utils.applyWidgetPreferences
import com.tk.quicksearch.widgets.utils.toWidgetPreferences
import kotlinx.parcelize.Parcelize

private object WeatherWidgetKeys {
    /** Set on the first save, so an unsaved widget starts from the Note look instead of the shared defaults. */
    val SAVED = booleanPreferencesKey("weather_widget_saved")
    val USE_CURRENT_LOCATION = booleanPreferencesKey("weather_widget_use_current_location")
    val CUSTOM_LOCATION = stringPreferencesKey("weather_widget_custom_location")
    val TEMPERATURE_UNIT = stringPreferencesKey("weather_widget_temperature_unit")
    val FORECAST = stringPreferencesKey("weather_widget_forecast")
    val ERROR = stringPreferencesKey("weather_widget_error")
}

/** A Weather widget's place and temperature unit, plus the Note widget's background, text color, corner radius, transparency and text size. */
@Parcelize
data class WeatherWidgetConfig(
    val style: WidgetPreferences = WidgetPreferences.Default.withNoteWidgetDefaults(),
    val useCurrentLocation: Boolean = false,
    /** The typed place, kept while [useCurrentLocation] is on so switching back restores it. */
    val customLocation: String = "",
    val temperatureUnit: WeatherTemperatureUnit = WeatherTemperatureUnit.CELSIUS,
) : Parcelable {
    /** What to look weather up for, or null until a place is chosen. */
    val location: String?
        get() =
            if (useCurrentLocation) {
                WeatherPreferences.CURRENT_LOCATION
            } else {
                customLocation.trim().ifEmpty { null }
            }

    fun coerceToValidRanges(): WeatherWidgetConfig = copy(style = style.coerceToValidRanges())
}

internal val Preferences.isWeatherWidgetSaved: Boolean
    get() = this[WeatherWidgetKeys.SAVED] == true

/** Reads a Weather widget's settings; a widget that was never saved gets the defaults. */
fun Preferences.toWeatherWidgetConfig(context: Context): WeatherWidgetConfig =
    if (isWeatherWidgetSaved) {
        WeatherWidgetConfig(
            style = toWidgetPreferences(context),
            useCurrentLocation = this[WeatherWidgetKeys.USE_CURRENT_LOCATION] == true,
            customLocation = this[WeatherWidgetKeys.CUSTOM_LOCATION].orEmpty(),
            temperatureUnit =
                WeatherTemperatureUnit.entries.firstOrNull { it.name == this[WeatherWidgetKeys.TEMPERATURE_UNIT] }
                    ?: WeatherTemperatureUnit.CELSIUS,
        ).coerceToValidRanges()
    } else {
        WeatherWidgetConfig()
    }

/** Saves [config]. A forecast stored for another place is dropped. */
internal fun MutablePreferences.applyWeatherWidgetConfig(
    config: WeatherWidgetConfig,
    context: Context,
) {
    if (toWeatherWidgetConfig(context).location != config.location) {
        remove(WeatherWidgetKeys.FORECAST)
        remove(WeatherWidgetKeys.ERROR)
    }
    applyWidgetPreferences(config.coerceToValidRanges().style, context)
    this[WeatherWidgetKeys.USE_CURRENT_LOCATION] = config.useCurrentLocation
    this[WeatherWidgetKeys.CUSTOM_LOCATION] = config.customLocation.trim()
    this[WeatherWidgetKeys.TEMPERATURE_UNIT] = config.temperatureUnit.name
    this[WeatherWidgetKeys.SAVED] = true
}

/** The last forecast fetched for this widget, however old. */
internal fun Preferences.weatherWidgetForecast(): WeatherWidgetForecast? =
    this[WeatherWidgetKeys.FORECAST]?.let(::decodeWeatherWidgetForecast)

/** Why the last fetch failed, or null when it worked. */
internal fun Preferences.weatherWidgetError(): String? = this[WeatherWidgetKeys.ERROR]

internal fun MutablePreferences.setWeatherWidgetForecast(forecast: WeatherWidgetForecast) {
    this[WeatherWidgetKeys.FORECAST] = encodeWeatherWidgetForecast(forecast)
    remove(WeatherWidgetKeys.ERROR)
}

/** Keeps the last good forecast, which the widget goes on showing while it still covers the present. */
internal fun MutablePreferences.setWeatherWidgetError(message: String) {
    this[WeatherWidgetKeys.ERROR] = message
}
