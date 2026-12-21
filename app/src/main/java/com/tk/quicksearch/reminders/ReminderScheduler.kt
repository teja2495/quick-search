package com.tk.quicksearch.reminders

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.ReminderRepository
import com.tk.quicksearch.search.models.ReminderInfo
import java.text.DateFormat
import java.util.Date

/** Schedules reminder alarms and posts reminder notifications. */
object ReminderScheduler {
    const val EXTRA_REMINDER_ID = "com.tk.quicksearch.extra.REMINDER_ID"
    const val ACTION_FIRE = "com.tk.quicksearch.action.REMINDER_FIRE"
    const val ACTION_DONE = "com.tk.quicksearch.action.REMINDER_DONE"
    const val ACTION_SNOOZE = "com.tk.quicksearch.action.REMINDER_SNOOZE"
    /** Full-screen alert only: clears the notification without marking the reminder done. */
    const val ACTION_DISMISS = "com.tk.quicksearch.action.REMINDER_DISMISS"

    private const val CHANNEL_ID = "reminders"
    /**
     * Channel sounds are fixed once created, so ringing reminders post to a channel of their own. It
     * plays on the alarm stream: Android turns any other non-notification usage into notification
     * usage, which follows the often-muted notification volume.
     */
    private const val RINGTONE_CHANNEL_ID = "reminders_ringtone_alarm"
    private const val NOTIFICATION_ID_BASE = 8_000_000
    private const val REQUEST_CODE_BASE = 900_000
    private const val REQUEST_CODES_PER_REMINDER = 4
    private const val REQUEST_OFFSET_ALARM = 0
    private const val REQUEST_OFFSET_DONE = 1
    private const val REQUEST_OFFSET_SNOOZE = 2
    private const val REQUEST_OFFSET_CONTENT = 3

