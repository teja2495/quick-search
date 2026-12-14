package com.tk.quicksearch.search.data.preferences

import android.content.Context

class WeatherPreferences(context: Context) : BasePreferences(context) {
    fun isEnabled(): Boolean = getBooleanPref(KEY_ENABLED, true)

    fun setEnabled(enabled: Boolean) = setBooleanPref(KEY_ENABLED, enabled)

    fun getLocation(): String = prefs.getString(KEY_LOCATION, "").orEmpty().trim()

    fun setLocation(location: String) {
        prefs.edit().putString(KEY_LOCATION, location.trim()).apply()
    }

    fun getTemperatureUnit(): WeatherTemperatureUnit =
        WeatherTemperatureUnit.fromStorageValue(prefs.getString(KEY_TEMPERATURE_UNIT, null))

    fun setTemperatureUnit(unit: WeatherTemperatureUnit) {
        prefs.edit().putString(KEY_TEMPERATURE_UNIT, unit.storageValue).apply()
    }

    fun getWindSpeedUnit(): WeatherWindSpeedUnit =
        WeatherWindSpeedUnit.fromStorageValue(prefs.getString(KEY_WIND_SPEED_UNIT, null))

    fun setWindSpeedUnit(unit: WeatherWindSpeedUnit) {
        prefs.edit().putString(KEY_WIND_SPEED_UNIT, unit.storageValue).apply()
    }

    companion object {
        private const val KEY_ENABLED = "weather_enabled"
        private const val KEY_LOCATION = "weather_location"
        private const val KEY_TEMPERATURE_UNIT = "weather_temperature_unit"
        private const val KEY_WIND_SPEED_UNIT = "weather_wind_speed_unit"
    }
}

enum class WeatherTemperatureUnit(
    val storageValue: String,
) {
    CELSIUS("celsius"),
    FAHRENHEIT("fahrenheit"),
    ;

    companion object {
        fun fromStorageValue(value: String?): WeatherTemperatureUnit =
            entries.firstOrNull { it.storageValue == value } ?: CELSIUS
    }
}

enum class WeatherWindSpeedUnit(
    val storageValue: String,
) {
    KILOMETERS_PER_HOUR("kilometers_per_hour"),
    MILES_PER_HOUR("miles_per_hour"),
    METERS_PER_SECOND("meters_per_second"),
    KNOTS("knots"),
    ;

    companion object {
        fun fromStorageValue(value: String?): WeatherWindSpeedUnit =
            entries.firstOrNull { it.storageValue == value } ?: KILOMETERS_PER_HOUR
    }
}
