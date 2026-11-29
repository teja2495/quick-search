package com.tk.quicksearch.appNotifications

import android.app.PendingIntent
import android.app.RemoteInput
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.search.glance.GlanceNotificationsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Debug builds only: made-up App notifications with buttons and replies, so their UI can be tried
 * without real messages. They show on Home, in At a Glance widgets and in Recent matches whatever
 * the apps and keywords. Their buttons and replies go to [AppNotificationSampleReceiver], which acts
 * like the app would: a reply updates the notification, any other button clears it. Kept in memory
 * only, so they are gone after the app restarts.
 */
internal object AppNotificationSamples {
    private const val KEY_PREFIX = "quicksearch-sample|"
    private const val REPLY_KEY = "sample_reply"
    private const val EXTRA_SAMPLE = "sample"
    private const val EXTRA_ACTION = "action"

    private val enabledState = MutableStateFlow(false)
    private val samplesState = MutableStateFlow<List<AppNotification>>(emptyList())

    val enabled: StateFlow<Boolean> = enabledState.asStateFlow()
    val notifications: StateFlow<List<AppNotification>> = samplesState.asStateFlow()

    /** The samples now shown; always empty in release builds. */
    val current: List<AppNotification> get() = if (BuildConfig.DEBUG) samplesState.value else emptyList()

    fun isSample(key: String): Boolean = key.startsWith(KEY_PREFIX)

    fun setEnabled(
        context: Context,
        enabled: Boolean,
    ) {
        if (!BuildConfig.DEBUG) return
        enabledState.value = enabled
        samplesState.value = if (enabled) build(context.applicationContext) else emptyList()
        GlanceNotificationsStore.refreshSamples()
    }

    fun remove(key: String) {
        samplesState.value = samplesState.value.filter { it.key != key }
        GlanceNotificationsStore.refreshSamples()
    }

    /** What the sample app does with a button or reply sent to [AppNotificationSampleReceiver]. */
    internal fun handle(
        context: Context,
        intent: Intent,
    ) {
        if (!BuildConfig.DEBUG) return
        val key = intent.getStringExtra(EXTRA_SAMPLE) ?: return
        val sample = samplesState.value.firstOrNull { it.key == key } ?: return
        val action = sample.actions.getOrNull(intent.getIntExtra(EXTRA_ACTION, -1)) ?: return
        val appContext = context.applicationContext
        if (action.reply != null) {
            val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REPLY_KEY)?.toString()
            Toast.makeText(appContext, "Sample app received: ${text ?: "(no text)"}", Toast.LENGTH_SHORT).show()
            if (text == null) return
            // Messaging apps repost the conversation with the reply in it.
            samplesState.value =
                samplesState.value.map {
                    if (it.key == key) it.copy(text = "You: $text", postTime = System.currentTimeMillis()) else it
                }
        } else {
            Toast.makeText(appContext, "Sample app: ${action.title} pressed", Toast.LENGTH_SHORT).show()
            samplesState.value = samplesState.value.filter { it.key != key }
        }
        GlanceNotificationsStore.refreshSamples()
    }

    private class SampleAction(
        val title: String,
        val replyLabel: String? = null,
        val choices: List<String> = emptyList(),
        val freeText: Boolean = true,
        /** An immutable reply intent can't carry text, which Quick Search should report. */
        val immutable: Boolean = false,
    )

    private fun build(context: Context): List<AppNotification> {
        val now = System.currentTimeMillis()
        val minute = 60_000L
        fun sample(
            id: String,
            packageName: String,
            title: String,
            text: String,
            minutesAgo: Long,
            vararg actions: SampleAction,
        ): AppNotification {
            val key = KEY_PREFIX + id
            return AppNotification(
                key = key,
                packageName = packageName,
                title = title,
                text = text,
                postTime = now - minutesAgo * minute,
                contentIntent = null,
                actions = actions.mapIndexed { index, action -> action.toAction(context, key, index) },
            )
        }
        return listOf(
            sample(
                "whatsapp",
                "com.whatsapp",
                "Priya",
                "Are we still on for dinner tonight?",
                0,
                SampleAction(
                    "Reply",
                    replyLabel = "Reply",
                    choices = listOf("Yes, see you there!", "Running 10 min late", "Can we do tomorrow?"),
                ),
                SampleAction("Mark as read"),
            ),
            sample(
                "gmail",
                "com.google.android.gm",
                "Alex Chen",
                "Design review: I left a few comments on the draft. Can you take a look before Friday? " +
                    "Mostly small things around spacing and the empty state.",
                4,
                SampleAction("Archive"),
                SampleAction("Reply", replyLabel = "Reply"),
                SampleAction("Delete"),
            ),
            sample(
                "telegram",
                "org.telegram.messenger",
                "Family",
                "Mom: Don't forget to call Grandma tonight",
                12,
                SampleAction("Reply", replyLabel = "Message"),
                SampleAction("Mute"),
            ),
            sample(
                "messages",
                "com.google.android.apps.messaging",
                "Package delivery",
                "Your package arrives tomorrow between 2 and 6 PM.",
                35,
                SampleAction("Track package"),
                SampleAction("Change delivery"),
                SampleAction("Not my package"),
            ),
            sample(
                "calendar",
                "com.google.android.calendar",
                "Team sync at 3:00 PM",
                "Can you make it?",
                50,
                SampleAction("RSVP", choices = listOf("Yes", "Maybe", "No"), freeText = false),
            ),
            sample(
                "signal",
                "org.thoughtcrime.securesms",
                "Sam",
                "Replying to this one should fail: its reply intent is immutable.",
                90,
                SampleAction("Reply", replyLabel = "Reply", immutable = true),
                SampleAction("Mark read"),
            ),
            sample(
                "play",
                "com.android.vending",
                "Updates available",
                "3 apps have updates. This one has no buttons.",
                180,
            ),
        )
    }

    private fun SampleAction.toAction(
        context: Context,
        key: String,
        index: Int,
    ): AppNotificationAction {
        val isReply = replyLabel != null || choices.isNotEmpty()
        val intent =
            Intent(context, AppNotificationSampleReceiver::class.java)
                .setData(android.net.Uri.parse("quicksearch-sample://$key/$index"))
                .putExtra(EXTRA_SAMPLE, key)
                .putExtra(EXTRA_ACTION, index)
        val mutability =
            if (isReply && !immutable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_IMMUTABLE
            }
        val pendingIntent =
            PendingIntent.getBroadcast(context, key.hashCode() * 31 + index, intent, PendingIntent.FLAG_UPDATE_CURRENT or mutability)
        if (!isReply) return AppNotificationAction(title, pendingIntent)
        val input =
            RemoteInput.Builder(REPLY_KEY)
                .setLabel(replyLabel)
                .setChoices(choices.takeIf { it.isNotEmpty() }?.toTypedArray())
                .setAllowFreeFormInput(freeText)
                .build()
        return AppNotificationAction(
            title = title,
            intent = pendingIntent,
            reply =
                AppNotificationReply(
                    remoteInputs = arrayOf(input),
                    resultKey = REPLY_KEY,
                    label = replyLabel,
                    choices = choices,
                    allowsFreeText = freeText,
                ),
        )
    }
}

/** Debug builds only (declared in the debug manifest): the sample app behind [AppNotificationSamples]. */
class AppNotificationSampleReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        AppNotificationSamples.handle(context, intent)
    }
}
