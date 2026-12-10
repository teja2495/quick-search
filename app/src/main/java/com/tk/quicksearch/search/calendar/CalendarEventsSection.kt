package com.tk.quicksearch.search.calendar

import androidx.compose.ui.semantics.Role
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tk.quicksearch.search.searchScreen.shared.compactEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.GlanceUndoDonePill
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberOpenAtAGlanceSettings
import com.tk.quicksearch.search.models.CalendarEventInfo
import com.tk.quicksearch.search.searchScreen.LocalOverlayDividerColor
import com.tk.quicksearch.search.searchScreen.LocalOverlayResultCardColor
import com.tk.quicksearch.search.searchScreen.PredictedSubmitTarget
import com.tk.quicksearch.search.searchScreen.SearchScreenConstants
import com.tk.quicksearch.search.searchScreen.components.ExpandButtonSegment
import com.tk.quicksearch.search.searchScreen.shared.ResultSegment
import com.tk.quicksearch.search.searchScreen.shared.ResultRowDivider
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.LocalAnimateResultRowRemoval
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerPadding
import com.tk.quicksearch.search.searchScreen.shared.resultRowsContainerVerticalPadding
import com.tk.quicksearch.search.searchScreen.components.ExpandButtonDivider
import com.tk.quicksearch.search.searchScreen.components.ExpandableResultsCard
import com.tk.quicksearch.search.searchScreen.components.topPredictedRowContainer
import com.tk.quicksearch.search.searchScreen.components.resultRowVerticalPadding
import com.tk.quicksearch.search.searchScreen.components.rememberQueryHighlightedText
import com.tk.quicksearch.shared.ui.components.AppDropdownMenu
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuDivider
import com.tk.quicksearch.shared.ui.components.AppDropdownMenuItem
import com.tk.quicksearch.shared.ui.components.AppIconButton
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.delay
import com.tk.quicksearch.shared.util.hapticConfirm

private const val ROW_MIN_HEIGHT_DP = 52
private const val EXPANDED_ROWS_PAGE_SIZE = 30
private val EXPANDED_ROWS_PREFETCH_DISTANCE = 600.dp

/** Matches the done check on reminder rows in At a Glance. */
private val GlanceDoneButtonSize = 28.dp

private data class CalendarMenuItem(
    val textResId: Int,
    val icon: @Composable () -> Unit,
    val onClick: () -> Unit,
)

