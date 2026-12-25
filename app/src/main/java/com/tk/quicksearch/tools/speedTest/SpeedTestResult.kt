package com.tk.quicksearch.tools.speedTest

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.tk.quicksearch.R
import com.tk.quicksearch.shared.ui.components.AppTextButton
import com.tk.quicksearch.shared.ui.components.TonalButton
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import com.tk.quicksearch.tools.quickAnswer.GeminiResultCard
import java.text.NumberFormat
import java.util.Locale

private const val M_LAB_PRIVACY_URL = "https://www.measurementlab.net/privacy/"

/** Speeds below this show a decimal, where it still tells connections apart. */
private const val WHOLE_NUMBER_MBPS = 100.0
private const val PLACEHOLDER = "–"

@Composable
fun SpeedTestResult(
    speedTestState: SpeedTestState,
    showWallpaperBackground: Boolean = false,
) {
    if (speedTestState.status == SpeedTestStatus.Idle) return
    val actions = LocalSpeedTestActions.current
    val uriHandler = LocalUriHandler.current
    val openPrivacyPolicy: () -> Unit = { runCatching { uriHandler.openUri(M_LAB_PRIVACY_URL) } }
    val showsConsent = speedTestState.status == SpeedTestStatus.NeedsConsent

    GeminiResultCard(
        showWallpaperBackground = showWallpaperBackground,
        showAttribution = false,
        usedModelId = null,
        footerText = if (showsConsent) null else stringResource(R.string.speed_test_attribution),
        onFooterClick = if (showsConsent) null else openPrivacyPolicy,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(DesignTokens.SpacingLarge),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
        ) {
            when (speedTestState.status) {
                SpeedTestStatus.NeedsConsent -> ConsentNotice(actions.acceptConsent, openPrivacyPolicy)
                SpeedTestStatus.Running -> {
                    Speeds(speedTestState.measurement, speedTestState.phase)
                    TestProgress(speedTestState.progress)
                }
                SpeedTestStatus.Success -> {
                    Speeds(speedTestState.measurement, activePhase = null)
                    ConnectionDetails(speedTestState.measurement)
                    TonalButton(
                        text = stringResource(R.string.speed_test_again),
                        onClick = actions.start,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        icon = MaterialSymbols.Refresh,
                    )
                }
                SpeedTestStatus.Error -> TestError(speedTestState.error, actions.start)
                SpeedTestStatus.Idle -> Unit
            }
        }
    }
}

/** M-Lab requires informed consent: it publishes every test together with the IP address. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConsentNotice(onAccept: () -> Unit, onOpenPrivacyPolicy: () -> Unit) {
    Text(
        text = stringResource(R.string.speed_test_consent),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
    )
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall, Alignment.End),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        AppTextButton(onClick = onOpenPrivacyPolicy) {
            Text(stringResource(R.string.speed_test_privacy_policy))
        }
        TonalButton(text = stringResource(R.string.speed_test_start), onClick = onAccept)
    }
}

@Composable
private fun Speeds(measurement: SpeedTestMeasurement, activePhase: SpeedTestPhase?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
    ) {
        Speed(
            label = stringResource(R.string.speed_test_download),
            icon = MaterialSymbols.ArrowDownward,
            mbps = measurement.downloadMbps,
            isActive = activePhase == SpeedTestPhase.Download,
            modifier = Modifier.weight(1f),
        )
        Speed(
            label = stringResource(R.string.speed_test_upload),
            icon = MaterialSymbols.ArrowUpward,
            mbps = measurement.uploadMbps,
            isActive = activePhase == SpeedTestPhase.Upload,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun Speed(
    label: String,
    icon: ImageVector,
    mbps: Double?,
    isActive: Boolean,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val labelColor =
        if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = modifier.semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingXSmall),
        ) {
            Icon(icon, contentDescription = null, tint = labelColor, modifier = Modifier.size(DesignTokens.ButtonIconSizeSmall))
            Text(label, style = MaterialTheme.typography.labelLarge, color = labelColor)
        }
        Text(
            text = remember(mbps, locale) { mbps?.let { formatNumber(it, locale) } ?: PLACEHOLDER },
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = stringResource(R.string.speed_test_unit),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TestProgress(progress: Float) {
    val animatedProgress by animateFloatAsState(progress, AppMotion.settle(), label = "SpeedTestProgress")
    LinearWavyProgressIndicator(progress = { animatedProgress }, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun ConnectionDetails(measurement: SpeedTestMeasurement) {
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    val lines =
        listOfNotNull(
            measurement.latencyMs?.let { stringResource(R.string.speed_test_latency, formatNumber(it, locale)) },
            measurement.serverLocation?.let { stringResource(R.string.speed_test_server, it) },
        )
    if (lines.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        lines.forEach { line ->
            Text(
                text = line,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TestError(error: SpeedTestError?, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
    ) {
        Text(
            text =
                stringResource(
                    if (error == SpeedTestError.Unavailable) {
                        R.string.speed_test_error_unavailable
                    } else {
                        R.string.speed_test_error_connection
                    },
                ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        TonalButton(
            text = stringResource(R.string.action_retry),
            onClick = onRetry,
            icon = MaterialSymbols.Refresh,
        )
    }
}

private fun formatNumber(value: Double, locale: Locale): String =
    NumberFormat
        .getNumberInstance(locale)
        .apply { maximumFractionDigits = if (value < WHOLE_NUMBER_MBPS) 1 else 0 }
        .format(value)
