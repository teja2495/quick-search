package com.tk.quicksearch.search.voiceSearch.tinyAsr

import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.search.appSettings.BooleanSettings
import com.tk.quicksearch.search.data.preferences.BasePreferences
import com.tk.quicksearch.search.data.preferences.VoiceSearchPreferences
import com.tk.quicksearch.search.voiceSearch.VoiceRecognition
import com.tk.quicksearch.tools.quickAnswer.trackCancellation
import com.tk.quicksearch.tools.quickAnswer.withCancellableHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * The models for the voice typing languages: missing, downloading, or ready to use. `isUsable` is
 * true when some of the languages are ready already.
 */
internal sealed interface TinyAsrState {
    data class NotDownloaded(val isUsable: Boolean) : TinyAsrState

    data class Downloading(val percent: Int) : TinyAsrState

    data object Ready : TinyAsrState

    data class Failed(val isUsable: Boolean) : TinyAsrState

    /** No language was chosen, and TinyASR has no model for the current one. */
    data object UnsupportedLanguage : TinyAsrState
}

/** One language that can be listened in. [languageTag] has the user's region when it's known. */
internal data class TinyAsrReadyModel(
    val modelFile: File,
    val languageTag: String,
    val detectorCode: String,
)

/** The files and languages for one session, the likeliest language first. */
internal data class TinyAsrReadyModels(
    val languages: List<TinyAsrReadyModel>,
    val voiceDetectorFile: File,
    /** Null when there is only one language to listen in. */
    val languageDetectorFile: File?,
)

/**
 * Downloads TinyASR's models and keeps them in the app's no-backup storage. Only one download runs
 * at a time, and it goes on after the settings page closes. Voice typing listens in the chosen
 * languages that are ready, and uses the system recognizer when none is.
 */
internal object TinyAsrStore {
    private const val TIMEOUT_MILLIS = 20_000
    private const val FOLDER_PREFIX = "tinyasr-"

    // The models barely compress, so anything much larger than its download isn't the expected file.
    private const val MAX_EXPANSION = 3L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null
    private var downloading: List<TinyAsrLanguage> = emptyList()

    private val _state = MutableStateFlow<TinyAsrState?>(null)

    /** Null until [refresh] has looked at the files. */
    val state: StateFlow<TinyAsrState?> = _state.asStateFlow()

    /** F-Droid builds leave out the native library, and it's built only for these processors. */
    val isSupported: Boolean =
        BuildConfig.TINY_ASR && Build.SUPPORTED_ABIS.firstOrNull() in setOf("arm64-v8a", "armeabi-v7a", "x86_64")

    fun isSelected(context: Context): Boolean =
        isSupported &&
            BooleanSettings.SPEECH_TO_TEXT_TINY_ASR.setting.let { setting ->
                context.applicationContext
                    .getSharedPreferences(BasePreferences.PREFS_NAME, Context.MODE_PRIVATE)
                    .getBoolean(setting.preferenceKey, setting.defaultValue)
            }

    /**
     * The languages to listen in: the chosen ones, or the current voice typing language until some
     * are chosen. Empty when TinyASR doesn't have that one.
     */
    fun languages(context: Context): List<String> =
        VoiceSearchPreferences
            .tinyAsrLanguages(context)
            .filter { it in TinyAsrModels.LANGUAGES }
            .ifEmpty { listOfNotNull(TinyAsrModels.languageFor(VoiceRecognition.voiceLanguageTag(context))) }

    /** How much choosing [languages] would download. */
    suspend fun downloadBytes(context: Context, languages: List<String>): Long =
        withContext(Dispatchers.IO) {
            missingFiles(context, TinyAsrModels.choose(languages)).sumOf { it.downloadBytes }
        }

    /** Saves the languages the user speaks, downloads what's missing, and removes what isn't needed. */
    fun setLanguages(context: Context, languages: List<String>) {
        VoiceSearchPreferences.setTinyAsrLanguages(context, languages)
        download(context)
    }

