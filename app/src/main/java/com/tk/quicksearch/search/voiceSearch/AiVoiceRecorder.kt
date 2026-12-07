package com.tk.quicksearch.search.voiceSearch

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Records speech from the microphone as 16 kHz mono WAV for AI transcription. Recording ends when
 * the user stops talking, when [record]'s stop flag is set, or at [MaxDurationMs].
 */
internal object AiVoiceRecorder {
    sealed interface Result {
        /** Speech was recorded; [wav] is a complete WAV file. */
        class Audio(val wav: ByteArray) : Result

        /** Nothing was said before the timeout or the stop. */
        data object NoSpeech : Result

        /** The microphone couldn't be opened. */
        data object Unavailable : Result
    }

    private const val SampleRate = 16_000
    private const val ChunkMs = 100
    private const val SamplesPerChunk = SampleRate * ChunkMs / 1000

    /** RMS of a chunk, out of 32767, above which it counts as speech. */
    private const val SpeechRms = 700.0
    private const val EndSilenceMs = 1_500
    private const val NoSpeechTimeoutMs = 6_000
    private const val MaxDurationMs = 60_000

    // Loudness in dBFS mapped to the 0..1 level the listening animation uses.
    private const val MinLevelDb = -55.0
    private const val MaxLevelDb = -15.0

    /** Callers check the microphone permission first (see [VoiceRecognition.canUseInAppInput]). */
    @SuppressLint("MissingPermission")
    suspend fun record(
        stopRequested: AtomicBoolean,
        onLevel: (Float) -> Unit,
    ): Result =
        withContext(Dispatchers.IO) {
            val minBuffer =
                AudioRecord.getMinBufferSize(SampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuffer <= 0) return@withContext Result.Unavailable
            val recorder =
                runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        SampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        maxOf(minBuffer, SamplesPerChunk * 2 * 2),
                    )
                }.getOrNull()
            if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder?.release()
                return@withContext Result.Unavailable
            }
            try {
                recorder.startRecording()
                if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    return@withContext Result.Unavailable
                }
                val pcm = ByteArrayOutputStream(SampleRate * 2 * 10)
                val chunk = ShortArray(SamplesPerChunk)
                val chunkBytes = ByteBuffer.allocate(SamplesPerChunk * 2).order(ByteOrder.LITTLE_ENDIAN)
                var elapsedMs = 0
                var heardSpeech = false
                var silenceMs = 0
                while (!stopRequested.get() && elapsedMs < MaxDurationMs) {
                    ensureActive()
                    val read = recorder.read(chunk, 0, chunk.size)
                    if (read < 0) return@withContext Result.Unavailable
                    if (read == 0) continue
                    var sumSquares = 0.0
                    chunkBytes.clear()
                    for (i in 0 until read) {
                        val sample = chunk[i]
                        sumSquares += sample.toDouble() * sample
                        chunkBytes.putShort(sample)
                    }
                    pcm.write(chunkBytes.array(), 0, read * 2)
                    elapsedMs += read * 1000 / SampleRate

                    val rms = sqrt(sumSquares / read)
                    val db = if (rms > 0) 20 * log10(rms / Short.MAX_VALUE) else MinLevelDb
                    onLevel(((db - MinLevelDb) / (MaxLevelDb - MinLevelDb)).coerceIn(0.0, 1.0).toFloat())

                    if (rms >= SpeechRms) {
                        heardSpeech = true
                        silenceMs = 0
                    } else if (heardSpeech) {
                        silenceMs += read * 1000 / SampleRate
                        if (silenceMs >= EndSilenceMs) break
                    } else if (elapsedMs >= NoSpeechTimeoutMs) {
                        break
                    }
                }
                onLevel(0f)
                if (!heardSpeech) Result.NoSpeech else Result.Audio(wav(pcm.toByteArray()))
            } catch (_: IllegalStateException) {
                Result.Unavailable
            } catch (_: SecurityException) {
                Result.Unavailable
            } finally {
                runCatching { recorder.stop() }
                recorder.release()
            }
        }

    private fun wav(pcm: ByteArray): ByteArray {
        val byteRate = SampleRate * 2
        val header =
            ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray())
                putInt(36 + pcm.size)
                put("WAVE".toByteArray())
                put("fmt ".toByteArray())
                putInt(16)
                putShort(1) // PCM
                putShort(1) // mono
                putInt(SampleRate)
                putInt(byteRate)
                putShort(2) // block align
                putShort(16) // bits per sample
                put("data".toByteArray())
                putInt(pcm.size)
            }
        return header.array() + pcm
    }
}
