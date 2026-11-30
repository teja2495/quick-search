package com.tk.quicksearch.appNotifications

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.glance.GlanceNotificationsStore
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.AppNotificationReplySheet
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.ui.theme.QuickSearchTheme
import com.tk.quicksearch.shared.util.AppLanguageManager

/**
 * Shows [AppNotificationReplySheet] for an At a Glance widget's reply button, since a widget can't
 * hold a text field. It finishes when the sheet closes.
 */
class AppNotificationReplyActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        AppLanguageManager.applySavedAppLanguage(this)
        super.onCreate(savedInstanceState)
        val key = intent.getStringExtra(EXTRA_KEY)
        val index = intent.getIntExtra(EXTRA_ACTION, -1)
        if (key == null || GlanceNotificationsStore.appNotification(key)?.actions?.getOrNull(index)?.reply == null) {
            AppMessages.show(this, R.string.app_notification_unavailable)
            finish()
            return
        }
        val preferences = UserAppPreferences(this)
        setContent {
            QuickSearchTheme(
                fontScaleMultiplier = preferences.getFontScaleMultiplier(),
                appTheme = preferences.getAppTheme(),
                appThemeMode = preferences.getAppThemeMode(),
            ) {
                AppNotificationReplySheet(key = key, actionIndex = index, onClose = ::finish)
            }
        }
    }

    internal companion object {
        private const val EXTRA_KEY = "key"
        private const val EXTRA_ACTION = "action"

        fun createIntent(
            context: Context,
            key: String,
            actionIndex: Int,
        ): Intent =
            Intent(context, AppNotificationReplyActivity::class.java)
                .putExtra(EXTRA_KEY, key)
                .putExtra(EXTRA_ACTION, actionIndex)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
    }
}
