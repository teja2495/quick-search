package com.tk.quicksearch.search.fileConversion

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.tk.quicksearch.shared.util.AppLanguageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keeps the app running while [FileConversionManager] converts, and shows its progress notification. */
class FileConversionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastStartId = 0

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLanguageManager.wrapContext(newBase))

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        val isFirstStart = lastStartId == 0
        lastStartId = startId
        // Android requires this after every start, even when the conversion has already finished.
        val isForeground =
            runCatching {
                ServiceCompat.startForeground(
                    this,
                    FileConversionNotifications.PROGRESS_ID,
                    FileConversionNotifications.progress(this, activeJobs()),
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
                )
            }.isSuccess
        if (!isForeground) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (isFirstStart) {
            wakeLock =
                getSystemService(PowerManager::class.java)
                    ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:file_conversion")
                    ?.apply { acquire(MAX_RUN_MILLIS) }
            scope.launch {
                FileConversionManager.jobs.collect {
                    if (!stopIfIdle()) {
                        FileConversionNotifications.showProgress(this@FileConversionService, activeJobs())
                        // Android drops updates that come faster than a few a second.
                        delay(NOTIFICATION_INTERVAL_MILLIS)
                    }
                }
            }
        } else {
            stopIfIdle()
        }
        return START_NOT_STICKY
    }

    /** Android 15 stops data sync services after six hours a day. */
    override fun onTimeout(
        startId: Int,
        fgsType: Int,
    ) {
        FileConversionManager.stopAll()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun activeJobs() = FileConversionManager.jobs.value.filter { it.isActive }

    /** Leaves the service running if another start is on its way. */
    private fun stopIfIdle(): Boolean {
        if (activeJobs().isNotEmpty()) return false
        stopSelfResult(lastStartId)
        return true
    }

    companion object {
        private const val NOTIFICATION_INTERVAL_MILLIS = 500L
        private const val MAX_RUN_MILLIS = 6 * 60 * 60 * 1000L

        /** The conversion runs without the service if Android refuses to start it. */
        fun start(context: Context) {
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, FileConversionService::class.java))
            }
        }
    }
}

/** Handles Stop in the progress notification. */
class FileConversionStopReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) = FileConversionManager.stopAll()
}

/** Takes a finished conversion off home when its notification is swiped away. */
class FileConversionDismissReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) = FileConversionManager.dismiss(intent.getLongExtra(EXTRA_JOB_ID, 0L))

    companion object {
        const val EXTRA_JOB_ID = "job_id"
    }
}
