package com.tk.quicksearch.widgetsPanel

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.ItemPriorityConfig
import com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance.rememberResumeRefreshKey
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.ui.theme.LocalDeviceDynamicColorsActive
import com.tk.quicksearch.widgets.screenTimeWidget.ScreenTimeWidgetReceiver
import com.tk.quicksearch.widgets.screenTimeWidget.saveDefaultScreenTimeConfig
import com.tk.quicksearch.widgets.utils.requestScreenTimeWidgetsRefresh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val screenTimeProviderClass: String = ScreenTimeWidgetReceiver::class.java.name

/** Keeps two search screens, or a tap on the pin action, from changing the Screen Time pin at once. */
private val screenTimePinMutex = Mutex()

/** Ids of the widgets on Home, alone or in a stack, that [providerClassName] draws. */
internal fun List<PanelWidgetInfo>.homePageIdsOf(providerClassName: String): List<Int> =
    filter { it.isOnHome }.flatMap { item ->
        buildList {
            if (item.providerClassName == providerClassName) add(item.appWidgetId)
            item.stack.forEach { if (it.providerClassName == providerClassName) add(it.appWidgetId) }
        }
    }

/** Whether Home has a Screen Time widget, which is what pinning Screen Time adds. */
@Composable
internal fun rememberIsScreenTimeWidgetOnHome(): Boolean {
    val appContext = LocalContext.current.applicationContext
    val widgets by WidgetsPanelStore.homeWidgets.collectAsState()
    LaunchedEffect(appContext) { WidgetsPanelStore.loadAndValidate(appContext) }
    return remember(widgets) { widgets.homePageIdsOf(screenTimeProviderClass).isNotEmpty() }
}

/**
 * Pins or unpins Screen Time as a Home widget. Pinning adds the widget with its default look instead
 * of opening its settings, asking for permission to host widgets when Android needs it. Unpinning
 * removes every Screen Time widget from Home, and the card older versions pinned through
 * [removeLegacyPin]. Also redraws placed Screen Time widgets on each return to this screen.
 */
@Composable
internal fun rememberScreenTimePinToggle(
    hasLegacyPin: () -> Boolean,
    removeLegacyPin: () -> Unit,
): () -> Unit {
    val appContext = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val materialYouDefault = LocalDeviceDynamicColorsActive.current
    // Only allocates and releases ids; the Home widget stack does the hosting and listening.
    val appWidgetHost = remember(appContext) { AppWidgetHost(appContext, QUICK_SEARCH_WIDGET_HOST_ID) }
    val addWidget =
        rememberWidgetAddFlow(appWidgetHost, skipConfigure = true) { appWidgetId, provider, columnSpan, rowSpan ->
            WidgetsPanelStore.addHomeWidget(
                context = appContext,
                appWidgetId = appWidgetId,
                provider = provider.provider,
                columnSpan = columnSpan,
                rowSpan = rowSpan,
            )
            AppMessages.show(appContext, R.string.widget_pinned_to_home)
            scope.launch(Dispatchers.Default) {
                saveDefaultScreenTimeConfig(appContext, appWidgetId, materialYouDefault)
            }
        }

    val refreshKey = rememberResumeRefreshKey()
    LaunchedEffect(refreshKey) {
        withContext(Dispatchers.IO) { requestScreenTimeWidgetsRefresh(appContext) }
    }

    return {
        scope.launch {
            screenTimePinMutex.withLock {
                WidgetsPanelStore.loadAndValidate(appContext)
                val pinnedIds = WidgetsPanelStore.homeWidgets.value.homePageIdsOf(screenTimeProviderClass)
                if (pinnedIds.isNotEmpty() || hasLegacyPin()) {
                    pinnedIds.forEach { removeHomePage(appContext, appWidgetHost, it) }
                    if (hasLegacyPin()) removeLegacyPin()
                } else {
                    withContext(Dispatchers.IO) { screenTimeProvider(appContext) }?.let(addWidget)
                }
            }
        }
    }
}

/**
 * Quietly swaps the Screen Time card older versions pinned to Home for the widget, in the same spot.
 * Android may not let the app add widgets without asking; the card then stays, and the swap is tried
 * again on each return to Home. [enabled] says whether Home shows such a card and is ready.
 *
 * TODO: Remove this migration in a later release. Added in v5.7. Also remove its helpers below
 *  (addScreenTimeWidgetQuietly, bindScreenTimeWidgetIfAllowed, legacyScreenTimePlacement) and
 *  isOtherItemPinnedInStorage. Anyone not migrated by then keeps the old pinned card.
 */
