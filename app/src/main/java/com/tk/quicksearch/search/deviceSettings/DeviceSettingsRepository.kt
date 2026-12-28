package com.tk.quicksearch.search.deviceSettings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.tk.quicksearch.R
import com.tk.quicksearch.app.MainActivity

internal const val SAMSUNG_STORAGE_ACTION = "com.sec.android.app.myfiles.RUN_STORAGE_ANALYSIS"
internal const val SAMSUNG_MY_FILES_PACKAGE = "com.sec.android.app.myfiles"

/**
 * Provides a curated list of Settings shortcuts that can be surfaced in search.
 * Only shortcuts that resolve on the current device/SDK are returned.
 */
class DeviceSettingsRepository(
    private val context: Context,
) {
    private val packageManager = context.packageManager

    fun loadShortcuts(forceRefresh: Boolean = false): List<DeviceSetting> {
        val localeKey = currentLocaleKey(context)
        if (!forceRefresh) {
            cachedShortcuts?.takeIf { it.localeKey == localeKey }?.let { return it.shortcuts }
        }
        return synchronized(cacheLock) {
            if (!forceRefresh) {
                cachedShortcuts?.takeIf { it.localeKey == localeKey }?.let { return it.shortcuts }
            }
            val resolved =
                allShortcuts()
                    .filter { it.isSupported() }
                    .filter { isAvailable(it) && canOpen(it) }
                    .distinctBy { it.id }
            cachedShortcuts = CachedShortcuts(localeKey = localeKey, shortcuts = resolved)
            resolved
        }
    }

    fun buildIntent(shortcut: DeviceSetting): Intent = shortcut.toIntent(context)

    /** Hides pages that open but do nothing on this device. */
    private fun isAvailable(shortcut: DeviceSetting): Boolean {
        val feature = shortcut.requiredFeature
        if (feature != null && !packageManager.hasSystemFeature(feature)) return false
        // Settings closes this page right away while developer options are off.
        return shortcut.id != DEVELOPER_OPTIONS_ID || isDeveloperOptionsEnabled()
    }

    private fun isDeveloperOptionsEnabled(): Boolean =
        Settings.Global.getInt(
            context.contentResolver,
            Settings.Global.DEVELOPMENT_SETTINGS_ENABLED,
            0,
        ) != 0

    /** Some devices declare a settings page but keep it private or behind a permission we can't hold. */
    private fun canOpen(shortcut: DeviceSetting): Boolean {
        val activity =
            packageManager
                .resolveActivity(shortcut.toIntent(context), PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo
                ?: return false
        if (activity.packageName == context.packageName) return true
        val permission = activity.permission
        return activity.exported &&
            (permission == null || context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED)
    }

    /** Several entries may share an id: the first one that opens on this device is used. */
    private fun allShortcuts(): List<DeviceSetting> {
        val packageUri = "package:{packageName}"

        return buildList {
            // System & Device shortcuts
            addSystemDeviceShortcuts()

            // Network & Connectivity shortcuts
            addNetworkConnectivityShortcuts()

            // Security & Privacy shortcuts
            addSecurityPrivacyShortcuts()

            // Apps & Permissions shortcuts
            addAppsPermissionsShortcuts(packageUri)

            // Battery & Performance shortcuts
            addBatteryPerformanceShortcuts()

            // Language & Input shortcuts
            addLanguageInputShortcuts()

            // Notifications & Accessibility shortcuts
            addNotificationsAccessibilityShortcuts()

            // Developer & Advanced shortcuts
            addDeveloperShortcuts()

            // Individual pages inside the sections above
            settingsPages.forEach { page ->
                add(
                    createShortcut(
                        id = page.id,
                        titleRes = page.titleRes,
                        descriptionRes = page.descriptionRes,
                        keywords = page.keywords,
                        action = page.action,
                        requiredFeature = page.requiredFeature,
                    ),
                )
            }
        }
    }

    private fun MutableList<DeviceSetting>.addSystemDeviceShortcuts() {
        add(
            createShortcut(
                id = "location",
                titleRes = R.string.settings_shortcut_location,
                descriptionRes = R.string.device_settings_category_system_device,
                keywords = listOf("gps", "maps", "position"),
                action = Settings.ACTION_LOCATION_SOURCE_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "display",
                titleRes = R.string.settings_shortcut_display,
                descriptionRes = R.string.device_settings_category_system_device,
                keywords = listOf("brightness", "dark", "font"),
                action = Settings.ACTION_DISPLAY_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "sound",
                titleRes = R.string.settings_shortcut_sound,
                descriptionRes = R.string.device_settings_category_system_device,
                keywords = listOf("volume", "ringer", "vibration", "audio"),
                action = Settings.ACTION_SOUND_SETTINGS,
            ),
        )

        // Samsung's storage page forwards to this action without choosing an app, which shows an app chooser.
        add(
            createShortcut(
                id = "storage",
                titleRes = R.string.settings_shortcut_storage,
                descriptionRes = R.string.device_settings_category_system_device,
                keywords = listOf("space", "files", "cleanup"),
                action = SAMSUNG_STORAGE_ACTION,
                targetPackage = SAMSUNG_MY_FILES_PACKAGE,
            ),
        )

        add(
            createShortcut(
                id = "storage",
                titleRes = R.string.settings_shortcut_storage,
                descriptionRes = R.string.device_settings_category_system_device,
                keywords = listOf("space", "files", "cleanup"),
                action = Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "date_time",
                titleRes = R.string.settings_shortcut_date_time,
                descriptionRes = R.string.device_settings_category_system_device,
                keywords = listOf("clock", "timezone", "time zone"),
                action = Settings.ACTION_DATE_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "about_phone",
                titleRes = R.string.settings_shortcut_about_phone,
                descriptionRes = R.string.device_settings_category_system_device,
                keywords = listOf("build", "version", "status"),
                action = Settings.ACTION_DEVICE_INFO_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "cast",
                titleRes = R.string.settings_shortcut_cast,
                descriptionRes = R.string.device_settings_category_system_device,
                keywords = listOf("chromecast", "display", "screen"),
                action = Settings.ACTION_CAST_SETTINGS,
            ),
        )
    }

    private fun MutableList<DeviceSetting>.addNetworkConnectivityShortcuts() {
        add(
            createShortcut(
                id = "wifi",
                titleRes = R.string.settings_shortcut_wifi,
                descriptionRes = R.string.device_settings_category_network_connectivity,
                keywords = listOf("wifi", "wi-fi", "internet", "network"),
                action = Settings.ACTION_WIFI_SETTINGS,
                requiredFeature = PackageManager.FEATURE_WIFI,
            ),
        )

        add(
            createShortcut(
                id = "bluetooth",
                titleRes = R.string.settings_shortcut_bluetooth,
                descriptionRes = R.string.device_settings_category_network_connectivity,
                keywords = listOf("bt", "pair", "device"),
                action = Settings.ACTION_BLUETOOTH_SETTINGS,
                requiredFeature = PackageManager.FEATURE_BLUETOOTH,
            ),
        )

        add(
            createShortcut(
                id = "network",
                titleRes = R.string.settings_shortcut_network,
                descriptionRes = R.string.device_settings_category_network_connectivity,
                keywords = listOf("network", "internet", "cellular", "carrier"),
                action = Settings.ACTION_WIRELESS_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "mobile_data",
                titleRes = R.string.settings_shortcut_mobile_data,
                descriptionRes = R.string.device_settings_category_network_connectivity,
                keywords = listOf("data", "roaming", "cellular"),
                action = Settings.ACTION_DATA_ROAMING_SETTINGS,
                requiredFeature = PackageManager.FEATURE_TELEPHONY,
            ),
        )

        add(
            createShortcut(
                id = "data_usage",
                titleRes = R.string.settings_shortcut_data_usage,
                descriptionRes = R.string.device_settings_category_network_connectivity,
                keywords = listOf("data usage", "mobile data", "network usage"),
                action = Settings.ACTION_DATA_USAGE_SETTINGS,
                requiredFeature = PackageManager.FEATURE_TELEPHONY,
            ),
        )

        add(
            createShortcut(
                id = "airplane",
                titleRes = R.string.settings_shortcut_airplane,
                descriptionRes = R.string.device_settings_category_network_connectivity,
                keywords = listOf("flight", "offline"),
                action = Settings.ACTION_AIRPLANE_MODE_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "hotspot",
                titleRes = R.string.settings_shortcut_hotspot,
                descriptionRes = R.string.device_settings_category_network_connectivity,
                keywords = listOf("hotspot", "tethering", "wifi hotspot"),
                action = "android.settings.TETHER_SETTINGS",
            ),
        )

        add(
            createShortcut(
                id = "nfc",
                titleRes = R.string.settings_shortcut_nfc,
                descriptionRes = R.string.device_settings_category_network_connectivity,
                keywords = listOf("tap", "pay", "contactless"),
                action = Settings.ACTION_NFC_SETTINGS,
                requiredFeature = PackageManager.FEATURE_NFC,
            ),
        )

        add(
            createShortcut(
                id = "vpn",
                titleRes = R.string.settings_shortcut_vpn,
                descriptionRes = R.string.device_settings_category_network_connectivity,
                keywords = listOf("vpn", "work", "tunnel"),
                action = Settings.ACTION_VPN_SETTINGS,
            ),
        )
    }

    private fun MutableList<DeviceSetting>.addSecurityPrivacyShortcuts() {
        add(
            createShortcut(
                id = "privacy",
                titleRes = R.string.settings_shortcut_privacy,
                descriptionRes = R.string.device_settings_category_security_privacy,
                keywords = listOf("permissions", "data", "safety"),
                action = Settings.ACTION_PRIVACY_SETTINGS,
                minSdk = Build.VERSION_CODES.Q,
            ),
        )

        add(
            createShortcut(
                id = "security",
                titleRes = R.string.settings_shortcut_security,
                descriptionRes = R.string.device_settings_category_security_privacy,
                keywords = listOf("lock", "screen", "device", "pin"),
                action = Settings.ACTION_SECURITY_SETTINGS,
            ),
        )
    }

    private fun MutableList<DeviceSetting>.addAppsPermissionsShortcuts(packageUri: String) {
        add(
            createShortcut(
                id = "apps_list",
                titleRes = R.string.section_apps,
                descriptionRes = R.string.device_settings_category_apps_permissions,
                keywords = listOf("manage", "permissions", "default"),
                action = Settings.ACTION_APPLICATION_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "overlay",
                titleRes = R.string.settings_shortcut_overlay_permission,
                descriptionRes = R.string.device_settings_category_apps_permissions,
                keywords = listOf("draw over", "overlay", "bubble"),
                action = Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                data = packageUri,
                minSdk = Build.VERSION_CODES.M,
            ),
        )

        add(
            createShortcut(
                id = "all_files_access",
                titleRes = R.string.settings_shortcut_all_files,
                descriptionRes = R.string.device_settings_category_apps_permissions,
                keywords = listOf("files", "storage", "manage"),
                action = Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION,
                minSdk = Build.VERSION_CODES.R,
            ),
        )

        add(
            createShortcut(
                id = "usage_access",
                titleRes = R.string.settings_shortcut_usage_access,
                descriptionRes = R.string.device_settings_category_apps_permissions,
                keywords = listOf("usage", "stats", "permissions"),
                action = Settings.ACTION_USAGE_ACCESS_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "home",
                titleRes = R.string.settings_default_launcher_title,
                descriptionRes = R.string.device_settings_category_apps_permissions,
                keywords = listOf("launcher", "default", "home app"),
                action = Settings.ACTION_HOME_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "default_apps",
                titleRes = R.string.settings_shortcut_default_apps,
                descriptionRes = R.string.device_settings_category_apps_permissions,
                keywords = listOf("default apps", "defaults", "open by default"),
                action = Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
                minSdk = Build.VERSION_CODES.N,
            ),
        )
    }

    private fun MutableList<DeviceSetting>.addBatteryPerformanceShortcuts() {
        add(
            createShortcut(
                id = "battery_saver",
                titleRes = R.string.settings_shortcut_battery_saver,
                descriptionRes = R.string.device_settings_category_battery_performance,
                keywords = listOf("power", "low power", "battery"),
                action = Settings.ACTION_BATTERY_SAVER_SETTINGS,
                minSdk = Build.VERSION_CODES.LOLLIPOP,
            ),
        )

        add(
            createShortcut(
                id = "battery_optimization",
                titleRes = R.string.settings_shortcut_battery_optimization,
                descriptionRes = R.string.device_settings_category_battery_performance,
                keywords = listOf("doze", "optimize", "ignore"),
                action = Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS,
                minSdk = Build.VERSION_CODES.M,
            ),
        )

        add(
            createShortcut(
                id = "battery_usage",
                titleRes = R.string.settings_shortcut_battery_usage,
                descriptionRes = R.string.device_settings_category_battery_performance,
                keywords = listOf("battery usage", "power usage", "consumption"),
                action = Intent.ACTION_POWER_USAGE_SUMMARY,
            ),
        )
    }

    private fun MutableList<DeviceSetting>.addLanguageInputShortcuts() {
        add(
            createShortcut(
                id = "language_input",
                titleRes = R.string.device_settings_category_language_input,
                descriptionRes = R.string.device_settings_category_language_input,
                keywords = listOf("keyboard", "ime", "typing"),
                action = Settings.ACTION_INPUT_METHOD_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "locale",
                titleRes = R.string.settings_shortcut_locale,
                descriptionRes = R.string.device_settings_category_language_input,
                keywords = listOf("language", "region", "locales"),
                action = Settings.ACTION_LOCALE_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "voice_input",
                titleRes = R.string.settings_shortcut_voice_input,
                descriptionRes = R.string.device_settings_category_language_input,
                keywords = listOf("assistant", "voice"),
                action = Settings.ACTION_VOICE_INPUT_SETTINGS,
            ),
        )
    }

    private fun MutableList<DeviceSetting>.addNotificationsAccessibilityShortcuts() {
        add(
            createShortcut(
                id = "notifications",
                titleRes = R.string.settings_shortcut_notifications,
                descriptionRes = R.string.device_settings_category_notifications_accessibility,
                keywords = listOf("alerts", "sounds", "banner"),
                action = "android.settings.NOTIFICATION_SETTINGS",
            ),
        )

        add(
            createShortcut(
                id = "do_not_disturb",
                titleRes = R.string.settings_shortcut_do_not_disturb,
                descriptionRes = R.string.device_settings_category_notifications_accessibility,
                keywords = listOf("dnd", "focus", "zen mode"),
                action = "android.settings.ZEN_MODE_SETTINGS",
                minSdk = Build.VERSION_CODES.M,
            ),
        )

        add(
            createShortcut(
                id = "accessibility",
                titleRes = R.string.settings_shortcut_accessibility,
                descriptionRes = R.string.device_settings_category_notifications_accessibility,
                keywords = listOf("a11y", "talkback", "display size"),
                action = Settings.ACTION_ACCESSIBILITY_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = "notification_listener",
                titleRes = R.string.settings_shortcut_notification_listener,
                descriptionRes = R.string.device_settings_category_notifications_accessibility,
                keywords = listOf("listener", "service", "notifications"),
                action = Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS,
            ),
        )

        add(
            createShortcut(
                id = NOTIFICATION_HISTORY_SETTING_ID,
                titleRes = R.string.settings_shortcut_notification_history,
                descriptionRes = R.string.device_settings_category_notifications_accessibility,
                keywords = listOf("history", "past", "recent", "log", "notifications"),
                action = MainActivity.ACTION_OPEN_NOTIFICATION_HISTORY,
                showsNavigationChevron = true,
            ),
        )
    }

    private fun MutableList<DeviceSetting>.addDeveloperShortcuts() {
        add(
            createShortcut(
                id = DEVELOPER_OPTIONS_ID,
                titleRes = R.string.settings_shortcut_developer_options,
                descriptionRes = R.string.device_settings_category_developer_advanced,
                keywords = listOf("debug", "adb", "dev"),
                action = Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
            ),
        )
    }

    private fun createShortcut(
        id: String,
        titleRes: Int,
        descriptionRes: Int,
        keywords: List<String>,
        action: String,
        data: String? = null,
        extras: Map<String, Any>? = null,
        minSdk: Int = Build.VERSION_CODES.BASE,
        showsNavigationChevron: Boolean = false,
        targetPackage: String? = null,
        requiredFeature: String? = null,
    ): DeviceSetting =
        DeviceSetting(
            id = id,
            title = context.getString(titleRes),
            description = context.getString(descriptionRes),
            keywords = keywords,
            action = action,
            data = data,
            extras = extras.orEmpty(),
            minSdk = minSdk,
            showsNavigationChevron = showsNavigationChevron,
            targetPackage = targetPackage,
            requiredFeature = requiredFeature,
        )

    companion object {
        private const val DEVELOPER_OPTIONS_ID = "developer_options"

        private class CachedShortcuts(
            val localeKey: String,
            val shortcuts: List<DeviceSetting>,
        )

        private val cacheLock = Any()

        @Volatile
        private var cachedShortcuts: CachedShortcuts? = null

        private fun currentLocaleKey(context: Context): String =
            context.resources.configuration.locales.toLanguageTags()

        /** Returns the already-resolved catalog for the active locale without doing PackageManager IPC. */
        fun getCachedShortcuts(context: Context): List<DeviceSetting>? {
            val localeKey = currentLocaleKey(context)
            return cachedShortcuts?.takeIf { it.localeKey == localeKey }?.shortcuts
        }

        fun clearCache() {
            cachedShortcuts = null
        }
    }
}
