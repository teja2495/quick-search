package com.tk.quicksearch.search.apps

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.pm.PackageInfoCompat
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Package details shown on the app menu's swipe-left page. */
data class AppDetails(
    val packageName: String,
    val versionName: String,
    val versionCode: String,
    val targetSdk: String,
    val minimumSdk: String,
    val apkSize: String,
    val installDate: String,
    val lastUpdate: String,
)

/** Loads [AppDetails] for [app] on [Dispatchers.IO] while [enabled]; null until loaded. */
@Composable
fun rememberAppDetails(app: AppInfo, enabled: Boolean = true): AppDetails? {
    val context = LocalContext.current
    val notAvailableText = stringResource(R.string.settings_app_info_not_available)
    val details by produceState<AppDetails?>(
        initialValue = null,
        app.launchCountKey(),
        enabled,
        notAvailableText,
    ) {
        if (enabled) {
            value = withContext(Dispatchers.IO) {
                loadAppDetails(context.applicationContext, app, notAvailableText)
            }
        }
    }
    return details
}

/** Package name, version, SDK levels, dates and APK size, grouped with dividers between them. */
@Composable
fun AppDetailsContent(
    details: AppDetails,
    modifier: Modifier = Modifier,
) {
    val detailGroups = listOf(
        listOf(
            R.string.settings_app_info_version to details.versionName,
            R.string.settings_app_info_version_code to details.versionCode,
        ),
        listOf(
            R.string.settings_app_info_minimum_sdk to details.minimumSdk,
            R.string.settings_app_info_target_sdk to details.targetSdk,
        ),
    )
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
    ) {
        AppDetailLine(
            label = stringResource(R.string.settings_app_info_package_name),
            value = details.packageName,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        detailGroups.forEach { group ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
            ) {
                group.forEach { (label, value) ->
                    AppDetailLine(
                        label = stringResource(label),
                        value = value,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        AppDetailLine(
            label = stringResource(R.string.settings_app_info_install_date),
            value = details.installDate,
        )
        AppDetailLine(
            label = stringResource(R.string.settings_app_info_last_update),
            value = details.lastUpdate,
        )
        AppDetailLine(
            label = stringResource(R.string.settings_app_sort_apk_size),
            value = details.apkSize,
        )
    }
}

@Composable
private fun AppDetailLine(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Reads [app]'s package info; call off the main thread. Missing values become [fallback]. */
fun loadAppDetails(
    context: Context,
    app: AppInfo,
    fallback: String,
): AppDetails {
    val formatter = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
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

    val applicationInfo = packageInfo?.applicationInfo

    return AppDetails(
        packageName = app.packageName,
        versionName = packageInfo?.versionName?.takeIf { it.isNotBlank() } ?: fallback,
        versionCode = packageInfo?.let { PackageInfoCompat.getLongVersionCode(it).toString() } ?: fallback,
        targetSdk = applicationInfo?.targetSdkVersion?.takeIf { it > 0 }?.toString() ?: fallback,
        minimumSdk =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                applicationInfo?.minSdkVersion?.takeIf { it > 0 }?.toString() ?: fallback
            } else {
                fallback
            },
        apkSize = apkSizeBytes(applicationInfo)?.let { Formatter.formatShortFileSize(context, it) } ?: fallback,
        installDate =
            formatDateTime(
                timestampMillis = packageInfo?.firstInstallTime ?: app.firstInstallTime,
                formatter = formatter,
                fallback = fallback,
            ),
        lastUpdate =
            formatDateTime(
                timestampMillis = packageInfo?.lastUpdateTime ?: 0L,
                formatter = formatter,
                fallback = fallback,
            ),
    )
}

/** Base APK plus any split APKs; null when the package or its files can't be read. */
private fun apkSizeBytes(applicationInfo: ApplicationInfo?): Long? {
    val paths = listOfNotNull(applicationInfo?.sourceDir) + applicationInfo?.splitSourceDirs.orEmpty()
    val total = paths.sumOf { path -> runCatching { File(path).length() }.getOrDefault(0L) }
    return total.takeIf { it > 0L }
}

/** Jan 1, 2008, before Android's first release; earlier package timestamps are placeholders. */
private const val EarliestValidTimestampMillis = 1_199_145_600_000L

private fun formatDateTime(
    timestampMillis: Long,
    formatter: DateFormat,
    fallback: String,
): String {
    // Some preinstalled system apps report a placeholder near the epoch (shown as 1969/1970).
    if (timestampMillis < EarliestValidTimestampMillis) return fallback
    return runCatching { formatter.format(Date(timestampMillis)) }.getOrDefault(fallback)
}
