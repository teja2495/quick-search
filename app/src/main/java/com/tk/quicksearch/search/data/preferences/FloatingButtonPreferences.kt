package com.tk.quicksearch.search.data.preferences

import android.content.Context
import android.content.SharedPreferences

/** The system-wide floating buttons drawn by the accessibility service, each with its own settings. */
enum class FloatingButtonKind(
    internal val keyPrefix: String,
    /** Apart from each other, so that turning both on doesn't stack them. */
    internal val defaultPositionY: Float,
) {
    /** Opens Quick Search. */
    SEARCH("floating_button_", FloatingButtonConfig.DEFAULT_POSITION_Y),

    /** Types by voice with TinyASR. Turned on by `BooleanSettings.VOICE_FLOATING_ICON`. */
    VOICE_TYPING("voice_floating_button_", 0.45f),
}

/** Appearance and placement of a system-wide floating button drawn by the accessibility service. */
data class FloatingButtonConfig(
    val enabled: Boolean = false,
    /** Button diameter in dp. */
    val sizeDp: Int = DEFAULT_SIZE_DP,
    /** Button opacity. */
    val opacity: Float = DEFAULT_OPACITY,
    /** Horizontal position as a fraction of the space the button can move across. */
    val positionX: Float = DEFAULT_POSITION_X,
    /** Vertical position as a fraction of the space the button can move across. */
    val positionY: Float = DEFAULT_POSITION_Y,
) {
    companion object {
        const val DEFAULT_SIZE_DP = 40
        const val DEFAULT_OPACITY = 0.3f
        const val DEFAULT_POSITION_X = 1f
        const val DEFAULT_POSITION_Y = 0.6f

        const val MIN_SIZE_DP = 36
        const val MAX_SIZE_DP = 80
        const val MIN_OPACITY = 0.1f
        const val MAX_OPACITY = 1f
    }
}

class FloatingButtonPreferences(
    context: Context,
    private val kind: FloatingButtonKind,
) : BasePreferences(context) {
    fun getConfig(): FloatingButtonConfig =
        FloatingButtonConfig(
            enabled = prefs.getBoolean(key(KEY_ENABLED), false),
            sizeDp =
                prefs.getInt(key(KEY_SIZE_DP), FloatingButtonConfig.DEFAULT_SIZE_DP)
                    .coerceIn(FloatingButtonConfig.MIN_SIZE_DP, FloatingButtonConfig.MAX_SIZE_DP),
            opacity =
                prefs.getFloat(key(KEY_OPACITY), FloatingButtonConfig.DEFAULT_OPACITY)
                    .coerceIn(FloatingButtonConfig.MIN_OPACITY, FloatingButtonConfig.MAX_OPACITY),
            positionX = prefs.getFloat(key(KEY_POSITION_X), FloatingButtonConfig.DEFAULT_POSITION_X).coerceIn(0f, 1f),
            positionY = prefs.getFloat(key(KEY_POSITION_Y), kind.defaultPositionY).coerceIn(0f, 1f),
        )

    fun setEnabled(enabled: Boolean) = prefs.edit().putBoolean(key(KEY_ENABLED), enabled).apply()

    fun setSizeDp(sizeDp: Int) = prefs.edit().putInt(key(KEY_SIZE_DP), sizeDp).apply()

    fun setOpacity(opacity: Float) = prefs.edit().putFloat(key(KEY_OPACITY), opacity).apply()

    fun setPosition(
        positionX: Float,
        positionY: Float,
    ) = prefs.edit().putFloat(key(KEY_POSITION_X), positionX).putFloat(key(KEY_POSITION_Y), positionY).apply()

    fun registerListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    fun unregisterListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.unregisterOnSharedPreferenceChangeListener(listener)

    fun isKey(key: String?): Boolean = key?.startsWith(kind.keyPrefix) == true

    private fun key(name: String): String = kind.keyPrefix + name

    companion object {
        private const val KEY_ENABLED = "enabled"
        private const val KEY_SIZE_DP = "size_dp"
        private const val KEY_OPACITY = "opacity"
        private const val KEY_POSITION_X = "position_x"
        private const val KEY_POSITION_Y = "position_y"
    }
}
