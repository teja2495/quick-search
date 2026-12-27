package com.tk.quicksearch.search.fileConversion

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import com.tk.quicksearch.BuildConfig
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
import com.tk.quicksearch.shared.ui.theme.AppShapes
import com.tk.quicksearch.shared.ui.theme.DesignTokens
import java.text.NumberFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** About as tall as a row of sizes and its notes, so the popup keeps its shape while loading or with only a message. */
private val MinMessageHeight = 144.dp

private data class ConversionRequest(
    val format: ConversionFormat,
    val reduction: SizeReduction? = null,
)

/**
 * Lists the formats [file] can be converted to, or with [reduceSize] the sizes it can be reduced to, then the progress of the one picked. Closing the
 * popup leaves a conversion running; opening it again for the same file returns to it. With [startFormat] there is nothing to pick,
 * so it starts converting to that right away.
 */
@Composable
internal fun FileConversionPopup(
    file: DeviceFile,
    onDismiss: () -> Unit,
    reduceSize: Boolean = false,
    startFormat: ConversionFormat? = null,
) {
    val context = LocalContext.current
    val jobs by FileConversionManager.jobs.collectAsState()
    var jobId by remember(file.uri) {
        mutableStateOf(jobs.lastOrNull { it.source.uri == file.uri && it.isActive }?.id)
    }
    // Kept so the format list doesn't flash up between a stop and the popup closing.
    var lastJob by remember { mutableStateOf<FileConversionJob?>(null) }
    var pendingRequest by remember { mutableStateOf<ConversionRequest?>(null) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    fun convert(request: ConversionRequest) {
        val id = FileConversionManager.start(context, file, request.format, request.reduction)
        lastJob = FileConversionManager.jobs.value.firstOrNull { it.id == id }
        jobId = id
        // Asked for after starting, so the conversion doesn't wait on the answer.
        if (BuildConfig.BACKGROUND_FILE_CONVERSION &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !ReminderPermissions.hasPostNotifications(context)
        ) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val storageLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            pendingRequest?.takeIf { granted }?.let(::convert)
            pendingRequest = null
            // Without permission there is nothing to go back to.
            if (!granted && startFormat != null) onDismiss()
        }

    fun request(request: ConversionRequest) {
        // Android 9 and older need permission to write to Downloads.
        val needsStorage =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                PackageManager.PERMISSION_GRANTED
        if (needsStorage) {
            pendingRequest = request
            storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else if (jobId == null) {
            convert(request)
        }
    }

    LaunchedEffect(Unit) {
        if (startFormat != null) request(ConversionRequest(startFormat))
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
                imageVector = job?.format?.icon ?: if (reduceSize) MaterialSymbols.Compress else MaterialSymbols.SwapHoriz,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        title = { ConversionTitle(file = file, job = job, reduceSize = reduceSize) },
        contentCardColor = AppColors.DialogBackground,
        contentSpacing = DesignTokens.SpacingLarge,
        bottomPadding = DesignTokens.SpacingLarge,
        contentTopPadding = 0.dp,
        contentBottomPadding = 0.dp,
        contentHorizontalPadding = 0.dp,
        animateSizeChanges = true,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingLarge),
        ) {
            when {
                job != null -> ConversionStatus(job = job, onClose = close)
                startFormat != null -> PopupLoading()
                reduceSize -> SizePicker(file = file, onPick = { request(ConversionRequest(it.format, it)) })
                else -> FormatPicker(file = file, onPick = { request(ConversionRequest(it)) })
            }
        }
    }
}

@Composable
private fun PopupLoading() {
    Box(
        modifier = Modifier.fillMaxWidth().heightIn(min = MinMessageHeight),
        contentAlignment = Alignment.Center,
    ) {
        AppLoadingIndicator()
    }
}

/** Shown in place of the choices or progress when there are none. */
@Composable
private fun PopupMessage(text: String?) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = MinMessageHeight)
                .padding(horizontal = DesignTokens.SpacingLarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium, Alignment.CenterVertically),
    ) {
        Icon(
            imageVector = MaterialSymbols.Info,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (text != null) Text(text = text, textAlign = TextAlign.Center)
    }
}

