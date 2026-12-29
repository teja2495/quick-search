package com.tk.quicksearch.search.apps

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.util.lerp
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.AppInfo
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.shared.util.hapticConfirm
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Categories collapsed in All Apps. Lasts as long as the app's process, so it survives closing and
 * reopening the drawer, and is deliberately never stored.
 */
internal object CollapsedAppCategories {
    private var collapsed by mutableStateOf(emptySet<AppCategory>())

    operator fun contains(category: AppCategory): Boolean = category in collapsed

    fun toggle(category: AppCategory) {
        collapsed = if (category in collapsed) collapsed - category else collapsed + category
    }
}

/** One category of the All Apps grid and its expand animation. */
@Stable
internal class AppCategorySection(
    val category: AppCategory,
    val apps: List<AppInfo>,
    val columns: Int,
    val canCollapse: Boolean,
    private val metrics: AppCategorySectionMetrics,
    private val windowHeight: Int,
    private val animatedProgress: State<Float>,
    private val tileHeight: AppTileHeight,
) {
    private val rowCount = (apps.size + columns - 1) / columns

    /** 0 collapsed, 1 expanded. */
    val progress: Float
        get() = if (canCollapse) animatedProgress.value else 1f

    val layout: AppCategorySectionLayout
        get() {
            val progress = progress
            val rowHeight = tileHeight.value
            // A long category only animates the rows that can be on screen; those past them would
            // otherwise eat most of the animation and all be composed during it.
            val rowsOnScreen = ceil(windowHeight / rowHeight).toInt()
            val rows = if (progress < 1f) rowCount.coerceAtMost(rowsOnScreen) else rowCount
            return AppCategorySectionLayout(progress, rows, rowHeight, metrics)
        }

    /** Apps in the rows the app area has reached. */
    val visibleAppCount by derivedStateOf { (layout.visibleRowCount * columns).coerceAtMost(apps.size) }

    fun onTileMeasured(height: Int) = tileHeight.onMeasured(height)
}

/** Height of the grid's app tiles, which are all alike; [estimate] until one has been measured. */
@Stable
internal class AppTileHeight(private val estimate: Float) {
    private var measured by mutableFloatStateOf(0f)

    val value: Float
        get() = if (measured > 0f) measured else estimate

    fun onMeasured(height: Int) {
        if (height > measured) measured = height.toFloat()
    }
}

/** The sections of [appsByCategory]; [forceExpanded] shows every app, such as while searching. */
@Composable
internal fun rememberAppCategorySections(
    appsByCategory: List<Pair<AppCategory, List<AppInfo>>>?,
    columns: Int,
    appIconSizeStep: Int,
    forceExpanded: Boolean,
): List<AppCategorySection>? {
    val density = LocalDensity.current
    val metrics = remember(density) { AppCategorySectionMetrics.from(density) }
    val tileHeight =
        remember(density, appIconSizeStep, columns) { AppTileHeight(with(density) { EstimatedTileHeight.toPx() }) }
    val windowHeight = LocalWindowInfo.current.containerSize.height
    return appsByCategory?.map { (category, apps) ->
        key(category) {
            val progress =
                animateFloatAsState(
                    targetValue = if (category in CollapsedAppCategories) 0f else 1f,
                    animationSpec = AppMotion.containerTransform(),
                    label = "appCategoryExpand",
                )
            remember(apps, columns, forceExpanded, metrics, windowHeight, tileHeight) {
                AppCategorySection(
                    category = category,
                    apps = apps,
                    columns = columns,
                    canCollapse = !forceExpanded,
                    metrics = metrics,
                    windowHeight = windowHeight,
                    animatedProgress = progress,
                    tileHeight = tileHeight,
                )
            }
        }
    }
}

/**
 * Categories under collapsible headings. Every app stays its own grid item, which dragging apps onto
 * each other relies on, so a section animates by resizing its rows. [itemMotion] is applied to every
 * item.
 */
