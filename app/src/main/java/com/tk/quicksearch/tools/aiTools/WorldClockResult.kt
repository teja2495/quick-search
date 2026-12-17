package com.tk.quicksearch.tools.aiTools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.core.WorldClockState
import com.tk.quicksearch.search.core.WorldClockStatus
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.tools.quickAnswer.InformationCardLoadingAnimation
import com.tk.quicksearch.tools.quickAnswer.GeminiResultCard
import com.tk.quicksearch.tools.quickAnswer.ToolAttribution
import com.tk.quicksearch.widgets.worldClockWidget.WorldClockFormats
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.delay

@Composable
fun WorldClockResult(
        worldClockState: WorldClockState,
        showWallpaperBackground: Boolean = false,
) {
    if (worldClockState.status == WorldClockStatus.Idle) return

    val context = LocalContext.current
    val zone = remember(worldClockState.zoneId) { worldClockState.zoneId?.let { ZoneId.of(it) } }
    val timeFormatter =
            remember(context) {
                DateTimeFormatter.ofPattern(WorldClockFormats.timePattern(WorldClockFormats.is24Hour(context)))
            }
    val dateFormatter = remember { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(zone) {
        if (zone == null) return@LaunchedEffect
        while (true) {
            nowMillis = System.currentTimeMillis()
            delay(60_000L - nowMillis % 60_000L)
        }
    }
    val localNow = zone?.let { Instant.ofEpochMilli(nowMillis).atZone(it) }
    val timeText = localNow?.format(timeFormatter)
    val dateText = localNow?.format(dateFormatter)
    val isSuccess = worldClockState.status == WorldClockStatus.Success && timeText != null

    GeminiResultCard(
            showWallpaperBackground = showWallpaperBackground,
            showAttribution = false,
            usedModelId = null,
            copyText = timeText.takeIf { isSuccess },
            toolAttribution =
                    ToolAttribution(MaterialSymbols.AccessTime, R.string.world_clock_toggle_title)
                            .takeIf { isSuccess },
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                    modifier = Modifier.fillMaxWidth().padding(DesignTokens.SpacingLarge),
                    verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall),
            ) {
                when (worldClockState.status) {
                    WorldClockStatus.Loading -> {
                        InformationCardLoadingAnimation()
                    }
                    WorldClockStatus.Success -> {
                        val line1 = timeText.orEmpty()
                        val placeLabel = worldClockState.placeText?.trim().orEmpty()
                        val timeZoneLabel = worldClockState.timeZoneText?.trim().orEmpty()
                        Column(
                                modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                    text = line1,
                                    style = MaterialTheme.typography.displaySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                            )
                            dateText?.takeIf { it.isNotBlank() }?.let { source ->
                                Text(
                                        text = source,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (placeLabel.isNotBlank() || timeZoneLabel.isNotBlank()) {
                                Column(
                                        modifier =
                                                Modifier.padding(top = DesignTokens.SpacingSmall)
                                                        .fillMaxWidth(),
                                        verticalArrangement =
                                                Arrangement.spacedBy(DesignTokens.SpacingXSmall),
                                ) {
                                    placeLabel.takeIf { it.isNotBlank() }?.let { place ->
                                        Text(
                                                text = place,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    timeZoneLabel.takeIf { it.isNotBlank() }?.let { timezone ->
                                        Text(
                                                text = timezone,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    WorldClockStatus.Error -> {
                        Text(
                                text = worldClockState.errorMessage
                                        ?: stringResource(R.string.quick_answer_error_generic),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                        )
                    }
                    WorldClockStatus.Idle -> {}
                }
            }
        }
    }
}
