package com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance

import com.tk.quicksearch.search.searchScreen.searchScreenLayout.HomeSectionTitle
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.HomeCollapsibleSection
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.rememberHomeAppearedContentKeys
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.HomeRowExitTransition
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.rememberAnimatedKeyedRows
import com.tk.quicksearch.search.searchScreen.shared.compactEdgeToEdge
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerVerticalPadding
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import com.tk.quicksearch.shared.ui.theme.AppMotion
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.tk.quicksearch.search.searchScreen.shared.LocalCompactLayoutEnabled
import com.tk.quicksearch.search.searchScreen.shared.LocalSegmentedRowsStyle
import com.tk.quicksearch.search.searchScreen.shared.SegmentedRowsStyle
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCardDefaults
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCardStyleOverrides
import com.tk.quicksearch.search.searchScreen.shared.ResultSegment
import com.tk.quicksearch.search.searchScreen.shared.segmentedRowsActive
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layout
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.HomeSectionContentSpacing
import com.tk.quicksearch.R
import com.tk.quicksearch.search.apps.notificationDots.NotificationDotsPermission
import com.tk.quicksearch.reminders.ReminderEditorRequests
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.searchScreen.shared.SearchResultCard
import com.tk.quicksearch.shared.ui.theme.DesignTokens

/**
 * One row of the home At a Glance card. Today's calendar events are hosted by the calendar card
 * itself; every other glanceable source (ongoing calls, one-time codes, timers, alarm, reminders, missed calls,
 * App notifications, battery, Wi-Fi sign-in, file conversions, progress notifications, workouts, weather, birthdays, tomorrow's events, Custom Info,
 * Do Not Disturb, airplane mode, hotspot, flashlight, storage, and future ones) contributes rows here.
 * Rows sit inside the card's inset and follow CalendarEventRow: 7dp before a 24dp icon, then 12dp
 * to the text.
 */
internal class AtAGlanceItem(
    val key: String,
    val content: @Composable () -> Unit,
)

/**
 * The At a Glance rows to lay out. When the last row goes away these stay the last rows shown
 * until the card has collapsed ([visibility] finishes hiding), so the card can animate away; [live]
 * is always the current rows, for hosts that stay on screen, such as the calendar card.
 */
internal class AtAGlanceItems(
    private val shown: List<AtAGlanceItem>,
    val live: List<AtAGlanceItem>,
    val visibility: MutableTransitionState<Boolean>,
) : List<AtAGlanceItem> by shown

/** Not snapshot state; only read while composing. */
private class RetainedAtAGlanceItems {
    var lastShown: List<AtAGlanceItem> = emptyList()
    var visibility: MutableTransitionState<Boolean>? = null
    var hasShownRows = false
}

/** At a Glance appears with the same fade as other Home content, at its final height. */
private val GlanceEnterTransition =
    fadeIn(tween(durationMillis = AppMotion.DurationShort, easing = AppMotion.EmphasizedEasing))

/** A row that arrives while the card is on screen grows open from the top while fading in. */
private val GlanceRowEnterTransition =
    expandVertically(
        animationSpec = tween(durationMillis = AppMotion.DurationMedium, easing = AppMotion.EmphasizedEasing),
        expandFrom = Alignment.Top,
    ) + GlanceEnterTransition

private const val AT_A_GLANCE_CARD_APPEARED_KEY = "at-a-glance-card"
private const val AT_A_GLANCE_ROW_APPEARED_KEY_PREFIX = "at-a-glance-row-"
private const val APP_NOTIFICATIONS_MORE_KEY = "app-notifications-more"

/** Rows that count toward the At a Glance header's item count; the "show more" row is not an item. */
internal val AtAGlanceItems.itemCount: Int
    get() = live.count { it.key != APP_NOTIFICATIONS_MORE_KEY }

/**
 * Keeps [live]'s last rows around while the card collapses after its last row goes. While
 * [enabled] is off (a query is typed) nothing animates, so returning home shows the card at once.
 */