/** What the popup is showing, with the file's name below it. */
@Composable
private fun ConversionTitle(
    file: DeviceFile,
    job: FileConversionJob?,
    reduceSize: Boolean,
) {
    val state = job?.state
    Column {
        Text(
            when {
                job == null ->
                    stringResource(if (reduceSize) R.string.action_reduce_size else R.string.file_conversion_title)
                state == FileConversionState.Queued -> stringResource(R.string.file_conversion_waiting)
                state is FileConversionState.Done -> stringResource(R.string.settings_features_saved_to_downloads)
                state == FileConversionState.Failed -> stringResource(job.failedTextRes)
                else -> stringResource(job.runningTextRes, job.format.label)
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
    val targets = remember(file) { FileConversionPolicy.targets(file) }
    // Null while checking which image formats this phone can write.
    val supported by
        produceState(targets.takeUnless(HeifEncoding::needsCheck), file) {
            if (value == null) value = HeifEncoding.supportedTargets(targets)
        }
    val isPdf = remember(file) { FileConversionPolicy.sourceKind(file) == ConversionSourceKind.PDF }
    val formats = supported
    when {
        formats == null -> PopupLoading()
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

@Composable
private fun SizePicker(
    file: DeviceFile,
    onPick: (SizeReduction) -> Unit,
) {
    val context = LocalContext.current
    // Null while working out the sizes, which for images means making them.
    val options by produceState<List<SizeReduction>?>(null, file) { value = FileSizeReducer.options(context, file) }
    val originalBytes by
        produceState(0L, file) { value = withContext(Dispatchers.IO) { FileSizeReducer.sizeOf(context, file) } }
    val sizes = options
    when {
        sizes == null -> PopupLoading()
        sizes.isEmpty() -> PopupMessage(stringResource(R.string.file_size_reduction_unsupported))
        else ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingMedium),
            ) {
                SizeTiles(sizes, onPick)
                if (sizes.any { it is SizeReduction.Pdf }) {
                    Text(
                        text = stringResource(R.string.file_size_reduction_pdf_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
    }
    if (originalBytes > 0) CurrentSizePill(Formatter.formatShortFileSize(context, originalBytes))
}

@Composable
private fun SizeTiles(
    sizes: List<SizeReduction>,
    onPick: (SizeReduction) -> Unit,
) {
    val context = LocalContext.current
    ItemMenuTileGrid(
        sizes.map { option ->
            val size = Formatter.formatShortFileSize(context, option.bytes)
            ItemMenuTile(
                label = option.label,
                detail = if (option.isExact) size else "~$size",
                icon = { Icon(imageVector = option.format.icon, contentDescription = null) },
                onClick = { onPick(option) },
            )
        },
    )
}

/** Tonal like the app's badges, so it doesn't read as a button. */
@Composable
private fun CurrentSizePill(size: String) {
    Text(
        text = stringResource(R.string.file_size_reduction_current, size),
        style = MaterialTheme.typography.labelLarge,
        color = AppColors.Accent,
        textAlign = TextAlign.Center,
        modifier =
            Modifier
                .background(AppColors.AccentTintTonal, AppShapes.full)
                .padding(horizontal = DesignTokens.SpacingLarge, vertical = DesignTokens.SpacingSmall),
    )
}

private val SizeReduction.label: String
    @Composable get() =
        when (this) {
            is SizeReduction.Image -> stringResource(size.labelRes)
            is SizeReduction.Document -> stringResource(size.labelRes)
            is SizeReduction.Pdf -> stringResource(size.labelRes)
            // Written the same in every language.
            is SizeReduction.Video -> "${shortSide}p"
            is SizeReduction.Audio -> "${bitrate / 1_000} kbps"
        }

private val ConversionFormat.icon: ImageVector
    get() =
        when (this) {
            ConversionFormat.PDF, ConversionFormat.DOCX, ConversionFormat.PPTX, ConversionFormat.XLSX -> MaterialSymbols.Description
            ConversionFormat.JPG, ConversionFormat.PNG, ConversionFormat.WEBP, ConversionFormat.HEIC, ConversionFormat.AVIF -> MaterialSymbols.Image
            ConversionFormat.MP4 -> MaterialSymbols.VideoLibrary
            ConversionFormat.M4A -> MaterialSymbols.AudioFile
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
        // The header says what failed, and has a close button.
        FileConversionState.Failed -> PopupMessage(text = null)
        else ->
            // Stacked, as "Convert in background" is too long to share a row in many languages.
            Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.SpacingSmall)) {
                if (BuildConfig.BACKGROUND_FILE_CONVERSION) {
                    ItemMenuButtonRow(
                        listOf(
                            ItemMenuRow(
                                label =
                                    stringResource(
                                        if (job.reduction == null) {
                                            R.string.file_conversion_background
                                        } else {
                                            R.string.file_size_reduction_background
                                        },
                                    ),
                                icon = { Icon(imageVector = MaterialSymbols.ExpandMore, contentDescription = null) },
                                onClick = onClose,
                            ),
                        ),
                    )
                } else {
                    Text(
                        text = stringResource(R.string.file_conversion_keep_open),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = DesignTokens.SpacingLarge),
                    )
                }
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
