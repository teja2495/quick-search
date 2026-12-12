package com.tk.quicksearch.widgetsPanel

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.util.DisplayMetrics
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import com.tk.quicksearch.R
import com.tk.quicksearch.search.utils.UserHandleUtils
import com.tk.quicksearch.shared.ui.components.AppButton
import com.tk.quicksearch.shared.ui.components.AppLoadingIndicator
import com.tk.quicksearch.shared.ui.components.AppPickerDrawer
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerMessage
import com.tk.quicksearch.shared.ui.components.AppPickerDrawerSearch
import com.tk.quicksearch.shared.ui.components.SegmentedTile
import com.tk.quicksearch.shared.ui.components.SegmentedTileRow
import com.tk.quicksearch.shared.ui.components.TonalIconBadge
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext

private val WidgetPickerStageHeight = 176.dp

/** Same accent tint as the drawer's search field, so tiles follow the app's accent and theme. */
@Composable
private fun widgetPickerTileColor() = AppColors.DrawerTileBackground

private const val WIDGET_PREVIEW_FALLBACK_SIZE_PX = 96
private const val MAX_WIDGET_PREVIEW_DIMENSION_PX = 1024
private const val MAX_WIDGET_PREVIEW_PIXELS = 1_048_576
private const val MAX_CACHED_PREVIEW_BYTES = 24 * 1024 * 1024
private const val MAX_CACHED_APP_ICON_BYTES = 4 * 1024 * 1024
private const val CATALOG_TTL_MS = 120_000L
private val WidgetPickerIconSize = 56.dp
private val WIDGET_PANEL_GRID_ROW_HEIGHT_DP = 80f
private val WIDGET_PANEL_GRID_GAP_DP = 8f

@OptIn(ExperimentalCoroutinesApi::class)
private val widgetPickerMetadataDispatcher = Dispatchers.IO.limitedParallelism(4)

private val widgetPreviewInflationDispatcher =
    Executors.newFixedThreadPool(
        Runtime.getRuntime().availableProcessors().coerceIn(2, 4),
    ) { runnable ->
        Thread(runnable, "WidgetPreviewInflate").apply { isDaemon = true }
    }.asCoroutineDispatcher()

internal data class WidgetPickerApp(
    val packageName: String,
    val profileId: Int,
    val profile: UserHandle,
    val appLabel: String,
    val appLabelLower: String,
    val widgets: List<WidgetPickerProvider>,
) {
    val key: String = "$packageName:$profileId"
}

/** A provider with its label, resolved once while the list loads rather than on every draw. */
internal data class WidgetPickerProvider(
    val info: AppWidgetProviderInfo,
    val label: String,
    val labelLower: String,
)

/**
 * Short-lived in-memory cache for the widget picker's provider catalog and app icons.
 *
 * Invalidated whenever installed widget providers change ([WidgetPanelHost.onProvidersChanged])
 * and evicted on idle/memory pressure ([com.tk.quicksearch.app.UiSurfaceMemoryManager]).
 */
internal object WidgetPickerCatalogCache {
    @Volatile
    private var cachedApps: List<WidgetPickerApp>? = null

    @Volatile
    private var cachedAtMs: Long = 0L

    private val appIcons =
        object : LruCache<String, ImageBitmap>(MAX_CACHED_APP_ICON_BYTES) {
            override fun sizeOf(key: String, value: ImageBitmap): Int =
                (value.width * value.height * 4).coerceAtLeast(1)
        }

    fun getCatalog(): List<WidgetPickerApp>? {
        val apps = cachedApps ?: return null
        if (SystemClock.elapsedRealtime() - cachedAtMs > CATALOG_TTL_MS) {
            cachedApps = null
            return null
        }
        return apps
    }

    fun putCatalog(apps: List<WidgetPickerApp>) {
        cachedApps = apps
        cachedAtMs = SystemClock.elapsedRealtime()
    }

    fun getAppIcon(key: String): ImageBitmap? = appIcons.get(key)

    fun putAppIcon(key: String, icon: ImageBitmap) {
        appIcons.put(key, icon)
    }

