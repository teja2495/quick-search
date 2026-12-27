package com.tk.quicksearch.search.fileConversion

import android.graphics.Bitmap
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.heifwriter.AvifWriter
import androidx.heifwriter.HeifWriter
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Writes HEIC and AVIF images with the phone's own HEVC and AV1 encoders, which not every phone has. */
internal object HeifEncoding {
    private const val TIMEOUT_MILLIS = 120_000L

    /** Large images are encoded in tiles of this size. */
    private const val TILE_SIZE = 512

    fun needsCheck(targets: List<ConversionFormat>): Boolean =
        ConversionFormat.HEIC in targets || ConversionFormat.AVIF in targets

    /** Drops HEIC and AVIF from [targets] when this phone can't make them. */
    suspend fun supportedTargets(targets: List<ConversionFormat>): List<ConversionFormat> =
        withContext(Dispatchers.IO) {
            targets.filter { target ->
                when (target) {
                    ConversionFormat.HEIC ->
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasEncoder(MediaFormat.MIMETYPE_VIDEO_HEVC)
                    // Older versions can encode AV1, but not save it as an image.
                    ConversionFormat.AVIF ->
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                            hasEncoder(MediaFormat.MIMETYPE_VIDEO_AV1)
                    else -> true
                }
            }
        }

    private fun hasEncoder(mimeType: String): Boolean =
        runCatching {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
                info.isEncoder &&
                    info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) } &&
                    info.getCapabilitiesForType(mimeType).videoCapabilities?.isSizeSupported(TILE_SIZE, TILE_SIZE) == true
            }
        }.getOrDefault(false)

    fun write(
        bitmap: Bitmap,
        format: ConversionFormat,
        output: File,
        quality: Int,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) throw IOException("Not supported by this version of Android")
        if (format == ConversionFormat.AVIF) writeAvif(bitmap, output, quality) else writeHeic(bitmap, output, quality)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeHeic(
        bitmap: Bitmap,
        output: File,
        quality: Int,
    ) {
        HeifWriter
            .Builder(output.absolutePath, bitmap.width, bitmap.height, HeifWriter.INPUT_MODE_BITMAP)
            .setQuality(quality)
            .build()
            .use { writer ->
                writer.start()
                writer.addBitmap(bitmap)
                writer.stop(TIMEOUT_MILLIS)
            }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun writeAvif(
        bitmap: Bitmap,
        output: File,
        quality: Int,
    ) {
        AvifWriter
            .Builder(output.absolutePath, bitmap.width, bitmap.height, AvifWriter.INPUT_MODE_BITMAP)
            .setQuality(quality)
            .build()
            .use { writer ->
                writer.start()
                writer.addBitmap(bitmap)
                writer.stop(TIMEOUT_MILLIS)
            }
    }
}
