package com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import com.tk.quicksearch.R
import com.tk.quicksearch.appNotifications.AppNotification
import com.tk.quicksearch.appNotifications.AppNotificationAction
import com.tk.quicksearch.appNotifications.press
import com.tk.quicksearch.appNotifications.sendReply
import com.tk.quicksearch.search.glance.GlanceNotificationsStore
import com.tk.quicksearch.shared.ui.components.AppBottomSheet
import com.tk.quicksearch.shared.ui.components.AppDrawerHeader
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.components.AppIconButtonStyle
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * A notification's own buttons as a wrapping row of filled pill buttons (the shade's action row).
 * Plain buttons act on a tap; a reply button opens [AppNotificationReplySheet], which shows only
 * this notification above the keyboard. Nothing is drawn when the notification has no buttons.
 */
@Composable
internal fun AppNotificationActionsFooter(
    notification: AppNotification,
    modifier: Modifier = Modifier,
) {
    if (notification.actions.isEmpty()) return
    val context = LocalContext.current
    var replyingIndex by rememberSaveable(notification.key) { mutableStateOf<Int?>(null) }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
    ) {
        notification.actions.forEachIndexed { index, action ->
            GlanceActionChip(
                label = action.title,
                colors = glanceNeutralPillColors(),
                onClick = {
                    when {
                        action.reply != null -> replyingIndex = index
                        !action.press() -> AppMessages.show(context, R.string.app_notification_unavailable)
                    }
                },
            )
        }
    }
    replyingIndex?.let { index ->
        AppNotificationReplySheet(key = notification.key, actionIndex = index, onClose = { replyingIndex = null })
    }
}

/**
 * Replying to one notification: a sheet titled Reply, the notification as a quoted card (app icon,
 * title and latest messages), then [AppNotificationReplyComposer] above the keyboard. Used from
 * Home, Recent matches and the widget's reply activity. It closes after sending, or when the
 * notification goes away.
 */
@Composable
internal fun AppNotificationReplySheet(
    key: String,
    actionIndex: Int,
    onClose: () -> Unit,
) {
    val candidates by GlanceNotificationsStore.appNotificationCandidates.collectAsState()
    val live = candidates.firstOrNull { it.key == key }
    // Keeps showing what was opened while the sheet closes after the notification updates or goes.
    val opened = remember { GlanceNotificationsStore.appNotification(key) } ?: return
    val notification = live ?: opened
    val action =
        notification.actions.getOrNull(actionIndex)?.takeIf { it.reply != null }
            ?: opened.actions.getOrNull(actionIndex)
            ?: return
    // Focus (and the keyboard) waits for the sheet to settle: an inset that changes mid-animation
    // can leave the sheet at its pre-keyboard height, with the reply box hidden under the keyboard.
    var sheetSettled by remember { mutableStateOf(false) }
    AppBottomSheet(onDismissRequest = onClose, onFullyExpanded = { sheetSettled = true }) { dismiss ->
        LaunchedEffect(live == null) { if (live == null) dismiss() }
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DesignTokens.SpacingLarge)
                    .padding(bottom = DesignTokens.SpacingLarge),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        ) {
            AppDrawerHeader(onClose = dismiss) {
                Text(
                    text = action.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            QuotedNotificationCard(notification)
            AppNotificationReplyComposer(
                notificationKey = key,
                action = action,
                onSent = dismiss,
                requestFocus = sheetSettled,
            )
        }
    }
}

/** The notification being replied to, as a tile: the app's icon beside its title and messages. */
@Composable
private fun QuotedNotificationCard(notification: AppNotification) {
    val appLabel = rememberAppLabel(notification.packageName)
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(AppShapes.large)
                .background(AppColors.DrawerTileBackground)
                .padding(DesignTokens.SpacingLarge),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
    ) {
        Box(modifier = Modifier.size(DesignTokens.IconSize), contentAlignment = Alignment.Center) {
            NotificationAppIcon(notification.packageName)
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.TextColumnSpacing),
        ) {
            Text(
                text = notification.title ?: appLabel,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            notification.text?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = REPLY_SHEET_TEXT_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * The reply box: the app's suggested answers as pill buttons (sent on a tap), then, when the app
 * takes free text, a tonal accent box with a borderless field, one line tall until the reply
 * wraps, and a round filled send button at its bottom end. The field takes focus, and the keyboard, once
 * [requestFocus] is true. [onSent]
 * runs once the app has taken the reply.
 */
@Composable
internal fun AppNotificationReplyComposer(
    notificationKey: String,
    action: AppNotificationAction,
    onSent: () -> Unit,
    modifier: Modifier = Modifier,
    requestFocus: Boolean = true,
) {
    val reply = action.reply ?: return
    val context = LocalContext.current
    val textState = rememberSaveable(notificationKey, action.title, saver = TextFieldState.Saver) { TextFieldState() }
    val focusRequester = remember { FocusRequester() }
    val send: (String, Boolean) -> Unit = { message, fromChoice ->
        if (message.isNotBlank()) {
            if (action.sendReply(context, message.trim(), fromChoice)) {
                textState.clearText()
                AppMessages.show(context, R.string.app_notification_reply_sent)
                onSent()
            } else {
                AppMessages.show(context, R.string.app_notification_unavailable)
            }
        }
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
    ) {
        if (reply.choices.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
            ) {
                reply.choices.forEach { choice ->
                    GlanceActionChip(label = choice, colors = glanceNeutralPillColors(), onClick = { send(choice, true) })
                }
            }
        }
        if (reply.allowsFreeText) {
            val textStyle = MaterialTheme.typography.bodyLarge
            val sendLabel = stringResource(R.string.app_notification_send_reply)
            // One line tall to start, growing as the reply wraps; the send button stays at the bottom.
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clip(AppShapes.large)
                        .background(AppColors.AccentTintTonal)
                        .padding(
                            start = DesignTokens.SpacingLarge,
                            end = DesignTokens.SpacingXSmall,
                            top = DesignTokens.SpacingXSmall,
                            bottom = DesignTokens.SpacingXSmall,
                        ),
                verticalAlignment = Alignment.Bottom,
            ) {
                BasicTextField(
                    state = textState,
                    modifier =
                        Modifier
                            .weight(1f)
                            .padding(end = DesignTokens.SpacingSmall)
                            // Centers a single line on the 48dp send button beside it.
                            .padding(vertical = DesignTokens.SpacingMedium)
                            .focusRequester(focusRequester),
                    textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(AppColors.Accent),
                    lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = REPLY_MAX_LINES),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    decorator = TextFieldDecorator { field ->
                        Box {
                            if (textState.text.isEmpty()) {
                                Text(
                                    text = reply.label ?: stringResource(R.string.app_notification_reply_hint),
                                    style = textStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            field()
                        }
                    },
                )
                AppIconButton(
                    onClick = { send(textState.text.toString(), false) },
                    tooltip = sendLabel,
                    enabled = textState.text.isNotBlank(),
                    style = AppIconButtonStyle.Filled,
                ) {
                    Icon(imageVector = MaterialSymbols.ArrowUpward, contentDescription = sendLabel)
                }
            }
            LaunchedEffect(requestFocus) { if (requestFocus) runCatching { focusRequester.requestFocus() } }
        }
    }
}

private const val REPLY_MAX_LINES = 6
private const val REPLY_SHEET_TEXT_LINES = 6