    fun invalidate() {
        cachedApps = null
        cachedAtMs = 0L
    }

    fun clearMemoryCaches() {
        invalidate()
        appIcons.evictAll()
    }
}

private class WidgetPickerSearch(
    val apps: List<WidgetPickerApp>,
    /** Apps listed only because some of their widgets' names match; they show just those widgets. */
    val widgetMatchKeys: Set<String>,
)

private fun applyStackFit(
    apps: List<WidgetPickerApp>,
    stackFit: WidgetStackFit?,
    density: Density,
): List<WidgetPickerApp> {
    if (stackFit == null) return apps
    return apps.mapNotNull { app ->
        val matching = app.widgets.filter { stackFit.fits(it.info, density) }
        if (matching.isEmpty()) null else app.copy(widgets = matching)
    }
}

/** Keeps apps whose name matches [query] whole, and narrows the rest to the widgets whose names do. */
private fun filterWidgetPickerApps(
    apps: List<WidgetPickerApp>,
    query: String,
): WidgetPickerSearch {
    val normalizedQuery = query.trim().lowercase()
    if (normalizedQuery.isBlank()) return WidgetPickerSearch(apps, emptySet())
    val widgetMatchKeys = mutableSetOf<String>()
    val filtered =
        apps.mapNotNull { app ->
            if (app.appLabelLower.contains(normalizedQuery)) return@mapNotNull app
            val matches = app.widgets.filter { it.labelLower.contains(normalizedQuery) }
            if (matches.isEmpty()) return@mapNotNull null
            widgetMatchKeys += app.key
            app.copy(widgets = matches)
        }
    return WidgetPickerSearch(filtered, widgetMatchKeys)
}

/** A row's preview, loaded and scaled to the row off the main thread. */
private data class WidgetPickerPreview(
    val image: ImageBitmap?,
    val icon: ImageBitmap?,
) {
    val byteCount: Int
        get() = (image?.let { it.width * it.height * 4 } ?: 0) + (icon?.let { it.width * it.height * 4 } ?: 0)
}

/**
 * Previews decoded while the picker is open, bounded by bytes, so scrolling back through an app
 * with hundreds of widgets doesn't decode each preview again. Lives only as long as the sheet.
 */
private class WidgetPickerPreviewCache {
    private val cache =
        object : LruCache<String, WidgetPickerPreview>(MAX_CACHED_PREVIEW_BYTES) {
            override fun sizeOf(key: String, value: WidgetPickerPreview): Int = value.byteCount.coerceAtLeast(1)
        }

    fun get(key: String): WidgetPickerPreview? = cache.get(key)

    fun put(key: String, preview: WidgetPickerPreview) {
        cache.put(key, preview)
    }

    fun clear() = cache.evictAll()
}

private suspend fun loadWidgetPickerCatalog(
    appWidgetManager: AppWidgetManager,
    packageManager: PackageManager,
): List<WidgetPickerApp> =
    withContext(widgetPickerMetadataDispatcher) {
        val grouped =
            appWidgetManager.installedProviders
                .groupBy { it.provider.packageName to UserHandleUtils.getIdentifier(it.profile) }
        coroutineScope {
            grouped.entries
                .map { (appKey, providers) ->
                    async {
                        coroutineContext.ensureActive()
                        val (packageName, profileId) = appKey
                        val appInfo =
                            runCatching { packageManager.getApplicationInfo(packageName, 0) }
                                .getOrNull()
                        val appLabel =
                            appInfo?.let { packageManager.getApplicationLabel(it).toString() }
                                ?: packageName
                        WidgetPickerApp(
                            packageName = packageName,
                            profileId = profileId,
                            profile = providers.first().profile,
                            appLabel = appLabel,
                            appLabelLower = appLabel.lowercase(),
                            widgets =
                                providers
                                    .map { provider ->
                                        val label =
                                            runCatching { provider.loadLabel(packageManager) }
                                                .getOrNull()
                                                .orEmpty()
                                        WidgetPickerProvider(
                                            info = provider,
                                            label = label,
                                            labelLower = label.lowercase(),
                                        )
                                    }.sortedBy { it.labelLower },
                        )
                    }
                }.awaitAll()
                .sortedBy { it.appLabelLower }
        }
    }

