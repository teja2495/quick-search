package com.tk.quicksearch.widgets.calendarWidget

import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import androidx.collection.intSetOf
import androidx.core.content.edit
import androidx.glance.appwidget.GlanceAppWidgetManager
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Keeps the launcher's widget picker showing this month (Android 15+ generated previews; older
 * versions show the static placeholder layout). Android rate-limits preview updates, so it publishes
 * at most once per day and language.
 */
object CalendarWidgetPickerPreview {
    private const val PREFS_NAME = "calendar_widget_picker_preview"
    private const val KEY_PUBLISHED_FOR = "published_for"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Publishes today's preview in the background unless it already went out. */
    fun requestUpdate(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val stamp = "${LocalDate.now()}|${appContext.resources.configuration.locales[0] ?: Locale.getDefault()}"
        if (prefs.getString(KEY_PUBLISHED_FOR, null) == stamp) return
        scope.launch {
            val result =
                runCatching {
                    GlanceAppWidgetManager(appContext).setWidgetPreviews(
                        CalendarWidgetReceiver::class,
                        intSetOf(AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN),
                    )
                }.getOrNull()
            // A rate-limited try is retried on the next request.
            if (result == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS) {
                prefs.edit { putString(KEY_PUBLISHED_FOR, stamp) }
            }
        }
    }
}
