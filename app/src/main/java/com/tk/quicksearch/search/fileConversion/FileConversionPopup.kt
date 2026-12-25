package com.tk.quicksearch.search.fileConversion

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import com.tk.quicksearch.R
import com.tk.quicksearch.reminders.ReminderPermissions
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.shared.ui.components.AppBottomPopup
import com.tk.quicksearch.shared.ui.components.AppLoadingIndicator
import com.tk.quicksearch.shared.ui.components.ItemMenuButtonRow
import com.tk.quicksearch.shared.ui.components.ItemMenuRow
import com.tk.quicksearch.shared.ui.components.ItemMenuTile
import com.tk.quicksearch.shared.ui.components.ItemMenuTileGrid
import com.tk.quicksearch.shared.ui.icons.MaterialSymbols
import com.tk.quicksearch.shared.ui.theme.AppColors
import com.tk.quicksearch.shared.ui.theme.AppMotion
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import java.text.NumberFormat

/**
 * Lists the formats [file] can be converted to, then the progress of the one picked. Closing the
 * popup leaves a conversion running; opening it again for the same file returns to it.
 */
@Composable
internal fun FileConversionPopup(
    file: DeviceFile,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val jobs by FileConversionManager.jobs.collectAsState()
    var jobId by remember(file.uri) {
        mutableStateOf(jobs.lastOrNull { it.source.uri == file.uri && it.isActive }?.id)
    }
    // Kept so the format list doesn't flash up between a stop and the popup closing.
    var lastJob by remember { mutableStateOf<FileConversionJob?>(null) }
    var pendingFormat by remember { mutableStateOf<ConversionFormat?>(null) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun convert(format: ConversionFormat) {
        val id = FileConversionManager.start(context, file, format)
        lastJob = FileConversionManager.jobs.value.firstOrNull { it.id == id }
        jobId = id
        // Asked for after starting, so the conversion doesn't wait on the answer.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ReminderPermissions.hasPostNotifications(context)) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val storageLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            pendingFormat?.takeIf { granted }?.let(::convert)
            pendingFormat = null
        }

    // Not while the app is in the background, where the result needs its notification.
    LifecycleStartEffect(jobId) {
        val watched = jobId
        FileConversionManager.watchedJobId = watched
        onStopOrDispose { if (FileConversionManager.watchedJobId == watched) FileConversionManager.watchedJobId = null }
    }

    val close = {
        // The popup has shown the result, so home doesn't repeat it.
        jobId?.let(FileConversionManager::dismiss)
        onDismiss()
    }
    val currentJob = jobs.firstOrNull { it.id == jobId }
    LaunchedEffect(jobId, currentJob) {
        if (currentJob != null) {
            lastJob = currentJob
        } else if (jobId != null && FileConversionManager.jobs.value.none { it.id == jobId }) {
            // Stopped, here or from the notification.
            close()
        }
    }
    val job = if (jobId == null) null else currentJob ?: lastJob
    // Sized and coloured like ItemMenuPopup, the long-press menu this opens from.
    AppBottomPopup(
        onDismiss = close,
        leadingContent = {
            Icon(
                imageVector = job?.format?.icon ?: MaterialSymbols.SwapHoriz,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        title = { ConversionTitle(file = file, job = job) },
        contentCardColor = AppColors.DialogBackground,
        contentSpacing = DesignTokens.SpacingLarge,
        bottomPadding = DesignTokens.SpacingLarge,
        contentTopPadding = 0.dp,
        contentBottomPadding = 0.dp,
        contentHorizontalPadding = 0.dp,
        animateSizeChanges = true,
    ) {
        if (job == null) {
            FormatPicker(
                file = file,
                onPick = { format ->
                    // Android 9 and older need permission to write to Downloads.
                    val needsStorage =
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                            PackageManager.PERMISSION_GRANTED
                    if (needsStorage) {
                        pendingFormat = format
                        storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else if (jobId == null) {
                        convert(format)
                    }
                },
            )
        } else {
            ConversionStatus(job = job, onClose = close)
        }
    }
}

/** What the popup is showing, with the file's name below it. */
@Composable
private fun ConversionTitle(
    file: DeviceFile,
    job: FileConversionJob?,
) {
    val state = job?.state
    Column {
        Text(
            when {
                job == null -> stringResource(R.string.file_conversion_title)
                state == FileConversionState.Queued -> stringResource(R.string.file_conversion_waiting)
                state is FileConversionState.Done -> stringResource(R.string.settings_features_saved_to_downloads)
                state == FileConversionState.Failed -> stringResource(R.string.file_conversion_failed)
                else -> stringResource(R.string.file_conversion_converting, job.format.label)
            },
        )
        Text(
            text = (state as? FileConversionState.Done)?.output?.displayName ?: file.displayName,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FormatPicker(
    file: DeviceFile,
    onPick: (ConversionFormat) -> Unit,
) {
    val context = LocalContext.current
    val targets = remember(file) { FileConversionPolicy.targets(file) }
    // Null while checking which audio and video formats this phone can read.
    val supported by
        produceState(targets.takeIf { formats -> formats.none { it.isMedia } }, file) {
            if (value == null) value = MediaConverter.supportedTargets(context, file.uri, targets)
        }
    val isPdf = remember(file) { FileConversionPolicy.sourceKind(file) == ConversionSourceKind.PDF }
    val formats = supported
    when {
        formats == null -> AppLoadingIndicator()
        formats.isEmpty() ->
            Text(text = stringResource(R.string.file_conversion_unsupported), modifier = Modifier.fillMaxWidth())
        else ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
            ) {
                ItemMenuTileGrid(
                    formats.map { format ->
                        ItemMenuTile(
                            label = format.label,
                            icon = { Icon(imageVector = format.icon, contentDescription = null) },
                            onClick = { onPick(format) },
                        )
                    },
                )
                if (isPdf) {
                    Text(
                        text = stringResource(R.string.file_conversion_image_per_page),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
    }
}

private val ConversionFormat.icon: ImageVector
    get() =
        when (this) {
            ConversionFormat.PDF -> MaterialSymbols.Description
            ConversionFormat.JPG, ConversionFormat.PNG, ConversionFormat.WEBP -> MaterialSymbols.Image
            ConversionFormat.MP4 -> MaterialSymbols.VideoLibrary
            ConversionFormat.M4A, ConversionFormat.WAV -> MaterialSymbols.AudioFile
        }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConversionStatus(
    job: FileConversionJob,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val state = job.state
    if (job.isActive) {
        val percent = (state as? FileConversionState.Running)?.percent ?: 0
        val progress by
            animateFloatAsState(percent / 100f, animationSpec = AppMotion.settle(), label = "fileConversionProgress")
        Row(
            // The popup's content is clipped to a rounded card, which would cut the ends off.
            modifier = Modifier.fillMaxWidth().padding(horizontal = DesignTokens.SpacingLarge),
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LinearWavyProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f))
            if (state is FileConversionState.Running) {
                Text(
                    text = remember(percent) { NumberFormat.getPercentInstance().format(percent / 100.0) },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    // Wide enough for 100%, so the bar keeps its length as digits are added.
                    modifier = Modifier.widthIn(min = 40.dp),
                )
            }
        }
    }
    when (state) {
        is FileConversionState.Done ->
            ItemMenuButtonRow(
                listOf(
                    ItemMenuRow(
                        label = stringResource(R.string.action_open),
                        icon = { Icon(imageVector = MaterialSymbols.OpenInNew, contentDescription = null) },
                        onClick = {
                            ConversionOutputActions.open(context, state.output)
                            FileConversionNotifications.cancelResult(context, job.id)
                            onClose()
                        },
                    ),
                    ItemMenuRow(
                        label = stringResource(R.string.action_share),
                        icon = { Icon(imageVector = MaterialSymbols.Share, contentDescription = null) },
                        onClick = {
                            ConversionOutputActions.share(context, state.output)
                            FileConversionNotifications.cancelResult(context, job.id)
                            onClose()
                        },
                    ),
                ),
            )
        // The header has a close button.
        FileConversionState.Failed -> Unit
        else ->
            // Stacked, as "Convert in background" is too long to share a row in many languages.
            Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
                ItemMenuButtonRow(
                    listOf(
                        ItemMenuRow(
                            label = stringResource(R.string.file_conversion_background),
                            icon = { Icon(imageVector = MaterialSymbols.ExpandMore, contentDescription = null) },
                            onClick = onClose,
                        ),
                    ),
                )
                ItemMenuButtonRow(
                    listOf(
                        ItemMenuRow(
                            label = stringResource(R.string.file_conversion_stop),
                            icon = { Icon(imageVector = MaterialSymbols.Stop, contentDescription = null) },
                            onClick = { FileConversionManager.stop(job.id) },
                            destructive = true,
                        ),
                    ),
                )
            }
    }
}