@Composable
private fun rememberRetainedAtAGlanceItems(
    enabled: Boolean,
    live: List<AtAGlanceItem>,
): AtAGlanceItems {
    val holder = remember { RetainedAtAGlanceItems() }
    val appearedKeys = rememberHomeAppearedContentKeys()
    var visibility =
        holder.visibility?.takeIf { enabled } ?: MutableTransitionState(live.isNotEmpty()).also { holder.visibility = it }
    // The glance sources reload from empty whenever Home is rebuilt (returning from Widgets or
    // Settings). A card that already appeared earlier in this activity comes back without its entrance.
    if (enabled && live.isNotEmpty() && !holder.hasShownRows) {
        holder.hasShownRows = true
        if (!appearedKeys.add(AT_A_GLANCE_CARD_APPEARED_KEY) && !visibility.targetState) {
            visibility = MutableTransitionState(true).also { holder.visibility = it }
        }
    }
    if (!enabled) {
        holder.visibility = null
        // Sources reload after clearing a query. Let the first returning rows use the
        // appeared-key check again, so an existing card returns at its final height.
        holder.hasShownRows = false
    }
    if (live.isNotEmpty()) holder.lastShown = live
    // Reading the transition state here recomposes once the card has finished collapsing.
    val collapsed = !visibility.targetState && visibility.isIdle
    val shown =
        when {
            live.isNotEmpty() -> live
            enabled && !collapsed -> holder.lastShown
            else -> emptyList()
        }
    SideEffect { visibility.targetState = live.isNotEmpty() }
    return AtAGlanceItems(shown = shown, live = live, visibility = visibility)
}

/**
 * Collects the non-calendar At a Glance rows, most urgent at the top. In the [reversed] (bottom
 * search bar) layout the source groups swap places, so the most urgent sits nearest the search bar,
 * but rows within a group keep their order, matching how the calendar card never reverses its own
 * events.
 */
