package com.tk.quicksearch.widgets.screenTimeWidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.tk.quicksearch.widgets.utils.refreshScreenTimeWidgets
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val screenTimeRefreshScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/**
 * Redraws Screen Time widgets every half hour, at midnight when the total starts over, and on clock
 * and locale changes. Returning to Quick Search redraws them right away through
 * [com.tk.quicksearch.widgets.utils.requestScreenTimeWidgetsRefresh].
 */
class ScreenTimeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ScreenTimeWidget()

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_CONFIGURATION_CHANGED,
            -> {
                // Null when super.onReceive (Glance) already took the async result, e.g. on locale change.
                val pendingResult: PendingResult? = goAsync()
                val appContext = context.applicationContext
                screenTimeRefreshScope.launch {
                    try {
                        runCatching { refreshScreenTimeWidgets(appContext) }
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
        scheduleRefresh(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.getSystemService(AlarmManager::class.java)?.cancel(refreshIntent(context))
    }

    companion object {
        private const val ACTION_REFRESH = "com.tk.quicksearch.widgets.screenTimeWidget.REFRESH"

        /** Android doesn't report usage changes, so the time shown is at most this old. */
        private const val REFRESH_INTERVAL_MILLIS = 30L * 60L * 1000L

        /** An alarm in half an hour, or at midnight if sooner; replaces any earlier one and never wakes the device. */
        fun scheduleRefresh(
            context: Context,
            nowMillis: Long = System.currentTimeMillis(),
        ) {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val zone = ZoneId.systemDefault()
            val midnight =
                Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate().plusDays(1)
                    .atStartOfDay(zone).toInstant().toEpochMilli()
            val triggerAt = (nowMillis + REFRESH_INTERVAL_MILLIS).coerceAtMost(midnight)
            runCatching { alarmManager.set(AlarmManager.RTC, triggerAt, refreshIntent(context)) }
        }

        private fun refreshIntent(context: Context): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, ScreenTimeWidgetReceiver::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