    /** The models to listen with, or null when TinyASR isn't chosen or none of its languages is ready. */
    fun readyModels(context: Context): TinyAsrReadyModels? {
        if (!isSelected(context)) return null
        val currentTag = VoiceRecognition.voiceLanguageTag(context)
        val current = TinyAsrModels.languageFor(currentTag)
        val languages =
            downloadedLanguages(context, chosenLanguages(context))
                .sortedByDescending { it.code == current }
                .map { language ->
                    TinyAsrReadyModel(
                        modelFile = fileFor(context, language.model.file),
                        languageTag = if (language.code == current) currentTag else language.code,
                        detectorCode = TinyAsrModels.detectorCode(language.code),
                    )
                }
        if (languages.isEmpty()) return null
        val languageDetector =
            fileFor(context, TinyAsrModels.LANGUAGE_DETECTOR).takeIf { languages.size > 1 && it.exists() }
        return TinyAsrReadyModels(
            languages = if (languageDetector == null) languages.take(1) else languages,
            voiceDetectorFile = fileFor(context, TinyAsrModels.VOICE_DETECTOR),
            languageDetectorFile = languageDetector,
        )
    }

    /** Updates [state] for the current languages, which can change with the app language. */
    suspend fun refresh(context: Context) =
        withContext(Dispatchers.IO) {
            val languages = chosenLanguages(context)
            synchronized(this@TinyAsrStore) {
                if (downloadJob?.isActive == true) {
                    // The languages changed during a download: get the new ones instead.
                    if (downloading != languages) download(context)
                    return@withContext
                }
                val failedBefore = _state.value is TinyAsrState.Failed && downloading == languages
                val isUsable = downloadedLanguages(context, languages).isNotEmpty()
                _state.value =
                    when {
                        languages.isEmpty() -> TinyAsrState.UnsupportedLanguage
                        missingFiles(context, languages).isEmpty() -> TinyAsrState.Ready
                        failedBefore -> TinyAsrState.Failed(isUsable)
                        else -> TinyAsrState.NotDownloaded(isUsable)
                    }
            }
        }

    /** Downloads what the current languages need unless it's there or already on its way. */
    @Synchronized
    fun download(context: Context) {
        if (!isSupported) return
        val appContext = context.applicationContext
        val languages = chosenLanguages(appContext)
        val previous = downloadJob
        if (languages.isEmpty()) {
            previous?.cancel()
            downloading = emptyList()
            _state.value = TinyAsrState.UnsupportedLanguage
            return
        }
        if (previous?.isActive == true && downloading == languages) return
        previous?.cancel()
        downloading = languages
        downloadJob =
            scope.launch {
                // Two downloads never write to the folder at once.
                previous?.join()
                val result =
                    try {
                        downloadMissingFiles(appContext, languages) { percent ->
                            publish(languages, TinyAsrState.Downloading(percent))
                        }
                        TinyAsrState.Ready
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        TinyAsrState.Failed(downloadedLanguages(appContext, languages).isNotEmpty())
                    }
                ensureActive()
                publish(languages, result)
            }
    }

