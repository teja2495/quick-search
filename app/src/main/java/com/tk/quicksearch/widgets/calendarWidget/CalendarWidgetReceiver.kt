package com.tk.quicksearch.widgets.calendarWidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.tk.quicksearch.widgets.utils.drawNow
import com.tk.quicksearch.widgets.utils.refreshCalendarWidgets
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val calendarRefreshScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

/** The latest resize redraw of each widget id, so a newer size replaces one still drawing. */
private val resizeJobs = ConcurrentHashMap<Int, Job>()

/**
 * Redraws Calendar widgets on a scheduled refresh (at midnight, and at least every half hour for
 * events changed while Quick Search isn't running) and on clock and locale changes. Calendar changes
 * seen while Quick Search runs redraw them through
 * [com.tk.quicksearch.widgets.utils.requestCalendarWidgetsRefresh].
 */
class CalendarWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CalendarWidget()

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH,
            ACTION_MONTH_RESET,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_CONFIGURATION_CHANGED,
            -> {
                // Null when super.onReceive (Glance) already took the async result, e.g. on locale change.
                CalendarWidgetPickerPreview.requestUpdate(context)
                val pendingResult: PendingResult? = goAsync()
                val appContext = context.applicationContext
                calendarRefreshScope.launch {
                    try {
                        runCatching { refreshCalendarWidgets(appContext) }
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
        scheduleRefresh(context, nextChangeMillis = null)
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
            calendarRefreshScope.launch {
                runCatching {
                    val glanceId = GlanceAppWidgetManager(appContext).getGlanceIdBy(appWidgetId)
                    CalendarWidget().drawNow(appContext, appWidgetId, glanceId, CalendarWidget.DEFAULT_SIZE)
                }
            }
        resizeJobs.put(appWidgetId, job)?.cancel()
    }

    override fun onDeleted(
        context: Context,
        appWidgetIds: IntArray,
    ) {
        super.onDeleted(context, appWidgetIds)
        appWidgetIds.forEach {
            scheduleMonthReset(context, it, atMillis = null)
            resizeJobs.remove(it)?.cancel()
        }
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.getSystemService(AlarmManager::class.java)?.cancel(refreshIntent(context))
    }

    companion object {
        private const val ACTION_REFRESH = "com.tk.quicksearch.widgets.calendarWidget.REFRESH"
        private const val ACTION_MONTH_RESET = "com.tk.quicksearch.widgets.calendarWidget.MONTH_RESET"

        /** Catches calendar changes made while Quick Search isn't running to observe them. */
        private const val MAX_REFRESH_INTERVAL_MILLIS = 30L * 60L * 1000L

        /**
         * An alarm at [nextChangeMillis], or in half an hour if sooner; replaces any earlier one. It's
         * exact when allowed, so the date moves on at midnight, and never wakes the device.
         */
        fun scheduleRefresh(
            context: Context,
            nextChangeMillis: Long?,
        ) {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val latest = System.currentTimeMillis() + MAX_REFRESH_INTERVAL_MILLIS
            val triggerAt = nextChangeMillis?.coerceAtMost(latest) ?: latest
            val canBeExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
            runCatching {
                if (canBeExact) {
                    alarmManager.setExact(AlarmManager.RTC, triggerAt, refreshIntent(context))
                } else {
                    alarmManager.set(AlarmManager.RTC, triggerAt, refreshIntent(context))
                }
            }
        }

        /**
         * Redraws at [atMillis] so [appWidgetId]'s moved month returns to the current one; null cancels.
         * Each widget has its own alarm, so other widgets' refreshes don't push it back.
         */
        fun scheduleMonthReset(
            context: Context,
            appWidgetId: Int,
            atMillis: Long?,
        ) {
            val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
            val intent =
                PendingIntent.getBroadcast(
                    context,
                    appWidgetId,
                    Intent(context, CalendarWidgetReceiver::class.java).setAction(ACTION_MONTH_RESET),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            if (atMillis == null) {
                alarmManager.cancel(intent)
                return
            }
            val canBeExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
            runCatching {
                if (canBeExact) alarmManager.setExact(AlarmManager.RTC, atMillis, intent) else alarmManager.set(AlarmManager.RTC, atMillis, intent)
            }
        }

        private fun refreshIntent(context: Context): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, CalendarWidgetReceiver::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