@Composable
internal fun WidgetPickerSheet(
    appWidgetManager: AppWidgetManager,
    showQuickNote: Boolean,
    onDismiss: () -> Unit,
    onAddQuickNote: () -> Unit,
    onSelectWidget: (AppWidgetProviderInfo) -> Unit,
    /** When set, the picker adds to a widget stack and lists only widgets that fit its size. */
    stackFit: WidgetStackFit? = null,
) {
    val context = LocalContext.current
    val packageManager = context.packageManager
    val density = LocalDensity.current
    val appIconSizePx = with(density) { DesignTokens.Spacing40.roundToPx() }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue("")) }
    val initialCatalog = remember { WidgetPickerCatalogCache.getCatalog() }
    val initialApps =
        remember(initialCatalog, stackFit, density) {
            initialCatalog?.let { applyStackFit(it, stackFit, density) }
        }
    val apps by produceState(initialValue = initialApps, appWidgetManager, packageManager, stackFit) {
        val cached = WidgetPickerCatalogCache.getCatalog()
        if (cached != null) {
            value = applyStackFit(cached, stackFit, density)
            return@produceState
        }
        val loaded = loadWidgetPickerCatalog(appWidgetManager, packageManager)
        WidgetPickerCatalogCache.putCatalog(loaded)
        value = applyStackFit(loaded, stackFit, density)
    }
    val search = remember(apps, query.text) { filterWidgetPickerApps(apps.orEmpty(), query.text) }
    // Quick Search's own widgets lead the list, set apart from other apps by a divider.
    val (ownApps, otherApps) =
        remember(search) {
            search.apps.partition { it.packageName == context.packageName && it.profile == Process.myUserHandle() }
        }
    var expandedApps by rememberSaveable { mutableStateOf(setOf<String>()) }
    val previewCache = remember { WidgetPickerPreviewCache() }
    DisposableEffect(previewCache) { onDispose { previewCache.clear() } }
    AppPickerDrawer(
        title = stringResource(if (stackFit != null) R.string.widget_add_to_stack else R.string.widgets_picker_title),
        onDismiss = onDismiss,
        search = AppPickerDrawerSearch(
            query = query,
            onQueryChange = { query = it },
            placeholder = stringResource(R.string.common_search),
        ),
        header =
            if (stackFit != null) {
                {
                    Text(
                        text = stringResource(R.string.widget_stack_picker_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                null
            },
    ) {
        if (apps == null) {
            WidgetPickerLoading()
        } else {
            // An app's widgets are their own lazy items, so expanding an app with hundreds of
            // widgets only composes (and loads previews for) the rows on screen.
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                fun appItems(app: WidgetPickerApp, isFirst: Boolean) {
                    // Apps found by a widget name open on their matches; a tap still collapses them.
                    val isExpanded = (app.key in expandedApps) != (app.key in search.widgetMatchKeys)
                    item(key = "app:${app.key}", contentType = "app") {
                        WidgetPickerAppHeader(
                            app = app,
                            appIconSizePx = appIconSizePx,
                            isExpanded = isExpanded,
                            onToggleExpanded = {
                                expandedApps = if (app.key in expandedApps) expandedApps - app.key else expandedApps + app.key
                            },
                            modifier =
                                Modifier
                                    .animateItem()
                                    .padding(top = if (isFirst) 0.dp else DesignTokens.SpacingMedium),
                        )
                    }
                    if (isExpanded) {
                        itemsIndexed(
                            app.widgets,
                            key = { _, widget -> "widget:${app.key}:${widget.info.provider.flattenToShortString()}" },
                            contentType = { _, _ -> "widget" },
                        ) { index, widget ->
                            SegmentedTile(
                                index = index + 1,
                                count = app.widgets.size + 1,
                                onClick = { onSelectWidget(widget.info) },
                                containerColor = widgetPickerTileColor(),
                                modifier = Modifier.animateItem().padding(top = DesignTokens.SegmentedListGap),
                            ) {
                                WidgetPickerRow(
                                    pickerProvider = widget,
                                    previewCache = previewCache,
                                    onClick = { onSelectWidget(widget.info) },
                                )
                            }
                        }
                    }
                }
                ownApps.forEachIndexed { index, app -> appItems(app, isFirst = index == 0) }
                if (showQuickNote) {
                    item(key = "quick_note", contentType = "quick_note") {
                        QuickNotePickerRow(
                            onClick = onAddQuickNote,
                            modifier =
                                Modifier
                                    .animateItem()
                                    .padding(top = if (ownApps.isEmpty()) 0.dp else DesignTokens.SpacingMedium),
                        )
                    }
                }
                val hasOwnItems = ownApps.isNotEmpty() || showQuickNote
                if (hasOwnItems && otherApps.isNotEmpty()) {
                    item(key = "own_divider", contentType = "divider") {
                        // The next tile adds its own top gap, so the space above and below matches.
                        Box(
                            Modifier.animateItem().fillMaxWidth()
                                .padding(top = DesignTokens.SpacingXLarge, bottom = DesignTokens.SpacingSmall),
                            contentAlignment = Alignment.Center,
                        ) { HorizontalDivider(Modifier.fillMaxWidth(0.65f), color = AppColors.SettingsDivider) }
                    }
                }
                otherApps.forEachIndexed { index, app -> appItems(app, isFirst = index == 0 && !hasOwnItems) }
                if (search.apps.isEmpty() && !showQuickNote) {
                    item {
                        AppPickerDrawerMessage(
                            text =
                                stringResource(
                                    if (stackFit != null && query.text.isBlank()) {
                                        R.string.widget_stack_picker_empty
                                    } else {
                                        R.string.widgets_picker_empty
                                    },
                                ),
                        )
                    }
                }
            }
        }
    }
}

/** Fills the drawer's list area so the indicator sits in its center. */
@Composable
private fun WidgetPickerLoading() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        AppLoadingIndicator()
    }
}

