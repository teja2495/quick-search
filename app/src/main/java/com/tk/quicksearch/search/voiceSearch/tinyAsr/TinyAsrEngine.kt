package com.tk.quicksearch.search.voiceSearch.tinyAsr

import java.io.File
import java.io.IOException
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** One or more of [files] are damaged, or from another version. */
internal class UnreadableModelException(val files: List<File>, cause: Throwable? = null) : Exception(cause)

/**
 * Holds the loaded TinyASR model (about 100 MB of memory), the small language detector, and the one
 * thread that may use them. They stay loaded for a minute after a session so the next one starts
 * right away. Only one model is loaded at a time.
 */
internal object TinyAsrEngine {
    const val SAMPLE_RATE = 16_000
    private const val IDLE_SECONDS = 60L

    private val executor by lazy {
        ScheduledThreadPoolExecutor(1) { task -> Thread(task, "TinyAsr") }.apply { removeOnCancelPolicy = true }
    }

    // Everything below is used on the executor's thread only, except that isLoaded is read anywhere.
    @Volatile
    private var isLoaded = false
    private var models = 0L
    private var loadedFile: File? = null
    private var session = 0L
    private var detector = 0L
    private var isInUse = false
    private var idleRelease: ScheduledFuture<*>? = null

    fun execute(task: () -> Unit) = executor.execute(task)

    /**
     * Gets ready to hear which language is spoken, and loads the likeliest model meanwhile unless
     * the last session's is still there. Throws when it can't.
     */
    fun openDetector(languageDetector: File, voiceDetector: File, likeliest: TinyAsrReadyModel) {
        startUse()
        if (detector == 0L) {
            val files = listOf(languageDetector, voiceDetector)
            detector =
                try {
                    TinyAsrNative.loadDetector(languageDetector.readBytes(), voiceDetector.readBytes())
                } catch (e: IOException) {
                    throw UnreadableModelException(files, e)
                }
            if (detector == 0L) throw UnreadableModelException(files)
            isLoaded = true
        }
        if (models == 0L) loadModel(likeliest, voiceDetector)
    }

    /** Seconds of speech in the first [count] samples, after [openDetector]. */
    fun speechSeconds(samples: FloatArray, count: Int): Double =
        TinyAsrNative.speechSamples(detector, samples, count).coerceAtLeast(0).toDouble() / SAMPLE_RATE

    /** Which of [candidates] is spoken, or null when that can't be told. After [openDetector]. */
    fun detectLanguage(samples: FloatArray, count: Int, candidates: List<String>): TinyAsrDetectedLanguage? {
        val confidence = FloatArray(1)
        return TinyAsrNative
            .detectLanguage(detector, samples, count, candidates.joinToString(","), confidence)
            ?.let { TinyAsrDetectedLanguage(it, confidence[0]) }
    }

    /** Loads the model if needed and starts listening in its language. Throws when it can't. */
    fun openSession(model: TinyAsrReadyModel, voiceDetector: File) {
        startUse()
        if (models == 0L || loadedFile != model.modelFile) loadModel(model, voiceDetector)
        val codes = TinyAsrNative.languages(models).lines().filter(String::isNotEmpty)
        val language =
            checkNotNull(TinyAsrModels.languageCode(codes, model.languageTag)) {
                "No ${model.languageTag} in ${model.modelFile.name}"
            }
        session = TinyAsrNative.newSession(models, language)
    }

    fun push(samples: FloatArray): String? =
        TinyAsrNative.push(session, samples, samples.size)?.toString(Charsets.UTF_8)

    fun finish(): String? = TinyAsrNative.finish(session)?.toString(Charsets.UTF_8)

    fun closeSession() {
        closeNativeSession()
        idleRelease?.cancel(false)
        isInUse = false
        idleRelease = executor.schedule(::freeAll, IDLE_SECONDS, TimeUnit.SECONDS)
    }

    /** Frees the model now unless a session is using it. Safe to call from any thread. */
    fun release() {
        if (!isLoaded) return
        execute { if (!isInUse) freeAll() }
    }

    private fun startUse() {
        idleRelease?.cancel(false)
        closeNativeSession()
        isInUse = true
    }

    private fun loadModel(model: TinyAsrReadyModel, voiceDetector: File) {
        freeModel()
        models =
            try {
                TinyAsrNative.loadModel(model.modelFile.path, voiceDetector.path)
            } catch (e: IllegalStateException) {
                throw UnreadableModelException(listOf(model.modelFile, voiceDetector), e)
            }
        loadedFile = model.modelFile
        isLoaded = true
    }

    private fun closeNativeSession() {
        if (session != 0L) TinyAsrNative.freeSession(session)
        session = 0L
    }

    private fun freeModel() {
        if (models != 0L) TinyAsrNative.freeModel(models)
        models = 0L
        loadedFile = null
    }

    private fun freeAll() {
        freeModel()
        if (detector != 0L) TinyAsrNative.freeDetector(detector)
        detector = 0L
        isLoaded = false
    }
}
