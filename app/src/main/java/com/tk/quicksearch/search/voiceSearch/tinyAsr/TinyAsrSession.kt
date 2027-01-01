package com.tk.quicksearch.search.voiceSearch.tinyAsr

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import java.io.File
import kotlin.concurrent.thread
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * One voice search with TinyASR. The microphone starts at once and its audio waits in the engine's
 * queue while the model loads, so the first words aren't lost. With several languages, the audio is
 * kept until it's clear which one is spoken, and then transcribed from the start. The microphone
 * permission must be granted. Callbacks run on the main thread, and never after [cancel].
 */
internal class TinyAsrSession(
    private val models: TinyAsrReadyModels,
    isDictation: Boolean,
    private val onText: (String) -> Unit,
    private val onLevel: (Float) -> Unit,
    /** The session is over; its last text was already sent. */
    private val onEnd: () -> Unit,
    /** The microphone or the model couldn't start. [unreadable] are the files at fault, if any. */
    private val onError: (unreadable: List<File>) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val transcript = TinyAsrTranscript(isDictation)

    @Volatile
    private var isRecording = true

    @Volatile
    private var isCancelled = false

    // On the engine's thread.
    private var isOpen = false
    private var isOver = false
    private var samplesHeard = 0L

    /** Not null until the language is known. */
    private var unknownLanguage: UnknownLanguage? = null

    fun start() {
        TinyAsrEngine.execute(::open)
        thread(name = "TinyAsrMic") { record() }
    }

    /** Stops listening; what was said so far is still transcribed. */
    fun stop() {
        isRecording = false
    }

    fun cancel() {
        isCancelled = true
        isRecording = false
        mainHandler.removeCallbacksAndMessages(null)
        TinyAsrEngine.execute(::close)
    }

    private fun open() {
        if (isCancelled || isOver) return
        val languageDetector = models.languageDetectorFile
        isOpen =
            tryOpening {
                if (languageDetector != null) {
                    TinyAsrEngine.openDetector(languageDetector, models.voiceDetectorFile, models.languages.first())
                    unknownLanguage = UnknownLanguage()
                } else {
                    TinyAsrEngine.openSession(models.languages.first(), models.voiceDetectorFile)
                }
            }
    }

    /** Runs [action], or ends the session with an error and returns false when it fails. */
    private fun tryOpening(action: () -> Unit): Boolean {
        val unreadable =
            try {
                action()
                return true
            } catch (e: UnreadableModelException) {
                e.files
            } catch (_: IllegalStateException) {
                // The model doesn't have the language.
                emptyList()
            } catch (_: LinkageError) {
                emptyList()
            }
        // Something may be loaded already, so let it be freed.
        isOpen = true
        fail(unreadable)
        return false
    }

    // Callers check the permission; losing it in between makes the recorder fail to start.
    @SuppressLint("MissingPermission")
    private fun record() {
        val minBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL, ENCODING)
        val recorder =
            runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    CHANNEL,
                    ENCODING,
                    maxOf(minBytes, SAMPLE_RATE * Short.SIZE_BYTES),
                )
            }.getOrNull()
        val hasStarted =
            recorder?.state == AudioRecord.STATE_INITIALIZED &&
                runCatching { recorder.startRecording() }.isSuccess &&
                recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING
        if (recorder == null || !hasStarted) {
            recorder?.release()
            TinyAsrEngine.execute { fail(emptyList()) }
            return
        }
        try {
            val buffer = ShortArray(CHUNK_SAMPLES)
            while (isRecording) {
                val count = recorder.read(buffer, 0, buffer.size)
                if (count < 0) break
                if (count == 0) continue
                val samples = FloatArray(count) { buffer[it] / PCM_16_BIT_SCALE }
                val level = loudness(samples)
                post { onLevel(level) }
                TinyAsrEngine.execute { hear(samples) }
            }
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
        TinyAsrEngine.execute(::finish)
    }

    private fun hear(samples: FloatArray) {
        if (!isOpen || isOver || isCancelled) return
        samplesHeard += samples.size
        val at = samplesHeard.toDouble() / SAMPLE_RATE
        val unknown = unknownLanguage
        if (unknown != null) {
            unknown.add(samples)
            when (unknown.next(at)) {
                TinyAsrLanguageWait.Next.KEEP_LISTENING -> return
                TinyAsrLanguageWait.Next.TRY_DETECTING -> if (!chooseLanguage(unknown, at, mustDecide = false)) return
                TinyAsrLanguageWait.Next.DECIDE -> if (!chooseLanguage(unknown, at, mustDecide = true)) return
                TinyAsrLanguageWait.Next.GIVE_UP -> {
                    isRecording = false
                    finish()
                    return
                }
            }
        } else {
            TinyAsrEngine.push(samples)?.let { deliver(it, at) }
        }
        if (transcript.isFinished(at)) {
            isRecording = false
            finish()
        }
    }

    private fun finish() {
        if (!isOpen || isOver || isCancelled) return
        val at = samplesHeard.toDouble() / SAMPLE_RATE
        val unknown = unknownLanguage
        // Stopped before the language was known, such as right after a short word.
        if (unknown != null && unknown.hasSpeech() && !chooseLanguage(unknown, at, mustDecide = true)) return
        if (unknownLanguage == null) TinyAsrEngine.finish()?.let { deliver(it, at) }
        close()
        post(onEnd)
    }

    /**
     * Starts transcribing everything heard so far in the language that was spoken. Returns false when
     * that isn't clear yet, or when the model can't be opened, which ends the session.
     */
    private fun chooseLanguage(unknown: UnknownLanguage, at: Double, mustDecide: Boolean): Boolean {
        val language = unknown.detect(models.languages, mustDecide) ?: return false
        if (!tryOpening { TinyAsrEngine.openSession(language, models.voiceDetectorFile) }) return false
        unknownLanguage = null
        transcript.waitForWordsFrom(at)
        TinyAsrEngine.push(unknown.audio())?.let { deliver(it, at) }
        return true
    }

    private fun deliver(events: String, at: Double) {
        val before = transcript.text
        transcript.apply(events, at)
        val text = transcript.text
        if (text != before && text.isNotEmpty()) post { onText(text) }
    }

    private fun fail(unreadable: List<File>) {
        if (isOver) return
        isRecording = false
        close()
        post { onError(unreadable) }
    }

    private fun close() {
        if (isOpen) TinyAsrEngine.closeSession()
        isOpen = false
        isOver = true
        unknownLanguage = null
    }

    private fun post(action: () -> Unit) {
        mainHandler.post { if (!isCancelled) action() }
    }

    /** The audio heard while the language isn't known yet. Used on the engine's thread. */
    private class UnknownLanguage {
        private val wait = TinyAsrLanguageWait()
        private var samples = FloatArray(SAMPLE_RATE * 4)
        private var count = 0
        private var checkedCount = 0

        fun add(chunk: FloatArray) {
            if (count + chunk.size > samples.size) samples = samples.copyOf(maxOf(samples.size * 2, count + chunk.size))
            chunk.copyInto(samples, count)
            count += chunk.size
        }

        fun next(at: Double): TinyAsrLanguageWait.Next {
            if (count - checkedCount < CHECK_SAMPLES) return TinyAsrLanguageWait.Next.KEEP_LISTENING
            checkedCount = count
            return wait.next(TinyAsrEngine.speechSeconds(samples, count), at)
        }

        fun hasSpeech(): Boolean = TinyAsrEngine.speechSeconds(samples, count) > 0

        /** Which of [languages] is spoken; see [chooseSpokenLanguage]. */
        fun detect(languages: List<TinyAsrReadyModel>, mustDecide: Boolean): TinyAsrReadyModel? {
            val candidates = languages.map { it.detectorCode }
            val code =
                chooseSpokenLanguage(TinyAsrEngine.detectLanguage(samples, count, candidates), candidates, mustDecide)
            return languages.firstOrNull { it.detectorCode == code }
        }

        fun audio(): FloatArray = samples.copyOf(count)
    }

    private companion object {
        const val SAMPLE_RATE = TinyAsrEngine.SAMPLE_RATE

        /** How often to look for speech while the language isn't known. */
        const val CHECK_SAMPLES = SAMPLE_RATE / 5
        const val CHANNEL = AudioFormat.CHANNEL_IN_MONO
        const val ENCODING = AudioFormat.ENCODING_PCM_16BIT

        /** 50 ms, often enough for the listening animation. */
        const val CHUNK_SAMPLES = 800
        const val PCM_16_BIT_SCALE = 32_768f
        const val QUIET_DB = -50f
        const val LOUD_DB = -15f

        /** 0 for a quiet room to 1 for loud speech. */
        fun loudness(samples: FloatArray): Float {
            var sum = 0f
            for (sample in samples) sum += sample * sample
            val decibels = 20 * log10(sqrt(sum / samples.size).coerceAtLeast(1e-6f))
            return ((decibels - QUIET_DB) / (LOUD_DB - QUIET_DB)).coerceIn(0f, 1f)
        }
    }
}
