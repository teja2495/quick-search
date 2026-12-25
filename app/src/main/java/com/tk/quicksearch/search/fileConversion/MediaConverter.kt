package com.tk.quicksearch.search.fileConversion

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Converts video and audio with the phone's own codecs. */
@OptIn(UnstableApi::class)
internal object MediaConverter {
    private const val PROGRESS_INTERVAL_MS = 300L
    private const val CODEC_TIMEOUT_US = 10_000L

    /** Drops the [targets] this phone can't make from [source], such as audio from a silent video. */
    suspend fun supportedTargets(
        context: Context,
        source: Uri,
        targets: List<ConversionFormat>,
    ): List<ConversionFormat> =
        withContext(Dispatchers.IO) {
            val formats = runCatching { trackFormats(context, source) }.getOrDefault(emptyList())
            targets.filter { target ->
                val trackPrefix = if (target == ConversionFormat.MP4) "video/" else "audio/"
                formats.any { it.mime.startsWith(trackPrefix) && canDecode(it) }
            }
        }

    /**
     * Makes an MP4, or an M4A from the audio alone. Tracks that already fit are copied, not re-encoded,
     * unless [reduction] asks for a lower bitrate.
     */
    suspend fun export(
        context: Context,
        source: Uri,
        format: ConversionFormat,
        output: File,
        onProgress: (Float) -> Unit,
        reduction: SizeReduction? = null,
    ) {
        val video = reduction as? SizeReduction.Video
        val videoMime =
            if (format == ConversionFormat.MP4 && video == null) {
                withContext(Dispatchers.IO) {
                    trackFormats(context, source).firstOrNull { it.mime.startsWith("video/") }?.mime
                }
            } else {
                null
            }
        // Transformer has to be used from one thread with a looper; it does its work on its own threads.
        withContext(Dispatchers.Main) {
            coroutineScope {
                val builder = Transformer.Builder(context).setAudioMimeType(MimeTypes.AUDIO_AAC)
                // Players expect H.264 or HEVC in an MP4; anything else, such as VP9, is re-encoded.
                if (format == ConversionFormat.MP4 && videoMime != MimeTypes.VIDEO_H265) {
                    builder.setVideoMimeType(MimeTypes.VIDEO_H264)
                }
                reduction?.let { builder.setEncoderFactory(encoderFactory(context, it)) }
                val transformer = builder.build()
                val item =
                    EditedMediaItem
                        .Builder(MediaItem.fromUri(source))
                        .setRemoveVideo(format == ConversionFormat.M4A)
                        .apply {
                            if (video?.resize == true) {
                                setEffects(Effects(emptyList(), listOf(Presentation.createForShortSide(video.shortSide))))
                            }
                        }.build()
                val progressJob =
                    launch {
                        val holder = ProgressHolder()
                        while (true) {
                            delay(PROGRESS_INTERVAL_MS)
                            if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                                onProgress(holder.progress / 100f)
                            }
                        }
                    }
                try {
                    suspendCancellableCoroutine { continuation ->
                        transformer.addListener(
                            object : Transformer.Listener {
                                override fun onCompleted(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                ) {
                                    if (continuation.isActive) continuation.resume(Unit)
                                }

                                override fun onError(
                                    composition: Composition,
                                    exportResult: ExportResult,
                                    exportException: ExportException,
                                ) {
                                    if (continuation.isActive) continuation.resumeWithException(exportException)
                                }
                            },
                        )
                        if (video?.isHdr == true) {
                            transformer.start(inStandardColors(item, video.hasAudio), output.absolutePath)
                        } else {
                            transformer.start(item, output.absolutePath)
                        }
                    }
                } finally {
                    progressJob.cancel()
                    // Runs on this thread, so a stopped export has ended before its file is deleted.
                    transformer.cancel()
                }
            }
        }
    }

    private fun encoderFactory(
        context: Context,
        reduction: SizeReduction,
    ): DefaultEncoderFactory {
        val builder = DefaultEncoderFactory.Builder(context)
        val audioBitrate =
            when (reduction) {
                is SizeReduction.Video -> {
                    builder.setRequestedVideoEncoderSettings(
                        VideoEncoderSettings.Builder().setBitrate(reduction.videoBitrate).build(),
                    )
                    reduction.audioBitrate
                }
                is SizeReduction.Audio -> reduction.bitrate
                else -> error("Not a media file")
            }
        return builder
            .setRequestedAudioEncoderSettings(AudioEncoderSettings.Builder().setBitrate(audioBitrate).build())
            .build()
    }

    /** H.264 players expect standard colors; HDR ones would look washed out. */
    private fun inStandardColors(
        item: EditedMediaItem,
        hasAudio: Boolean,
    ): Composition {
        val items = listOf(item)
        val sequence =
            if (hasAudio) EditedMediaItemSequence.withAudioAndVideoFrom(items) else EditedMediaItemSequence.withVideoFrom(items)
        return Composition
            .Builder(sequence)
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }

    /** Decodes the audio track to 16-bit PCM. */
    suspend fun decodeToWav(
        context: Context,
        source: Uri,
        output: File,
        onProgress: (Float) -> Unit,
    ) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, source, null)
            val track =
                (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).mime.startsWith("audio/") }
                    ?: throw IOException("No audio track")
            extractor.selectTrack(track)
            val inputFormat = extractor.getTrackFormat(track)
            val durationUs =
                if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) inputFormat.getLong(MediaFormat.KEY_DURATION) else 0L
            codec = MediaCodec.createDecoderByType(inputFormat.mime)
            codec.configure(inputFormat, null, null, 0)
            codec.start()

            WavWriter(output).use { writer ->
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                var isFloat = false
                while (!outputDone) {
                    currentCoroutineContext().ensureActive()
                    if (!inputDone) {
                        val index = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                        if (index >= 0) {
                            val size = extractor.readSampleData(codec.getInputBuffer(index)!!, 0)
                            if (size < 0) {
                                codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    val index = codec.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val format = codec.outputFormat
                        writer.setFormat(
                            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT),
                        )
                        val encoding =
                            if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            } else {
                                AudioFormat.ENCODING_PCM_16BIT
                            }
                        isFloat = encoding == AudioFormat.ENCODING_PCM_FLOAT
                        if (!isFloat && encoding != AudioFormat.ENCODING_PCM_16BIT) throw IOException("Unsupported PCM")
                    } else if (index >= 0) {
                        if (info.size > 0) {
                            val buffer = codec.getOutputBuffer(index)!!
                            buffer.position(info.offset).limit(info.offset + info.size)
                            writer.write(buffer, isFloat)
                            if (durationUs > 0) {
                                onProgress((info.presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 1f))
                            }
                        }
                        outputDone = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(index, false)
                    }
                }
            }
        } finally {
            codec?.release()
            extractor.release()
        }
    }

    fun trackFormats(
        context: Context,
        source: Uri,
    ): List<MediaFormat> {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, source, null)
            (0 until extractor.trackCount).map(extractor::getTrackFormat)
        } finally {
            extractor.release()
        }
    }

    fun canDecode(format: MediaFormat): Boolean {
        val mime = format.mime
        return MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
    }

    private val MediaFormat.mime: String get() = getString(MediaFormat.KEY_MIME).orEmpty()
}
