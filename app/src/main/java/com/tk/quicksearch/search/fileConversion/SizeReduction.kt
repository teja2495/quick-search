package com.tk.quicksearch.search.fileConversion

import android.content.Context
import android.os.Build
import androidx.annotation.StringRes
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.utils.FileUtils
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How far pictures are scaled down, on their own, inside a document, or as the pages of a PDF. Sides are the longest one, in pixels. */
enum class PictureSize(
    @param:StringRes val labelRes: Int,
    val imageSide: Int,
    val imageQuality: Int,
    val documentSide: Int,
    val documentQuality: Int,
    val pageDpi: Int,
    val pageQuality: Int,
) {
    LARGE(R.string.file_size_reduction_large, 3_072, 85, 2_048, 80, 200, 80),
    MEDIUM(R.string.settings_font_size_medium, 2_048, 80, 1_280, 75, 150, 70),
    SMALL(R.string.settings_font_size_small, 1_280, 75, 800, 70, 100, 60),
}

/** One of the sizes a file can be reduced to. */
sealed interface SizeReduction {
    /** What the smaller file is saved as. */
    val format: ConversionFormat
    val bytes: Long

    /** Whether [bytes] was measured by making the smaller file, rather than worked out. */
    val isExact: Boolean get() = false

    data class Image(
        val size: PictureSize,
        override val format: ConversionFormat,
        override val bytes: Long,
    ) : SizeReduction {
        override val isExact get() = true
    }

    data class Document(
        val size: PictureSize,
        override val format: ConversionFormat,
        override val bytes: Long,
    ) : SizeReduction

    data class Pdf(
        val size: PictureSize,
        override val bytes: Long,
    ) : SizeReduction {
        override val format get() = ConversionFormat.PDF
    }

    data class Video(
        val shortSide: Int,
        /** Whether the video is larger than [shortSide], and so has to be scaled down. */
        val resize: Boolean,
        val videoBitrate: Int,
        val audioBitrate: Int,
        val isHdr: Boolean,
        val hasAudio: Boolean,
        override val bytes: Long,
    ) : SizeReduction {
        override val format get() = ConversionFormat.MP4
    }

    data class Audio(
        val bitrate: Int,
        override val bytes: Long,
    ) : SizeReduction {
        override val format get() = ConversionFormat.M4A
    }
}

/** Makes smaller copies of images, videos, audio, PDFs, and Office documents with pictures in them. */
internal object FileSizeReducer {
    private enum class Kind { IMAGE, DOCUMENT, PDF, VIDEO, AUDIO }

    private val documentFormats =
        mapOf("docx" to ConversionFormat.DOCX, "pptx" to ConversionFormat.PPTX, "xlsx" to ConversionFormat.XLSX)

    /** A smaller saving than this isn't worth a second copy of the file. */
    private const val MAX_SHARE_OF_LARGER = 0.9

    fun canReduce(file: DeviceFile): Boolean =
        !file.isDirectory && canReduce(file.displayName, file.mimeType, Build.VERSION.SDK_INT)

    internal fun canReduce(
        displayName: String,
        mimeType: String?,
        sdkInt: Int,
    ): Boolean = kind(displayName, mimeType, sdkInt) != null

    private fun kind(
        displayName: String,
        mimeType: String?,
        sdkInt: Int,
    ): Kind? {
        val extension = FileUtils.getFileExtension(displayName)
        if (extension in documentFormats) return Kind.DOCUMENT
        // A smaller GIF would lose its animation.
        if (extension == "gif" || (extension == null && mimeType == "image/gif")) return null
        return when (FileConversionPolicy.readableKind(displayName, mimeType, sdkInt)) {
            ConversionSourceKind.IMAGE -> Kind.IMAGE
            ConversionSourceKind.PDF -> Kind.PDF
            ConversionSourceKind.VIDEO -> Kind.VIDEO
            ConversionSourceKind.AUDIO -> Kind.AUDIO
            else -> null
        }
    }

    fun sizeOf(
        context: Context,
        file: DeviceFile,
    ): Long =
        runCatching { context.contentResolver.openFileDescriptor(file.uri, "r")?.use { it.statSize } }.getOrNull() ?: -1L

    /** The sizes worth offering for [file], largest first. Empty when it can't be made much smaller. */
    suspend fun options(
        context: Context,
        file: DeviceFile,
    ): List<SizeReduction> =
        withContext(Dispatchers.IO) {
            val originalBytes = sizeOf(context, file)
            if (originalBytes <= 0) return@withContext emptyList()
            try {
                val options =
                    when (kind(file.displayName, file.mimeType, Build.VERSION.SDK_INT)) {
                        Kind.IMAGE -> ImageReducer.options(context, file)
                        Kind.DOCUMENT -> DocumentReducer.options(context, file.uri, documentFormat(file))
                        Kind.PDF -> PdfReducer.options(context, file.uri)
                        Kind.VIDEO -> MediaReducer.videoOptions(context, file.uri)
                        Kind.AUDIO -> MediaReducer.audioOptions(context, file.uri)
                        null -> emptyList()
                    }
                worthwhile(options, originalBytes)
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                emptyList()
            } catch (_: OutOfMemoryError) {
                emptyList()
            }
        }

    /** Drops sizes that save little over the original, or over the next larger size. */
    internal fun worthwhile(
        options: List<SizeReduction>,
        originalBytes: Long,
    ): List<SizeReduction> {
        var larger = originalBytes
        return options.filter { option ->
            (option.bytes in 1..(larger * MAX_SHARE_OF_LARGER).toLong()).also { if (it) larger = option.bytes }
        }
    }

    suspend fun reduce(
        context: Context,
        file: DeviceFile,
        reduction: SizeReduction,
        output: File,
        onProgress: (Float) -> Unit,
    ) {
        when (reduction) {
            is SizeReduction.Image -> ImageReducer.reduce(context, file.uri, reduction, output, onProgress)
            is SizeReduction.Document -> DocumentReducer.reduce(context, file.uri, reduction, output, onProgress)
            is SizeReduction.Pdf -> PdfReducer.reduce(context, file.uri, reduction, output, onProgress)
            is SizeReduction.Video, is SizeReduction.Audio ->
                MediaConverter.export(context, file.uri, reduction.format, output, onProgress, reduction)
        }
        // Encoders can miss the bitrate they are asked for.
        val originalBytes = sizeOf(context, file)
        if (originalBytes > 0 && output.length() >= originalBytes) throw IOException("The new file isn't smaller")
    }

    private fun documentFormat(file: DeviceFile): ConversionFormat =
        documentFormats.getValue(FileUtils.getFileExtension(file.displayName).orEmpty())
}