@Composable
private fun QuickNotePickerRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SegmentedTile(
        index = 0,
        count = 1,
        modifier = modifier,
        onClick = onClick,
        containerColor = widgetPickerTileColor(),
    ) {
        SegmentedTileRow(
            title = stringResource(R.string.notes_quick_note_title),
            leading = { TonalIconBadge(icon = MaterialSymbols.EditNote) },
            trailing = {
                Icon(imageVector = MaterialSymbols.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            },
        )
    }
}

@Composable
private fun WidgetPickerAppHeader(
    app: WidgetPickerApp,
    appIconSizePx: Int,
    isExpanded: Boolean,
    onToggleExpanded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val iconKey = remember(app.key, appIconSizePx) { "${app.key}:$appIconSizePx" }
    val appIcon by produceState(WidgetPickerCatalogCache.getAppIcon(iconKey), iconKey) {
        if (value != null) return@produceState
        val loaded =
            withContext(Dispatchers.IO) {
                val pm = context.packageManager
                val rawIcon =
                    runCatching { pm.getApplicationIcon(app.packageName) }.getOrNull()
                        ?: return@withContext null
                // Badging makes a cloned/profile-specific app visibly distinct even when Android
                // gives both copies the same app label and package name.
                val badged =
                    if (app.profile != Process.myUserHandle()) {
                        runCatching { pm.getUserBadgedIcon(rawIcon, app.profile) }.getOrDefault(rawIcon)
                    } else {
                        rawIcon
                    }
                rasterize(badged, appIconSizePx, appIconSizePx)
            }
        if (loaded != null) {
            WidgetPickerCatalogCache.putAppIcon(iconKey, loaded)
            value = loaded
        }
    }
    val chevronRotationState =
        animateFloatAsState(
            targetValue = if (isExpanded) 180f else 0f,
            animationSpec = AppMotion.defaultSpatial(),
            label = "widgetPickerChevronRotation",
        )
    SegmentedTile(
        index = 0,
        count = if (isExpanded) app.widgets.size + 1 else 1,
        onClick = onToggleExpanded,
        containerColor = widgetPickerTileColor(),
        modifier = modifier,
    ) {
        SegmentedTileRow(
            title = app.appLabel,
            description = stringResource(R.string.widgets_picker_widget_count, app.widgets.size),
            leading = {
                BitmapImage(
                    bitmap = appIcon,
                    contentDescription = null,
                    modifier = Modifier.size(DesignTokens.Spacing40).clip(AppShapes.full),
                )
            },
            trailing = {
                Icon(
                    imageVector = MaterialSymbols.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.graphicsLayer { rotationZ = chevronRotationState.value },
                )
            },
        )
    }
}