@Composable
internal fun ReplaceLegacyScreenTimePinEffect(
    enabled: Boolean,
    isStillPinned: suspend () -> Boolean,
    removeLegacyPin: () -> Unit,
) {
    val appContext = LocalContext.current.applicationContext
    val configuration = LocalConfiguration.current
    val materialYouDefault = LocalDeviceDynamicColorsActive.current
    val currentIsStillPinned by rememberUpdatedState(isStillPinned)
    val currentRemoveLegacyPin by rememberUpdatedState(removeLegacyPin)
    val refreshKey = rememberResumeRefreshKey()
    LaunchedEffect(enabled, refreshKey) {
        if (!enabled) return@LaunchedEffect
        screenTimePinMutex.withLock {
            WidgetsPanelStore.loadAndValidate(appContext)
            // Leaving Home midway must not strand a widget id that no placement uses.
            withContext(NonCancellable) {
                val needsWidget =
                    currentIsStillPinned() &&
                        WidgetsPanelStore.homeWidgets.value.homePageIdsOf(screenTimeProviderClass).isEmpty()
                if (!needsWidget || addScreenTimeWidgetQuietly(appContext, configuration, materialYouDefault)) {
                    currentRemoveLegacyPin()
                }
            }
        }
    }
}

/** Adds the widget where the pinned card was. Returns false, changing nothing, if Android would have to ask. */
private suspend fun addScreenTimeWidgetQuietly(
    context: Context,
    configuration: Configuration,
    materialYouDefault: Boolean,
): Boolean {
    val (appWidgetId, provider) =
        withContext(Dispatchers.IO) { bindScreenTimeWidgetIfAllowed(context, configuration) } ?: return false
    // Styled before it is placed, so it doesn't change its look in front of the user.
    withContext(Dispatchers.Default) {
        runCatching { saveDefaultScreenTimeConfig(context, appWidgetId, materialYouDefault) }
    }
    val (columnSpan, rowSpan) = initialSpanFor(provider)
    WidgetsPanelStore.updateWidgets(context) { current ->
        val widget =
            PanelWidgetInfo(
                appWidgetId = appWidgetId,
                providerPackage = provider.provider.packageName,
                providerClassName = provider.provider.className,
                columnSpan = columnSpan,
                rowSpan = rowSpan,
                isInPanel = false,
            )
        current + widget.copy(home = legacyScreenTimePlacement(widget, current))
    }
    return true
}

private fun bindScreenTimeWidgetIfAllowed(
    context: Context,
    configuration: Configuration,
): Pair<Int, AppWidgetProviderInfo>? {
    val provider = screenTimeProvider(context) ?: return null
    val host = AppWidgetHost(context, QUICK_SEARCH_WIDGET_HOST_ID)
    val appWidgetId = runCatching { host.allocateAppWidgetId() }.getOrNull() ?: return null
    val (columnSpan, rowSpan) = initialSpanFor(provider)
    val options =
        WidgetOptionsFactory(
            screenWidthDp = configuration.screenWidthDp,
            density = context.resources.displayMetrics.density,
            orientation = configuration.orientation,
        ).create(columnSpan, rowSpan)
    val isBound =
        runCatching {
            AppWidgetManager.getInstance(context)
                .bindAppWidgetIdIfAllowed(appWidgetId, provider.profile, provider.provider, options)
        }.getOrDefault(false)
    if (isBound) return appWidgetId to provider
    runCatching { host.deleteAppWidgetId(appWidgetId) }
    return null
}

/** The old card's place on Home: right before its (now empty) slot, after widgets already put there. */
internal fun legacyScreenTimePlacement(
    widget: PanelWidgetInfo,
    allWidgets: List<PanelWidgetInfo>,
): HomeWidgetPlacement {
    val anchor = ItemPriorityConfig.ItemType.OTHER_RESULTS.name
    val lastOrderAtAnchor = allWidgets.mapNotNull { it.home }.filter { it.anchor == anchor }.maxOfOrNull { it.order }
    return defaultHomePlacement(widget, allWidgets).copy(anchor = anchor, order = (lastOrderAtAnchor ?: -1) + 1)
}

private fun removeHomePage(
    context: Context,
    host: AppWidgetHost,
    pageId: Int,
) {
    val owner = WidgetsPanelStore.homeWidgets.value.stackOwnerOf(pageId) ?: return
    val next = WidgetsPanelStore.removeStackPage(context, owner.appWidgetId, pageId, onHome = true)
    // An id saved before Home kept its own instances can still be in use on the widgets panel.
    if (next.referencesWidgetId(pageId)) return
    runCatching { host.deleteAppWidgetId(pageId) }
    WidgetPanelSnapshots.remove(context, pageId)
}

private fun screenTimeProvider(context: Context): AppWidgetProviderInfo? =
    runCatching {
        AppWidgetManager.getInstance(context).installedProviders.firstOrNull {
            it.provider.packageName == context.packageName && it.provider.className == screenTimeProviderClass
        }
    }.getOrNull()
