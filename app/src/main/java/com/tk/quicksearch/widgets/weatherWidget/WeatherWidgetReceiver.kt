package com.tk.quicksearch.widgets.weatherWidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.tk.quicksearch.widgets.utils.drawNow
import com.tk.quicksearch.widgets.utils.refreshWeatherWidgets
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val weatherRefreshScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** The latest resize redraw of each widget id, so a newer size replaces one still drawing. */
private val resizeJobs = ConcurrentHashMap<Int, Job>()

/**
 * Redraws Weather widgets as each hour of the stored forecast passes, and on clock and locale
 * changes. [WeatherWidgetUpdater] fetches new forecasts.
 */
class WeatherWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeatherWidget()

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REDRAW,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_CONFIGURATION_CHANGED,
            -> {
                // Null when super.onReceive (Glance) already took the async result, e.g. on locale change.
                val pendingResult: PendingResult? = goAsync()
                val appContext = context.applicationContext
                scheduleRedraw(appContext)
                weatherRefreshScope.launch {
                    try {
                        runCatching { refreshWeatherWidgets(appContext) }
                    } finally {
                        pendingResult?.finish()
                    }
                }
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        scheduleRedraw(context)
        WeatherWidgetUpdater.schedulePeriodic(context)
        WeatherWidgetUpdater.scheduleNow(context)
    }

    /** Glance's own redraw waits for its session worker, which can take seconds, so this one shows first. */
    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        val appContext = context.applicationContext
        val job =
            weatherRefreshScope.launch {
                runCatching {
                    val glanceId = GlanceAppWidgetManager(appContext).getGlanceIdBy(appWidgetId)
                    WeatherWidget().drawNow(appContext, appWidgetId, glanceId, WeatherWidget.DEFAULT_SIZE)
                }
            }
        resizeJobs.put(appWidgetId, job)?.cancel()
    }

    override fun onDeleted(
        context: Context,
        appWidgetIds: IntArray,
    ) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach { resizeJobs.remove(it)?.cancel() }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.getSystemService(AlarmManager::class.java)?.cancel(redrawIntent(context))
        WeatherWidgetUpdater.cancelScheduled(context)
    }

    companion object {
        private const val ACTION_REDRAW = "com.tk.quicksearch.widgets.weatherWidget.REDRAW"

        /** Half hours, since some places' hours start at half past the device's. */
        private const val REDRAW_INTERVAL_MILLIS = 30L * 60L * 1000L

        /** Moves "Now" on at the next half hour. It only redraws what is stored and never wakes the device. */
        fun scheduleRedraw(context: Context) {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val triggerAt = (System.currentTimeMillis() / REDRAW_INTERVAL_MILLIS + 1) * REDRAW_INTERVAL_MILLIS
            runCatching { alarmManager.set(AlarmManager.RTC, triggerAt, redrawIntent(context)) }
        }

        private fun redrawIntent(context: Context): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, WeatherWidgetReceiver::class.java).setAction(ACTION_REDRAW),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
