package com.tk.quicksearch.search.fileConversion

import android.content.Context
import androidx.annotation.StringRes
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.utils.FileUtils
import com.tk.quicksearch.shared.ui.components.AppMessages
import com.tk.quicksearch.shared.util.AppLanguageManager
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface FileConversionState {
    /** Waiting for an earlier conversion to finish. */
    data object Queued : FileConversionState

    data class Running(val percent: Int) : FileConversionState

    data class Done(val output: ConversionOutput) : FileConversionState

    data object Failed : FileConversionState

    /** Cut off when the app was closed. It can only be started over. */
    data object Interrupted : FileConversionState
}

data class FileConversionJob(
    val id: Long,
    val source: DeviceFile,
    val format: ConversionFormat,
    val state: FileConversionState,
    /** Set when the file is only being made smaller. */
    val reduction: SizeReduction? = null,
) {
    val isActive: Boolean get() = state is FileConversionState.Queued || state is FileConversionState.Running

    /** Takes the format's name. */
    @get:StringRes
    val runningTextRes: Int
        get() = if (reduction == null) R.string.file_conversion_converting else R.string.file_size_reduction_running

    @get:StringRes
    val failedTextRes: Int
        get() = if (reduction == null) R.string.file_conversion_failed else R.string.file_size_reduction_failed

    @get:StringRes
    val interruptedTextRes: Int
        get() = if (reduction == null) R.string.file_conversion_interrupted else R.string.file_size_reduction_interrupted

    @get:StringRes
    val restartTextRes: Int
        get() = if (reduction == null) R.string.file_conversion_restart else R.string.action_restart
}

/**
 * Runs conversions one at a time, outliving the screen that started them. [FileConversionService]
 * keeps the process alive in builds that support background conversion. A finished job stays in [jobs], and so in At a Glance, until it is
 * opened or [dismiss]ed there, in its popup or in its notification.
 */
