package com.tk.quicksearch.reminders

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.tk.quicksearch.search.data.ReminderRepository
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.shared.ui.theme.QuickSearchTheme
import com.tk.quicksearch.shared.util.AppLanguageManager

/**
 * Full-screen alert for a reminder set to play the ringtone, shown as its notification's full-screen
 * intent (locked or idle screen), from a tap on that notification, or directly while Quick Search is
 * open. The ringtone keeps playing until the screen is touched, or until Done, Snooze, or Dismiss,
 * here or in the notification.
 */
class ReminderAlertActivity : ComponentActivity() {
    private val reminder = mutableStateOf<ReminderInfo?>(null)
    private val isRinging = mutableStateOf(false)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguageManager.applySavedAppLanguage(this)
        super.onCreate(savedInstanceState)
        showOverLockScreen()
        enableEdgeToEdge()
        reminder.value = intent.readReminder() ?: run {
            finish()
            return
        }
        isRinging.value = ReminderScheduler.isRinging(this, reminder.value!!.reminderId)
        val preferences = UserAppPreferences(this)
        setContent {
            QuickSearchTheme(
                fontScaleMultiplier = preferences.getFontScaleMultiplier(),
                appTheme = preferences.getAppTheme(),
                appThemeMode = preferences.getAppThemeMode(),
            ) {
                val current = reminder.value ?: return@QuickSearchTheme
                val changes by ReminderRepository.changes.collectAsState()
                val initialChanges = remember(current.reminderId) { changes }
                // Done or Snooze from the notification cancels it before saving, so the alert closes too.
                LaunchedEffect(changes) {
                    if (changes != initialChanges &&
                        !ReminderScheduler.isNotificationShowing(this@ReminderAlertActivity, current.reminderId)
                    ) {
                        finish()
                    }
                }
                ReminderAlertScreen(
                    reminder = current,
                    isRinging = isRinging.value,
                    onSilence = { silence(current) },
                    onDone = { act(current, ReminderScheduler.ACTION_DONE) },
                    onDismiss = { act(current, ReminderScheduler.ACTION_DISMISS) },
                    onSnooze = { minutes ->
                        act(current, ReminderScheduler.ACTION_SNOOZE, snoozeMillis = minutes * MILLIS_PER_MINUTE)
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.readReminder()?.let {
            setIntent(intent)
            reminder.value = it
            isRinging.value = ReminderScheduler.isRinging(this, it.reminderId)
        }
    }

    private fun silence(reminder: ReminderInfo) {
        if (!isRinging.value) return
        isRinging.value = false
        ReminderScheduler.silence(this, reminder)
    }

    private fun act(
        reminder: ReminderInfo,
        action: String,
        snoozeMillis: Long = ReminderRepository.SNOOZE_MILLIS,
    ) {
        ReminderActionReceiver.handle(this, reminder.reminderId, action, snoozeMillis)
        finish()
    }

    private fun Intent.readReminder(): ReminderInfo? {
        val reminderId = getLongExtra(ReminderScheduler.EXTRA_REMINDER_ID, -1L)
        return ReminderRepository(this@ReminderAlertActivity).getReminderById(reminderId)?.takeUnless { it.isDone }
    }

    @Suppress("DEPRECATION")
    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON,
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    internal companion object {
        private const val MILLIS_PER_MINUTE = 60_000L

        fun createIntent(context: Context, reminderId: Long): Intent =
            Intent(context, ReminderAlertActivity::class.java)
                .putExtra(ReminderScheduler.EXTRA_REMINDER_ID, reminderId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)

        /**
         * A full-screen intent only takes over a locked or idle screen; elsewhere it shows as a heads-up.
         * While Quick Search is in front (it may be the Home app), open the alert directly instead.
         */
        fun showIfAppInForeground(context: Context, reminderId: Long) {
            val info = ActivityManager.RunningAppProcessInfo()
            ActivityManager.getMyMemoryState(info)
            if (info.importance != ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) return
            runCatching { context.startActivity(createIntent(context, reminderId)) }
        }
    }
}