@Composable
fun CalendarEventsSection(
    events: List<CalendarEventInfo>,
    hasPermission: Boolean,
    isExpanded: Boolean,
    pinnedEventIds: Set<Long>,
    excludedEventIds: Set<Long>,
    onEventClick: (CalendarEventInfo) -> Unit,
    onRequestPermission: () -> Unit,
    onTogglePin: (CalendarEventInfo) -> Unit,
    onMovePinned: (CalendarEventInfo, Boolean) -> Unit = { _, _ -> },
    onExclude: (CalendarEventInfo) -> Unit,
    onInclude: (CalendarEventInfo) -> Unit,
    onNicknameClick: (CalendarEventInfo) -> Unit,
    onArchiveTodayEvent: (CalendarEventInfo) -> Unit,
    onUndoArchiveTodayEvent: (CalendarEventInfo) -> Unit = {},
    getEventNickname: (Long) -> String?,
    showAllResults: Boolean,
    showExpandControls: Boolean,
    onExpandClick: () -> Unit,
    isHomeScreenMode: Boolean = false,
    expandedCardMaxHeight: Dp = SearchScreenConstants.EXPANDED_CARD_MAX_HEIGHT,
    permissionDisabledCard:
        (
        @Composable (
            title: String,
            message: String,
            actionLabel: String,
            onActionClick: () -> Unit,
        ) -> Unit
        ),
    showWallpaperBackground: Boolean,
    predictedTarget: PredictedSubmitTarget? = null,
    fillExpandedHeight: Boolean = false,
    showPinnedItemMenu: Boolean = false,
    collapsedEvents: List<CalendarEventInfo>? = null,
    allowInternalScroll: Boolean = true,
    // Extra home At a Glance rows (alarm, reminders, ...) shown in this card while collapsed, above
    // the events when [glanceContentFirst] and below them otherwise.
    glanceContent: (@Composable (dividerBefore: Boolean, dividerAfter: Boolean) -> Unit)? = null,
    glanceContentFirst: Boolean = true,
) {
    if (!hasPermission) {
        permissionDisabledCard(
            stringResource(R.string.permission_required_title),
            stringResource(R.string.calendar_section_permission_subtitle),
            stringResource(R.string.permission_action_manage_android),
            onRequestPermission,
        )
        return
    }
    val pendingDone =
        if (isHomeScreenMode) {
            rememberPendingDoneCalendarEvents(events, onArchiveTodayEvent, onUndoArchiveTodayEvent)
        } else {
            null
        }
    @Suppress("NAME_SHADOWING")
    val events = pendingDone?.events ?: events
    if (events.isEmpty()) return

    val effectiveCollapsedEvents =
        if (collapsedEvents == null) {
            events
        } else {
            remember(collapsedEvents, events) {
                collapsedEvents
                    .mapNotNull { collapsedEvent ->
                        events.firstOrNull { it.eventId == collapsedEvent.eventId }
                    }
                    .sortedBy { it.startMillis }
            }
        }
    val lifecycleOwner = LocalLifecycleOwner.current
    // Only the Home card filters by the current time; search results don't need the ticker.
    val nowMillis by produceState(initialValue = System.currentTimeMillis(), isHomeScreenMode) {
        if (!isHomeScreenMode) return@produceState
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(30_000)
            }
        }
    }
    val collapsedDisplayEvents =
        if (isHomeScreenMode) {
            if (events.size == 1) {
                events
            } else {
                events.filter { event ->
                    event.allDay || isCalendarEventCurrentlyRelevant(event, nowMillis)
                }
            }
        } else {
            effectiveCollapsedEvents.take(SearchScreenConstants.INITIAL_RESULT_COUNT)
        }

    val predictedEventId = (predictedTarget as? PredictedSubmitTarget.Calendar)?.eventId
    val hasPredictedEvent = predictedEventId != null && events.any { it.eventId == predictedEventId }
    val displayAsExpanded = isExpanded || showAllResults
    val useCardLevelPrediction = hasPredictedEvent && (!displayAsExpanded || events.size == 1)
    val overlayDividerColor = LocalOverlayDividerColor.current
    val overlayCardColor = LocalOverlayResultCardColor.current
    val scrollState = rememberScrollState()
    val shouldUseInternalScroll = isExpanded && allowInternalScroll
    val useProgressiveExpandedRows = shouldUseInternalScroll && !isHomeScreenMode
    val expandedRowCount =
        rememberProgressiveCalendarRowCount(
            events = events,
            scrollState = scrollState,
            enabled = useProgressiveExpandedRows,
        )
    val dateTimeFormatters = rememberCalendarDateTimeFormatters()

    ExpandableResultsCard(
        resultCount = events.size,
        hasAdditionalResults = events.size > collapsedDisplayEvents.size,
        isExpanded = isExpanded,
        showAllResults = showAllResults,
        isTopPredicted = useCardLevelPrediction,
        showExpandControls = showExpandControls,
        expandedCardMaxHeight = expandedCardMaxHeight,
        constrainExpandedHeight = allowInternalScroll,
        hasScrollableContent = shouldUseInternalScroll && scrollState.maxValue > 0,
        fillExpandedHeight = fillExpandedHeight,
        showWallpaperBackground = showWallpaperBackground,
        overlayCardColor = overlayCardColor,
        segmented = isHomeScreenMode,
    ) { contentModifier, cardState ->
        val displayEvents =
            if (cardState.displayAsExpanded) {
                if (useProgressiveExpandedRows && events.size > expandedRowCount) {
                    events.take(expandedRowCount)
                } else {
                    events
                }
            } else {
                collapsedDisplayEvents
            }
        Column(
            modifier =
                contentModifier.then(
                    if (shouldUseInternalScroll) {
                        Modifier.verticalScroll(scrollState)
                    } else {
                        Modifier
                    },
                ),
        ) {
            val showGlanceContent = glanceContent != null && !cardState.displayAsExpanded
            // Glance rows form one contiguous run; only their group's outer edges affect shape.
            val leadingGlanceSegment = if (showGlanceContent && glanceContentFirst) 1 else 0
            val segmentCount = displayEvents.size + (if (showGlanceContent) 1 else 0) +
                (if (cardState.shouldShowExpandButton) 1 else 0)
            Column(
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(
                            horizontal = resultRowsContainerPadding(DesignTokens.SpacingMedium),
                            vertical = resultRowsContainerVerticalPadding(DesignTokens.SpacingXSmall),
                        )
                        .padding(
                            bottom =
                                if (cardState.shouldFillExpandedHeight) {
                                    DesignTokens.SpacingSmall
                                } else {
                                    0.dp
                                },
                        ),
            ) {
                if (showGlanceContent && glanceContentFirst) {
                    glanceContent.invoke(false, true)
                }
                // On Home a row marked done (or ended), or unpinned, collapses away instead of vanishing.
                val rows =
                    if (isHomeScreenMode || LocalAnimateResultRowRemoval.current) {
                        rememberAnimatedCalendarEventRows(displayEvents, resetKey = cardState.displayAsExpanded)
                    } else {
                        null
                    }
                val rowEvents = rows?.map { it.event } ?: displayEvents
                // Segment shapes count only the rows that are staying, so neighbors of a leaving
                // row round their corners while it collapses; it keeps its place meanwhile.
                val staying = rows?.map { it.visibility.targetState }
                val stayingCount = staying?.count { it } ?: 0
                val trailingSegments = segmentCount - displayEvents.size - leadingGlanceSegment
                val pendingDoneIds = pendingDone?.pendingDoneIds.orEmpty()
                val markDone = pendingDone?.markDone ?: onArchiveTodayEvent
                rowEvents.forEachIndexed { index, event ->
                    key(event.eventId) {
                        val isPredicted = predictedEventId != null && event.eventId == predictedEventId
                        val showPredictedOnRow = isPredicted && !useCardLevelPrediction
                        val isPinned = pinnedEventIds.contains(event.eventId)
                        val rowContent: @Composable () -> Unit = {
                            Column {
                                ResultSegment(
                                    index = index + leadingGlanceSegment,
                                    count = rowEvents.size + leadingGlanceSegment + trailingSegments,
                                    padCompactOuterEdges = isHomeScreenMode,
                                    cornerIndex =
                                        staying?.let { stayingList ->
                                            stayingList.subList(0, index).count { it } + leadingGlanceSegment
                                        },
                                    cornerCount =
                                        staying?.let { stayingList ->
                                            stayingCount + (if (stayingList[index]) 0 else 1) + leadingGlanceSegment + trailingSegments
                                        },
                                ) {
                                    CalendarEventRow(
                                        event = event,
                                        isPinned = isPinned,
                                        isExcluded = excludedEventIds.contains(event.eventId),
                                        hasNickname = !getEventNickname(event.eventId).isNullOrBlank(),
                                        onClick = onEventClick,
                                        onTogglePin = onTogglePin,
                                        onMovePinned = onMovePinned,
                                        onExclude = onExclude,
                                        onInclude = onInclude,
                                        onNicknameClick = onNicknameClick,
                                        isPredicted = showPredictedOnRow,
                                        isHomescreenTodayEvent =
                                            isHomeScreenMode && !isPinned && !cardState.displayAsExpanded,
                                        onArchive = markDone,
                                        showDoneOnlyMenu = isHomeScreenMode && !isPinned,
                                        isPendingDone = event.eventId in pendingDoneIds,
                                        onUndoDone = { pendingDone?.undoDone(event) },
                                        showPinnedItemMenu = showPinnedItemMenu,
                                        dateTimeFormatters = dateTimeFormatters,
                                    )
                                }
                                if (index < rowEvents.lastIndex && !showPredictedOnRow) {
                                    ResultRowDivider(showWallpaperBackground = showWallpaperBackground, color = overlayDividerColor)
                                }
                            }
                        }
                        val row = rows?.get(index)
                        if (row != null) {
                            AnimatedVisibility(
                                visibleState = row.visibility,
                                enter = CalendarEventRowEnterTransition,
                                exit = CalendarEventRowExitTransition,
                            ) {
                                rowContent()
                            }
                        } else {
                            rowContent()
                        }
                    }
                }

                if (showGlanceContent && !glanceContentFirst) {
                    glanceContent.invoke(true, cardState.shouldShowExpandButton)
                }

                if (cardState.shouldShowExpandButton) {
                    ExpandButtonDivider(showWallpaperBackground)
                    ExpandButtonSegment(
                        index = segmentCount - 1,
                        count = segmentCount,
                        onClick = onExpandClick,
                        textResId = R.string.action_expand_more_events,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CalendarEventRow(
    event: CalendarEventInfo,
    isPinned: Boolean,
    isExcluded: Boolean,
    hasNickname: Boolean,
    onClick: (CalendarEventInfo) -> Unit,
    onTogglePin: (CalendarEventInfo) -> Unit,
    onMovePinned: (CalendarEventInfo, Boolean) -> Unit = { _, _ -> },
    onExclude: (CalendarEventInfo) -> Unit,
    onInclude: (CalendarEventInfo) -> Unit,
    onNicknameClick: (CalendarEventInfo) -> Unit,
    isPredicted: Boolean,
    isHomescreenTodayEvent: Boolean = false,
    onArchive: (CalendarEventInfo) -> Unit = {},
    // Home At a Glance events offer only Done, whether the card is collapsed or expanded.
    showDoneOnlyMenu: Boolean = isHomescreenTodayEvent,
    showPinnedItemMenu: Boolean = false,
    /** Just marked done on Home: the row stays for a few seconds with an Undo button, like reminders. */
    isPendingDone: Boolean = false,
    onUndoDone: () -> Unit = {},
    dateTimeFormatters: CalendarDateTimeFormatters? = null,
) {
    val resolvedFormatters = dateTimeFormatters ?: rememberCalendarDateTimeFormatters()
    var showMenu by remember { mutableStateOf(false) }
    val rowView = androidx.compose.ui.platform.LocalView.current
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = ROW_MIN_HEIGHT_DP.dp)
                .topPredictedRowContainer(isTopPredicted = isPredicted)
                .combinedClickable(
                    role = Role.Button,
                    enabled = !isPendingDone,
                    onClick = {
                        hapticConfirm(rowView)()
                        onClick(event)
                    },
                    onLongClickLabel = stringResource(R.string.desc_show_options),
                    onLongClick = { showMenu = true },
                )
                .padding(vertical = resultRowVerticalPadding(DesignTokens.SpacingMedium)),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = MaterialSymbols.CalendarMonth,
            contentDescription = null,
            // At a Glance rows use the accent, like the other glance icons.
            tint =
                if (showDoneOnlyMenu) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            modifier = Modifier.padding(start = DesignTokens.ResultIconStartInset).size(24.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.TextColumnSpacing),
        ) {
            Text(
                text = rememberQueryHighlightedText(event.title),
                style = MaterialTheme.typography.bodyLarge,
                color = if (isPendingDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (isPendingDone) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitleText =
                if (isPendingDone) {
                    stringResource(R.string.home_event_marked_done)
                } else if (isHomescreenTodayEvent) {
                    calendarHomeScheduleLabel(event, formatters = resolvedFormatters)
                } else {
                    val dateText = formatCalendarEventDate(event, formatters = resolvedFormatters)
                    val recurrenceLabel = calendarRecurrenceLabel(recurrenceRule = event.recurrenceRule)
                    if (recurrenceLabel != null) "$dateText \u00b7 $recurrenceLabel" else dateText
                }
            Text(
                text = subtitleText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!isHomescreenTodayEvent && !isPendingDone) {
                Text(
                    text = calendarRelativeDateLabel(event),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (showDoneOnlyMenu && isPendingDone) {
            GlanceUndoDonePill(onUndo = onUndoDone)
        } else if (showDoneOnlyMenu) {
            // Today's events on Home are At a Glance rows, so they get the same check as reminders.
            AppIconButton(
                onClick = { onArchive(event) },
                modifier = Modifier.size(GlanceDoneButtonSize),
                tooltip = stringResource(R.string.action_mark_as_done),
            ) {
                Icon(
                    imageVector = MaterialSymbols.Check,
                    contentDescription = stringResource(R.string.action_mark_as_done),
                    tint = AppColors.Accent,
                    modifier = Modifier.size(DesignTokens.IconSizeSmall),
                )
            }
        }

        val openGlanceSettings = if (showDoneOnlyMenu) rememberOpenAtAGlanceSettings() else null
        AppDropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
        ) {
            val menuItems = if (showDoneOnlyMenu) {
                // Today's events on Home are At a Glance rows, so their menu ends like the others.
                listOfNotNull(
                    CalendarMenuItem(
                        textResId = R.string.dialog_done,
                        icon = { Icon(imageVector = MaterialSymbols.Check, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            onArchive(event)
                        },
                    ),
                    openGlanceSettings?.let { openSettings ->
                        CalendarMenuItem(
                            textResId = R.string.action_at_a_glance_settings,
                            icon = { Icon(imageVector = MaterialSymbols.Settings, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                openSettings()
                            },
                        )
                    },
                )
            } else {
                buildList {
                    if (showPinnedItemMenu && isPinned) {
                        add(
                            CalendarMenuItem(
                                textResId = R.string.action_unpin_app,
                                icon = { Icon(painter = painterResource(R.drawable.ic_unpin), contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onTogglePin(event)
                                },
                            ),
                        )
                        add(
                            CalendarMenuItem(
                                textResId = R.string.action_move_up,
                                icon = { Icon(imageVector = MaterialSymbols.ArrowUpward, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onMovePinned(event, true)
                                },
                            ),
                        )
                        add(
                            CalendarMenuItem(
                                textResId = R.string.action_move_down,
                                icon = { Icon(imageVector = MaterialSymbols.ArrowDownward, contentDescription = null) },
                                onClick = {
                                    showMenu = false
                                    onMovePinned(event, false)
                                },
                            ),
                        )
                        return@buildList
                    }
                    add(
                        CalendarMenuItem(
                            textResId =
                                if (isPinned) {
                                    R.string.action_unpin_app
                                } else {
                                    R.string.action_pin_app
                                },
                            icon = {
                                Icon(
                                    painter =
                                        painterResource(
                                            if (isPinned) {
                                                R.drawable.ic_unpin
                                            } else {
                                                R.drawable.ic_pin
                                            },
                                        ),
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                showMenu = false
                                onTogglePin(event)
                            },
                        ),
                    )
                    add(
                        CalendarMenuItem(
                            textResId =
                                if (isExcluded) {
                                    R.string.action_include_generic
                                } else {
                                    R.string.action_exclude_generic
                                },
                            icon = {
                                Icon(
                                    imageVector =
                                        if (isExcluded) {
                                            MaterialSymbols.Visibility
                                        } else {
                                            MaterialSymbols.VisibilityOff
                                        },
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                showMenu = false
                                if (isExcluded) onInclude(event) else onExclude(event)
                            },
                        ),
                    )
                    add(
                        CalendarMenuItem(
                            textResId =
                                if (hasNickname) {
                                    R.string.action_edit_nickname
                                } else {
                                    R.string.common_nickname
                                },
                            icon = { Icon(imageVector = MaterialSymbols.Edit, contentDescription = null) },
                            onClick = {
                                showMenu = false
                                onNicknameClick(event)
                            },
                        ),
                    )
                }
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

/** How many expanded calendar rows to compose; grows a page whenever the scroll nears the end. */
@Composable
private fun rememberProgressiveCalendarRowCount(
    events: List<CalendarEventInfo>,
    scrollState: ScrollState,
    enabled: Boolean,
): Int {
    // A new result set starts from one page again; a re-emission of the same rows does not.
    val rowCountState =
        remember(events.size, events.firstOrNull()?.eventId) {
            mutableIntStateOf(EXPANDED_ROWS_PAGE_SIZE)
        }
    var rowCount by rowCountState
    val prefetchDistancePx = with(LocalDensity.current) { EXPANDED_ROWS_PREFETCH_DISTANCE.roundToPx() }
    val latestEventCount by rememberUpdatedState(events.size)
    LaunchedEffect(rowCountState, scrollState, enabled, prefetchDistancePx) {
        if (!enabled) return@LaunchedEffect
        snapshotFlow {
            // Includes rowCount so a page that still leaves the viewport unfilled loads the next.
            (scrollState.maxValue - scrollState.value <= prefetchDistancePx) to rowCount
        }.collect { (isNearEnd, count) ->
            if (isNearEnd && count < latestEventCount) {
                rowCount = count + EXPANDED_ROWS_PAGE_SIZE
            }
        }
    }
    return if (enabled) rowCount.coerceAtMost(events.size) else events.size
}