@Composable
internal fun rememberAtAGlanceItems(
    enabled: Boolean,
    reversed: Boolean,
    onShowContactMethods: (ContactInfo) -> Unit,
): AtAGlanceItems {
    val context = LocalContext.current
    val refreshKey = rememberResumeRefreshKey()
    val hasNotificationAccess by
        produceState(
            initialValue = NotificationDotsPermission.peekNotificationListenerAccess() ?: false,
            context,
            refreshKey,
        ) {
            value =
                withContext(Dispatchers.IO) {
                    NotificationDotsPermission.hasNotificationListenerAccess(context)
                }
        }
    val battery = rememberBatteryGlances(enabled)
    val notifications = rememberNotificationGlances(enabled, hasNotificationAccess)
    val alarm = rememberUpcomingAlarmGlance(enabled)
    val reminders = rememberUpcomingRemindersGlance(enabled)
    val birthdays = rememberBirthdaysGlance(enabled, onShowContactMethods)
    val sampledStatusRows = rememberSampledGlanceStatusRows(enabled)
    val doNotDisturb = rememberDoNotDisturbGlance(enabled)
    val wifiSignIn = rememberWifiSignInGlance(enabled)
    val flashlight = rememberFlashlightGlance(enabled)
    val airplaneMode = rememberAirplaneModeGlance(enabled)
    val hotspot = rememberHotspotGlance(enabled)
    val tomorrowEvents = rememberTomorrowEventsGlance(enabled)
    val customInfo = rememberCustomInfoGlance(enabled)
    val locationItems = rememberLocationItemsGlance(enabled)
    val fileConversions = rememberFileConversionGlance(enabled)
    val appNotifications = rememberAppNotificationsGlance(enabled, hasNotificationAccess, excludedKeys = setOfNotNull(notifications.otp?.key))
    // Most time-critical first: live and expiring items, then things due soon, then what needs a
    // look, then today's and tomorrow's context, and the passive device states last.
    val groups =
        listOf(
            notifications.ongoingCalls.map { call ->
                AtAGlanceItem(key = "ongoing-call-${call.key}") { OngoingCallRow(call, notifications.nowMillis()) }
            },
            listOfNotNull(
                notifications.otp?.let { otp ->
                    AtAGlanceItem(key = "otp-${otp.key}") { OtpCodeRow(otp) { notifications.dismissOtp(otp) } }
                },
            ),
            notifications.timers.map { timer ->
                AtAGlanceItem(key = "timer-${timer.key}") { TimerRow(timer, notifications.nowMillis()) }
            },
            listOfNotNull(alarm?.let { AtAGlanceItem(key = "alarm") { UpcomingAlarmRow(it) } }),
            (
                reminders.reminders.map { reminder ->
                    reminder.dueMillis to
                        AtAGlanceItem(key = "reminder-${reminder.reminderId}") {
                            UpcomingReminderRow(
                                reminder = reminder,
                                nowMillis = reminders.nowMillis(),
                                isPendingDone = reminder.reminderId in reminders.pendingDoneIds,
                                onClick = { ReminderEditorRequests.openEdit(reminder) },
                                onDone = { reminders.markDone(reminder) },
                                onUndoDone = { reminders.undoDone(reminder) },
                                onSnooze = { reminders.snooze(reminder) },
                                onDismiss = { reminders.dismiss(reminder) },
                                onDelete = { reminders.delete(reminder) },
                            )
                        }
                } + reminders.notedTasks.map { task -> task.reminder.dueMillis to notedTaskGlanceItem(task, reminders) }
            ).sortedBy { it.first }.map { it.second },
            listOfNotNull(
                notifications.missedCalls.takeIf { it.isNotEmpty() }?.let { calls ->
                    AtAGlanceItem(key = "missed-calls") { MissedCallsRow(calls, notifications.dismissMissedCalls) }
                },
            ),
            appNotifications?.let { glance ->
                glance.visible.map { notification ->
                    AtAGlanceItem(key = "app-notification-${notification.key}") {
                        AppNotificationRow(notification)
                    }
                } +
                    listOfNotNull(
                        glance.takeIf { it.hiddenCount > 0 }?.let {
                            AtAGlanceItem(key = APP_NOTIFICATIONS_MORE_KEY) { ShowMoreAppNotificationsRow(it) }
                        },
                    )
            }.orEmpty(),
            listOfNotNull(battery.lowBattery?.let { AtAGlanceItem(key = "low-battery") { LowBatteryRow(it) } }),
            listOfNotNull(wifiSignIn?.let { AtAGlanceItem(key = "wifi-sign-in") { WifiSignInRow(it) } }),
            fileConversions.map { job ->
                AtAGlanceItem(key = "file-conversion-${job.id}") { FileConversionRow(job) }
            },
            notifications.progress.map { progress ->
                AtAGlanceItem(key = "progress-${progress.key}") { ProgressNotificationRow(progress) }
            } +
                notifications.finishedProgress.map { finished ->
                    AtAGlanceItem(key = "finished-progress-${finished.key}") {
                        FinishedProgressNotificationRow(finished) { notifications.dismissFinishedProgress(finished) }
                    }
                },
            notifications.workouts.map { workout ->
                AtAGlanceItem(key = "workout-${workout.key}") { WorkoutRow(workout) }
            },
            notifications.weather.map { weather ->
                AtAGlanceItem(key = "weather-${weather.key}") { WeatherRow(weather) { notifications.dismissWeather(weather) } }
            },
            birthdays.birthdays.map { birthday ->
                AtAGlanceItem(key = "birthday-${birthday.contactId}-${birthday.isAnniversary}") {
                    BirthdayRow(
                        birthday = birthday,
                        onClick = { birthdays.open(birthday) },
                        onDismiss = { birthdays.dismiss(birthday) },
                    )
                }
            },
            tomorrowEvents.events.map { event ->
                AtAGlanceItem(key = "tomorrow-event-${event.eventId}") {
                    TomorrowEventRow(
                        event = event,
                        onClick = { tomorrowEvents.open(event) },
                        onDismiss = { tomorrowEvents.dismiss(event) },
                    )
                }
            },
            locationItems.map { item ->
                AtAGlanceItem(key = item.key) { LocationItemRow(item) }
            },
            customInfo.items.map { item ->
                AtAGlanceItem(key = "custom-info-${item.id}") {
                    CustomInfoRow(
                        item = item,
                        onDismiss = { customInfo.dismiss(item) },
                        onRetry = { customInfo.retry(item) },
                    )
                }
            },
            listOfNotNull(doNotDisturb?.let { AtAGlanceItem(key = "do-not-disturb") { DoNotDisturbRow(it) } }),
            listOfNotNull(airplaneMode?.let { AtAGlanceItem(key = "airplane-mode") { AirplaneModeRow(it) } }),
            listOfNotNull(hotspot?.let { AtAGlanceItem(key = "hotspot") { HotspotRow(it) } }),
            listOfNotNull(flashlight?.let { AtAGlanceItem(key = "flashlight") { FlashlightRow(it) } }),
            listOfNotNull(battery.charging?.let { AtAGlanceItem(key = "charging") { ChargingRow(it) } }),
        ) + sampledStatusRows.map { listOf(it) }
    return rememberRetainedAtAGlanceItems(enabled, (if (reversed) groups.asReversed() else groups).flatten())
}

