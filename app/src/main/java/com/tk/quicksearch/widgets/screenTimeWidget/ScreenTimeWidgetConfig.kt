package com.tk.quicksearch.widgets.screenTimeWidget

import android.content.Context
import android.graphics.Bitmap
import android.os.Parcelable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import com.tk.quicksearch.R
import com.tk.quicksearch.search.other.ScreenTimeRepository
import com.tk.quicksearch.search.other.formatScreenTime
import com.tk.quicksearch.search.utils.PermissionUtils
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetIcons
import com.tk.quicksearch.widgets.noteWidget.withNoteWidgetDefaults
import com.tk.quicksearch.widgets.utils.WidgetPreferences
import com.tk.quicksearch.widgets.utils.applyWidgetPreferences
import com.tk.quicksearch.widgets.utils.toWidgetPreferences
import kotlinx.parcelize.Parcelize

/** Sharp at the largest row on dense screens; only three icons are sent to the launcher. */
private const val MAX_APP_ICON_PX = 112

internal object ScreenTimeWidgetKeys {
    /** Set on the first save, so an unsaved widget starts from the Note look instead of the shared defaults. */
    val SAVED = booleanPreferencesKey("screen_time_widget_saved")
}

internal object ScreenTimeWidgetDimens {
    val CONTENT_PADDING = 16.dp
    val COLUMN_SPACING = 16.dp
    val TIME_SPACING = 8.dp

    /** The total beside the apps, or in a narrow widget. */
    val TOTAL_FONT_SIZE = 26.sp
    val LARGE_TOTAL_FONT_SIZE = 42.sp
    val MIN_TOTAL_FONT_SIZE = 16.sp

    // Heights at normal text size, for working out what fits.
    val TITLE_HEIGHT = 21.dp
    val TOTAL_HEIGHT = 32.dp
    val LARGE_TOTAL_HEIGHT = 51.dp

    /**
     * The card grows no taller than this at normal text size, with some room around a full list.
     * Launchers don't all enforce the maximum height in the widget's info.
     */
    val MAX_CARD_HEIGHT = 280.dp

    /** The tallest slot on Quick Search's Home, whose rows are shorter than most launchers'. */
    val HOME_MAX_HEIGHT = 250.dp

    /** Below the title and total when they share a line. */
    val INLINE_SUMMARY_GAP = 4.dp
    val MIN_SUMMARY_GAP = 8.dp
    val MAX_SUMMARY_GAP = 24.dp

    /** Narrower widgets show each app's icon and time without its name. */
    val WIDE_MIN_WIDTH = 230.dp

    /** The title and total only share a line in widgets at least this wide. */
    val INLINE_MIN_WIDTH = 290.dp

    /** With the apps beside the total, names need a wider widget. */
    val SIDE_NAMES_MIN_WIDTH = 310.dp

    /** The total's share of the width with the apps beside it. */
    const val SIDE_SUMMARY_FRACTION = 0.4f

    /** The most of the line a total next to the title can take. */
    const val INLINE_TOTAL_FRACTION = 0.45f
}

/** A Screen Time widget's settings: the Note widget's background, text color, corner radius and transparency plus a text size. */
@Parcelize
data class ScreenTimeWidgetConfig(
    val style: WidgetPreferences = WidgetPreferences.Default.withNoteWidgetDefaults(),
) : Parcelable {
    fun coerceToValidRanges(): ScreenTimeWidgetConfig = copy(style = style.coerceToValidRanges())
}

/** Reads a Screen Time widget's settings; a widget that was never saved gets the defaults. */
fun Preferences.toScreenTimeWidgetConfig(context: Context): ScreenTimeWidgetConfig =
    if (this[ScreenTimeWidgetKeys.SAVED] == true) {
        ScreenTimeWidgetConfig(style = toWidgetPreferences(context)).coerceToValidRanges()
    } else {
        ScreenTimeWidgetConfig()
    }

fun MutablePreferences.applyScreenTimeWidgetConfig(
    config: ScreenTimeWidgetConfig,
    context: Context,
) {
    applyWidgetPreferences(config.coerceToValidRanges().style, context)
    this[ScreenTimeWidgetKeys.SAVED] = true
}

internal data class ScreenTimeWidgetApp(
    val name: String,
    val duration: String,
    /** Null when the app's icon can't be loaded. */
    val icon: Bitmap?,
)

/** What a Screen Time widget shows; [apps] is empty while Usage Access is missing. */
internal data class ScreenTimeWidgetSnapshot(
    val hasUsageAccess: Boolean,
    val total: String,
    val apps: List<ScreenTimeWidgetApp>,
)

/** Today's total and most used apps, worded as on the search result. Blocking; call off the main thread. */
internal fun loadScreenTimeWidgetSnapshot(context: Context): ScreenTimeWidgetSnapshot {
    val resources = context.resources
    if (!PermissionUtils.hasUsageStatsPermission(context)) {
        return ScreenTimeWidgetSnapshot(
            hasUsageAccess = false,
            total = resources.getString(R.string.settings_app_info_not_available),
            apps = emptyList(),
        )
    }
    val usage = runCatching { ScreenTimeRepository(context).getTodayScreenTime() }.getOrNull()
    return ScreenTimeWidgetSnapshot(
        hasUsageAccess = true,
        total =
            usage?.let { formatScreenTime(resources, it.durationMillis) }
                ?: resources.getString(R.string.settings_app_info_not_available),
        apps =
            usage?.topApps.orEmpty().map { app ->
                ScreenTimeWidgetApp(
                    name = app.appName,
                    duration = formatScreenTime(resources, app.durationMillis, minimumOneMinute = true),
                    icon =
                        AtAGlanceWidgetIcons.app(
                            context,
                            app.packageName,
                            size = ScreenTimeRowStyle.LARGE.iconSize,
                            maxPx = MAX_APP_ICON_PX,
                        ),
                )
            },
    )
}
