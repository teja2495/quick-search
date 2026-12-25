package com.tk.quicksearch.search.fileConversion

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.tk.quicksearch.R
import com.tk.quicksearch.app.MainActivity
import com.tk.quicksearch.reminders.ReminderPermissions
import com.tk.quicksearch.shared.util.AppLanguageManager

/** One notification for the conversions in progress, and one for each result. */
@SuppressLint("MissingPermission")
internal object FileConversionNotifications {
    const val PROGRESS_ID = 7_400
    private const val RESULT_ID = 7_401
    private const val RESULT_TAG_PREFIX = "file_conversion_"
    private const val CHANNEL_ID = "file_conversion"

    fun progress(
        context: Context,
        activeJobs: List<FileConversionJob>,
    ): Notification {
        createChannel(context)
        val job = activeJobs.firstOrNull { it.state is FileConversionState.Running } ?: activeJobs.firstOrNull()
        val percent = (job?.state as? FileConversionState.Running)?.percent ?: 0
        val stopIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, FileConversionStopReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val openIntent =
            PendingIntent.getActivity(
                context,
                PROGRESS_ID,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        return builder(context)
            .setContentTitle(job?.source?.displayName ?: context.getString(R.string.file_conversion_channel))
            .setContentText(job?.let { context.getString(R.string.file_conversion_converting, it.format.label) })
            .setNumber(activeJobs.size)
            .setProgress(100, percent, percent == 0)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, context.getString(R.string.file_conversion_stop), stopIntent)
            .build()
    }

    fun showProgress(
        context: Context,
        activeJobs: List<FileConversionJob>,
    ) {
        if (ReminderPermissions.hasPostNotifications(context)) {
            NotificationManagerCompat.from(context).notify(PROGRESS_ID, progress(context, activeJobs))
        }
    }

    fun showResult(
        appContext: Context,
        job: FileConversionJob,
        silent: Boolean,
    ) {
        val context = AppLanguageManager.wrapContext(appContext)
        val manager = NotificationManagerCompat.from(context)
        if (!ReminderPermissions.hasPostNotifications(context) || !manager.areNotificationsEnabled()) return
        createChannel(context)
        val builder = builder(context).setAutoCancel(true).setSilent(silent).setDeleteIntent(dismissIntent(context, job.id))
        val state = job.state
        if (state is FileConversionState.Done) {
            builder
                .setContentTitle(state.output.displayName)
                .setContentText(context.getString(R.string.settings_features_saved_to_downloads))
                .setContentIntent(actionIntent(context, job, state.output, FileConversionActionActivity.ACTION_OPEN))
                .addAction(
                    0,
                    context.getString(R.string.action_open),
                    actionIntent(context, job, state.output, FileConversionActionActivity.ACTION_OPEN),
                ).addAction(
                    0,
                    context.getString(R.string.action_share),
                    actionIntent(context, job, state.output, FileConversionActionActivity.ACTION_SHARE),
                )
        } else {
            builder
                .setContentTitle(job.source.displayName)
                .setContentText(context.getString(R.string.file_conversion_failed))
        }
        manager.notify(tag(job.id), RESULT_ID, builder.build())
    }

    fun cancelResult(
        context: Context,
        jobId: Long,
    ) = NotificationManagerCompat.from(context).cancel(tag(jobId), RESULT_ID)

    private fun tag(jobId: Long) = "$RESULT_TAG_PREFIX$jobId"

    /** Swiping the result away also takes it off home. */
    private fun dismissIntent(
        context: Context,
        jobId: Long,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            RESULT_ID,
            Intent(context, FileConversionDismissReceiver::class.java)
                .putExtra(FileConversionDismissReceiver.EXTRA_JOB_ID, jobId)
                .setData(Uri.parse("quicksearch://file-conversion/$jobId")),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun actionIntent(
        context: Context,
        job: FileConversionJob,
        output: ConversionOutput,
        action: String,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            RESULT_ID,
            FileConversionActionActivity
                .intent(context, action, job.id, output)
                .setData(Uri.parse("quicksearch://file-conversion/${job.id}")),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun builder(context: Context) =
        NotificationCompat
            .Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_convert)
            .setOnlyAlertOnce(true)

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        context
            .getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.file_conversion_channel),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
    }
}
