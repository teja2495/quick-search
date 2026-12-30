package com.tk.quicksearch.tools.notificationSummary

import com.tk.quicksearch.R
import com.tk.quicksearch.search.appSettings.BooleanSetting

/**
 * Turns the notification summary tool on or off. It needs an AI provider key, so it counts as off
 * until one is added. Its rows come from ToolSettingsRegistry.
 */
val NotificationSummarySetting =
    BooleanSetting(
        preferenceKey = "notification_summary_enabled",
        defaultValue = true,
        searchId = "tool_notification_summary",
        titleRes = R.string.notification_summary_action,
        descriptionRes = R.string.notification_summary_toggle_desc,
        keywords = listOf("notification summary", "summarise", "digest", "recap", "unread"),
    )
