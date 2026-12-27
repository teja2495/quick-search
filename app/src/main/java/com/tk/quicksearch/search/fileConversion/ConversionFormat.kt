package com.tk.quicksearch.search.fileConversion

import android.os.Build
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.search.models.DeviceFile
import com.tk.quicksearch.search.utils.FileUtils

/** A format a file can be converted to. [label] is the format's own name, the same in every language. */
enum class ConversionFormat(
    val extension: String,
    val mimeType: String,
) {
    PDF("pdf", "application/pdf"),
    JPG("jpg", "image/jpeg"),
    PNG("png", "image/png"),
    HEIC("heic", "image/heic"),
    AVIF("avif", "image/avif"),

    // Only reduced in size, never converted to.
    WEBP("webp", "image/webp"),
    MP4("mp4", "video/mp4"),
    M4A("m4a", "audio/mp4"),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    PPTX("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    ;

    val label: String get() = extension.uppercase(java.util.Locale.ROOT)
}

/** What kind of file a source is. Video and audio are only reduced in size. */
enum class ConversionSourceKind { IMAGE, PDF, CSV, MARKDOWN, DOCX, VIDEO, AUDIO }

/** Which files can be converted, and to what, and which others [FileSizeReducer] can read. Everything runs on the device with Android's own codecs. */
object FileConversionPolicy {
    private data class Source(
        val kind: ConversionSourceKind,
        /** Empty when the file can only be reduced in size. */
        val targets: List<ConversionFormat> = emptyList(),
        val minSdk: Int = 0,
    )

    private val commonFormats = listOf(ConversionFormat.PDF, ConversionFormat.JPG, ConversionFormat.PNG)

    /** HEIC and AVIF also need an encoder that not every phone has; see [HeifEncoding]. */
    private val allFormats = commonFormats + ConversionFormat.HEIC + ConversionFormat.AVIF
    private val pdfOnly = listOf(ConversionFormat.PDF)

    private val sourcesByExtension =
        mapOf(
            "jpg" to Source(ConversionSourceKind.IMAGE, allFormats - ConversionFormat.JPG),
            "jpeg" to Source(ConversionSourceKind.IMAGE, allFormats - ConversionFormat.JPG),
            "png" to Source(ConversionSourceKind.IMAGE, allFormats - ConversionFormat.PNG),
            "heic" to Source(ConversionSourceKind.IMAGE, commonFormats, minSdk = Build.VERSION_CODES.P),
            "heif" to Source(ConversionSourceKind.IMAGE, commonFormats, minSdk = Build.VERSION_CODES.P),
            "avif" to Source(ConversionSourceKind.IMAGE, commonFormats, minSdk = Build.VERSION_CODES.S),
            "pdf" to Source(ConversionSourceKind.PDF, allFormats - ConversionFormat.PDF),
            "csv" to Source(ConversionSourceKind.CSV, pdfOnly),
            "md" to Source(ConversionSourceKind.MARKDOWN, pdfOnly),
            "docx" to Source(ConversionSourceKind.DOCX, pdfOnly),
            "webp" to Source(ConversionSourceKind.IMAGE),
            "bmp" to Source(ConversionSourceKind.IMAGE),
            "mp4" to Source(ConversionSourceKind.VIDEO),
            "m4v" to Source(ConversionSourceKind.VIDEO),
            "mov" to Source(ConversionSourceKind.VIDEO),
            "mkv" to Source(ConversionSourceKind.VIDEO),
            "webm" to Source(ConversionSourceKind.VIDEO),
            "3gp" to Source(ConversionSourceKind.VIDEO),
            "m4a" to Source(ConversionSourceKind.AUDIO),
            "wav" to Source(ConversionSourceKind.AUDIO),
            "mp3" to Source(ConversionSourceKind.AUDIO),
            "aac" to Source(ConversionSourceKind.AUDIO),
            "flac" to Source(ConversionSourceKind.AUDIO),
            "ogg" to Source(ConversionSourceKind.AUDIO),
            "oga" to Source(ConversionSourceKind.AUDIO),
            "opus" to Source(ConversionSourceKind.AUDIO),
            "amr" to Source(ConversionSourceKind.AUDIO),
        )

    /** For files whose name has no extension. */
    private val extensionByMimeType =
        mapOf(
            "image/jpeg" to "jpg",
            "image/png" to "png",
            "image/webp" to "webp",
            "image/bmp" to "bmp",
            "image/heic" to "heic",
            "image/heif" to "heif",
            "image/avif" to "avif",
            "application/pdf" to "pdf",
            "text/csv" to "csv",
            "text/markdown" to "md",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" to "docx",
            "video/mp4" to "mp4",
            "video/quicktime" to "mov",
            "video/x-matroska" to "mkv",
            "video/webm" to "webm",
            "video/3gpp" to "3gp",
            "audio/mp4" to "m4a",
            "audio/mpeg" to "mp3",
            "audio/x-wav" to "wav",
            "audio/wav" to "wav",
            "audio/flac" to "flac",
            "audio/ogg" to "ogg",
        )

    fun sourceKind(file: DeviceFile): ConversionSourceKind? =
        if (file.isDirectory) null else source(file.displayName, file.mimeType)?.kind

    /** Null when this version of Android can't read the file. */
    internal fun readableKind(
        displayName: String,
        mimeType: String?,
        sdkInt: Int,
    ): ConversionSourceKind? = source(displayName, mimeType)?.takeIf { sdkInt >= it.minSdk }?.kind

    fun canConvert(file: DeviceFile): Boolean =
        targets(file).isNotEmpty()

    fun targets(file: DeviceFile): List<ConversionFormat> =
        if (file.isDirectory) {
            emptyList()
        } else {
            targets(file.displayName, file.mimeType, Build.VERSION.SDK_INT)
        }

    internal fun targets(
        displayName: String,
        mimeType: String?,
        sdkInt: Int,
    ): List<ConversionFormat> = source(displayName, mimeType)?.takeIf { sdkInt >= it.minSdk }?.targets.orEmpty()

    private fun source(
        displayName: String,
        mimeType: String?,
    ): Source? {
        val extension =
            FileUtils.getFileExtension(displayName)
                ?: extensionByMimeType[mimeType?.lowercase(java.util.Locale.ROOT)]
        val source = sourcesByExtension[extension] ?: return null
        if (!BuildConfig.VIDEO_SIZE_REDUCTION && source.kind == ConversionSourceKind.VIDEO) return null
        return source
    }
}
