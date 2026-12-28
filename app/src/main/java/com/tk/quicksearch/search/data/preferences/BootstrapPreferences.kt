package com.tk.quicksearch.search.data.preferences

import android.content.Context

/**
 * Tiny preference file containing only values that are safe to read before the first frame.
 *
 * The process cache lets attachBaseContext() and onCreate() share the language lookup.
 */
object BootstrapPreferences {
    private const val PREFS_NAME = "bootstrap_preferences"
    private const val KEY_SCHEMA_VERSION = "schema_version"
    private const val KEY_APP_LANGUAGE_TAG = "app_language_tag"
    private const val KEY_FIRST_LAUNCH = "first_launch"
    private const val KEY_DEFAULT_HOME_HINT = "default_home_hint"
    private const val KEY_OWN_APP_LOCKED = "own_app_locked"
    private const val KEY_APPEARANCE_SOURCE = "background_appearance_source"
    private const val KEY_APPEARANCE_IMAGE_URI = "background_appearance_image_uri"
    private const val KEY_APPEARANCE_IS_DARK = "background_appearance_is_dark"
    private const val KEY_APPEARANCE_ACCENT_ARGB = "background_appearance_accent_argb"
    private const val SCHEMA_VERSION = 1

    @Volatile
    private var cachedLanguageLoaded = false

    @Volatile
    private var cachedLanguageTag: String? = null

    fun getAppLanguageTag(context: Context): String? {
        if (cachedLanguageLoaded) return cachedLanguageTag
        return synchronized(this) {
            if (cachedLanguageLoaded) return@synchronized cachedLanguageTag
            val appContext = context.applicationContext
            val bootstrap = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            cachedLanguageTag = bootstrap.getString(KEY_APP_LANGUAGE_TAG, null)?.takeIf { it.isNotBlank() }
            cachedLanguageLoaded = true
            cachedLanguageTag
        }
    }

    fun setAppLanguageTag(context: Context, languageTag: String?) {
        val normalized = languageTag?.takeIf { it.isNotBlank() }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APP_LANGUAGE_TAG, normalized)
            .putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
            .commit()
        cachedLanguageTag = normalized
        cachedLanguageLoaded = true
    }

    fun isFirstLaunch(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_FIRST_LAUNCH, true)

    fun setFirstLaunch(context: Context, isFirstLaunch: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_FIRST_LAUNCH, isFirstLaunch)
            .putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
            .apply()
    }

    fun getDefaultHomeHint(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DEFAULT_HOME_HINT, false)

    fun setDefaultHomeHint(context: Context, isDefaultHome: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DEFAULT_HOME_HINT, isDefaultHome)
            .putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
            .apply()
    }

    /** Whether the user locked Quick Search itself with App Lock. */
    fun isOwnAppLocked(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_OWN_APP_LOCKED, false)

    fun setOwnAppLocked(context: Context, locked: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_OWN_APP_LOCKED, locked)
            .putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
            .apply()
    }

    /** The last analysed wallpaper or custom image appearance, and the background it came from. */
    data class SavedBackgroundAppearance(
        val backgroundSourceName: String,
        val imageUri: String?,
        val isDark: Boolean,
        val accentColorArgb: Int,
    )

    fun getBackgroundAppearance(context: Context): SavedBackgroundAppearance? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val sourceName = prefs.getString(KEY_APPEARANCE_SOURCE, null) ?: return null
        if (!prefs.contains(KEY_APPEARANCE_ACCENT_ARGB)) return null
        return SavedBackgroundAppearance(
            backgroundSourceName = sourceName,
            imageUri = prefs.getString(KEY_APPEARANCE_IMAGE_URI, null),
            isDark = prefs.getBoolean(KEY_APPEARANCE_IS_DARK, false),
            accentColorArgb = prefs.getInt(KEY_APPEARANCE_ACCENT_ARGB, 0),
        )
    }

    fun setBackgroundAppearance(context: Context, appearance: SavedBackgroundAppearance) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_APPEARANCE_SOURCE, appearance.backgroundSourceName)
            .putString(KEY_APPEARANCE_IMAGE_URI, appearance.imageUri)
            .putBoolean(KEY_APPEARANCE_IS_DARK, appearance.isDark)
            .putInt(KEY_APPEARANCE_ACCENT_ARGB, appearance.accentColorArgb)
            .putInt(KEY_SCHEMA_VERSION, SCHEMA_VERSION)
            .apply()
    }
}