/** The icon pack At a Glance app icons are drawn with, so they match the app grid. */
internal val LocalGlanceIconPackPackage = staticCompositionLocalOf<String?> { null }

/** Renders animated glance rows as segments, or with dividers in Compact Layout. */
@Composable
internal fun AtAGlanceRows(
    items: List<AtAGlanceItem>,
    showWallpaperBackground: Boolean,
    dividerBefore: Boolean = false,
    dividerAfter: Boolean = false,
) {
    val dividerColor = SearchResultCardDefaults.dividerColor(showWallpaperBackground)
    val segmented = segmentedRowsActive()
    val rows = rememberAnimatedKeyedRows(items, AT_A_GLANCE_ROW_APPEARED_KEY_PREFIX) { it.key }
    if (rows.isEmpty()) return
    // Segment shapes count only the rows that are staying, so the neighbors of a dismissed row
    // round their outer corners while it collapses instead of snapping once it is gone. A leaving
    // row keeps its place as if it were still one of them.
    val staying = rows.map { it.visibility.targetState }
    val stayingCount = staying.count { it }
    val leadingSegments = if (dividerBefore) 1 else 0
    val trailingSegments = if (dividerAfter) 1 else 0
    Column(modifier = Modifier.fillMaxWidth()) {
        if (dividerBefore && !segmented) HorizontalDivider(modifier = Modifier.compactEdgeToEdge(), color = dividerColor)
        rows.forEachIndexed { index, row ->
            key(row.key) {
                AnimatedVisibility(
                    visibleState = row.visibility,
                    enter = GlanceRowEnterTransition,
                    exit = HomeRowExitTransition,
                ) {
                    Column {
                        if (index > 0 && !segmented) {
                            HorizontalDivider(modifier = Modifier.compactEdgeToEdge(), color = dividerColor)
                        }
                        ResultSegment(
                            index = index + leadingSegments,
                            count = rows.size + leadingSegments + trailingSegments,
                            roomyCompactInset = true,
                            cornerIndex = staying.subList(0, index).count { it } + leadingSegments,
                            cornerCount =
                                stayingCount + (if (staying[index]) 0 else 1) + leadingSegments + trailingSegments,
                        ) {
                            row.item.content()
                        }
                    }
                }
            }
        }
        if (dividerAfter && !segmented) HorizontalDivider(modifier = Modifier.compactEdgeToEdge(), color = dividerColor)
    }
}

/**
 * The At a Glance section title. It is not tappable; long-pressing any At a Glance row offers its
 * settings instead. Every home column it sits in spaces its children by [HomeSectionContentSpacing],
 * so in the card layout it gives back the difference to the tighter gap other section titles keep
 * above their cards.
 */
@Composable
internal fun AtAGlanceTitle(showWallpaperBackground: Boolean) {
    val trimBelow =
        if (!LocalCompactLayoutEnabled.current) {
            HomeSectionContentSpacing - DesignTokens.SpacingSmall
        } else {
            0.dp
        }
    HomeSectionTitle(
        title = stringResource(R.string.settings_at_a_glance_title),
        showWallpaperBackground = showWallpaperBackground,
        modifier =
            Modifier.layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val trim = trimBelow.roundToPx().coerceIn(0, placeable.height)
                layout(placeable.width, placeable.height - trim) { placeable.place(0, 0) }
            },
    )
}

/**
 * At a Glance with a collapsible header, like the pinned sections; collapsed, it shows the item count. The
 * header leaves with the last item, keeping the count it last showed while it animates out.
 */
