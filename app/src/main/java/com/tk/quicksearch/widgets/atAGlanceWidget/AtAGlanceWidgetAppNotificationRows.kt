package com.tk.quicksearch.widgets.atAGlanceWidget

import com.tk.quicksearch.appNotifications.AppNotificationSamples
import com.tk.quicksearch.appNotifications.AppNotificationsSettings
import com.tk.quicksearch.search.data.preferences.GlanceItem
import com.tk.quicksearch.search.glance.GlanceNotificationsStore

/**
 * Every notification matching the widget's App notifications apps and keywords, or the app's when it
 * has none of its own; the widget scrolls instead of folding them. The widget's toggle, not Home's, decides.
 * The notification's own buttons sit below its text; a reply button opens a reply sheet.
 */
internal fun AtAGlanceWidgetRowLoader.appNotificationRows(): List<AtAGlanceWidgetRow> {
    // Debug samples show without notification access.
    val hasSamples = AppNotificationSamples.current.isNotEmpty()
    if ((!hasNotificationAccess && !hasSamples) || !items.isShown(GlanceItem.APP_NOTIFICATIONS)) return emptyList()
    val filters =
        appNotificationFilters
            ?: (AppNotificationsSettings.config.value ?: AppNotificationsSettings.load(context)).filters
    val otpKey = GlanceNotificationsStore.otps.value.firstOrNull()?.key
    return GlanceNotificationsStore.appNotificationsMatching(filters)
        .filter { it.key != otpKey }
        .sortedByDescending { it.postTime }
        .map { notification ->
            val appLabel = appLabel(notification.packageName)
            notificationRow(
                prefix = "app-notification",
                key = notification.key,
                packageName = notification.packageName,
                title = notification.title ?: notification.text ?: appLabel,
                subtitle = notification.text.takeIf { notification.title != null },
                dismiss = AtAGlanceWidgetDismissType.APP_NOTIFICATION,
                footer = "$appLabel • ${notificationAge(notification.postTime)}",
                dismissAtTop = true,
            ).copy(
                chips =
                    notification.actions.mapIndexed { index, action ->
                        AtAGlanceWidgetButton(
                            tap =
                                AtAGlanceWidgetTap(
                                    AtAGlanceWidgetTapType.APP_NOTIFICATION_ACTION,
                                    key = notification.key,
                                    packageName = notification.packageName,
                                    id = index.toLong(),
                                ),
                            style = AtAGlanceWidgetButtonStyle.OUTLINED_CHIP,
                            label = action.title,
                        )
                    },
            )
        }
}
