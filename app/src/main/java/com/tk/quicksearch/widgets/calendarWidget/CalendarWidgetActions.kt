package com.tk.quicksearch.widgets.calendarWidget

import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.CalendarContract
import android.widget.Toast
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.CalendarPreferences
import java.time.LocalDate
import java.time.YearMonth

/**
 * Invisible trampoline for Calendar widget taps. It opens the widget's calendar app (by default the
 * one chosen for Calendar Events in Quick Search), falling back to any calendar app, and picks the
 * intent that app handles.
 */
class CalendarWidgetActionActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val millis = intent.getLongExtra(EXTRA_MILLIS, System.currentTimeMillis())
        val opened =
            when (intent.getStringExtra(EXTRA_TYPE)) {
                TYPE_EVENT -> openEvent(intent.getLongExtra(EXTRA_EVENT_ID, -1L), millis, intent.getLongExtra(EXTRA_END_MILLIS, millis))
                TYPE_NEW_EVENT -> startFirst(withPreferredPackage(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)))
                else -> openDay(millis)
            }
        if (!opened) Toast.makeText(this, R.string.widget_calendar_open_failed, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun openDay(millis: Long): Boolean {
        val timeUri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath(millis.toString()).build()
        val packageName = preferredPackage()
        val candidates =
            buildList {
                if (packageName != null) {
                    add(Intent(Intent.ACTION_VIEW, timeUri).setPackage(packageName))
                    packageManager.getLaunchIntentForPackage(packageName)?.let(::add)
                }
                add(Intent(Intent.ACTION_VIEW, timeUri))
                add(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
            }
        return startFirst(candidates)
    }

    private fun openEvent(
        eventId: Long,
        beginMillis: Long,
        endMillis: Long,
    ): Boolean {
        if (eventId < 0) return openDay(beginMillis)
        val base =
            Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId))
                // Opens the tapped instance of a repeating event rather than its first one.
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMillis)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
        return startFirst(withPreferredPackage(base)) || openDay(beginMillis)
    }

    /** [intent] aimed at the chosen calendar app first, then at whichever app handles it. */
    private fun withPreferredPackage(intent: Intent): List<Intent> =
        listOfNotNull(preferredPackage()?.let { Intent(intent).setPackage(it) }, intent)

    /** Read when tapped, so following the Calendar Events setting picks up changes without a redraw. */
    private fun preferredPackage(): String? =
        when (val choice = intent.getStringExtra(EXTRA_APP_CHOICE)) {
            null -> runCatching { CalendarPreferences(this).getDefaultCalendarPackage() }.getOrNull()
            CalendarWidgetConfig.SYSTEM_CALENDAR_APP -> null
            else -> choice
        }

    private fun startFirst(candidates: List<Intent>): Boolean =
        candidates.any { candidate ->
            candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            candidate.resolveActivity(packageManager) != null && runCatching { startActivity(candidate) }.isSuccess
        }

    companion object {
        private const val EXTRA_TYPE = "type"
        private const val EXTRA_MILLIS = "millis"
        private const val EXTRA_END_MILLIS = "end_millis"
        private const val EXTRA_EVENT_ID = "event_id"
        private const val EXTRA_APP_CHOICE = "app_choice"
        private const val TYPE_DAY = "day"
        private const val TYPE_EVENT = "event"
        private const val TYPE_NEW_EVENT = "new_event"

        /** [appChoice] is [CalendarWidgetConfig.calendarApp]. */
        private fun baseIntent(
            context: Context,
            appChoice: String?,
        ) = Intent(context, CalendarWidgetActionActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            .apply { appChoice?.let { putExtra(EXTRA_APP_CHOICE, it) } }

        /** Opens the calendar app at [millis]'s day. */
        fun openDayIntent(
            context: Context,
            millis: Long,
            appChoice: String?,
        ): Intent = baseIntent(context, appChoice).putExtra(EXTRA_TYPE, TYPE_DAY).putExtra(EXTRA_MILLIS, millis)

        /** Opens [event] in the calendar app. */
        internal fun openEventIntent(
            context: Context,
            event: CalendarWidgetEvent,
            appChoice: String?,
        ): Intent =
            baseIntent(context, appChoice)
                .putExtra(EXTRA_TYPE, TYPE_EVENT)
                .putExtra(EXTRA_EVENT_ID, event.eventId)
                .putExtra(EXTRA_MILLIS, event.startMillis)
                .putExtra(EXTRA_END_MILLIS, event.endMillis)

        /** Opens the calendar app's new-event screen. */
        fun newEventIntent(
            context: Context,
            appChoice: String?,
        ): Intent = baseIntent(context, appChoice).putExtra(EXTRA_TYPE, TYPE_NEW_EVENT)
    }
}

/**
 * The month arrows, and the month name away from the current month: moves the widget's month by
 * [MONTH_DELTA_KEY], or back to the current one with 0. A moved month returns to the current one
 * [CalendarWidgetDefaults.MONTH_RESET_MILLIS] after the last tap.
 */
class CalendarWidgetNavigateAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val delta = parameters[MONTH_DELTA_KEY] ?: 0
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        var resetAt: Long? = null
        updateAppWidgetState(context, glanceId) { prefs ->
            val target = if (delta == 0) YearMonth.from(today) else prefs.displayedMonth(today, now).plusMonths(delta.toLong())
            if (target == YearMonth.from(today)) {
                prefs.remove(CalendarWidgetKeys.DISPLAYED_MONTH)
                prefs.remove(CalendarWidgetKeys.NAVIGATED_AT)
            } else {
                prefs[CalendarWidgetKeys.DISPLAYED_MONTH] = target.toIndex()
                prefs[CalendarWidgetKeys.NAVIGATED_AT] = now
                resetAt = now + CalendarWidgetDefaults.MONTH_RESET_MILLIS
            }
        }
        val appWidgetId = runCatching { GlanceAppWidgetManager(context).getAppWidgetId(glanceId) }.getOrNull()
        if (appWidgetId != null) CalendarWidgetReceiver.scheduleMonthReset(context, appWidgetId, resetAt)
        CalendarWidget().update(context, glanceId)
    }

    companion object {
        val MONTH_DELTA_KEY = ActionParameters.Key<Int>("calendar_widget_month_delta")
    }
}