    /**
     * Schedules the reminder's alarm, replacing any existing one. A snoozed reminder fires when its
     * snooze ends ([snoozedUntilMillis]) instead of at its due time. Done or past reminders are skipped.
     */
    fun schedule(
        context: Context,
        reminder: ReminderInfo,
        nowMillis: Long = System.currentTimeMillis(),
        snoozedUntilMillis: Long? = null,
    ) {
        cancel(context, reminder.reminderId)
        if (reminder.isDone) return
        val triggerAtMillis = snoozedUntilMillis?.takeIf { it > nowMillis } ?: reminder.dueMillis
        if (triggerAtMillis <= nowMillis) return
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = alarmPendingIntent(context, reminder.reminderId)
        if (ReminderPermissions.canScheduleExactAlarms(context)) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        } else {
            // Without exact-alarm access the system may deliver this a few minutes late.
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        }
    }

    fun cancel(context: Context, reminderId: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(alarmPendingIntent(context, reminderId))
    }

    fun rescheduleAll(context: Context) {
        val now = System.currentTimeMillis()
        val repository = ReminderRepository(context)
        val snoozedUntil = repository.getSnoozedUntil()
        repository.getAllReminders()
            // Done reminders and past ones not snoozed past now have no alarm to set; skipping them
            // saves two system calls each for a long reminder history.
            .filter { !it.isDone && (it.dueMillis > now || (snoozedUntil[it.reminderId] ?: 0L) > now) }
            .forEach { schedule(context, it, now, snoozedUntil[it.reminderId]) }
        ReminderRepository.notifyChanged()
    }

    fun cancelNotification(context: Context, reminderId: Long) {
        NotificationManagerCompat.from(context).cancel(notificationId(reminderId))
    }

    fun isNotificationShowing(context: Context, reminderId: Long): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching { manager.activeNotifications.any { it.id == notificationId(reminderId) } }.getOrDefault(false)
    }

    /** True while the reminder's notification is up and still ringing (not yet [silence]d). */
    fun isRinging(context: Context, reminderId: Long): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return runCatching {
            manager.activeNotifications.any {
                it.id == notificationId(reminderId) &&
                    it.notification.flags and android.app.Notification.FLAG_INSISTENT != 0
            }
        }.getOrDefault(false)
    }

    /**
     * Stops a ringing reminder's ringtone but keeps its notification, with its actions, in the shade.
     * Updating a notification doesn't stop a sound already playing, so it is cancelled and posted again silently.
     */
    fun silence(context: Context, reminder: ReminderInfo) {
        if (!isRinging(context, reminder.reminderId)) return
        cancelNotification(context, reminder.reminderId)
        showNotification(context, reminder, silent = true)
    }

    /** [silent] reposts a ringing reminder without its ringtone or full-screen takeover. */
    fun showNotification(context: Context, reminder: ReminderInfo, silent: Boolean = false) {
        if (!ReminderPermissions.hasPostNotifications(context)) return
        createChannels(context)
        val reminderId = reminder.reminderId
        val ringing = reminder.playRingtone && !silent
        val opensAlert = reminder.playRingtone && BuildConfig.REMINDER_FULL_SCREEN_ALERT
        val channelId = if (reminder.playRingtone) RINGTONE_CHANNEL_ID else CHANNEL_ID
        val notification =
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_reminder)
                .setContentTitle(reminder.title)
                .setContentText(dueText(context, reminder))
                .setWhen(reminder.dueMillis)
                .setShowWhen(reminder.hasTime)
                // Android only keeps the channel's alarm sound for alarm-category notifications.
                .setCategory(if (reminder.playRingtone) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                // A ringing reminder keeps ringing when tapped, which opens its full-screen alert.
                .setAutoCancel(!opensAlert)
                .setContentIntent(
                    if (opensAlert) alertPendingIntent(context, reminderId) else contentPendingIntent(context, reminderId),
                )
                .addAction(
                    0,
                    context.getString(R.string.reminder_notification_action_done),
                    actionPendingIntent(context, reminderId, ACTION_DONE, REQUEST_OFFSET_DONE),
                )
                .addAction(
                    0,
                    context.getString(R.string.reminder_notification_action_snooze),
                    actionPendingIntent(context, reminderId, ACTION_SNOOZE, REQUEST_OFFSET_SNOOZE),
                )
                .setSilent(silent)
                .apply {
                    if (ringing) {
                        // Below Android 8 the sound is set here; above, the channel's sound wins.
                        @Suppress("DEPRECATION")
                        setSound(Settings.System.DEFAULT_RINGTONE_URI, AudioManager.STREAM_ALARM)
                        // Takes over a locked or idle screen; otherwise shows as a heads-up.
                        if (BuildConfig.REMINDER_FULL_SCREEN_ALERT) setFullScreenIntent(alertPendingIntent(context, reminderId), true)
                    }
                }
                .build()
                // Insistent: the ringtone repeats until the notification is dismissed, opened, or acted on.
                .apply { if (ringing) flags = flags or android.app.Notification.FLAG_INSISTENT }
        runCatching { NotificationManagerCompat.from(context).notify(notificationId(reminderId), notification) }
    }

    internal fun dueText(context: Context, reminder: ReminderInfo): String {
        val date = Date(reminder.dueMillis)
        return if (reminder.hasTime) {
            context.getString(
                R.string.reminder_notification_due_at,
                DateFormat.getTimeInstance(DateFormat.SHORT).format(date),
            )
        } else {
            context.getString(
                R.string.reminder_notification_due_on,
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(date),
            )
        }
    }

    private fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel =
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.section_reminders),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = context.getString(R.string.reminders_notification_channel_description) }
        val ringtoneChannel =
            NotificationChannel(
                RINGTONE_CHANNEL_ID,
                context.getString(R.string.reminders_ringtone_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.reminders_ringtone_channel_description)
                // DEFAULT_RINGTONE_URI follows whatever ringtone the device is set to.
                setSound(
                    Settings.System.DEFAULT_RINGTONE_URI,
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
            }
        manager.createNotificationChannels(listOf(channel, ringtoneChannel))
    }

    private fun alarmPendingIntent(context: Context, reminderId: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(reminderId, REQUEST_OFFSET_ALARM),
            Intent(context, ReminderAlarmReceiver::class.java)
                .setAction(ACTION_FIRE)
                .putExtra(EXTRA_REMINDER_ID, reminderId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun actionPendingIntent(
        context: Context,
        reminderId: Long,
        action: String,
        offset: Int,
    ): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(reminderId, offset),
            Intent(context, ReminderActionReceiver::class.java)
                .setAction(action)
                .putExtra(EXTRA_REMINDER_ID, reminderId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun alertPendingIntent(context: Context, reminderId: Long): PendingIntent =
        PendingIntent.getActivity(
            context,
            // Shares the content code: a different activity makes it a separate PendingIntent, and
            // changing REQUEST_CODES_PER_REMINDER would orphan alarms already scheduled.
            requestCode(reminderId, REQUEST_OFFSET_CONTENT),
            ReminderAlertActivity.createIntent(context, reminderId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun contentPendingIntent(context: Context, reminderId: Long): PendingIntent? {
        val launchIntent =
            context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(
            context,
            requestCode(reminderId, REQUEST_OFFSET_CONTENT),
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun requestCode(reminderId: Long, offset: Int): Int =
        (REQUEST_CODE_BASE + reminderId * REQUEST_CODES_PER_REMINDER + offset).toInt()

    private fun notificationId(reminderId: Long): Int = (NOTIFICATION_ID_BASE + reminderId).toInt()
}
