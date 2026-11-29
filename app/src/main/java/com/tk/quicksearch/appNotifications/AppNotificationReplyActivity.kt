package com.tk.quicksearch.appNotifications

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.tk.quicksearch.R
import com.tk.quicksearch.search.data.userAppPreferences.UserAppPreferences
import com.tk.quicksearch.search.glance.GlanceNotificationsStore
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.AppNotificationReplyComposer
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.NotificationAppIcon
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberAppLabel
import com.tk.quicksearch.shared.ui.components.AppBottomSheet
import com.tk.quicksearch.shared.ui.components.AppDrawerHeader
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.ui.theme.QuickSearchTheme
import com.tk.quicksearch.shared.util.AppLanguageManager

/**
 * The reply sheet an At a Glance widget's reply button opens, since a widget can't hold a text
 * field: the notification's title and text, then the same reply field as on Home. It closes after
 * sending, or when the notification goes away.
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

@Composable
private fun AppNotificationReplySheet(
    key: String,
    actionIndex: Int,
    onClose: () -> Unit,
) {
    val candidates by GlanceNotificationsStore.appNotificationCandidates.collectAsState()
    val live = candidates.firstOrNull { it.key == key }
    // Keeps showing what was opened while the sheet closes after the notification updates or goes.
    val opened = remember { GlanceNotificationsStore.appNotification(key) } ?: return
    val notification = live ?: opened
    val action = notification.actions.getOrNull(actionIndex)?.takeIf { it.reply != null }
        ?: opened.actions.getOrNull(actionIndex)
        ?: return
    AppBottomSheet(onDismissRequest = onClose) { dismiss ->
        LaunchedEffect(live == null) { if (live == null) dismiss() }
        val appLabel = rememberAppLabel(notification.packageName)
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DesignTokens.SpacingLarge)
                    .padding(bottom = DesignTokens.SpacingLarge),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        ) {
            AppDrawerHeader(
                onClose = dismiss,
                leadingContent = {
                    Box(modifier = Modifier.size(DesignTokens.IconSize), contentAlignment = Alignment.Center) {
                        NotificationAppIcon(notification.packageName)
                    }
                },
            ) {
                Text(
                    text = notification.title ?: appLabel,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            notification.text?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = REPLY_SHEET_TEXT_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AppNotificationReplyComposer(notificationKey = key, action = action, onSent = dismiss)
        }
    }
}

private const val REPLY_SHEET_TEXT_LINES = 6