@Composable
private fun WidgetPickerRow(
    pickerProvider: WidgetPickerProvider,
    previewCache: WidgetPickerPreviewCache,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val provider = pickerProvider.info
    val context = LocalContext.current
    val density = LocalDensity.current
    val densityDpi = context.resources.displayMetrics.densityDpi
    // Previews are decoded and scaled to the stage off the main thread; the stage keeps its fixed
    // height while one loads, so rows do not shift.
    val stageWidthPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
    val stageHeightPx = with(density) { WidgetPickerStageHeight.roundToPx() }
    val iconSizePx = with(density) { WidgetPickerIconSize.roundToPx() }
    val previewKey =
        remember(provider, stageWidthPx, stageHeightPx, iconSizePx) {
            "${provider.provider.flattenToShortString()}:${UserHandleUtils.getIdentifier(provider.profile)}:" +
                "$stageWidthPx:$stageHeightPx:$iconSizePx"
        }
    val preview by produceState(previewCache.get(previewKey), previewKey) {
        if (value != null) return@produceState
        value =
            withContext(Dispatchers.IO) {
                val previewImage =
                    if (provider.previewImage != 0) {
                        listOf(densityDpi, DisplayMetrics.DENSITY_DEVICE_STABLE, DisplayMetrics.DENSITY_DEFAULT)
                            .distinct()
                            .firstNotNullOfOrNull { d -> runCatching { provider.loadPreviewImage(context, d) }.getOrNull() }
                            ?.let { rasterize(it, stageWidthPx, stageHeightPx) }
                    } else {
                        null
                    }
                // Only decode the fallback icon when there is no preview image to display.
                val icon =
                    if (previewImage == null) {
                        runCatching { provider.loadIcon(context, densityDpi) }
                            .getOrNull()
                            ?.let { rasterize(it, iconSizePx, iconSizePx) }
                    } else {
                        null
                    }
                WidgetPickerPreview(image = previewImage, icon = icon)
                    .also { previewCache.put(previewKey, it) }
            }
    }
    val previewLayoutRes = remember(provider) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) provider.previewLayout else 0
    }
    val previewImage = preview?.image
    val widgetIcon = preview?.icon
    val minWidth = with(density) { provider.minWidth.toDp() }
    val minHeight = with(density) { provider.minHeight.toDp() }
    val initialGridSize =
        remember(provider, minWidth, minHeight) {
            computeInitialSpan(
                targetCellWidth =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) provider.targetCellWidth else 0,
                targetCellHeight =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) provider.targetCellHeight else 0,
                minWidthDp = minWidth.value,
                minHeightDp = minHeight.value,
                // Mirrors panel sizing used in WidgetsPanelScreen.
                cellWidthDp = 80f,
                rowHeightDp = WIDGET_PANEL_GRID_ROW_HEIGHT_DP,
                gapDp = WIDGET_PANEL_GRID_GAP_DP,
            )
        }

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(DesignTokens.SpacingSmall),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().height(WidgetPickerStageHeight),
            contentAlignment = Alignment.Center,
        ) {
            when {
                preview == null -> Unit
                previewImage != null -> {
                    BitmapImage(
                        bitmap = previewImage,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize().padding(DesignTokens.SpacingLarge),
                    )
                }
                previewLayoutRes != 0 -> {
                    WidgetRemoteViewsPreview(
                        packageName = provider.provider.packageName,
                        layoutRes = previewLayoutRes,
                        fallbackIcon = widgetIcon,
                        modifier = Modifier.fillMaxSize().padding(DesignTokens.SpacingLarge),
                    )
                }
                widgetIcon != null -> {
                    BitmapImage(
                        bitmap = widgetIcon,
                        contentDescription = null,
                        modifier = Modifier.size(WidgetPickerIconSize),
                    )
                }
                else -> {
                    Text(
                        text = stringResource(R.string.widgets_picker_preview_unavailable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(DesignTokens.SpacingSmall),
                    )
                }
            }
        }
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = DesignTokens.SpacingSmall, bottom = DesignTokens.SpacingXSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
            ) {
                Text(
                    text = pickerProvider.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(
                        R.string.widgets_picker_widget_grid_size,
                        initialGridSize.first,
                        initialGridSize.second,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AppButton(onClick = onClick, icon = MaterialSymbols.Add) {
                Text(text = stringResource(R.string.common_action_add))
            }
        }
    }
}

