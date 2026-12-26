package com.tk.quicksearch.widgets.screenTimeWidget

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.widgets.atAGlanceWidget.AtAGlanceWidgetDimens
import com.tk.quicksearch.widgets.noteWidget.NoteWidgetColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val PreviewWallpaperPadding = 16.dp
private const val PREVIEW_LOADING_APP_COUNT = 3

/** Settings-screen preview of [ScreenTimeWidget] at its default height, over the wallpaper, with today's own usage; reloads when [hasUsageAccess] changes. */
@Composable
fun ScreenTimeWidgetPreview(
    config: ScreenTimeWidgetConfig,
    hasUsageAccess: Boolean,
    wallpaperBitmap: ImageBitmap?,
) {
    val context = LocalContext.current
    val snapshot by produceState<ScreenTimeWidgetSnapshot?>(initialValue = null, hasUsageAccess) {
        value = withContext(Dispatchers.IO) { loadScreenTimeWidgetSnapshot(context) }
    }
    val style = config.style
    val colors = NoteWidgetColors.forWidget(style, isSystemDark = isSystemInDarkTheme(), context)
    // Launchers draw the widget at the system font scale only, so the preview drops the app's multiplier.
    val density = LocalDensity.current
    val widgetDensity = Density(density.density, LocalConfiguration.current.fontScale)
    val shape = RoundedCornerShape(style.borderRadiusDp.dp)

    Box(
        modifier = Modifier.fillMaxWidth().clip(AppShapes.large),
        contentAlignment = Alignment.Center,
    ) {
        // Drawn behind at the card's size, so the preview is only as tall as its content.
        wallpaperBitmap?.let { bitmap ->
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
        CompositionLocalProvider(LocalDensity provides widgetDensity) {
            BoxWithConstraints(
                modifier =
                    Modifier
                        .padding(PreviewWallpaperPadding)
                        .fillMaxWidth()
                        .height(DEFAULT_HEIGHT_DP.dp)
                        .clip(shape)
                        .background(colors.background, shape),
            ) {
                val apps = snapshot?.apps.orEmpty()
                val layout =
                    resolveScreenTimeWidgetLayout(
                        width = maxWidth,
                        height = maxHeight,
                        textScale = style.textScale * widgetDensity.fontScale,
                        // Laid out for a full list while loading, so the total doesn't move when it arrives.
                        appCount = if (snapshot == null) PREVIEW_LOADING_APP_COUNT else apps.size,
                    )
                val contentModifier = Modifier.fillMaxSize().padding(ScreenTimeWidgetDimens.CONTENT_PADDING)
                if (layout.sideBySide) {
                    Row(
                        modifier = contentModifier,
                        horizontalArrangement = Arrangement.spacedBy(ScreenTimeWidgetDimens.COLUMN_SPACING),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PreviewSummary(snapshot, layout, colors, style.textScale, Modifier.width(layout.totalWidth))
                        PreviewAppList(apps, layout, colors, style.textScale, Modifier.weight(1f))
                    }
                } else {
                    Column(
                        modifier = contentModifier,
                        verticalArrangement = Arrangement.spacedBy(layout.gap, Alignment.CenterVertically),
                    ) {
                        PreviewSummary(snapshot, layout, colors, style.textScale, Modifier.fillMaxWidth())
                        if (apps.isNotEmpty()) {
                            PreviewAppList(apps, layout, colors, style.textScale, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewSummary(
    snapshot: ScreenTimeWidgetSnapshot?,
    layout: ScreenTimeWidgetLayout,
    colors: NoteWidgetColors,
    textScale: Float,
    modifier: Modifier,
) {
    val hasUsageAccess = snapshot?.hasUsageAccess ?: true
    if (layout.inlineTotal) {
        Row(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(ScreenTimeWidgetDimens.TIME_SPACING),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PreviewTitle(colors, textScale, maxLines = 1, Modifier.weight(1f))
            PreviewTotal(snapshot, layout, colors, textScale)
        }
        return
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(AtAGlanceWidgetDimens.TEXT_SPACING)) {
        if (layout.showTitle) {
            PreviewTitle(colors, textScale, maxLines = if (layout.sideBySide || !hasUsageAccess) 2 else 1)
        }
        PreviewTotal(snapshot, layout, colors, textScale)
    }
}

@Composable
private fun PreviewTitle(
    colors: NoteWidgetColors,
    textScale: Float,
    maxLines: Int,
    modifier: Modifier = Modifier,
) {
    Text(
        text = stringResource(R.string.other_screen_time_today_title),
        style = TextStyle(color = colors.body, fontSize = AtAGlanceWidgetDimens.TITLE_FONT_SIZE * textScale),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** Today's total, or how to allow Usage Access; blank while loading. */
@Composable
private fun PreviewTotal(
    snapshot: ScreenTimeWidgetSnapshot?,
    layout: ScreenTimeWidgetLayout,
    colors: NoteWidgetColors,
    textScale: Float,
) {
    val resources = LocalContext.current.resources
    val hasUsageAccess = snapshot?.hasUsageAccess ?: true
    val total = snapshot?.total.orEmpty()
    val totalFontSize =
        remember(resources, total, layout, textScale) {
            fitTotalFontSize(resources, total, layout.maxTotalFontSize * textScale, layout.totalWidth)
        }
    Text(
        text = if (hasUsageAccess) total else stringResource(R.string.other_screen_time_allow_access),
        style =
            TextStyle(
                color = colors.title,
                fontSize = if (hasUsageAccess) totalFontSize else AtAGlanceWidgetDimens.TITLE_FONT_SIZE * textScale,
                fontWeight = FontWeight.Medium,
            ),
        maxLines = if (hasUsageAccess) 1 else 2,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun PreviewAppList(
    apps: List<ScreenTimeWidgetApp>,
    layout: ScreenTimeWidgetLayout,
    colors: NoteWidgetColors,
    textScale: Float,
    modifier: Modifier,
) {
    Column(modifier = modifier) {
        apps.take(layout.rowCount).forEach { app -> PreviewAppRow(app, layout, colors, textScale) }
    }
}

@Composable
private fun PreviewAppRow(
    app: ScreenTimeWidgetApp,
    layout: ScreenTimeWidgetLayout,
    colors: NoteWidgetColors,
    textScale: Float,
) {
    val rowStyle = layout.rowStyle
    val fontSize = rowStyle.fontSize * textScale
    val iconDescription = app.name.takeUnless { layout.showNames }
    Row(
        modifier = Modifier.fillMaxWidth().height(layout.rowHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (app.icon != null) {
            Image(
                bitmap = app.icon.asImageBitmap(),
                contentDescription = iconDescription,
                modifier = Modifier.size(rowStyle.iconSize),
            )
        } else {
            Icon(
                imageVector = MaterialSymbols.Apps,
                contentDescription = iconDescription,
                tint = colors.title,
                modifier = Modifier.size(rowStyle.iconSize),
            )
        }
        Spacer(modifier = Modifier.width(rowStyle.spacing))
        if (layout.showNames) {
            Text(
                text = app.name,
                style = TextStyle(color = colors.title, fontSize = fontSize, fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(ScreenTimeWidgetDimens.TIME_SPACING))
        }
        Text(
            text = app.duration,
            style = TextStyle(color = if (layout.showNames) colors.body else colors.title, fontSize = fontSize),
            maxLines = 1,
        )
    }
}