internal fun LazyGridScope.appCategorySections(
    sections: List<AppCategorySection>,
    itemMotion: @Composable LazyGridItemScope.() -> Modifier,
    appTile: @Composable LazyGridItemScope.(AppInfo) -> Unit,
) {
    sections.forEach { section ->
        item(
            key = section.category.name,
            span = { GridItemSpan(maxLineSpan) },
            contentType = "categoryHeading",
        ) {
            AppCategoryHeading(section, itemMotion())
        }
        items(
            count = section.visibleAppCount,
            key = { index -> section.apps[index].launchCountKey() },
        ) { index ->
            Box(modifier = itemMotion().appCategoryTile(section, index)) { appTile(section.apps[index]) }
        }
        item(
            key = "${section.category.name}:end",
            span = { GridItemSpan(maxLineSpan) },
            contentType = "categoryFooter",
        ) {
            Spacer(
                modifier =
                    itemMotion()
                        .fillMaxWidth()
                        .layout { measurable, constraints ->
                            val height = section.layout.footerHeight.roundToInt().coerceAtLeast(0)
                            val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
                            layout(placeable.width, height) { placeable.place(0, 0) }
                        },
            )
        }
    }
}

/** A category's name, which collapses or expands it. Collapsed, it sits in a card of its own. */
@Composable
private fun AppCategoryHeading(
    section: AppCategorySection,
    modifier: Modifier,
) {
    val view = LocalView.current
    val cardColor = AppColors.DrawerTileBackground
    val isExpanded = !section.canCollapse || section.category !in CollapsedAppCategories
    val toggleModifier =
        if (section.canCollapse) {
            Modifier.clickable(
                role = Role.Button,
                onClickLabel = stringResource(if (isExpanded) R.string.desc_collapse else R.string.desc_expand),
            ) {
                hapticConfirm(view)()
                CollapsedAppCategories.toggle(section.category)
            }
        } else {
            Modifier
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val height = section.layout.headingHeight.roundToInt()
                    val heading = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
                    layout(heading.width, heading.height) { heading.place(0, 0) }
                }.clip(AppShapes.largeIncreased)
                .drawBehind { drawRect(cardColor, alpha = headingCardAlpha(section.progress)) }
                .then(toggleModifier)
                .layout { measurable, constraints ->
                    val inset = lerp(DesignTokens.SpacingLarge.toPx(), DesignTokens.SpacingSmall.toPx(), section.progress).roundToInt()
                    val placeable = measurable.measure(constraints.offset(horizontal = -inset * 2))
                    layout(placeable.width + inset * 2, placeable.height) { placeable.placeRelative(inset, 0) }
                },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(section.category.nameRes),
            style = MaterialTheme.typography.titleSmall,
            color = AppColors.Accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (section.canCollapse) {
            Icon(
                imageVector = MaterialSymbols.ExpandMore,
                contentDescription = null,
                tint = AppColors.Accent,
                modifier = Modifier.size(DesignTokens.IconSizeSmall).graphicsLayer { rotationZ = section.progress * 180f },
            )
        }
    }
}

/** Reveals an app's tile as its section expands, fading in like Home's sections. */
private fun Modifier.appCategoryTile(
    section: AppCategorySection,
    index: Int,
): Modifier {
    val row = index / section.columns
    return this
        .drawWithContent {
            if (section.progress >= 1f) {
                drawContent()
            } else {
                val layout = section.layout
                val top = layout.rowTop(row)
                val revealBottom = layout.contentBottom - top
                // The heading has no background while the apps show, so keep them from sliding under it.
                val revealTop = (layout.headingHeight - top).coerceAtMost(revealBottom)
                clipRect(top = revealTop, bottom = revealBottom) { this@drawWithContent.drawContent() }
            }
        }.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            section.onTileMeasured(placeable.height)
            val height =
                if (section.progress >= 1f) placeable.height else section.layout.revealedRowHeight(row).roundToInt()
            layout(placeable.width, height) { placeable.place(0, 0) }
        }.graphicsLayer {
            val progress = section.progress
            if (progress < 1f) {
                alpha = contentAlpha(progress)
                translationY = section.layout.contentOffset
            }
        }
}

/** Tile height the first expand starts from when every category is collapsed. */
private val EstimatedTileHeight = 88.dp

/** The apps stay hidden until the heading has moved above the first row, as in Home's sections. */
private fun contentAlpha(progress: Float): Float =
    ((progress - ContentFadeStart) / (ContentFadeEnd - ContentFadeStart)).coerceIn(0f, 1f)

/** A collapsed heading's card appears only once the apps are gone, so it never shows behind them. */
private fun headingCardAlpha(progress: Float): Float = (1f - progress / ContentFadeStart).coerceIn(0f, 1f)

private const val ContentFadeStart = 0.4f
private const val ContentFadeEnd = 0.95f