@Composable
private fun WidgetRemoteViewsPreview(
    packageName: String,
    layoutRes: Int,
    fallbackIcon: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val inflatedState by produceState<Pair<Boolean, View?>>(
        initialValue = false to null,
        context,
        packageName,
        layoutRes,
    ) {
        fun inflate(): View? =
            runCatching { RemoteViews(packageName, layoutRes).apply(context, FrameLayout(context)) }.getOrNull()
        // Retry on the main thread when background inflation fails.
        value = true to (withContext(widgetPreviewInflationDispatcher) { inflate() } ?: inflate())
    }
    if (!inflatedState.first) {
        Box(modifier = modifier)
        return
    }
    val inflated = inflatedState.second
    if (inflated != null) {
        key(inflated) {
            AndroidView(
                modifier = modifier,
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        layoutParams =
                            ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        (inflated.parent as? ViewGroup)?.removeView(inflated)
                        addView(
                            inflated,
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT,
                            ),
                        )
                    }
                },
                onRelease = { container -> container.removeAllViews() },
            )
        }
    } else if (fallbackIcon != null) {
        BitmapImage(
            bitmap = fallbackIcon,
            contentDescription = null,
            modifier = modifier,
        )
    } else {
        Box(modifier = modifier)
    }
}

@Composable
private fun BitmapImage(
    bitmap: ImageBitmap?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    if (bitmap == null) {
        Box(
            modifier = modifier.background(AppColors.AccentTintFaint),
        )
    } else {
        val painter = remember(bitmap) { BitmapPainter(bitmap) }
        Image(
            painter = painter,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = ContentScale.Fit,
        )
    }
}

/**
 * Draws [drawable] into a bitmap no larger than it is shown ([maxWidthPx] by [maxHeightPx]), and
 * never past the overall preview limits, so the picker holds pixels it draws rather than full-size
 * previews. Returns null if the drawable cannot be drawn.
 */
internal fun rasterize(
    drawable: Drawable,
    maxWidthPx: Int,
    maxHeightPx: Int,
): ImageBitmap? {
    val sourceWidth = drawable.intrinsicWidth.takeIf { it > 0 } ?: WIDGET_PREVIEW_FALLBACK_SIZE_PX
    val sourceHeight = drawable.intrinsicHeight.takeIf { it > 0 } ?: WIDGET_PREVIEW_FALLBACK_SIZE_PX
    val maxWidth = maxWidthPx.coerceIn(1, MAX_WIDGET_PREVIEW_DIMENSION_PX).toFloat()
    val maxHeight = maxHeightPx.coerceIn(1, MAX_WIDGET_PREVIEW_DIMENSION_PX).toFloat()
    val scale =
        minOf(
            1f,
            maxWidth / sourceWidth,
            maxHeight / sourceHeight,
            kotlin.math.sqrt(
                MAX_WIDGET_PREVIEW_PIXELS.toFloat() / (sourceWidth.toFloat() * sourceHeight.toFloat()),
            ).coerceAtMost(1f),
        )
    val width = (sourceWidth * scale).toInt().coerceAtLeast(1)
    val height = (sourceHeight * scale).toInt().coerceAtLeast(1)
    return runCatching { drawable.toBitmap(width = width, height = height).asImageBitmap() }.getOrNull()
}
