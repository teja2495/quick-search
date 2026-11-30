package com.tk.quicksearch.appNotifications

import android.app.Notification
import android.app.PendingIntent
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat

/** A posted notification that App notifications can match. */
internal data class AppNotification(
    val key: String,
    val packageName: String,
    val title: String?,
    val text: String?,
    val postTime: Long,
    val contentIntent: PendingIntent?,
    /** The notification's own buttons, such as Reply or Mark as read. */
    val actions: List<AppNotificationAction> = emptyList(),
) {
    /** What keywords are matched against. */
    val searchText: String get() = listOfNotNull(title, text).joinToString("\n")
}

/**
 * Reads the notifications App notifications shows. Ongoing ones, media and the kinds other
 * At a Glance rows already cover (calls, alarms, progress, navigation) are skipped, as are
 * notifications hidden from At a Glance until the app posts them again.
 */
internal object AppNotifications {
    /** Post time of each notification hidden from At a Glance, by key. Guarded by itself. */
    private val dismissed = mutableMapOf<String, Long>()

    /**
     * Each notification read by [candidates], by key, with the post time it was read at. Every
     * rescan re-reads all posted notifications, and the system stamps a new post time on each
     * update, so only new or updated ones are read again. Guarded by itself.
     */
    private val parsed = mutableMapOf<String, Pair<Long, AppNotification?>>()

    /**
     * Every notification of [posted] that App notifications could show, whatever the apps and
     * keywords, so Home and each At a Glance widget can match their own. [excludedKeys] are
     * notifications another At a Glance row already shows.
     */
    fun candidates(
        posted: List<StatusBarNotification>,
        excludedKeys: Set<String>,
    ): List<AppNotification> {
        val postedKeys = posted.map { it.key }.toSet()
        synchronized(dismissed) { dismissed.keys.retainAll(postedKeys) }
        return synchronized(parsed) {
            parsed.keys.retainAll(postedKeys)
            posted.mapNotNull { sbn ->
                if (sbn.key in excludedKeys || !isCandidate(sbn)) return@mapNotNull null
                val cached = parsed[sbn.key]
                if (cached != null && cached.first == sbn.postTime) {
                    cached.second
                } else {
                    sbn.toAppNotification().also { parsed[sbn.key] = sbn.postTime to it }
                }
            }
        }
    }

    /**
     * Of [notifications], those [config] shows, newest first, leaving out [excludedKeys] and the
     * ones hidden from At a Glance. Nothing when [config] has no apps or keywords.
     */
    fun select(
        notifications: List<AppNotification>,
        excludedKeys: Set<String>,
        config: AppNotificationsConfig,
    ): List<AppNotification> {
        if (!config.hasFilters) return emptyList()
        val hidden = synchronized(dismissed) { dismissed.toMap() }
        return notifications
            .filter {
                it.key !in excludedKeys &&
                    hidden[it.key] != it.postTime &&
                    config.filters.matches(it.packageName, it.searchText)
            }.sortedByDescending { it.postTime }
    }

    /** Hides [notification] from At a Glance, leaving it posted; a newer post brings it back. */
    fun dismiss(notification: AppNotification) {
        synchronized(dismissed) { dismissed[notification.key] = notification.postTime }
    }

    fun clear() {
        synchronized(dismissed) { dismissed.clear() }
        synchronized(parsed) { parsed.clear() }
    }

    /** Whether [sbn] is a kind App notifications shows, before checking the user's apps and keywords. */
    fun isCandidate(sbn: StatusBarNotification): Boolean {
        val notification = sbn.notification
        if (notification.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE) != 0) return false
        // Paused players are often neither ongoing nor in the transport category.
        if (notification.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true) return false
        return notification.category !in SKIPPED_CATEGORIES
    }

    private fun StatusBarNotification.toAppNotification(): AppNotification? {
        val extras = notification.extras ?: return null
        fun CharSequence?.clean() = this?.toString()?.trim()?.takeIf(String::isNotEmpty)
        val style =
            runCatching { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification) }
                .getOrNull()
        val messages = style?.messages.orEmpty()
        // A message without a sender, or from the style's user, is one the user sent, such as a reply.
        val selfName = style?.user?.name.clean()
        fun NotificationCompat.MessagingStyle.Message.sender() = person?.name.clean()
        fun NotificationCompat.MessagingStyle.Message.isFromUser() = person == null || sender() == selfName
        // After the user replies, some apps re-post the chat titled with the user's own name ("You"),
        // so a one-to-one chat is titled by the latest message from someone else.
        val title =
            extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE).clean()
                ?: messages.lastOrNull { !it.isFromUser() }?.sender()
                ?: extras.getCharSequence(Notification.EXTRA_TITLE).clean()
        // A chat app posts one notification per conversation and adds each new message to it, so
        // show its latest messages, one per line, not just the last. The sender is left out when
        // it is the conversation's title (a one-to-one chat), and named in a group or for the
        // user's own replies.
        val body =
            messages
                .takeLast(MAX_MESSAGES)
                .mapNotNull { message ->
                    val text = message.text.clean() ?: return@mapNotNull null
                    val sender = if (message.isFromUser()) selfName else message.sender()
                    if (sender == null || sender == title) text else "$sender: $text"
                }.joinToString("\n")
                .ifEmpty { null }
                ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT).clean()
                ?: extras.getCharSequence(Notification.EXTRA_TEXT).clean()
        if (title == null && body == null) return null
        return AppNotification(
            key = key,
            packageName = packageName,
            title = title,
            text = body,
            postTime = postTime,
            contentIntent = notification.contentIntent,
            actions = notificationActions(notification),
        )
    }

    /** Latest messages of a conversation shown, as the shade shows a few before folding the rest. */
    private const val MAX_MESSAGES = 5

    private val SKIPPED_CATEGORIES =
        setOf(
            Notification.CATEGORY_CALL,
            "missed_call",
            Notification.CATEGORY_ALARM,
            Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_TRANSPORT,
            Notification.CATEGORY_SERVICE,
            "stopwatch",
            "navigation",
        )
}
