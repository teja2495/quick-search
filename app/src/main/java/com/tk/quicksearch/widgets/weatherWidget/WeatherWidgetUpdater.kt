package com.tk.quicksearch.widgets.weatherWidget

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.preferences.WeatherPreferences
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.shared.permissions.hasLocationPermission
import com.tk.quicksearch.tools.aiTools.ConfirmedWeatherQuery
import com.tk.quicksearch.tools.aiTools.WeatherHandler
import com.tk.quicksearch.tools.aiTools.WeatherReport
import com.tk.quicksearch.widgets.utils.refreshWeatherWidgets
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Fetches forecasts for placed Weather widgets: every hour from a job, and when Quick Search is
 * opened, which is also when Android lets it read a new position for Current Location widgets.
 */
internal object WeatherWidgetUpdater {
    private const val PERIODIC_JOB_ID = 6_100_000
    private const val RUN_NOW_JOB_ID = 6_100_001
    private val RefreshIntervalMillis = TimeUnit.HOURS.toMillis(1)
    private val AppVisibleMaxAgeMillis = TimeUnit.MINUTES.toMillis(30)
    private val AppVisibleCheckIntervalMillis = TimeUnit.MINUTES.toMillis(1)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val refreshMutex = Mutex()
    private val lastAppVisibleCheck = AtomicLong(0L)

    /** Fetches forecasts older than half an hour. Cheap when no Weather widget is placed. */
    fun onAppVisible(context: Context) {
        val now = SystemClock.elapsedRealtime()
        val last = lastAppVisibleCheck.get()
        if (last != 0L && now - last < AppVisibleCheckIntervalMillis) return
        if (!lastAppVisibleCheck.compareAndSet(last, now)) return
        val appContext = context.applicationContext
        scope.launch { runCatching { refreshAll(appContext, AppVisibleMaxAgeMillis) } }
    }

    /** Fetches every widget's forecast now. */
    fun requestRefresh(context: Context) {
        val appContext = context.applicationContext
        scope.launch { runCatching { refreshAll(appContext) } }
    }

    /** Fetches forecasts at least [minAgeMillis] old, once per place, then redraws the widgets. */
    suspend fun refreshAll(
        context: Context,
        minAgeMillis: Long = 0L,
    ) = refreshMutex.withLock {
        if (!hasPlacedWidgets(context)) return@withLock
        val now = System.currentTimeMillis()
        val due = mutableMapOf<String, MutableList<Pair<GlanceId, WeatherWidgetForecast?>>>()
        for (glanceId in GlanceAppWidgetManager(context).getGlanceIds(WeatherWidget::class.java)) {
            val prefs = getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
            val location = prefs.toWeatherWidgetConfig(context).location ?: continue
            val stored = prefs.weatherWidgetForecast()
            // A clock set back makes the age negative, which also counts as due.
            if (stored != null && now - stored.fetchedAtMillis in 0 until minAgeMillis) continue
            due.getOrPut(location) { mutableListOf() } += glanceId to stored
        }
        if (due.isEmpty()) return@withLock
        val handler = WeatherHandler(context, UserAppPreferences(context))
        for ((location, widgets) in due) {
            val result = fetch(context, handler, location, widgets.firstNotNullOfOrNull { it.second }?.report)
            for ((glanceId, _) in widgets) {
                updateAppWidgetState(context, glanceId) { prefs ->
                    // The place can change while its weather loads.
                    if (prefs.toWeatherWidgetConfig(context).location != location) return@updateAppWidgetState
                    result.fold(
                        onSuccess = {
                            prefs.setWeatherWidgetForecast(WeatherWidgetForecast(it, System.currentTimeMillis()))
                        },
                        onFailure = {
                            prefs.setWeatherWidgetError(it.message ?: context.getString(R.string.weather_unavailable))
                        },
                    )
                }
            }
        }
        refreshWeatherWidgets(context)
    }

    /** Android hides the position from a background refresh, so that uses the last known place. */
    private suspend fun fetch(
        context: Context,
        handler: WeatherHandler,
        location: String,
        lastReport: WeatherReport?,
    ): Result<WeatherReport> {
        val result = handler.getWeather(ConfirmedWeatherQuery(requestedLocation = location, originalQuery = location))
        val latitude = lastReport?.latitude
        val longitude = lastReport?.longitude
        val canUseLastPlace =
            location == WeatherPreferences.CURRENT_LOCATION && hasLocationPermission(context) &&
                latitude != null && longitude != null
        if (result.isSuccess || !canUseLastPlace) return result
        return handler.getWeatherAt(lastReport.locationName, latitude, longitude)
    }

    private fun hasPlacedWidgets(context: Context): Boolean =
        AppWidgetManager
            .getInstance(context)
            .getAppWidgetIds(ComponentName(context, WeatherWidgetReceiver::class.java))
            .isNotEmpty()

    /** Starts the hourly refresh if it isn't already scheduled. */
    fun schedulePeriodic(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (jobs.getPendingJob(PERIODIC_JOB_ID) != null) return
        jobs.schedule(
            jobBuilder(context, PERIODIC_JOB_ID)
                .setPeriodic(RefreshIntervalMillis)
                .setPersisted(true)
                .build(),
        )
    }

    /** Refreshes as soon as there is a network. */
    fun scheduleNow(context: Context) {
        context
            .getSystemService(JobScheduler::class.java)
            ?.schedule(jobBuilder(context, RUN_NOW_JOB_ID).build())
    }

    fun cancelScheduled(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.let { jobs ->
            jobs.cancel(PERIODIC_JOB_ID)
            jobs.cancel(RUN_NOW_JOB_ID)
        }
    }

    private fun jobBuilder(
        context: Context,
        id: Int,
    ) = JobInfo
        .Builder(id, ComponentName(context, WeatherWidgetJobService::class.java))
        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
}

/** Fetches forecasts for [WeatherWidgetUpdater]'s jobs. */
class WeatherWidgetJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        running[params.jobId] =
            scope.launch {
                runCatching { WeatherWidgetUpdater.refreshAll(applicationContext) }
                jobFinished(params, false)
            }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return true
    }
}
