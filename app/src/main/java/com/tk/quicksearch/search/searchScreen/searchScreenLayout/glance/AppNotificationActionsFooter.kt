package com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.tk.quicksearch.R
import com.tk.quicksearch.appNotifications.AppNotification
import com.tk.quicksearch.appNotifications.AppNotificationAction
import com.tk.quicksearch.appNotifications.press
import com.tk.quicksearch.appNotifications.sendReply
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.ui.components.AppOutlinedTextField
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * A notification's own buttons as a wrapping row of pill buttons (Material 3 outlined buttons, the
 * shade's action row). Plain buttons act on a tap; a reply button opens [AppNotificationReplyComposer]
 * below, and is filled while it is open. Nothing is drawn when the notification has no buttons.
 */
@Composable
internal fun AppNotificationActionsFooter(
    notification: AppNotification,
    modifier: Modifier = Modifier,
) {
    if (notification.actions.isEmpty()) return
    val context = LocalContext.current
    // Which reply button is open, by title so an update that reorders buttons keeps the right one.
    var replyingTitle by rememberSaveable(notification.key) { mutableStateOf<String?>(null) }
    val replying = notification.actions.firstOrNull { it.reply != null && it.title == replyingTitle }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
        ) {
            notification.actions.forEach { action ->
                GlanceActionChip(
                    label = action.title,
                    colors = if (action == replying) glanceNeutralPillColors() else null,
                    onClick = {
                        when {
                            action.reply != null ->
                                replyingTitle = if (action == replying) null else action.title
                            !action.press() -> AppMessages.show(context, R.string.app_notification_unavailable)
                        }
                    },
                )
            }
        }
        AnimatedVisibility(
            visible = replying != null,
            enter =
                expandVertically(animationSpec = AppMotion.defaultSpatial()) +
                    fadeIn(tween(AppMotion.DurationStandard, easing = AppMotion.EmphasizedDecelerateEasing)),
            exit =
                shrinkVertically(animationSpec = AppMotion.defaultSpatial()) +
                    fadeOut(tween(AppMotion.DurationExit, easing = AppMotion.EmphasizedAccelerateEasing)),
        ) {
            // Keeps the last open button while the composer animates away.
            val action = remember { replying }
            if (action != null) {
                AppNotificationReplyComposer(
                    notificationKey = notification.key,
                    action = replying ?: action,
                    onSent = { replyingTitle = null },
                )
            }
        }
    }
}

/**
 * Replies through a notification's reply button: the app's suggested answers as pill buttons
 * (sent on a tap), then a text field with a send button when the app takes free text. The field
 * takes focus, and the keyboard, when it opens. [onSent] runs once the app has taken the reply.
 */
@Composable
internal fun AppNotificationReplyComposer(
    notificationKey: String,
    action: AppNotificationAction,
    onSent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reply = action.reply ?: return
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var text by rememberSaveable(notificationKey, action.title) { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val send: (String, Boolean) -> Unit = { message, fromChoice ->
        if (message.isNotBlank()) {
            if (action.sendReply(context, message.trim(), fromChoice)) {
                text = ""
                keyboard?.hide()
                focusManager.clearFocus()
                AppMessages.show(context, R.string.app_notification_reply_sent)
                onSent()
            } else {
                AppMessages.show(context, R.string.app_notification_unavailable)
            }
        }
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
    ) {
        if (reply.choices.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
            ) {
                reply.choices.forEach { choice ->
                    GlanceActionChip(label = choice, onClick = { send(choice, true) })
                }
            }
        }
        if (reply.allowsFreeText) {
            val sendLabel = stringResource(R.string.app_notification_send_reply)
            Row(
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppOutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = null,
                    placeholder = { Text(reply.label ?: stringResource(R.string.app_notification_reply_hint)) },
                    modifier = Modifier.weight(1f).focusRequester(focusRequester),
                    maxLines = REPLY_MAX_LINES,
                    shape = AppShapes.large,
                    keyboardOptions =
                        KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Send,
                        ),
                    keyboardActions = KeyboardActions(onSend = { send(text, false) }),
                )
                AppIconButton(
                    onClick = { send(text, false) },
                    tooltip = sendLabel,
                    enabled = text.isNotBlank(),
                    style = AppIconButtonStyle.Filled,
                ) {
                    Icon(imageVector = MaterialSymbols.Send, contentDescription = sendLabel)
                }
            }
            LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
        }
    }
}

private const val REPLY_MAX_LINES = 4
