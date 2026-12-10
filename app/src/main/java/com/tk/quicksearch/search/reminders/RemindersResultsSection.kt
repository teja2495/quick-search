package com.tk.quicksearch.search.reminders

import androidx.compose.ui.semantics.Role
import com.tk.quicksearch.search.searchScreen.components.ExpandButtonSegment
import com.tk.quicksearch.search.searchScreen.shared.segmentedRowsActive
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerPadding
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerVerticalPadding
import com.tk.quicksearch.search.searchScreen.shared.ResultSegment
import com.tk.quicksearch.search.searchScreen.shared.ResultRowDivider
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.AnimatedResultRows
import com.tk.quicksearch.reminders.ReminderRepeat
import com.tk.quicksearch.search.searchScreen.shared.compactEdgeToEdge
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.calendar.CalendarDateTimeFormatters
import com.tk.quicksearch.search.calendar.calendarRelativeDateLabel
import com.tk.quicksearch.search.calendar.rememberCalendarDateTimeFormatters
import com.tk.quicksearch.search.models.ReminderInfo
import com.tk.quicksearch.search.noted.NotedAppIcon
import com.tk.quicksearch.search.noted.NotedLauncher
import com.tk.quicksearch.search.noted.NotedGlanceTasks
import com.tk.quicksearch.search.searchScreen.LocalOverlayDividerColor
import com.tk.quicksearch.search.searchScreen.LocalOverlayResultCardColor
import com.tk.quicksearch.search.searchScreen.SearchScreenConstants
import com.tk.quicksearch.search.searchScreen.components.ExpandButton
import com.tk.quicksearch.search.searchScreen.components.ExpandButtonDivider
import com.tk.quicksearch.search.searchScreen.components.ExpandableResultsCard
import com.tk.quicksearch.search.searchScreen.components.rememberQueryHighlightedText
import com.tk.quicksearch.search.searchScreen.components.topPredictedRowContainer
import com.tk.quicksearch.search.searchScreen.components.resultRowVerticalPadding
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuDivider
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuItem
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm
import java.time.ZoneId
import java.util.Date

private const val ROW_MIN_HEIGHT_DP = 52

private data class ReminderMenuItem(
    val textResId: Int,
    val icon: @Composable () -> Unit,
    val onClick: () -> Unit,
)