internal object FileConversionManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queue = Mutex()
    /** Not from 1, which would reuse the ids of notifications left by an earlier process. */
    private val nextId = AtomicLong(System.currentTimeMillis())
    private val coroutines = ConcurrentHashMap<Long, Job>()

    private val jobsState = MutableStateFlow<List<FileConversionJob>>(emptyList())
    val jobs: StateFlow<List<FileConversionJob>> = jobsState.asStateFlow()

    /** One thread at a time, in order, so a job's removal can't overtake its saving. */
    private val storeDispatcher = Dispatchers.IO.limitedParallelism(1)

    @Volatile
    private var store: UnfinishedConversionStore? = null
    private val startedIds: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    /** Only touched on [storeDispatcher]. */
    private var interruptedLoaded = false

    /** The job whose popup is open, which needs no message or sound when it finishes. */
    @Volatile
    var watchedJobId: Long? = null

    fun start(
        context: Context,
        source: DeviceFile,
        format: ConversionFormat,
        reduction: SizeReduction? = null,
    ): Long {
        val appContext = context.applicationContext
        val id = nextId.getAndIncrement()
        startedIds += id
        val store = store(appContext)
        scope.launch(storeDispatcher) { store.add(UnfinishedConversion(id, source, format, reduction)) }
        jobsState.update { it + FileConversionJob(id, source, format, FileConversionState.Queued, reduction) }
        val coroutine =
            scope.launch(start = CoroutineStart.LAZY) {
                queue.withLock { run(appContext, id, source, format, reduction) }
            }
        coroutines[id] = coroutine
        coroutine.invokeOnCompletion { coroutines.remove(id) }
        if (BuildConfig.BACKGROUND_FILE_CONVERSION) FileConversionService.start(appContext)
        coroutine.start()
        return id
    }

    /** Stops the conversion; nothing it wrote is kept. */
    fun stop(id: Long) {
        // A finished job has a file to keep, so only an active one goes.
        jobsState.update { jobs -> jobs.filterNot { it.id == id && it.isActive } }
        coroutines[id]?.cancel()
        forget(id)
    }

    fun stopAll() = jobs.value.filter { it.isActive }.forEach { stop(it.id) }

    fun dismiss(id: Long) {
        jobsState.update { jobs -> jobs.filterNot { it.id == id && !it.isActive } }
        if (jobs.value.none { it.id == id }) forget(id)
    }

    /** Runs an interrupted conversion again from the beginning. */
    @Synchronized
    fun restart(
        context: Context,
        id: Long,
    ) {
        val job = jobs.value.firstOrNull { it.id == id && it.state is FileConversionState.Interrupted } ?: return
        dismiss(id)
        start(context, job.source, job.format, job.reduction)
    }

    /** Adds conversions cut off when the app was last closed to [jobs], until they are restarted or dismissed. */
    suspend fun loadInterrupted(context: Context) =
        withContext(storeDispatcher) {
            if (interruptedLoaded) return@withContext
            interruptedLoaded = true
            val interrupted =
                store(context.applicationContext).read().filterNot { it.id in startedIds }.map {
                    FileConversionJob(it.id, it.source, it.format, FileConversionState.Interrupted, it.reduction)
                }
            if (interrupted.isNotEmpty()) jobsState.update { interrupted + it }
        }

    @Synchronized
    private fun store(appContext: Context) = store ?: UnfinishedConversionStore(appContext).also { store = it }

    private fun forget(id: Long) {
        val store = store ?: return
        scope.launch(storeDispatcher) { store.remove(id) }
    }

    private suspend fun run(
        context: Context,
        id: Long,
        source: DeviceFile,
        format: ConversionFormat,
        reduction: SizeReduction?,
    ) {
        setState(id, FileConversionState.Running(0))
        val directory = File(context.cacheDir, "file_conversion")
        var output: ConversionOutput? = null
        val state =
            try {
                withContext(Dispatchers.IO) {
                    // Also clears what a killed process left; only one job runs at a time.
                    directory.deleteRecursively()
                    directory.mkdirs()
                    try {
                        val onProgress = { progress: Float ->
                            val percent = (progress * CONVERTING_PERCENT).toInt().coerceIn(0, CONVERTING_PERCENT)
                            setState(id, FileConversionState.Running(percent))
                        }
                        val files =
                            if (reduction == null) {
                                convert(context, source, format, directory, onProgress)
                            } else {
                                val file = File(directory, "output.${format.extension}")
                                FileSizeReducer.reduce(context, source, reduction, file, onProgress)
                                listOf(file)
                            }
                        val baseName = FileUtils.getFileNameWithoutExtension(source.displayName).ifBlank { format.label }
                        val suffix = if (reduction == null) "" else REDUCED_SUFFIX
                        output = ConversionDownloads.save(context, files, baseName + suffix, format)
                    } finally {
                        directory.deleteRecursively()
                    }
                }
                FileConversionState.Done(checkNotNull(output))
            } catch (exception: CancellationException) {
                // Stopped just as the files were saved.
                output?.delete(context)
                throw exception
            } catch (_: Exception) {
                FileConversionState.Failed
            } catch (_: VirtualMachineError) {
                // Out of memory, or a document nested too deeply to read.
                FileConversionState.Failed
            }
        if (!finish(context, id, state)) output?.delete(context)
    }

    /** Shows the result. Returns false if the conversion was stopped just before, so its files have to go. */
    private fun finish(
        context: Context,
        id: Long,
        state: FileConversionState,
    ): Boolean {
        setState(id, state)
        forget(id)
        val job = jobs.value.firstOrNull { it.id == id } ?: return false
        val watched = watchedJobId == id
        FileConversionNotifications.showResult(context, job, silent = watched)
        // The open popup already shows the result.
        if (!watched) {
            val localizedContext = AppLanguageManager.wrapContext(context)
            if (state is FileConversionState.Done) {
                AppMessages.show(
                    context,
                    localizedContext.getString(
                        if (job.reduction == null) R.string.file_conversion_saved else R.string.settings_features_saved_to_downloads,
                    ),
                    long = true,
                    action =
                        AppMessages.Action(localizedContext.getString(R.string.action_open)) {
                            FileConversionNotifications.cancelResult(context, id)
                            dismiss(id)
                            ConversionOutputActions.open(localizedContext, state.output)
                        },
                )
            } else {
                AppMessages.show(context, localizedContext.getString(job.failedTextRes))
            }
        }
        return true
    }

    private fun ConversionOutput.delete(context: Context) =
        uris.forEach { runCatching { context.contentResolver.delete(it, null, null) } }

    private suspend fun convert(
        context: Context,
        source: DeviceFile,
        format: ConversionFormat,
        directory: File,
        onProgress: (Float) -> Unit,
    ): List<File> {
        val output = File(directory, "output.${format.extension}")
        when (val kind = FileConversionPolicy.sourceKind(source)) {
            ConversionSourceKind.IMAGE -> ImageConverter.convert(context, source.uri, format, output, onProgress)
            ConversionSourceKind.PDF ->
                return PdfToImagesConverter.convert(context, source.uri, format, directory, onProgress)
            ConversionSourceKind.CSV, ConversionSourceKind.MARKDOWN ->
                TextToPdfConverter.convert(context, source.uri, kind, output, onProgress)
            ConversionSourceKind.DOCX -> DocxToPdfConverter.convert(context, source.uri, output, onProgress)
            ConversionSourceKind.VIDEO, ConversionSourceKind.AUDIO, null -> error("Can't convert this file")
        }
        return listOf(output)
    }

    private fun setState(
        id: Long,
        state: FileConversionState,
    ) = jobsState.update { jobs -> jobs.map { if (it.id == id && it.isActive) it.copy(state = state) else it } }

    /** Tells the smaller copy from the original, which can have the same name and type. */
    private const val REDUCED_SUFFIX = "_reduced"

    /** The rest is for copying the result to Downloads. */
    private const val CONVERTING_PERCENT = 95
}
