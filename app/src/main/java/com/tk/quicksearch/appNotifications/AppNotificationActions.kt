package com.tk.quicksearch.appNotifications

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import com.tk.quicksearch.shared.util.pendingIntentSenderOptions

/** Most buttons a notification shows, as the system shade does. */
private const val MAX_ACTIONS = 3

/**
 * One of a notification's own buttons, such as Mark as read or Archive. With [reply], the button
 * takes text (a messaging app's Reply) instead of acting on a tap.
 */
internal data class AppNotificationAction(
    val title: String,
    val intent: PendingIntent,
    val reply: AppNotificationReply? = null,
)

/**
 * What a reply button asks for: free text when [allowsFreeText], and the app's suggested answers
 * ([choices]), which some apps offer instead of free text.
 */
internal class AppNotificationReply(
    /** Every input the app asked for, all handed back when sending. */
    val remoteInputs: Array<RemoteInput>,
    /** The input the reply text goes to. */
    val resultKey: String,
    /** The app's hint for the field, such as "Reply" or "Message". */
    val label: String?,
    val choices: List<String>,
    val allowsFreeText: Boolean,
)

/**
 * The buttons [notification] offers, in the app's order: plain buttons, and reply buttons that
 * take text. Buttons the system added itself (smart actions) and inputs that carry data rather
 * than text are left out.
 */
internal fun notificationActions(notification: Notification): List<AppNotificationAction> =
    notification.actions.orEmpty()
        .filter { action ->
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || !action.isContextual
        }.mapNotNull { action ->
            val title = action.title?.toString()?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            val intent = action.actionIntent ?: return@mapNotNull null
            val inputs: Array<RemoteInput> = action.remoteInputs?.filterNotNull()?.toTypedArray() ?: emptyArray()
            if (inputs.isEmpty()) return@mapNotNull AppNotificationAction(title, intent)
            val textInput =
                inputs.firstOrNull { it.allowFreeFormInput && !it.isDataOnlyInput() }
                    ?: inputs.firstOrNull { !it.choices.isNullOrEmpty() }
                    ?: return@mapNotNull null
            val choices = textInput.choices.orEmpty().mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            if (!textInput.allowFreeFormInput && choices.isEmpty()) return@mapNotNull null
            AppNotificationAction(
                title = title,
                intent = intent,
                reply =
                    AppNotificationReply(
                        remoteInputs = inputs,
                        resultKey = textInput.resultKey,
                        label = textInput.label?.toString()?.trim()?.takeIf(String::isNotEmpty),
                        choices = choices,
                        allowsFreeText = textInput.allowFreeFormInput,
                    ),
            )
        }.take(MAX_ACTIONS)

private fun RemoteInput.isDataOnlyInput(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isDataOnly

/**
 * Presses a plain button, from a tap in this app. Returns false when the notification has changed
 * or gone and the button no longer works.
 */
internal fun AppNotificationAction.press(): Boolean =
    runCatching {
        val options = pendingIntentSenderOptions()
        if (options != null) intent.send(null, 0, null, null, null, null, options) else intent.send()
    }.isSuccess

/**
 * Sends [text] through a reply button, as replying from the notification shade does: the app
 * receives it and sends the message itself. [fromChoice] marks a tapped suggestion rather than
 * typed text. Returns false when the app no longer accepts it, or its reply intent can't carry
 * text (an immutable PendingIntent).
 */
internal fun AppNotificationAction.sendReply(
    context: Context,
    text: String,
    fromChoice: Boolean = false,
): Boolean {
    val reply = reply ?: return false
    if (text.isBlank()) return false
    // Android 12+ only fills in a mutable PendingIntent; an immutable one would arrive without the text.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && intent.isImmutable) return false
    val fillIn = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
    val results = Bundle().apply { putCharSequence(reply.resultKey, text) }
    RemoteInput.addResultsToIntent(reply.remoteInputs, fillIn, results)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        RemoteInput.setResultsSource(
            fillIn,
            if (fromChoice) RemoteInput.SOURCE_CHOICE else RemoteInput.SOURCE_FREE_FORM_INPUT,
        )
    }
    return runCatching {
        val options = pendingIntentSenderOptions()
        if (options != null) {
            intent.send(context, 0, fillIn, null, null, null, options)
        } else {
            intent.send(context, 0, fillIn)
        }
    }.isSuccess
}
