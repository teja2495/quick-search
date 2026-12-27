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
    WEBP("webp", "image/webp"),
    MP4("mp4", "video/mp4"),
    M4A("m4a", "audio/mp4"),
    WAV("wav", "audio/x-wav"),

    // Only reduced in size, never converted to.
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    PPTX("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    ;

    val label: String get() = extension.uppercase(java.util.Locale.ROOT)
    val isMedia: Boolean get() = this == MP4 || this == M4A || this == WAV
}

/** What kind of converter a source file needs. */
enum class ConversionSourceKind { IMAGE, PDF, PLAIN_TEXT, MARKDOWN, HTML, DOCX, VIDEO, AUDIO }

/** Which files can be converted, and to what. Everything runs on the device with Android's own codecs. */
object FileConversionPolicy {
    private data class Source(
        val kind: ConversionSourceKind,
        /** The format the file is already in, which isn't offered. */
        val current: ConversionFormat? = null,
        val minSdk: Int = 0,
    )

    private val sourcesByExtension =
        mapOf(
            "jpg" to Source(ConversionSourceKind.IMAGE, ConversionFormat.JPG),
            "jpeg" to Source(ConversionSourceKind.IMAGE, ConversionFormat.JPG),
            "png" to Source(ConversionSourceKind.IMAGE, ConversionFormat.PNG),
            "webp" to Source(ConversionSourceKind.IMAGE, ConversionFormat.WEBP),
            "gif" to Source(ConversionSourceKind.IMAGE),
            "bmp" to Source(ConversionSourceKind.IMAGE),
            "heic" to Source(ConversionSourceKind.IMAGE, minSdk = Build.VERSION_CODES.P),
            "heif" to Source(ConversionSourceKind.IMAGE, minSdk = Build.VERSION_CODES.P),
            "avif" to Source(ConversionSourceKind.IMAGE, minSdk = Build.VERSION_CODES.S),
            "pdf" to Source(ConversionSourceKind.PDF, ConversionFormat.PDF),
            "txt" to Source(ConversionSourceKind.PLAIN_TEXT),
            "log" to Source(ConversionSourceKind.PLAIN_TEXT),
            "csv" to Source(ConversionSourceKind.PLAIN_TEXT),
            "md" to Source(ConversionSourceKind.MARKDOWN),
            "html" to Source(ConversionSourceKind.HTML),
            "htm" to Source(ConversionSourceKind.HTML),
            "docx" to Source(ConversionSourceKind.DOCX),
            "mp4" to Source(ConversionSourceKind.VIDEO, ConversionFormat.MP4),
            "m4v" to Source(ConversionSourceKind.VIDEO, ConversionFormat.MP4),
            "mov" to Source(ConversionSourceKind.VIDEO),
            "mkv" to Source(ConversionSourceKind.VIDEO),
            "webm" to Source(ConversionSourceKind.VIDEO),
            "3gp" to Source(ConversionSourceKind.VIDEO),
            "m4a" to Source(ConversionSourceKind.AUDIO, ConversionFormat.M4A),
            "wav" to Source(ConversionSourceKind.AUDIO, ConversionFormat.WAV),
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
            "image/gif" to "gif",
            "image/bmp" to "bmp",
            "image/heic" to "heic",
            "image/heif" to "heif",
            "image/avif" to "avif",
            "application/pdf" to "pdf",
            "text/plain" to "txt",
            "text/csv" to "csv",
            "text/markdown" to "md",
            "text/html" to "html",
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

    /** The format [file] is already in, if it is one that files can be converted to. */
    fun currentFormat(file: DeviceFile): ConversionFormat? = source(file.displayName, file.mimeType)?.current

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
    ): List<ConversionFormat> {
        val source = source(displayName, mimeType)?.takeIf { sdkInt >= it.minSdk } ?: return emptyList()
        val formats =
            when (source.kind) {
                ConversionSourceKind.IMAGE ->
                    listOf(ConversionFormat.PDF, ConversionFormat.JPG, ConversionFormat.PNG, ConversionFormat.WEBP)
                ConversionSourceKind.PDF -> listOf(ConversionFormat.JPG, ConversionFormat.PNG)
                ConversionSourceKind.PLAIN_TEXT,
                ConversionSourceKind.MARKDOWN,
                ConversionSourceKind.HTML,
                ConversionSourceKind.DOCX,
                -> listOf(ConversionFormat.PDF)
                ConversionSourceKind.VIDEO -> listOf(ConversionFormat.MP4, ConversionFormat.M4A)
                ConversionSourceKind.AUDIO -> listOf(ConversionFormat.M4A, ConversionFormat.WAV)
            }
        return formats - listOfNotNull(source.current).toSet()
    }

    private fun source(
        displayName: String,
        mimeType: String?,
    ): Source? {
        val extension =
            FileUtils.getFileExtension(displayName)
                ?: extensionByMimeType[mimeType?.lowercase(java.util.Locale.ROOT)]
        val source = sourcesByExtension[extension] ?: return null
        if (!BuildConfig.VIDEO_CONVERSION && source.kind == ConversionSourceKind.VIDEO) return null
        return source
    }
}
