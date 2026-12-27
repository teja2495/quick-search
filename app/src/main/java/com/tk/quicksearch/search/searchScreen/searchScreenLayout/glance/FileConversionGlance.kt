package com.tk.quicksearch.search.searchScreen.searchScreenLayout.glance

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.tk.quicksearch.R
import com.tk.quicksearch.search.fileConversion.ConversionOutputActions
import com.tk.quicksearch.search.fileConversion.FileConversionPopup
import com.tk.quicksearch.search.fileConversion.FileConversionJob
import com.tk.quicksearch.search.fileConversion.FileConversionManager
import com.tk.quicksearch.search.fileConversion.FileConversionNotifications
import com.tk.quicksearch.search.fileConversion.FileConversionState
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import java.text.NumberFormat

/**
 * File conversions in progress, and finished ones until they are opened or dismissed. They come
 * from the converter itself, so they show whether or not ongoing notifications are on, and without
 * notification access.
 */
@Composable
internal fun rememberFileConversionGlance(enabled: Boolean): List<FileConversionJob> {
    val jobs by FileConversionManager.jobs.collectAsState()
    return if (enabled) jobs else emptyList()
}

/** Tapping opens the progress popup, which can stop the conversion, or the finished file. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FileConversionRow(job: FileConversionJob) {
    val context = LocalContext.current
    var showPopup by remember { mutableStateOf(false) }
    val state = job.state
    val percent = (state as? FileConversionState.Running)?.percent
    val dismiss = {
        FileConversionNotifications.cancelResult(context, job.id)
        FileConversionManager.dismiss(job.id)
    }
    GlanceStatusRow(
        icon = {
            Icon(
                imageVector = if (job.reduction == null) MaterialSymbols.SwapHoriz else MaterialSymbols.Compress,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = (state as? FileConversionState.Done)?.output?.displayName ?: job.source.displayName,
        subtitle =
            when (state) {
                is FileConversionState.Running -> stringResource(job.runningTextRes, job.format.label)
                FileConversionState.Queued -> stringResource(R.string.file_conversion_waiting)
                is FileConversionState.Done -> stringResource(R.string.settings_features_saved_to_downloads)
                FileConversionState.Failed -> stringResource(job.failedTextRes)
                FileConversionState.Interrupted -> stringResource(job.interruptedTextRes)
            },
        pillText =
            if (state is FileConversionState.Done) {
                stringResource(R.string.reminder_status_done)
            } else {
                percent?.let { remember(it) { NumberFormat.getPercentInstance().format(it / 100.0) } }
            },
        pillWidthText = percent?.let { remember { NumberFormat.getPercentInstance().format(1.0) } },
        onClick =
            when (state) {
                is FileConversionState.Done -> {
                    {
                        ConversionOutputActions.open(context, state.output)
                        dismiss()
                    }
                }
                FileConversionState.Failed, FileConversionState.Interrupted -> null
                else -> {
                    { showPopup = true }
                }
            },
        onDismiss = if (job.isActive) null else dismiss,
        belowText = {
            if (percent == null || percent / 100f < MIN_VISIBLE_PROGRESS) return@GlanceStatusRow
            LinearWavyProgressIndicator(
                progress = { percent / 100f },
                modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.SpacingXSmall, end = DesignTokens.SpacingXSmall),
            )
        },
        footer =
            if (state is FileConversionState.Interrupted) {
                {
                    GlanceActionChip(
                        label = stringResource(job.restartTextRes),
                        onClick = { FileConversionManager.restart(context, job.id) },
                    )
                }
            } else {
                null
            },
    )
    if (showPopup) FileConversionPopup(file = job.source, onDismiss = { showPopup = false })
}