    /**
     * For a voice search that found no model, such as after changing the language or restoring a
     * backup: downloads it for the next one, but never over mobile data without being asked.
     */
    fun downloadIfUnmetered(context: Context) {
        if (!isSelected(context)) return
        val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java) ?: return
        if (connectivity.activeNetwork == null || connectivity.isActiveNetworkMetered) return
        download(context)
    }

    /** Stops a download and gives the storage back, for when System is chosen again. */
    @Synchronized
    fun remove(context: Context) {
        val appContext = context.applicationContext
        val download = downloadJob
        download?.cancel()
        downloading = emptyList()
        _state.value = TinyAsrState.NotDownloaded(isUsable = false)
        scope.launch {
            download?.join()
            synchronized(this@TinyAsrStore) {
                // TinyASR may have been chosen again meanwhile.
                if (downloadJob != download || isSelected(appContext)) return@launch
                modelFolders(appContext).forEach { it.deleteRecursively() }
            }
        }
    }

    /** Removes files that can't be read, so the settings page offers the download again. */
    fun discard(context: Context, files: List<File>) {
        val appContext = context.applicationContext
        scope.launch {
            files.forEach { it.delete() }
            refresh(appContext)
        }
    }

    @Synchronized
    private fun publish(languages: List<TinyAsrLanguage>, state: TinyAsrState) {
        if (downloading == languages) _state.value = state
    }

    private fun chosenLanguages(context: Context): List<TinyAsrLanguage> = TinyAsrModels.choose(languages(context))

    private fun folder(context: Context) = File(context.applicationContext.noBackupFilesDir, TinyAsrModels.FOLDER)

    private fun fileFor(context: Context, file: TinyAsrFile) = File(folder(context), file.name)

    private fun modelFolders(context: Context): List<File> =
        context.noBackupFilesDir.listFiles { file -> file.name.startsWith(FOLDER_PREFIX) }.orEmpty().toList()

    // Files get their final name only after their checksum matched, so existing ones are complete.
    private fun missingFiles(context: Context, languages: List<TinyAsrLanguage>): List<TinyAsrFile> =
        TinyAsrModels.filesFor(languages).filterNot { fileFor(context, it).exists() }

    /**
     * Those of [languages] that can be listened in now. Another model may still have a language
     * while the one that replaces it downloads.
     */
    private fun downloadedLanguages(context: Context, languages: List<TinyAsrLanguage>): List<TinyAsrLanguage> {
        if (!fileFor(context, TinyAsrModels.VOICE_DETECTOR).exists()) return emptyList()
        return languages.mapNotNull { language ->
            TinyAsrModels
                .modelsFor(language)
                .firstOrNull { fileFor(context, it.file).exists() }
                ?.let { language.copy(model = it) }
        }
    }

    private suspend fun downloadMissingFiles(
        context: Context,
        languages: List<TinyAsrLanguage>,
        onPercent: (Int) -> Unit,
    ) {
        val folder = folder(context)
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("Can't create ${folder.name}")
        // Leftovers of an interrupted download.
        folder.listFiles { file -> file.name.endsWith(PART_SUFFIX) }?.forEach { it.delete() }
        val missing = missingFiles(context, languages)
        if (missing.isNotEmpty()) onPercent(0)
        val totalBytes = missing.sumOf { it.downloadBytes }.coerceAtLeast(1)
        var finishedBytes = 0L
        for (file in missing) {
            downloadFile(file, folder) { bytes -> onPercent(((finishedBytes + bytes) * 100 / totalBytes).toInt()) }
            finishedBytes += file.downloadBytes
        }
        // Models of languages that aren't chosen anymore and older revisions only take up storage.
        val keep = TinyAsrModels.filesFor(languages).map { it.name }
        folder.listFiles { file -> file.name !in keep }?.forEach { it.delete() }
        modelFolders(context).filter { it != folder }.forEach { it.deleteRecursively() }
    }

    private suspend fun downloadFile(
        file: TinyAsrFile,
        folder: File,
        onBytes: (Long) -> Unit,
    ) = withCancellableHttp {
        val part = File(folder, file.name + PART_SUFFIX)
        val connection =
            (URL(file.url).openConnection() as HttpURLConnection)
                .apply {
                    connectTimeout = TIMEOUT_MILLIS
                    readTimeout = TIMEOUT_MILLIS
                    // The checksum is of the file as stored.
                    setRequestProperty("Accept-Encoding", "identity")
                }.trackCancellation()
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${connection.responseCode} for ${file.name}")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val counted = CountingInputStream(connection.inputStream, file.downloadBytes, onBytes)
            val hashed = DigestInputStream(counted, digest)
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 8)
            part.outputStream().use { output ->
                val unzipped = GZIPInputStream(hashed, buffer.size)
                var written = 0L
                while (true) {
                    ensureActive()
                    val count = unzipped.read(buffer)
                    if (count < 0) break
                    written += count
                    if (written > file.downloadBytes * MAX_EXPANSION) throw IOException("${file.name} is too large")
                    output.write(buffer, 0, count)
                }
                // Hash whatever the unzipper didn't need to read.
                while (hashed.read(buffer) >= 0) ensureActive()
                output.flush()
                output.fd.sync()
            }
            val checksum = digest.digest().joinToString("") { "%02x".format(it) }
            if (checksum != file.sha256) throw IOException("Checksum mismatch for ${file.name}")
            if (!part.renameTo(File(folder, file.name))) throw IOException("Can't save ${file.name}")
        } finally {
            connection.disconnect()
            part.delete()
        }
    }

    /** Reports how much was downloaded and stops a response longer than [limit]. */
    private class CountingInputStream(
        input: InputStream,
        private val limit: Long,
        private val onBytes: (Long) -> Unit,
    ) : FilterInputStream(input) {
        private var total = 0L

        override fun read(): Int = super.read().also { if (it >= 0) count(1) }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
            super.read(buffer, offset, length).also { if (it > 0) count(it) }

        private fun count(bytes: Int) {
            total += bytes
            if (total > limit) throw IOException("Response is longer than expected")
            onBytes(total)
        }
    }

    private const val PART_SUFFIX = ".part"
}
