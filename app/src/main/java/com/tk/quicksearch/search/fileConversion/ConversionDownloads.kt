package com.tk.quicksearch.search.fileConversion

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** The files a conversion saved. [folderName] is set when they went into their own Downloads folder. */
data class ConversionOutput(
    val uris: List<Uri>,
    val displayName: String,
    val mimeType: String,
    val folderName: String?,
)

/** Saves finished conversions to the Downloads folder, never over a file that is already there. */
internal object ConversionDownloads {
    /** Several [files], such as a PDF's pages, go into a folder named [baseName]. */
    suspend fun save(
        context: Context,
        files: List<File>,
        baseName: String,
        format: ConversionFormat,
    ): ConversionOutput {
        if (files.isEmpty()) throw IOException("Nothing was converted")
        val saved = ArrayList<SavedFile>()
        try {
            if (files.size == 1) {
                saved += save(context, files.single(), null, "$baseName.${format.extension}", format.mimeType)
                return ConversionOutput(saved.map { it.uri }, saved.single().displayName, format.mimeType, null)
            }
            val folder = uniqueFolderName(context, baseName)
            val digits = files.size.toString().length
            files.forEachIndexed { index, file ->
                currentCoroutineContext().ensureActive()
                val page = (index + 1).toString().padStart(digits, '0')
                saved += save(context, file, folder, "${baseName}_$page.${format.extension}", format.mimeType)
            }
            return ConversionOutput(saved.map { it.uri }, folder, format.mimeType, folder)
        } catch (throwable: Throwable) {
            // A stopped or failed conversion leaves nothing behind.
            saved.forEach { it.delete() }
            throw throwable
        }
    }

    private class SavedFile(
        val uri: Uri,
        val displayName: String,
        val delete: () -> Unit,
    )

    private suspend fun save(
        context: Context,
        file: File,
        folder: String?,
        displayName: String,
        mimeType: String,
    ): SavedFile =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveToMediaStore(context, file, folder, displayName, mimeType)
        } else {
            saveToPublicDirectory(context, file, folder, displayName, mimeType)
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun saveToMediaStore(
        context: Context,
        file: File,
        folder: String?,
        displayName: String,
        mimeType: String,
    ): SavedFile {
        val resolver = context.contentResolver
        // MediaStore renames the new file when the name is taken.
        val uri =
            resolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                    // MediaStore adds a second extension when the type isn't the one it maps the name to.
                    put(
                        MediaStore.MediaColumns.MIME_TYPE,
                        MimeTypeMap.getSingleton().getMimeTypeFromExtension(displayName.substringAfterLast('.')) ?: mimeType,
                    )
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath(folder))
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                },
            ) ?: throw IOException("Can't create the file")
        try {
            resolver.openOutputStream(uri)?.use { copy(file, it) } ?: throw IOException("Can't write the file")
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            val savedName =
                resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) it.getString(0) else null
                }
            return SavedFile(uri, savedName ?: displayName) { runCatching { resolver.delete(uri, null, null) } }
        } catch (throwable: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw throwable
        }
    }

    private suspend fun saveToPublicDirectory(
        context: Context,
        file: File,
        folder: String?,
        displayName: String,
        mimeType: String,
    ): SavedFile {
        val directory = publicDirectory(folder).apply { mkdirs() }
        val name = displayName.substringBeforeLast('.')
        val extension = displayName.substringAfterLast('.')
        val target =
            uniqueName { suffix -> "$name$suffix.$extension".takeUnless { File(directory, it).exists() } }
                .let { File(directory, it) }
        try {
            target.outputStream().use { copy(file, it) }
        } catch (throwable: Throwable) {
            target.delete()
            throw throwable
        }
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf(mimeType), null)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", target)
        return SavedFile(uri, target.name) { target.delete() }
    }

    private suspend fun copy(
        file: File,
        output: java.io.OutputStream,
    ) {
        file.inputStream().use { input ->
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
            }
        }
    }

    private fun uniqueFolderName(
        context: Context,
        baseName: String,
    ): String =
        uniqueName { suffix ->
            "$baseName$suffix".takeUnless { name ->
                publicDirectory(name).exists() ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && hasMediaStoreFiles(context, name))
            }
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun hasMediaStoreFiles(
        context: Context,
        folder: String,
    ): Boolean =
        context.contentResolver
            .query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                arrayOf(relativePath(folder)),
                null,
            )?.use { it.count > 0 } == true

    private fun relativePath(folder: String?): String =
        listOfNotNull(Environment.DIRECTORY_DOWNLOADS, folder).joinToString("/", postfix = "/")

    @Suppress("DEPRECATION")
    private fun publicDirectory(folder: String?): File {
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return if (folder == null) downloads else File(downloads, folder)
    }

    /** Tries "", " (1)", " (2)" and so on until [name] accepts one. */
    internal fun uniqueName(name: (suffix: String) -> String?): String =
        generateSequence(0) { it + 1 }.firstNotNullOf { name(if (it == 0) "" else " ($it)") }

    private const val COPY_BUFFER_SIZE = 256 * 1024
}
