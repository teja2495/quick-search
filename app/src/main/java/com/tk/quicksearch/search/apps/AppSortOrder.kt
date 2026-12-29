package com.tk.quicksearch.search.apps

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.AppInfo
import java.io.File
import java.util.Locale

/**
 * Sort orders for the All Apps drawer. Picking an order switches the
 * direction to its [defaultAscending]: A to Z by name and category, but largest, newest and most used first.
 */
internal enum class AppSortOption(
    @StringRes val labelResId: Int,
    val defaultAscending: Boolean,
    val requiresUsagePermission: Boolean = false,
) {
    NAME(R.string.settings_app_sort_name, defaultAscending = true),
    CATEGORY(R.string.settings_app_sort_category, defaultAscending = true),
    APK_SIZE(R.string.settings_app_sort_apk_size, defaultAscending = false),
    USAGE(R.string.settings_app_sort_usage, defaultAscending = false, requiresUsagePermission = true),
    INSTALLATION_DATE(R.string.settings_app_info_install_date, defaultAscending = false),
    LAST_UPDATE(R.string.settings_app_info_last_update, defaultAscending = false),
}

/** Whether this order reads [AppSortMetadata], which costs a package lookup per app. */
internal val AppSortOption.needsMetadata: Boolean
    get() =
        when (this) {
            AppSortOption.APK_SIZE, AppSortOption.INSTALLATION_DATE, AppSortOption.LAST_UPDATE -> true
            AppSortOption.NAME, AppSortOption.CATEGORY, AppSortOption.USAGE -> false
        }

/** Whether the user's All Apps folders come first in this order. The rest list every app on its own. */
internal val AppSortOption.showsFolders: Boolean
    get() = this == AppSortOption.NAME || this == AppSortOption.CATEGORY

/** Orders offered to the user; usage needs usage access, and apps declare a category from Android 8 on. */
internal fun availableAppSortOptions(hasUsagePermission: Boolean): List<AppSortOption> =
    AppSortOption.entries.filter {
        (!it.requiresUsagePermission || hasUsagePermission) &&
            (it != AppSortOption.CATEGORY || Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
    }

/** [apps], which arrive in ascending name order, sorted by [option]. */
internal fun sortApps(
    apps: List<AppInfo>,
    option: AppSortOption,
    ascending: Boolean,
    metadataByKey: Map<String, AppSortMetadata>,
    categoryNames: Map<AppCategory, String>,
): List<AppInfo> {
    if (option == AppSortOption.CATEGORY) return sortedByCategory(apps, ascending, categoryNames)
    val sorted =
        if (option == AppSortOption.NAME) {
            apps
        } else {
            val locale = Locale.getDefault()
            apps.sortedWith(appSortComparator(option, metadataByKey) { it.appName.lowercase(locale) })
        }
    return if (ascending) sorted else sorted.asReversed()
}

/** Ascending comparator for [option]; ties fall back to [nameKey]. */
private fun appSortComparator(
    option: AppSortOption,
    metadataByKey: Map<String, AppSortMetadata>,
    nameKey: (AppInfo) -> String,
): Comparator<AppInfo> {
    fun meta(app: AppInfo) = metadataByKey[app.launchCountKey()]
    val primary =
        when (option) {
            AppSortOption.NAME, AppSortOption.CATEGORY -> return compareBy(nameKey)
            AppSortOption.APK_SIZE -> compareBy<AppInfo> { meta(it)?.sizeBytes ?: 0L }
            AppSortOption.USAGE -> compareBy<AppInfo> { it.launchCount }.thenBy { it.totalTimeInForeground }
            AppSortOption.INSTALLATION_DATE -> compareBy<AppInfo> { meta(it)?.installTimeMillis ?: it.firstInstallTime }
            AppSortOption.LAST_UPDATE -> compareBy<AppInfo> { meta(it)?.lastUpdateTimeMillis ?: 0L }
        }
    return primary.thenBy(nameKey)
}

internal data class AppSortMetadata(
    val sizeBytes: Long,
    val installTimeMillis: Long,
    val lastUpdateTimeMillis: Long,
)

internal fun loadAppSortMetadata(
    context: Context,
    app: AppInfo,
): AppSortMetadata {
    val packageInfo =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    app.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(app.packageName, 0)
            }
        }.getOrNull()

    val sourceDir = packageInfo?.applicationInfo?.sourceDir
    val appSizeBytes = sourceDir?.let { path -> runCatching { File(path).length() }.getOrDefault(0L) } ?: 0L

    return AppSortMetadata(
        sizeBytes = appSizeBytes,
        installTimeMillis = packageInfo?.firstInstallTime ?: app.firstInstallTime,
        lastUpdateTimeMillis = packageInfo?.lastUpdateTime ?: 0L,
    )
}