@Composable
internal fun AtAGlanceCollapsibleSection(
    itemCount: Int,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    showWallpaperBackground: Boolean,
    content: @Composable () -> Unit,
) {
    var shownCount by remember { mutableStateOf(itemCount) }
    if (itemCount > 0) shownCount = itemCount
    AnimatedVisibility(
        visible = itemCount > 0,
        enter = GlanceEnterTransition,
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        HomeCollapsibleSection(
            title =
                if (isExpanded) {
                    stringResource(R.string.settings_at_a_glance_title)
                } else {
                    stringResource(
                        R.string.home_section_title_with_count,
                        stringResource(R.string.settings_at_a_glance_title),
                        shownCount,
                    )
                },
            isExpanded = isExpanded,
            onToggle = onToggle,
            showWallpaperBackground = showWallpaperBackground,
        ) {
            // Matches the spacing of the home column the cards would otherwise sit in.
            Column(verticalArrangement = Arrangement.spacedBy(HomeSectionContentSpacing)) { content() }
        }
    }
}

/**
 * Card chrome for At a Glance rows outside the calendar card, with the same inset the calendar card
 * gives its event rows so the rows look the same wherever they are hosted.
 */
@Composable
internal fun AtAGlanceCardShell(
    showWallpaperBackground: Boolean,
    segmented: Boolean = false,
    /** Drawn edge to edge behind the content, inside the card's shape; ignored in the flat layout. */
    contentTint: Brush? = null,
    showBorder: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (segmented && !LocalCompactLayoutEnabled.current) {
        val containerColor = SearchResultCardDefaults.containerColor(showWallpaperBackground)
        CompositionLocalProvider(LocalSegmentedRowsStyle provides SegmentedRowsStyle(containerColor)) {
            Column(modifier = Modifier.fillMaxWidth()) { content() }
        }
        return
    }
    SearchResultCard(
        modifier = Modifier.fillMaxWidth(),
        showWallpaperBackground = showWallpaperBackground,
        styleOverrides = SearchResultCardStyleOverrides(showBorder = showBorder),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .then(if (contentTint != null && !LocalCompactLayoutEnabled.current) Modifier.background(contentTint) else Modifier)
                    .padding(
                        horizontal = DesignTokens.SpacingMedium,
                        vertical = resultRowsContainerVerticalPadding(DesignTokens.SpacingXSmall),
                    ),
        ) {
            content()
        }
    }
}

/**
 * The At a Glance card when there are no today's events to host the rows. The card
 * fades in when rows appear and collapses away once the last one is dismissed.
 */
@Composable
internal fun AtAGlanceCard(
    items: AtAGlanceItems,
    showWallpaperBackground: Boolean,
) {
    if (items.isEmpty()) return
    AnimatedVisibility(
        visibleState = items.visibility,
        enter = GlanceEnterTransition,
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        AtAGlanceCardShell(showWallpaperBackground = showWallpaperBackground, segmented = true) {
            AtAGlanceRows(items = items, showWallpaperBackground = showWallpaperBackground)
        }
    }
}

/**
 * Media controls sit in their own card under the At a Glance header, apart from the other rows.
 * Closing it collapses the card first and records the dismissal once that animation ends.
 */
@Composable
internal fun NowPlayingCard(
    glance: NowPlayingGlance,
    showWallpaperBackground: Boolean,
) {
    val visibility = remember { MutableTransitionState(true) }
    val currentDismiss by rememberUpdatedState(glance.dismiss)
    var dismissed by remember { mutableStateOf(false) }
    val finishDismiss = {
        if (!dismissed) {
            dismissed = true
            currentDismiss()
        }
    }
    if (!visibility.targetState && visibility.isIdle) SideEffect { finishDismiss() }
    // Leaving home mid-collapse still dismisses, so the card doesn't come back on return.
    DisposableEffect(Unit) {
        onDispose { if (!visibility.targetState) finishDismiss() }
    }
    AnimatedVisibility(
        visibleState = visibility,
        exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut(),
    ) {
        Column {
            AtAGlanceCardShell(
                showWallpaperBackground = showWallpaperBackground,
                contentTint = rememberAlbumArtTint(
                        albumArt = glance.albumArt,
                        trackKey = glance.title to glance.subtitle,
                    ),
                showBorder = false,
            ) {
                ResultSegment(index = 0, count = 1, roomyCompactInset = true) {
                    NowPlayingRow(glance, onDismiss = { visibility.targetState = false })
                }
            }
        }
    }
}
