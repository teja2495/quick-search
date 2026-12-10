package com.tk.quicksearch.search.data

import com.tk.quicksearch.search.models.FileType
import com.tk.quicksearch.search.models.FileTypeUtils
import com.tk.quicksearch.search.utils.FileClassifier
import com.tk.quicksearch.search.utils.FileUtils

internal object FileNameIndexFlags {
    const val FILE_TYPE_MASK = 0x07
    const val FLAG_IS_FOLDER = 1 shl 3
    const val FLAG_HAS_DOT = 1 shl 4
    const val FLAG_IS_SYSTEM = 1 shl 5
    const val FLAG_IS_HIDDEN = 1 shl 6
    const val FLAG_IS_APK = 1 shl 7

    fun buildFlagsFromNormalizedNames(
        normalizedNames: Array<String>,
        isFolder: BooleanArray,
    ): ByteArray =
        ByteArray(normalizedNames.size) { index ->
            computeFlags(
                normalizedName = normalizedNames[index],
                mimeType = null,
                isFolder = isFolder[index],
            )
        }

    fun computeFlags(
        normalizedName: String,
        mimeType: String?,
        isFolder: Boolean,
    ): Byte {
        val isHidden = normalizedName.isNotEmpty() && normalizedName[0] == '.'
        val lastDot = normalizedName.lastIndexOf('.')
        val hasDot = lastDot >= 0
        val extension =
            if (lastDot > 0 && lastDot < normalizedName.length - 1) {
                normalizedName.substring(lastDot + 1)
            } else {
                null
            }
        val isSystem =
            if (isFolder) {
                normalizedName.startsWith("com.")
            } else {
                isHidden || (extension != null && isSystemExtension(extension))
            }
        val fileType =
            if (isFolder) {
                FileType.OTHER
            } else {
                val typeFromMime = FileTypeUtils.getFileType(mimeType)
                val shouldTrustMime =
                    mimeType != null && !mimeType.equals("application/octet-stream", ignoreCase = true)
                if (typeFromMime != FileType.OTHER && shouldTrustMime) {
                    typeFromMime
                } else {
                    FileTypeUtils.getFileTypeFromName(normalizedName) ?: typeFromMime
                }
            }
        val isApk = !isFolder && (fileType == FileType.APKS || extension == "apk")

        var bits = fileType.ordinal and FILE_TYPE_MASK
        if (isFolder) bits = bits or FLAG_IS_FOLDER
        if (hasDot) bits = bits or FLAG_HAS_DOT
        if (isSystem) bits = bits or FLAG_IS_SYSTEM
        if (isHidden) bits = bits or FLAG_IS_HIDDEN
        if (isApk) bits = bits or FLAG_IS_APK
        return bits.toByte()
    }

    fun buildFileTypeMask(enabledFileTypes: Set<FileType>): Int {
        var mask = 0
        for (type in enabledFileTypes) {
            mask = mask or (1 shl type.ordinal)
        }
        return mask
    }

    fun hasExcludedExtension(
        normalizedName: String,
        excludedExtensions: Set<String>,
    ): Boolean {
        val extension = FileUtils.getFileExtension(normalizedName) ?: return false
        return extension in excludedExtensions
    }

    private fun isSystemExtension(extension: String): Boolean {
        if (extension.startsWith("crypt")) {
            if (extension.length == 5) return true
            for (i in 5 until extension.length) {
                if (!extension[i].isDigit()) return false
            }
            return true
        }
        return extension in FileClassifier.SYSTEM_EXCLUDED_EXTENSIONS
    }
}