@Composable
fun RemindersResultsSection(
    reminders: List<ReminderInfo>,
    isExpanded: Boolean,
    pinnedReminderIds: Set<Long>,
    onReminderClick: (ReminderInfo) -> Unit,
    onTogglePin: (ReminderInfo) -> Unit,
    onMovePinned: (ReminderInfo, Boolean) -> Unit = { _, _ -> },
    onMarkDone: (ReminderInfo) -> Unit,
    onDelete: (ReminderInfo) -> Unit,
    showAllResults: Boolean,
    showExpandControls: Boolean,
    onExpandClick: () -> Unit,
    showWallpaperBackground: Boolean,
    expandedCardMaxHeight: Dp = SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
    fillExpandedHeight: Boolean = false,
    showPinnedItemMenu: Boolean = false,
    allowInternalScroll: Boolean = true,
) {
    if (reminders.isEmpty()) return

    val collapsedReminders = reminders.take(SearchScreenConstants.INITIAL_RESULT_COUNT)
    val overlayDividerColor = LocalOverlayDividerColor.current
    val overlayCardColor = LocalOverlayResultCardColor.current
    val scrollState = rememberScrollState()
    val shouldUseInternalScroll = isExpanded && allowInternalScroll

    ExpandableResultsCard(
        resultCount = reminders.size,
        hasAdditionalResults = reminders.size > collapsedReminders.size,
        isExpanded = isExpanded,
        showAllResults = showAllResults,
        isTopPredicted = false,
        showExpandControls = showExpandControls,
        expandedCardMaxHeight = expandedCardMaxHeight,
        constrainExpandedHeight = allowInternalScroll,
        hasScrollableContent = shouldUseInternalScroll && scrollState.maxValue > 0,
        fillExpandedHeight = fillExpandedHeight,
        showWallpaperBackground = showWallpaperBackground,
        overlayCardColor = overlayCardColor,
        segmented = true,
    ) { contentModifier, cardState ->
        val displayReminders = if (cardState.displayAsExpanded) reminders else collapsedReminders
        Column(
            modifier =
                contentModifier.then(
                    if (shouldUseInternalScroll) Modifier.verticalScroll(scrollState) else Modifier,
                ),
        ) {
            val segmentCount = displayReminders.size + if (cardState.shouldShowExpandButton) 1 else 0
            val segmented = segmentedRowsActive()
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(
                        horizontal = resultRowsContainerPadding(DesignTokens.SpacingMedium),
                        vertical = resultRowsContainerVerticalPadding(4.dp),
                    )
                        .padding(
                            bottom =
                                if (cardState.shouldFillExpandedHeight) DesignTokens.SpacingSmall else 0.dp,
                        ),
            ) {
                val trailingSegments = segmentCount - displayReminders.size
                val dateTimeFormatters = rememberCalendarDateTimeFormatters()
                AnimatedResultRows(
                    items = displayReminders,
                    keyOf = { it.reminderId.toString() },
                    isStillListed = { key -> reminders.any { it.reminderId.toString() == key } },
                ) { reminder, slot ->
                    run {
                        ResultSegment(
                            index = slot.index,
                            count = slot.count + trailingSegments,
                            cornerIndex = slot.cornerIndex,
                            cornerCount = slot.cornerCount?.plus(trailingSegments),
                        ) {
                        ReminderRow(
                            reminder = reminder,
                            isPinned = pinnedReminderIds.contains(reminder.reminderId),
                            onClick = onReminderClick,
                            onTogglePin = onTogglePin,
                            onMovePinned = onMovePinned,
                            onMarkDone = onMarkDone,
                            onDelete = onDelete,
                            isPredicted = false,
                            showPinnedItemMenu = showPinnedItemMenu,
                            dateTimeFormatters = dateTimeFormatters,
                        )
                        }
                        if (slot.dividerBelow) {
                            ResultRowDivider(showWallpaperBackground, color = overlayDividerColor)
                        }
                    }
                }

                if (cardState.shouldShowExpandButton && segmented) {
                    ExpandButtonSegment(index = segmentCount - 1, count = segmentCount, onClick = onExpandClick, textResId = R.string.action_expand_more_reminders)
                } else if (cardState.shouldShowExpandButton) {
                    ExpandButtonDivider(showWallpaperBackground)
                    ExpandButton(
                        onClick = onExpandClick,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        textResId = R.string.action_expand_more_reminders,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReminderRow(
    reminder: ReminderInfo,
    isPinned: Boolean,
    onClick: (ReminderInfo) -> Unit,
    onTogglePin: (ReminderInfo) -> Unit,
    onMovePinned: (ReminderInfo, Boolean) -> Unit = { _, _ -> },
    onMarkDone: (ReminderInfo) -> Unit,
    onDelete: (ReminderInfo) -> Unit,
    isPredicted: Boolean,
    showPinnedItemMenu: Boolean = false,
    dateTimeFormatters: CalendarDateTimeFormatters? = null,
) {
    val notedItem = reminder.notedItem
    val context = LocalContext.current
    val resolvedFormatters = dateTimeFormatters ?: rememberCalendarDateTimeFormatters()
    var showMenu by remember { mutableStateOf(false) }
    val rowView = LocalView.current
    // A Noted task opens and completes in Noted; pinning and deleting are for Quick Search reminders.
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = ROW_MIN_HEIGHT_DP.dp)
                .topPredictedRowContainer(isTopPredicted = isPredicted)
                .combinedClickable(
                    role = Role.Button,
                    onClick = {
                        hapticConfirm(rowView)()
                        if (notedItem != null) NotedLauncher.open(context, notedItem) else onClick(reminder)
                    },
                    onLongClickLabel = stringResource(R.string.desc_show_options),
                    onLongClick = { showMenu = true },
                )
                .padding(vertical = resultRowVerticalPadding(DesignTokens.SpacingMedium)),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (notedItem != null) {
            NotedAppIcon(iconPackPackage = null, modifier = Modifier.padding(start = DesignTokens.ResultIconStartInset).size(24.dp))
        } else {
            Icon(
                painter = painterResource(R.drawable.ic_reminder),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = DesignTokens.ResultIconStartInset).size(24.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.TextColumnSpacing),
        ) {
            Text(
                text = rememberQueryHighlightedText(reminder.title),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = reminderScheduleLabel(reminder, resolvedFormatters),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            ReminderRelativeDateText(reminder)
        }

        AppDropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
        ) {
            val menuItems =
                buildList {
                    fun addItem(textResId: Int, icon: @Composable () -> Unit, action: () -> Unit) {
                        add(
                            ReminderMenuItem(textResId, icon) {
                                showMenu = false
                                action()
                            },
                        )
                    }
                    val pinIcon: @Composable () -> Unit = {
                        Icon(
                            painter = painterResource(if (isPinned) R.drawable.ic_unpin else R.drawable.ic_pin),
                            contentDescription = null,
                        )
                    }
                    // Noted tasks pin from search results; here they only offer Unpin once pinned.
                    if (showPinnedItemMenu && isPinned) {
                        addItem(R.string.action_unpin_app, pinIcon) { onTogglePin(reminder) }
                        addItem(
                            R.string.action_move_up,
                            { Icon(imageVector = MaterialSymbols.ArrowUpward, contentDescription = null) },
                        ) { onMovePinned(reminder, true) }
                        addItem(
                            R.string.action_move_down,
                            { Icon(imageVector = MaterialSymbols.ArrowDownward, contentDescription = null) },
                        ) { onMovePinned(reminder, false) }
                    } else if (notedItem == null) {
                        addItem(
                            if (isPinned) R.string.action_unpin_app else R.string.action_pin_app,
                            pinIcon,
                        ) { onTogglePin(reminder) }
                    }
                    if (notedItem != null) {
                        addItem(
                            R.string.action_mark_as_done,
                            { Icon(imageVector = MaterialSymbols.Check, contentDescription = null) },
                        ) { NotedGlanceTasks.completeInBackground(context, notedItem.id) }
                        return@buildList
                    }
                    if (!reminder.isDone) {
                        addItem(
                            R.string.action_mark_as_done,
                            { Icon(imageVector = MaterialSymbols.Check, contentDescription = null) },
                        ) { onMarkDone(reminder) }
                    }
                    addItem(
                        R.string.dialog_delete,
                        { Icon(imageVector = MaterialSymbols.DeleteOutline, contentDescription = null) },
                    ) { onDelete(reminder) }
                }

            menuItems.forEachIndexed { index, item ->
                if (index > 0) {
                    AppDropdownMenuDivider()
                }
                AppDropdownMenuItem(
                    text = stringResource(item.textResId),
                    leadingIcon = item.icon,
                    onClick = item.onClick,
                )
            }
        }
    }
}

/**
 * The relative line under a reminder's schedule: a subtle red "Overdue" once it is past due, and a
 * leading tick once it is done.
 */
@Composable
fun ReminderRelativeDateText(reminder: ReminderInfo) {
    val timeZoneId = ZoneId.systemDefault().id
    val overdueCutoffMillis =
        remember(reminder.date, reminder.timeMinutes, timeZoneId) {
            if (reminder.hasTime) {
                reminder.dueMillis
            } else {
                reminder.date.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            }
        }
    val nowMillis = System.currentTimeMillis()
    val isOverdue =
        !reminder.isDone &&
            if (reminder.hasTime) {
                overdueCutoffMillis < nowMillis
            } else {
                nowMillis >= overdueCutoffMillis
            }
    Row(
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (reminder.isDone) ReminderDoneIcon()
        Text(
            text =
                if (isOverdue) stringResource(R.string.reminder_status_overdue) else reminderRelativeDateLabel(reminder),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isOverdue) reminderOverdueColor() else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun reminderOverdueColor(): Color = MaterialTheme.colorScheme.error.copy(alpha = AppColors.ContentStrongAlpha)

/** Matches calendar events: "In 2 hours" for timed reminders, "Tomorrow" for time-less ones. */
@Composable
fun reminderRelativeDateLabel(reminder: ReminderInfo): String {
    val timeZoneId = ZoneId.systemDefault().id
    val targetMillis =
        remember(reminder.date, reminder.timeMinutes, timeZoneId) {
            if (reminder.hasTime) reminder.dueMillis else reminder.dayStartMillis
        }
    return calendarRelativeDateLabel(targetMillis, isAllDay = !reminder.hasTime)
}

/** "Fri, Sep 18 • 3:00 PM", or just the date for reminders without a time; "• Weekly" when it repeats. */
@Composable
fun reminderScheduleLabel(
    reminder: ReminderInfo,
    formatters: CalendarDateTimeFormatters = rememberCalendarDateTimeFormatters(),
): String {
    val context = LocalContext.current
    return remember(reminder.date, reminder.timeMinutes, reminder.repeat, formatters) {
        val dateText = formatters.dateFormat.format(Date(reminder.dayStartMillis))
        val schedule =
            if (reminder.hasTime) {
                "$dateText • ${formatters.timeFormat.format(Date(reminder.dueMillis))}"
            } else {
                dateText
            }
        reminder.repeat?.let { "$schedule • ${ReminderRepeat.label(context.resources, it)}" } ?: schedule
    }
}

/** Tick shown on done reminders, tinted like the row's secondary text. */
@Composable
fun ReminderDoneIcon(modifier: Modifier = Modifier) {
    Icon(
        imageVector = MaterialSymbols.Check,
        contentDescription = stringResource(R.string.reminder_status_done),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.size(DesignTokens.ButtonIconSizeExtraSmall),
    )
}
